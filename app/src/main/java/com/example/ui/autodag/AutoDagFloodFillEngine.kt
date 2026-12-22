package com.example.ui.autodag

import android.graphics.Bitmap
import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin Auto-Plot Boundary Detector for scanned Mouza sheets:
 * 1. Builds luminance mask respecting borderThreshold (handles inverted Night mode cleanly).
 * 2. Performs BFS flood-fill from tapped interior pixel (capped to avoid runaway canvas fills).
 * 3. Extracts outer contour via Moore-Neighbor boundary tracing.
 * 4. Simplifies jagged staircase edges using Douglas-Peucker algorithm.
 */
object AutoDagFloodFillEngine {

    sealed class FillResult {
        data class Success(val polygon: List<PointFData>) : FillResult()
        data class Error(val messageBn: String) : FillResult()
    }

    private const val MAX_FILL_PIXELS = 450_000

    fun detectPlotPolygon(
        bitmap: Bitmap,
        tapX: Float,
        tapY: Float,
        borderThreshold: Int,
        isInvertedMode: Boolean = false,
        sealSmallGaps: Boolean = true,
        simplifyEpsilon: Float = 2.6f,
    ): FillResult {
        if (bitmap.isRecycled) return FillResult.Error("নকশা ছবি পাওয়া যায়নি")
        val w = bitmap.width
        val h = bitmap.height
        val startX = tapX.toInt().coerceIn(0, w - 1)
        val startY = tapY.toInt().coerceIn(0, h - 1)

        // Work on a reasonably bounded buffer for snappy < 250ms mobile response
        val maxWorkDim = 1800
        val scale = min(1f, maxWorkDim.toFloat() / max(w, h).coerceAtLeast(1))
        val workBmp = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (w * scale).toInt().coerceAtLeast(1),
                (h * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }

        val ww = workBmp.width
        val wh = workBmp.height
        val sx0 = (startX * scale).toInt().coerceIn(0, ww - 1)
        val sy0 = (startY * scale).toInt().coerceIn(0, wh - 1)

        val pixels = IntArray(ww * wh)
        workBmp.getPixels(pixels, 0, ww, 0, 0, ww, wh)
        if (workBmp !== bitmap) workBmp.recycle()

        val thresh = borderThreshold.coerceIn(20, 235)
        val rawBorder = BooleanArray(ww * wh) { idx ->
            val c = pixels[idx]
            val lum = (77 * ((c ushr 16) and 0xFF) +
                150 * ((c ushr 8) and 0xFF) +
                29 * (c and 0xFF)) ushr 8
            if (isInvertedMode) lum > (255 - thresh) else lum < thresh
        }
        val borderMask = if (sealSmallGaps) dilateBorderMaskOnce(rawBorder, ww, wh) else rawBorder
        fun isBorder(idx: Int): Boolean = borderMask[idx]

        // If user tapped directly on a thick ink line, check a tiny 3px radius for an open interior pixel
        var seedX = sx0
        var seedY = sy0
        if (isBorder(seedY * ww + seedX)) {
            var found = false
            outer@ for (radius in 1..4) {
                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        val nx = sx0 + dx
                        val ny = sy0 + dy
                        if (nx in 0 until ww && ny in 0 until wh && !isBorder(ny * ww + nx)) {
                            seedX = nx
                            seedY = ny
                            found = true
                            break@outer
                        }
                    }
                }
            }
            if (!found) {
                return FillResult.Error("কালো দাগের ওপর ট্যাপ হয়েছে—দাগের ভেতরের সাদা জায়গায় ট্যাপ করুন")
            }
        }

        // BFS flood-fill using primitive ring array for zero boxing overhead
        val visited = BooleanArray(ww * wh)
        val queue = IntArray(min(MAX_FILL_PIXELS + 1024, ww * wh))
        var head = 0
        var tail = 0
        val startIdx = seedY * ww + seedX
        visited[startIdx] = true
        queue[tail++] = startIdx

        var minX = seedX
        var maxX = seedX
        var minY = seedY
        var maxY = seedY
        var touchesEdge = false
        var filledCount = 0

        while (head < tail) {
            val idx = queue[head++]
            filledCount++
            if (filledCount >= MAX_FILL_PIXELS) {
                return FillResult.Error("সীমানা খোলা মনে হচ্ছে—বর্ডার থ্রেশহোল্ড বাড়িয়ে চেষ্টা করুন")
            }
            val x = idx % ww
            val y = idx / ww
            if (x == 0 || y == 0 || x == ww - 1 || y == wh - 1) touchesEdge = true
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y

            if (x > 0) {
                val n = idx - 1
                if (!visited[n] && !isBorder(n) && tail < queue.size) { visited[n] = true; queue[tail++] = n }
            }
            if (x < ww - 1) {
                val n = idx + 1
                if (!visited[n] && !isBorder(n) && tail < queue.size) { visited[n] = true; queue[tail++] = n }
            }
            if (y > 0) {
                val n = idx - ww
                if (!visited[n] && !isBorder(n) && tail < queue.size) { visited[n] = true; queue[tail++] = n }
            }
            if (y < wh - 1) {
                val n = idx + ww
                if (!visited[n] && !isBorder(n) && tail < queue.size) { visited[n] = true; queue[tail++] = n }
            }
        }

        if (filledCount < 80) {
            return FillResult.Error("দাগটি খুব ছোট বা অস্পষ্ট—জুম করে ভেতরে ট্যাপ করুন")
        }
        if (touchesEdge && (maxX - minX > ww * 0.72f || maxY - minY > wh * 0.72f)) {
            return FillResult.Error("দাগের আইল খোলা আছে—থ্রেশহোল্ড বাড়ান বা ‘ডকুমেন্ট স্ক্যান’ ফিল্টার দিন")
        }

        val contour = traceOuterContour(visited, ww, wh, minX, minY, maxX, maxY)
        if (contour.size < 3) {
            return FillResult.Error("সীমানা নির্ণয় করা যায়নি—আবার চেষ্টা করুন")
        }

        val invScale = 1f / scale
        val simplified = douglasPeuckerClosed(contour, simplifyEpsilon)
            .map { PointFData(it.x * invScale, it.y * invScale) }

        if (simplified.size < 3) {
            return FillResult.Error("পলিগন তৈরি করা যায়নি—থ্রেশহোল্ড সামঞ্জস্য করুন")
        }
        return FillResult.Success(simplified)
    }

    /** Snaps dragged vertex to nearest existing vertex or ink line corner respecting Night mode. */
    fun findMagneticSnapTarget(
        bitmap: Bitmap?,
        candidate: PointFData,
        otherVertices: List<PointFData>,
        vertexSnapRadiusPx: Float = 18f,
        borderThreshold: Int = 125,
        isInvertedMode: Boolean = false,
    ): PointFData? {
        var best: PointFData? = null
        var bestDist = vertexSnapRadiusPx
        for (v in otherVertices) {
            val d = hypot(v.x - candidate.x, v.y - candidate.y)
            if (d < bestDist) {
                bestDist = d
                best = v
            }
        }
        if (best != null) return best
        if (bitmap == null || bitmap.isRecycled) return null

        val r = 10
        val cx = candidate.x.toInt().coerceIn(0, bitmap.width - 1)
        val cy = candidate.y.toInt().coerceIn(0, bitmap.height - 1)
        var bestInkDist = r.toFloat() + 1f
        var bestInk: PointFData? = null
        val thresh = borderThreshold.coerceIn(20, 235)
        for (dy in -r..r step 2) {
            val ny = cy + dy
            if (ny !in 0 until bitmap.height) continue
            for (dx in -r..r step 2) {
                val nx = cx + dx
                if (nx !in 0 until bitmap.width) continue
                val c = bitmap.getPixel(nx, ny)
                val lum = (77 * ((c ushr 16) and 0xFF) +
                    150 * ((c ushr 8) and 0xFF) +
                    29 * (c and 0xFF)) ushr 8
                val isLine = if (isInvertedMode) lum > (255 - thresh) else lum < thresh
                if (isLine) {
                    val d = hypot(dx.toFloat(), dy.toFloat())
                    if (d < bestInkDist) {
                        bestInkDist = d
                        bestInk = PointFData(nx.toFloat(), ny.toFloat())
                    }
                }
            }
        }
        return bestInk
    }

    /** 4-connected 1px dilation seals tiny 1-2px gaps in faded scanned Mouza ink boundaries. */
    private fun dilateBorderMaskOnce(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = src.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!src[i] && (src[i - 1] || src[i + 1] || src[i - w] || src[i + w])) {
                    out[i] = true
                }
            }
        }
        return out
    }

    private fun traceOuterContour(
        visited: BooleanArray,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
    ): List<PointFData> {
        // Find top-most left-most filled pixel as starting boundary point
        var startX = -1
        var startY = -1
        loop@ for (y in minY..maxY) {
            val rowOff = y * w
            for (x in minX..maxX) {
                if (visited[rowOff + x]) {
                    startX = x
                    startY = y
                    break@loop
                }
            }
        }
        if (startX < 0) return emptyList()

        // 8-neighbor clockwise offsets starting from West (index 0)
        val dx = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)
        val dy = intArrayOf(0, -1, -1, -1, 0, 1, 1, 1)

        val contour = ArrayList<PointFData>(256)
        var cx = startX
        var cy = startY
        var backDir = 0 // came from West
        val maxSteps = ((maxX - minX + 1) + (maxY - minY + 1)) * 6 + 2000

        repeat(maxSteps) {
            contour.add(PointFData(cx.toFloat(), cy.toFloat()))
            var foundNext = false
            for (i in 1..8) {
                val dir = (backDir + i) and 7
                val nx = cx + dx[dir]
                val ny = cy + dy[dir]
                if (nx in 0 until w && ny in 0 until h && visited[ny * w + nx]) {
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

    private fun douglasPeuckerClosed(pts: List<PointFData>, epsilon: Float): List<PointFData> {
        if (pts.size <= 6) return pts
        // Split closed ring at point farthest from index 0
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

        // Remove near-collinear / tiny duplicate vertices for clean dragging handles
        if (merged.size > 4) {
            var i = 0
            while (i < merged.size && merged.size > 3) {
                val next = merged[(i + 1) % merged.size]
                if (hypot(next.x - merged[i].x, next.y - merged[i].y) < 6f) {
                    merged.removeAt((i + 1) % merged.size)
                } else {
                    i++
                }
            }
        }
        // Cap maximum vertices so the canvas remains snappy & editable
        return if (merged.size > 32) {
            douglasPeuckerClosed(merged, epsilon * 1.45f)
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
