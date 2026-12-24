package com.example.ui.digitize

import android.graphics.RectF
import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Low-level contour tracing, simplification, snapping, background flood-fill,
 * and isolated shard pruning helpers extracted from [MapDigitizeVectorEngine].
 */
internal object MapDigitizeContourHelper {

    data class TempPlotCandidate(
        val points: List<PointFData>,
        val centroidX: Float,
        val centroidY: Float,
        val areaSqSourcePx: Double,
        val needsReview: Boolean,
        val reasonBn: String,
        val suspectedLeak: Boolean,
    )

    /**
     * Drops tiny isolated floating text/symbol shards far away from the connected Mouza parcel fabric
     * while preserving every real parcel (including small parcels attached to neighboring plots).
     */
    fun pruneTinyIsolatedMarginShards(
        candidates: List<TempPlotCandidate>,
        cropAreaSrc: Double,
        neighborGapPx: Float,
    ): List<TempPlotCandidate> {
        if (candidates.size < 12) return candidates
        val sortedAreas = candidates.map { it.areaSqSourcePx }.sorted()
        val medianArea = sortedAreas[sortedAreas.size / 2]
        val maxShardArea = max(medianArea * 0.55, cropAreaSrc * 0.00055)

        val bounds = Array(candidates.size) { idx ->
            val pts = candidates[idx].points
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (p in pts) {
                if (p.x < minX) minX = p.x
                if (p.y < minY) minY = p.y
                if (p.x > maxX) maxX = p.x
                if (p.y > maxY) maxY = p.y
            }
            RectF(minX, minY, maxX, maxY)
        }

        val kept = ArrayList<TempPlotCandidate>(candidates.size)
        for (i in candidates.indices) {
            val c = candidates[i]
            if (c.areaSqSourcePx >= maxShardArea) {
                kept.add(c)
                continue
            }
            val bi = bounds[i]
            val l = bi.left - neighborGapPx
            val t = bi.top - neighborGapPx
            val r = bi.right + neighborGapPx
            val b = bi.bottom + neighborGapPx
            var hasNeighbor = false
            for (j in candidates.indices) {
                if (i == j) continue
                val bj = bounds[j]
                if (bj.right >= l && bj.left <= r && bj.bottom >= t && bj.top <= b) {
                    hasNeighbor = true
                    break
                }
            }
            if (hasNeighbor) kept.add(c)
        }
        return kept
    }

    fun computeNormRect(pts: List<PointFData>, w: Int, h: Int): RectF? {
        if (pts.isEmpty() || w <= 0 || h <= 0) return null
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in pts) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        return RectF(
            (minX / w).coerceIn(0f, 1f),
            (minY / h).coerceIn(0f, 1f),
            (maxX / w).coerceIn(0f, 1f),
            (maxY / h).coerceIn(0f, 1f),
        )
    }

    fun pointInPolygon(pt: PointFData, poly: List<PointFData>): Boolean {
        if (poly.size < 3) return false
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val pi = poly[i]
            val pj = poly[j]
            val intersects = ((pi.y > pt.y) != (pj.y > pt.y)) &&
                (pt.x < (pj.x - pi.x) * (pt.y - pi.y) / ((pj.y - pi.y).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + pi.x)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    fun markBorderBackground(
        border: BooleanArray,
        labels: IntArray,
        queue: IntArray,
        ww: Int,
        wh: Int,
    ) {
        var head = 0
        var tail = 0
        fun seed(x: Int, y: Int) {
            val idx = y * ww + x
            if (!border[idx] && labels[idx] == 0) {
                labels[idx] = -1
                queue[tail++] = idx
            }
        }
        for (x in 0 until ww) {
            seed(x, 0)
            seed(x, wh - 1)
        }
        for (y in 0 until wh) {
            seed(0, y)
            seed(ww - 1, y)
        }
        while (head < tail) {
            val idx = queue[head++]
            val cx = idx % ww
            val cy = idx / ww
            if (cx > 0) {
                val n = idx - 1
                if (!border[n] && labels[n] == 0) { labels[n] = -1; queue[tail++] = n }
            }
            if (cx < ww - 1) {
                val n = idx + 1
                if (!border[n] && labels[n] == 0) { labels[n] = -1; queue[tail++] = n }
            }
            if (cy > 0) {
                val n = idx - ww
                if (!border[n] && labels[n] == 0) { labels[n] = -1; queue[tail++] = n }
            }
            if (cy < wh - 1) {
                val n = idx + ww
                if (!border[n] && labels[n] == 0) { labels[n] = -1; queue[tail++] = n }
            }
        }
    }

    fun traceOuterContour(
        labels: IntArray,
        targetLabel: Int,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
    ): List<PointFData> {
        var startX = -1
        var startY = -1
        loop@ for (y in minY..maxY) {
            val rowOff = y * w
            for (x in minX..maxX) {
                if (labels[rowOff + x] == targetLabel) {
                    startX = x
                    startY = y
                    break@loop
                }
            }
        }
        if (startX < 0) return emptyList()

        val dx = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)
        val dy = intArrayOf(0, -1, -1, -1, 0, 1, 1, 1)

        val contour = ArrayList<PointFData>(180)
        var cx = startX
        var cy = startY
        var backDir = 0
        val maxSteps = ((maxX - minX + 1) + (maxY - minY + 1)) * 6 + 1500

        repeat(maxSteps) {
            contour.add(PointFData(cx.toFloat(), cy.toFloat()))
            var foundNext = false
            for (i in 1..8) {
                val dir = (backDir + i) and 7
                val nx = cx + dx[dir]
                val ny = cy + dy[dir]
                if (nx in 0 until w && ny in 0 until h && labels[ny * w + nx] == targetLabel) {
                    backDir = (dir + 4) and 7
                    cx = nx
                    cy = ny
                    foundNext = true
                    break
                }
            }
            if (!foundNext || (cx == startX && cy == startY && contour.size > 4)) {
                return contour
            }
        }
        return contour
    }

    fun snapToRawBorder(raw: BooleanArray, w: Int, h: Int, pt: PointFData, radius: Int): PointFData {
        val cx = pt.x.toInt().coerceIn(0, w - 1)
        val cy = pt.y.toInt().coerceIn(0, h - 1)
        if (raw[cy * w + cx]) return pt
        var bestX = pt.x
        var bestY = pt.y
        var bestD = radius + 1f
        for (dy in -radius..radius) {
            val ny = cy + dy
            if (ny !in 0 until h) continue
            for (dx in -radius..radius) {
                val nx = cx + dx
                if (nx !in 0 until w) continue
                if (raw[ny * w + nx]) {
                    val d = hypot(dx.toFloat(), dy.toFloat())
                    if (d < bestD) {
                        bestD = d
                        bestX = nx.toFloat()
                        bestY = ny.toFloat()
                    }
                }
            }
        }
        return PointFData(bestX, bestY)
    }

    fun douglasPeuckerClosed(pts: List<PointFData>, epsilon: Float, maxVertices: Int): List<PointFData> {
        if (pts.size <= 6) return pts
        val p0 = pts[0]
        var farIdx = pts.size / 2
        var maxD = -1f
        for (i in 1 until pts.size) {
            val d = hypot(pts[i].x - p0.x, pts[i].y - p0.y)
            if (d > maxD) {
                maxD = d
                farIdx = i
            }
        }
        val firstHalf = douglasPeucker(pts.subList(0, farIdx + 1), epsilon)
        val secondHalf = douglasPeucker(pts.subList(farIdx, pts.size) + listOf(p0), epsilon)
        val merged = (firstHalf.dropLast(1) + secondHalf.dropLast(1)).toMutableList()
        var i = 0
        while (i < merged.size && merged.size > 3) {
            val next = merged[(i + 1) % merged.size]
            if (hypot(next.x - merged[i].x, next.y - merged[i].y) < 4.0f) {
                merged.removeAt((i + 1) % merged.size)
            } else {
                i++
            }
        }
        return if (merged.size > maxVertices) {
            douglasPeuckerClosed(merged, epsilon * 1.35f, maxVertices)
        } else {
            merged
        }
    }

    private fun douglasPeucker(pts: List<PointFData>, epsilon: Float): List<PointFData> {
        if (pts.size < 3) return pts
        val start = pts.first()
        val end = pts.last()
        var maxDist = 0f
        var index = 0
        for (i in 1 until pts.lastIndex) {
            val d = perpendicularDistance(pts[i], start, end)
            if (d > maxDist) {
                index = i
                maxDist = d
            }
        }
        return if (maxDist > epsilon) {
            val left = douglasPeucker(pts.subList(0, index + 1), epsilon)
            val right = douglasPeucker(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun perpendicularDistance(p: PointFData, a: PointFData, b: PointFData): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-4f) return hypot(p.x - a.x, p.y - a.y)
        return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
    }
}
