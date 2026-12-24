package com.example.ui.digitize

import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

/**
 * Pure-Kotlin GIS morphology & planar topology cleanup helpers exclusively for Map Digitize:
 * 1. Isolated 1px dust/grain speckle removal.
 * 2. Morphological closing (dilate + erode) for full-sheet gap sealing without shrinking plot areas.
 * 3. Bounding-box-scoped plot-interior closing to remove digit-stroke notches touching walls.
 * 4. Spike & near-collinear vertex pruning for razor-crisp CAD walls.
 * 5. Fast spatial-hash shared-corner snapping so adjacent plots share exact vertices (eliminates sliver gaps/overlaps).
 */
internal object MapDigitizeTopologyHelper {

    /** Clears isolated 1px dust speckles with <= 1 inked 8-neighbor. */
    fun removeIsolatedSpecks(mask: BooleanArray, w: Int, h: Int) {
        if (w < 3 || h < 3) return
        val toClear = ArrayList<Int>(512)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!mask[i]) continue
                var neighbors = 0
                if (mask[i - 1]) neighbors++
                if (mask[i + 1]) neighbors++
                if (mask[i - w]) neighbors++
                if (mask[i + w]) neighbors++
                if (mask[i - w - 1]) neighbors++
                if (mask[i - w + 1]) neighbors++
                if (mask[i + w - 1]) neighbors++
                if (mask[i + w + 1]) neighbors++
                if (neighbors <= 1) toClear.add(i)
            }
        }
        for (k in 0 until toClear.size) mask[toClear[k]] = false
    }

    /**
     * Morphological closing (4-connected cross dilate then erode) on the whole border mask.
     * Bridges tiny breaks in faded ink lines WITHOUT permanently fattening walls!
     */
    fun closeBorderMask(src: BooleanArray, w: Int, h: Int, passes: Int): BooleanArray {
        val safePasses = passes.coerceIn(0, 2)
        if (safePasses == 0) return src
        var cur = src.copyOf()
        var tmp = BooleanArray(src.size)
        repeat(safePasses) {
            dilate4(cur, tmp, w, h)
            val swap = cur; cur = tmp; tmp = swap
        }
        repeat(safePasses) {
            erode4(cur, tmp, w, h)
            val swap = cur; cur = tmp; tmp = swap
        }
        return cur
    }

    /**
     * Smooths out tiny jagged notches caused by hand-drawn plot numbers touching a wall
     * by applying 1-pass closing ONLY inside the tight bounding box of a single plot label.
     */
    fun closePlotRegion(
        labels: IntArray,
        targetLabel: Int,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
    ): IntArray {
        val bx0 = (minX - 2).coerceAtLeast(0)
        val by0 = (minY - 2).coerceAtLeast(0)
        val bx1 = (maxX + 2).coerceAtMost(w - 1)
        val by1 = (maxY + 2).coerceAtMost(h - 1)
        val bw = bx1 - bx0 + 1
        val bh = by1 - by0 + 1
        if (bw < 5 || bh < 5 || bw * bh > 260_000) return intArrayOf(minX, minY, maxX, maxY)

        val src = BooleanArray(bw * bh)
        val mid = BooleanArray(bw * bh)
        val dst = BooleanArray(bw * bh)
        for (y in 0 until bh) {
            val rowOff = (by0 + y) * w + bx0
            val dstRow = y * bw
            for (x in 0 until bw) {
                src[dstRow + x] = labels[rowOff + x] == targetLabel
            }
        }
        dilate4(src, mid, bw, bh)
        erode4(mid, dst, bw, bh)

        var nMinX = w - 1
        var nMinY = h - 1
        var nMaxX = 0
        var nMaxY = 0
        var any = false
        for (y in 0 until bh) {
            val rowOff = (by0 + y) * w + bx0
            val sRow = y * bw
            for (x in 0 until bw) {
                val filled = dst[sRow + x]
                if (filled && (labels[rowOff + x] == 0 || labels[rowOff + x] == targetLabel)) {
                    labels[rowOff + x] = targetLabel
                } else if (!filled && labels[rowOff + x] == targetLabel) {
                    labels[rowOff + x] = 0
                }
                if (labels[rowOff + x] == targetLabel) {
                    any = true
                    val gx = bx0 + x
                    val gy = by0 + y
                    if (gx < nMinX) nMinX = gx
                    if (gx > nMaxX) nMaxX = gx
                    if (gy < nMinY) nMinY = gy
                    if (gy > nMaxY) nMaxY = gy
                }
            }
        }
        return if (any) intArrayOf(nMinX, nMinY, nMaxX, nMaxY) else intArrayOf(minX, minY, maxX, maxY)
    }

    /** Drops razor-sharp digit-stroke spikes and nearly collinear mid-edge bumps. */
    fun cleanPolygonVertices(poly: List<PointFData>, epsilon: Float): List<PointFData> {
        if (poly.size <= 4) return poly
        val pts = poly.toMutableList()
        var changed = true
        var guard = 0
        while (changed && pts.size > 4 && guard < 12) {
            changed = false
            guard++
            var i = 0
            while (i < pts.size && pts.size > 4) {
                val prev = pts[(i - 1 + pts.size) % pts.size]
                val curr = pts[i]
                val next = pts[(i + 1) % pts.size]
                val d1 = hypot(curr.x - prev.x, curr.y - prev.y)
                val d2 = hypot(next.x - curr.x, next.y - curr.y)
                val chord = hypot(next.x - prev.x, next.y - prev.y)
                val isSpike = (d1 + d2) > 1e-3f && chord < (d1 + d2) * 0.56f && max(d1, d2) < 38f
                val isTiny = d1 < max(3.5f, epsilon * 1.25f) && d2 < max(3.5f, epsilon * 1.25f)
                if (isSpike || isTiny) {
                    pts.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }
        }
        changed = true
        guard = 0
        while (changed && pts.size > 4 && guard < 10) {
            changed = false
            guard++
            var i = 0
            while (i < pts.size && pts.size > 4) {
                val prev = pts[(i - 1 + pts.size) % pts.size]
                val curr = pts[i]
                val next = pts[(i + 1) % pts.size]
                val segLen = hypot(next.x - prev.x, next.y - prev.y)
                val perp = if (segLen < 1e-3f) 0f else {
                    abs((next.y - prev.y) * curr.x - (next.x - prev.x) * curr.y + next.x * prev.y - next.y * prev.x) / segLen
                }
                val tol = max(epsilon * 1.05f, segLen * 0.022f)
                if (perp <= tol && segLen >= hypot(curr.x - prev.x, curr.y - prev.y) * 0.9f) {
                    pts.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }
        }
        return pts
    }

    /**
     * Spatial-hash planar topology cleanup: snaps neighboring vertices from adjacent plots
     * within [snapTolPx] to a single shared centroid point so sliver gaps & micro-overlaps disappear.
     */
    fun snapSharedPlotCorners(plots: List<DigitizePlot>, snapTolPx: Float): List<DigitizePlot> {
        if (plots.size < 2 || snapTolPx <= 0.5f) return plots
        val tolSq = snapTolPx * snapTolPx
        val cellSize = snapTolPx.coerceAtLeast(1f)

        data class VertexRef(val plotIdx: Int, val vertIdx: Int, val x: Float, val y: Float)

        val buckets = HashMap<Long, MutableList<Int>>()
        val refs = ArrayList<VertexRef>(plots.sumOf { it.points.size })
        plots.forEachIndexed { pi, plot ->
            plot.points.forEachIndexed { vi, pt ->
                val refIdx = refs.size
                refs.add(VertexRef(pi, vi, pt.x, pt.y))
                val key = cellKey(floor(pt.x / cellSize).toInt(), floor(pt.y / cellSize).toInt())
                buckets.getOrPut(key) { ArrayList(4) }.add(refIdx)
            }
        }

        val visited = BooleanArray(refs.size)
        val outPoints = Array(plots.size) { i -> plots[i].points.toMutableList() }

        for (i in refs.indices) {
            if (visited[i]) continue
            visited[i] = true
            val seed = refs[i]
            val cluster = ArrayList<Int>(4)
            cluster.add(i)
            val seenPlots = HashSet<Int>(4)
            seenPlots.add(seed.plotIdx)

            val cx = floor(seed.x / cellSize).toInt()
            val cy = floor(seed.y / cellSize).toInt()
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val list = buckets[cellKey(cx + dx, cy + dy)] ?: continue
                    for (j in list) {
                        if (visited[j]) continue
                        val cand = refs[j]
                        // Only snap across DIFFERENT plots so tiny corners on the same plot never collapse
                        if (cand.plotIdx in seenPlots) continue
                        val ddx = cand.x - seed.x
                        val ddy = cand.y - seed.y
                        if (ddx * ddx + ddy * ddy <= tolSq) {
                            visited[j] = true
                            cluster.add(j)
                            seenPlots.add(cand.plotIdx)
                        }
                    }
                }
            }

            if (cluster.size >= 2) {
                var sx = 0.0
                var sy = 0.0
                for (idx in cluster) {
                    sx += refs[idx].x
                    sy += refs[idx].y
                }
                val snapped = PointFData((sx / cluster.size).toFloat(), (sy / cluster.size).toFloat())
                for (idx in cluster) {
                    val r = refs[idx]
                    outPoints[r.plotIdx][r.vertIdx] = snapped
                }
            }
        }

        return plots.mapIndexed { idx, plot -> plot.copy(points = outPoints[idx]) }
    }

    private fun cellKey(cx: Int, cy: Int): Long =
        (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFFFFFFL)

    private fun dilate4(src: BooleanArray, dst: BooleanArray, w: Int, h: Int) {
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                var hit = src[i]
                if (!hit && x > 0 && src[i - 1]) hit = true
                if (!hit && x < w - 1 && src[i + 1]) hit = true
                if (!hit && y > 0 && src[i - w]) hit = true
                if (!hit && y < h - 1 && src[i + w]) hit = true
                dst[i] = hit
            }
        }
    }

    private fun erode4(src: BooleanArray, dst: BooleanArray, w: Int, h: Int) {
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                var keep = src[i]
                if (keep && x > 0 && !src[i - 1]) keep = false
                if (keep && x < w - 1 && !src[i + 1]) keep = false
                if (keep && y > 0 && !src[i - w]) keep = false
                if (keep && y < h - 1 && !src[i + w]) keep = false
                dst[i] = keep
            }
        }
    }
}
