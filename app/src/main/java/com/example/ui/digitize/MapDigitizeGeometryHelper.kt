package com.example.ui.digitize

import android.graphics.RectF
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

internal enum class DigitizeSnapKind(val labelBn: String) {
    NONE(""),
    VERTEX("কোণায় বসেছে"),
    EDGE("বাহুতে বসেছে"),
}

internal data class DigitizeSnapResult(
    val point: PointFData,
    val kind: DigitizeSnapKind,
    val snapPlotId: String? = null,
)

internal data class PlotNumberSuggestion(
    val numberText: String,
    val reasonBn: String,
)

/**
 * Pure polygon hit-testing, snapping, angle calculation, box selection,
 * and neighboring plot-number suggestion helpers for Map Digitize.
 */
internal object MapDigitizeGeometryHelper {

    /** Hit-tests plots respecting interior holes so tapping inside a deleted enclave selects empty space. */
    fun findPlotAt(plots: List<DigitizePlot>, x: Float, y: Float): DigitizePlot? =
        plots.filter { p ->
            isPointInPolygon(p.points, x, y) && p.holes.none { hole -> isPointInPolygon(hole, x, y) }
        }.minByOrNull { it.grossAreaSqPx() }

    fun isPointInPolygon(pts: List<PointFData>, x: Float, y: Float): Boolean {
        if (pts.size < 3) return false
        var inside = false
        var j = pts.lastIndex
        for (i in pts.indices) {
            val pi = pts[i]
            val pj = pts[j]
            val denom = (pj.y - pi.y).takeIf { abs(it) > 1e-5f } ?: 1e-5f
            if (((pi.y > y) != (pj.y > y)) && (x < (pj.x - pi.x) * (y - pi.y) / denom + pi.x)) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    fun nearestVertexIdx(plot: DigitizePlot, tap: PointFData): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        plot.points.forEachIndexed { idx, p ->
            val d = hypot(p.x - tap.x, p.y - tap.y)
            if (d < bestD) { bestD = d; best = idx }
        }
        return best
    }

    fun nearestEdgeInsertIdx(plot: DigitizePlot, tap: PointFData): Int {
        var bestIdx = 0
        var bestD = Float.MAX_VALUE
        for (i in plot.points.indices) {
            val a = plot.points[i]
            val b = plot.points[(i + 1) % plot.points.size]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lenSq = dx * dx + dy * dy
            val d = if (lenSq < 1e-4f) hypot(tap.x - a.x, tap.y - a.y)
            else {
                val t = (((tap.x - a.x) * dx + (tap.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
                hypot(tap.x - (a.x + t * dx), tap.y - (a.y + t * dy))
            }
            if (d < bestD) { bestD = d; bestIdx = i + 1 }
        }
        return bestIdx
    }

    /** Finds closest vertex or edge on neighboring plots within [snapRadiusPx]. Vertex takes priority. */
    fun findSnapTarget(
        plots: List<DigitizePlot>,
        excludePlotId: String,
        rawX: Float,
        rawY: Float,
        snapRadiusPx: Float,
    ): DigitizeSnapResult {
        val raw = PointFData(rawX, rawY)
        if (snapRadiusPx <= 0.5f) return DigitizeSnapResult(raw, DigitizeSnapKind.NONE)

        var bestVertex: PointFData? = null
        var bestVertexPlotId: String? = null
        var bestVertexDist = snapRadiusPx

        val edgeThreshold = snapRadiusPx * 0.78f
        var bestEdge: PointFData? = null
        var bestEdgePlotId: String? = null
        var bestEdgeDist = edgeThreshold

        for (p in plots) {
            if (p.id == excludePlotId || p.points.size < 3) continue
            val b = p.bounds()
            if (rawX < b.left - snapRadiusPx || rawX > b.right + snapRadiusPx ||
                rawY < b.top - snapRadiusPx || rawY > b.bottom + snapRadiusPx
            ) continue

            for (pt in p.points) {
                val d = hypot(pt.x - rawX, pt.y - rawY)
                if (d < bestVertexDist) {
                    bestVertexDist = d
                    bestVertex = pt
                    bestVertexPlotId = p.id
                }
            }

            if (bestVertex == null) {
                for (i in p.points.indices) {
                    val a = p.points[i]
                    val c = p.points[(i + 1) % p.points.size]
                    val dx = c.x - a.x
                    val dy = c.y - a.y
                    val lenSq = dx * dx + dy * dy
                    if (lenSq < 1e-4f) continue
                    val t = (((rawX - a.x) * dx + (rawY - a.y) * dy) / lenSq).coerceIn(0.03f, 0.97f)
                    val px = a.x + t * dx
                    val py = a.y + t * dy
                    val d = hypot(px - rawX, py - rawY)
                    if (d < bestEdgeDist) {
                        bestEdgeDist = d
                        bestEdge = PointFData(px, py)
                        bestEdgePlotId = p.id
                    }
                }
            }
        }

        return when {
            bestVertex != null -> DigitizeSnapResult(bestVertex, DigitizeSnapKind.VERTEX, bestVertexPlotId)
            bestEdge != null -> DigitizeSnapResult(bestEdge, DigitizeSnapKind.EDGE, bestEdgePlotId)
            else -> DigitizeSnapResult(raw, DigitizeSnapKind.NONE)
        }
    }

    /** Returns indices of vertices on [selected] that align closely with any neighboring plot vertex. */
    fun findSharedVertexIndices(
        selected: DigitizePlot,
        allPlots: List<DigitizePlot>,
        tolerancePx: Float,
    ): Set<Int> {
        val tolSq = tolerancePx * tolerancePx
        val selBounds = selected.bounds()
        val nearbyPts = ArrayList<PointFData>()
        for (other in allPlots) {
            if (other.id == selected.id || other.points.size < 3) continue
            val ob = other.bounds()
            if (ob.right < selBounds.left - tolerancePx || ob.left > selBounds.right + tolerancePx ||
                ob.bottom < selBounds.top - tolerancePx || ob.top > selBounds.bottom + tolerancePx
            ) continue
            nearbyPts.addAll(other.points)
        }
        if (nearbyPts.isEmpty()) return emptySet()
        val shared = HashSet<Int>()
        selected.points.forEachIndexed { idx, pt ->
            for (np in nearbyPts) {
                val dx = pt.x - np.x
                val dy = pt.y - np.y
                if (dx * dx + dy * dy <= tolSq) {
                    shared.add(idx)
                    break
                }
            }
        }
        return shared
    }

    /** Returns `(plotId, vertexIndex)` references for all neighboring plot corners coinciding with the dragged corner. */
    fun findLinkedSharedVertices(
        plots: List<DigitizePlot>,
        sourcePlotId: String,
        sourceVertexIdx: Int,
        tolerancePx: Float,
    ): List<Pair<String, Int>> {
        val srcPlot = plots.firstOrNull { it.id == sourcePlotId } ?: return emptyList()
        val srcPt = srcPlot.points.getOrNull(sourceVertexIdx) ?: return emptyList()
        val tolSq = tolerancePx * tolerancePx
        val out = ArrayList<Pair<String, Int>>(4)
        for (other in plots) {
            if (other.id == sourcePlotId || other.points.size < 3) continue
            val ob = other.bounds()
            if (srcPt.x < ob.left - tolerancePx || srcPt.x > ob.right + tolerancePx ||
                srcPt.y < ob.top - tolerancePx || srcPt.y > ob.bottom + tolerancePx
            ) continue
            var bestIdx = -1
            var bestDSq = tolSq
            other.points.forEachIndexed { vi, pt ->
                val dx = pt.x - srcPt.x
                val dy = pt.y - srcPt.y
                val dSq = dx * dx + dy * dy
                if (dSq <= bestDSq) {
                    bestDSq = dSq
                    bestIdx = vi
                }
            }
            if (bestIdx >= 0) out.add(other.id to bestIdx)
        }
        return out
    }

    /** Computes interior corner angle in degrees (0..180) at vertex [idx]. */
    fun cornerAngleDegrees(pts: List<PointFData>, idx: Int): Double {
        if (pts.size < 3 || idx !in pts.indices) return 0.0
        val prev = pts[(idx - 1 + pts.size) % pts.size]
        val cur = pts[idx]
        val next = pts[(idx + 1) % pts.size]
        val v1x = (prev.x - cur.x).toDouble()
        val v1y = (prev.y - cur.y).toDouble()
        val v2x = (next.x - cur.x).toDouble()
        val v2y = (next.y - cur.y).toDouble()
        val len1 = sqrt(v1x * v1x + v1y * v1y)
        val len2 = sqrt(v2x * v2x + v2y * v2y)
        if (len1 < 1e-4 || len2 < 1e-4) return 0.0
        val cosVal = ((v1x * v2x + v1y * v2y) / (len1 * len2)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(cosVal))
    }

    /** Selects plots whose centroid falls inside or whose bounding box substantially overlaps [rect]. */
    fun findPlotsInRect(plots: List<DigitizePlot>, rect: RectF): Set<String> {
        val left = min(rect.left, rect.right)
        val right = max(rect.left, rect.right)
        val top = min(rect.top, rect.bottom)
        val bottom = max(rect.top, rect.bottom)
        val result = HashSet<String>()
        for (p in plots) {
            val c = p.centroid()
            if (c.x in left..right && c.y in top..bottom) {
                result.add(p.id)
                continue
            }
            val b = p.bounds()
            val interL = max(b.left, left)
            val interT = max(b.top, top)
            val interR = min(b.right, right)
            val interB = min(b.bottom, bottom)
            if (interR > interL && interB > interT) {
                val interArea = (interR - interL) * (interB - interT)
                val boxArea = (b.width() * b.height()).coerceAtLeast(1f)
                if (interArea / boxArea >= 0.35f) result.add(p.id)
            }
        }
        return result
    }

    /**
     * Suggests likely plot numbers based on nearest manually numbered neighbors:
     * - Gap filling (e.g. between 983 and 985 -> suggests 984)
     * - Prefix completion (e.g. typed "84" near "983" -> suggests "984")
     * - Adjacent sequence (+1 / -1)
     */
    fun suggestPlotNumbers(
        target: DigitizePlot,
        allPlots: List<DigitizePlot>,
        currentInput: String = "",
    ): List<PlotNumberSuggestion> {
        val tc = target.centroid()
        val numberedNeighbors = allPlots
            .asSequence()
            .filter { it.id != target.id && it.plotNumber.isNotBlank() }
            .mapNotNull { other ->
                val ascii = toAsciiDigits(other.plotNumber.trim())
                val num = ascii.toIntOrNull() ?: return@mapNotNull null
                val oc = other.centroid()
                Triple(num, hypot(oc.x - tc.x, oc.y - tc.y), other.plotNumber.trim())
            }
            .sortedBy { it.second }
            .take(6)
            .toList()

        if (numberedNeighbors.isEmpty()) return emptyList()

        val usedNumbers = allPlots
            .filter { it.id != target.id }
            .mapNotNull { toAsciiDigits(it.plotNumber.trim()).toIntOrNull() }
            .toSet()

        val suggestions = LinkedHashMap<String, String>()
        val neighborInts = numberedNeighbors.map { it.first }

        // 1. Check if current typed text is a short suffix matching neighbor prefix (e.g. 84 near 983 -> 984)
        val curAscii = toAsciiDigits(currentInput.trim())
        if (curAscii.isNotEmpty() && curAscii.all { it.isDigit() } && curAscii.length <= 2) {
            val median = neighborInts.sorted()[neighborInts.size / 2]
            if (median >= 100) {
                val basePrefix = (median / 100) * 100
                val completed = basePrefix + curAscii.toInt()
                if (completed != curAscii.toInt() && completed !in usedNumbers) {
                    val bn = toBengaliDigits(completed)
                    suggestions[bn] = "শুধু '$currentInput' লেখা; পাশের দাগ মিলিয়ে $bn হতে পারে"
                }
            }
        }

        // 2. Check missing gap between two nearest numbered plots
        val sortedNums = neighborInts.distinct().sorted()
        for (i in 0 until sortedNums.lastIndex) {
            val a = sortedNums[i]
            val b = sortedNums[i + 1]
            if (b - a == 2) {
                val mid = a + 1
                if (mid !in usedNumbers) {
                    val bn = toBengaliDigits(mid)
                    suggestions.putIfAbsent(bn, "পাশের দাগ ${toBengaliDigits(a)} ও ${toBengaliDigits(b)}-এর মাঝের নম্বর")
                }
            }
        }

        // 3. Adjacent +1 / -1 around nearest neighbor
        val nearest = numberedNeighbors.first().first
        listOf(nearest + 1, nearest - 1).filter { it > 0 && it !in usedNumbers }.forEach { cand ->
            val bn = toBengaliDigits(cand)
            suggestions.putIfAbsent(bn, "পাশের দাগ ${toBengaliDigits(nearest)}-এর ধারাবাহিক নম্বর")
        }

        return suggestions.entries.take(3).map { PlotNumberSuggestion(it.key, it.value) }
    }

    private fun toAsciiDigits(text: String): String =
        MapDigitizeStandardsHelper.toAsciiDigits(text)
}
