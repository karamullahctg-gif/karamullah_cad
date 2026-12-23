package com.example.ui.autodag

import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin computer-vision helpers for AutoDag boundary detection on real scanned Mouza sheets:
 * 1. Fast O(W*H) integral-image paper-relative adaptive ink thresholding (handles aged/yellow/shaded paper).
 * 2. Isolated 1px dust speck removal so flood-fill doesn't snag on grain noise.
 * 3. Bounding-box-scoped morphological closing (4-connected cross) to bridge over digit notches
 *    and jagged edges near walls without rounding true plot corners.
 * 4. Spike and near-collinear vertex pruning to turn bumpy pixel contours into crisp CAD polygons.
 */
internal object AutoDagMaskHelper {

    /**
     * Builds a binary ink-border mask using both local paper-relative contrast (via a 32-bit integral
     * image summed-area table) and a hard dark-ink safety floor so solid thick walls never break open.
     */
    fun buildAdaptiveBorderMask(
        pixels: IntArray,
        w: Int,
        h: Int,
        threshold: Int,
        isInverted: Boolean,
    ): BooleanArray {
        val total = w * h
        val lum = IntArray(total) { i ->
            val c = pixels[i]
            (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
        }

        // Build (w+1) x (h+1) integral image. Safe in signed 32-bit Int up to ~8.3M pixels (255 * 8.3M < Int.MAX_VALUE).
        val iw = w + 1
        val integral = IntArray(iw * (h + 1))
        for (y in 0 until h) {
            val lumRow = y * w
            val prevIntRow = y * iw
            val curIntRow = (y + 1) * iw
            var rowSum = 0
            for (x in 0 until w) {
                rowSum += lum[lumRow + x]
                integral[curIntRow + x + 1] = integral[prevIntRow + x + 1] + rowSum
            }
        }

        val radius = max(12, min(28, min(w, h) / 36))
        // Default threshold 125 -> contrastDrop ~28. Higher threshold detects fainter lines; lower ignores noise.
        val contrastDrop = ((240 - threshold) * 0.25f).coerceIn(11f, 46f)
        val hardInkFloor = (threshold * 0.45f).toInt().coerceIn(22, 115)
        val hardWhiteCeil = (255 - hardInkFloor).coerceIn(140, 235)

        val mask = BooleanArray(total)
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            val r0 = y0 * iw
            val r1 = (y1 + 1) * iw
            val rowOff = y * w
            for (x in 0 until w) {
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = integral[r1 + x1 + 1] - integral[r0 + x1 + 1] - integral[r1 + x0] + integral[r0 + x0]
                val localMean = sum.toFloat() / area.toFloat()
                val v = lum[rowOff + x]
                mask[rowOff + x] = if (isInverted) {
                    (v - localMean) >= contrastDrop || v > hardWhiteCeil
                } else {
                    (localMean - v) >= contrastDrop || v < hardInkFloor
                }
            }
        }

        removeIsolatedSpecks(mask, w, h)
        return mask
    }

    /** Clears single isolated 1px speckles that have <= 1 inked 8-neighbor. */
    private fun removeIsolatedSpecks(mask: BooleanArray, w: Int, h: Int) {
        if (w < 3 || h < 3) return
        val toClear = ArrayList<Int>(256)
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
        for (k in 0 until toClear.size) {
            mask[toClear[k]] = false
        }
    }

    /**
     * Performs morphological closing (4-connected cross dilate then erode) ONLY inside the
     * bounding box of [visited] to smoothly seal small plot-number notches touching walls
     * while preserving true straight edges and sharp polygon corners.
     *
     * Returns updated tight bounding box `[minX, minY, maxX, maxY]`.
     */
    fun closeVisitedMask(
        visited: BooleanArray,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        passes: Int,
    ): IntArray {
        if (passes <= 0) return intArrayOf(minX, minY, maxX, maxY)
        val pad = passes + 1
        val bx0 = (minX - pad).coerceAtLeast(0)
        val by0 = (minY - pad).coerceAtLeast(0)
        val bx1 = (maxX + pad).coerceAtMost(w - 1)
        val by1 = (maxY + pad).coerceAtMost(h - 1)
        val bw = bx1 - bx0 + 1
        val bh = by1 - by0 + 1
        if (bw < 3 || bh < 3 || bw * bh > 900_000) return intArrayOf(minX, minY, maxX, maxY)

        var cur = BooleanArray(bw * bh)
        var tmp = BooleanArray(bw * bh)
        for (y in 0 until bh) {
            val srcOff = (by0 + y) * w + bx0
            val dstOff = y * bw
            System.arraycopy(visited, srcOff, cur, dstOff, bw)
        }

        // Dilate with 4-connected cross
        repeat(passes) {
            for (y in 0 until bh) {
                val row = y * bw
                for (x in 0 until bw) {
                    val i = row + x
                    var hit = cur[i]
                    if (!hit && x > 0 && cur[i - 1]) hit = true
                    if (!hit && x < bw - 1 && cur[i + 1]) hit = true
                    if (!hit && y > 0 && cur[i - bw]) hit = true
                    if (!hit && y < bh - 1 && cur[i + bw]) hit = true
                    tmp[i] = hit
                }
            }
            val swap = cur; cur = tmp; tmp = swap
        }

        // Erode with 4-connected cross
        repeat(passes) {
            for (y in 0 until bh) {
                val row = y * bw
                for (x in 0 until bw) {
                    val i = row + x
                    var keep = cur[i]
                    if (keep && x > 0 && !cur[i - 1]) keep = false
                    if (keep && x < bw - 1 && !cur[i + 1]) keep = false
                    if (keep && y > 0 && !cur[i - bw]) keep = false
                    if (keep && y < bh - 1 && !cur[i + bw]) keep = false
                    tmp[i] = keep
                }
            }
            val swap = cur; cur = tmp; tmp = swap
        }

        var nMinX = w - 1
        var nMinY = h - 1
        var nMaxX = 0
        var nMaxY = 0
        var any = false
        for (y in 0 until bh) {
            val dstRow = (by0 + y) * w + bx0
            val srcRow = y * bw
            for (x in 0 until bw) {
                val v = cur[srcRow + x]
                visited[dstRow + x] = v
                if (v) {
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

    /**
     * Cleans simplified polygon vertices by:
     * 1. Dropping razor-sharp inward/outward digit-stroke spikes.
     * 2. Dropping nearly collinear mid-edge vertices so straight walls stay crisp.
     */
    fun cleanPolygonVertices(poly: List<PointFData>, epsilon: Float): List<PointFData> {
        if (poly.size <= 4) return poly
        val pts = poly.toMutableList()

        // Pass 1: Remove sharp narrow spikes (acute < ~38 deg where chord is much shorter than arms)
        var changed = true
        var guard = 0
        while (changed && pts.size > 4 && guard < 16) {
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
                val isTinySpike = (d1 + d2) > 1e-3f && chord < (d1 + d2) * 0.56f && max(d1, d2) < 42f
                val isTinyEdge = d1 < max(4.5f, epsilon * 1.4f) && d2 < max(4.5f, epsilon * 1.4f)
                if (isTinySpike || isTinyEdge) {
                    pts.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }
        }

        // Pass 2: Remove nearly collinear mid-edge bumps so straight plot sides stay clean
        changed = true
        guard = 0
        while (changed && pts.size > 4 && guard < 12) {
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
                val tol = max(epsilon * 1.15f, segLen * 0.028f)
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
}
