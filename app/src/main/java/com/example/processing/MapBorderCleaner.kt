package com.example.processing

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Non-destructive outer border and tile-edge cleaning helpers extracted from [MapImageProcessor].
 */
internal object MapBorderCleaner {

    fun cleanOuterSheetBorders(
        bitmap: Bitmap,
        isTransparentInk: Boolean,
    ): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 64 || h < 64) return bitmap
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return bitmap
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val clearColor = if (isTransparentInk) 0 else Color.WHITE
        val bandX = (w * 0.045f).roundToInt().coerceIn(8, 120)
        val bandY = (h * 0.045f).roundToInt().coerceIn(8, 120)
        val rimX = (w * 0.008f).roundToInt().coerceIn(2, 16)
        val rimY = (h * 0.008f).roundToInt().coerceIn(2, 16)

        fun isInk(argb: Int): Boolean {
            return if (isTransparentInk) {
                (argb ushr 24) > 36
            } else {
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                ((77 * r + 150 * g + 29 * b) ushr 8) < 205
            }
        }

        // 1. Clean tiny dark rim strip / scanner edge shadow touching outer borders
        for (y in 0 until rimY) {
            val rowOff = y * w
            var dark = 0
            for (x in 0 until w) if (isInk(pixels[rowOff + x])) dark++
            if (dark >= w * 0.18f || y < 2) {
                for (x in 0 until w) pixels[rowOff + x] = clearColor
            }
        }
        for (y in h - rimY until h) {
            val rowOff = y * w
            var dark = 0
            for (x in 0 until w) if (isInk(pixels[rowOff + x])) dark++
            if (dark >= w * 0.18f || y >= h - 2) {
                for (x in 0 until w) pixels[rowOff + x] = clearColor
            }
        }
        for (x in 0 until rimX) {
            var dark = 0
            for (y in 0 until h) if (isInk(pixels[y * w + x])) dark++
            if (dark >= h * 0.18f || x < 2) {
                for (y in 0 until h) pixels[y * w + x] = clearColor
            }
        }
        for (x in w - rimX until w) {
            var dark = 0
            for (y in 0 until h) if (isInk(pixels[y * w + x])) dark++
            if (dark >= h * 0.18f || x >= w - 2) {
                for (y in 0 until h) pixels[y * w + x] = clearColor
            }
        }

        // 2. Detect & erase long continuous straight outer frame border lines (span >= 50%)
        val sampleStartX = (w * 0.08f).roundToInt()
        val sampleEndX = (w * 0.92f).roundToInt()
        val sampleW = (sampleEndX - sampleStartX).coerceAtLeast(1)
        val rowsToErase = BooleanArray(h)

        for (y in 0 until bandY) {
            val rowOff = y * w
            var dark = 0
            for (x in sampleStartX until sampleEndX) if (isInk(pixels[rowOff + x])) dark++
            if (dark >= sampleW * 0.50f) {
                for (dy in -2..2) {
                    val yy = y + dy
                    if (yy in 0 until bandY) rowsToErase[yy] = true
                }
            }
        }
        for (y in h - bandY until h) {
            val rowOff = y * w
            var dark = 0
            for (x in sampleStartX until sampleEndX) if (isInk(pixels[rowOff + x])) dark++
            if (dark >= sampleW * 0.50f) {
                for (dy in -2..2) {
                    val yy = y + dy
                    if (yy in h - bandY until h) rowsToErase[yy] = true
                }
            }
        }

        val sampleStartY = (h * 0.08f).roundToInt()
        val sampleEndY = (h * 0.92f).roundToInt()
        val sampleH = (sampleEndY - sampleStartY).coerceAtLeast(1)
        val colsToErase = BooleanArray(w)

        for (x in 0 until bandX) {
            var dark = 0
            for (y in sampleStartY until sampleEndY) if (isInk(pixels[y * w + x])) dark++
            if (dark >= sampleH * 0.50f) {
                for (dx in -2..2) {
                    val xx = x + dx
                    if (xx in 0 until bandX) colsToErase[xx] = true
                }
            }
        }
        for (x in w - bandX until w) {
            var dark = 0
            for (y in sampleStartY until sampleEndY) if (isInk(pixels[y * w + x])) dark++
            if (dark >= sampleH * 0.50f) {
                for (dx in -2..2) {
                    val xx = x + dx
                    if (xx in w - bandX until w) colsToErase[xx] = true
                }
            }
        }

        for (y in 0 until h) {
            if (!rowsToErase[y]) continue
            val rowOff = y * w
            for (x in 0 until w) pixels[rowOff + x] = clearColor
        }
        for (x in 0 until w) {
            if (!colsToErase[x]) continue
            for (y in 0 until h) pixels[y * w + x] = clearColor
        }

        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    fun cleanOuterTileEdges(
        bitmap: Bitmap,
        touchesLeft: Boolean,
        touchesTop: Boolean,
        touchesRight: Boolean,
        touchesBottom: Boolean,
        isTransparentInk: Boolean,
    ): Bitmap {
        if (!touchesLeft && !touchesTop && !touchesRight && !touchesBottom) return bitmap
        val w = bitmap.width
        val h = bitmap.height
        if (w < 32 || h < 32) return bitmap
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return bitmap
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val clearColor = if (isTransparentInk) 0 else Color.WHITE
        val bandX = (w * 0.08f).roundToInt().coerceIn(4, 64)
        val bandY = (h * 0.08f).roundToInt().coerceIn(4, 64)

        fun isInk(argb: Int): Boolean {
            return if (isTransparentInk) {
                (argb ushr 24) > 36
            } else {
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                ((77 * r + 150 * g + 29 * b) ushr 8) < 205
            }
        }

        if (touchesTop) {
            for (y in 0 until bandY) {
                val rowOff = y * w
                var dark = 0
                for (x in 0 until w) if (isInk(pixels[rowOff + x])) dark++
                if (y < 2 || dark >= w * 0.45f) {
                    for (x in 0 until w) pixels[rowOff + x] = clearColor
                }
            }
        }
        if (touchesBottom) {
            for (y in h - bandY until h) {
                val rowOff = y * w
                var dark = 0
                for (x in 0 until w) if (isInk(pixels[rowOff + x])) dark++
                if (y >= h - 2 || dark >= w * 0.45f) {
                    for (x in 0 until w) pixels[rowOff + x] = clearColor
                }
            }
        }
        if (touchesLeft) {
            for (x in 0 until bandX) {
                var dark = 0
                for (y in 0 until h) if (isInk(pixels[y * w + x])) dark++
                if (x < 2 || dark >= h * 0.45f) {
                    for (y in 0 until h) pixels[y * w + x] = clearColor
                }
            }
        }
        if (touchesRight) {
            for (x in w - bandX until w) {
                var dark = 0
                for (y in 0 until h) if (isInk(pixels[y * w + x])) dark++
                if (x >= w - 2 || dark >= h * 0.45f) {
                    for (y in 0 until h) pixels[y * w + x] = clearColor
                }
            }
        }

        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Fast global-coordinate manual edge trim (0%..15%) that works identically on
     * full base bitmaps and zoomed high-DPI PDF sub-region tiles.
     */
    fun applyManualEdgeTrim(
        alpha: ByteArray,
        w: Int,
        h: Int,
        edgeTrimPercent: Float,
        fullBaseWidthPx: Int,
        fullBaseHeightPx: Int,
        tileBaseLeft: Float,
        tileBaseTop: Float,
        tileBaseRight: Float,
        tileBaseBottom: Float,
    ) {
        val pct = edgeTrimPercent.coerceIn(0f, 0.15f)
        if (pct <= 0.0005f || w <= 0 || h <= 0 || fullBaseWidthPx <= 0 || fullBaseHeightPx <= 0) return

        val minX = fullBaseWidthPx * pct
        val maxX = fullBaseWidthPx * (1f - pct)
        val minY = fullBaseHeightPx * pct
        val maxY = fullBaseHeightPx * (1f - pct)

        val spanX = (tileBaseRight - tileBaseLeft).coerceAtLeast(1f)
        val spanY = (tileBaseBottom - tileBaseTop).coerceAtLeast(1f)
        val stepX = spanX / w.toFloat()
        val stepY = spanY / h.toFloat()

        for (y in 0 until h) {
            val gy = tileBaseTop + (y + 0.5f) * stepY
            val row = y * w
            if (gy < minY || gy > maxY) {
                alpha.fill(0, row, row + w)
                continue
            }
            for (x in 0 until w) {
                val gx = tileBaseLeft + (x + 0.5f) * stepX
                if (gx < minX || gx > maxX) alpha[row + x] = 0 else break
            }
            for (x in w - 1 downTo 0) {
                val gx = tileBaseLeft + (x + 0.5f) * stepX
                if (gx > maxX || gx < minX) alpha[row + x] = 0 else break
            }
        }
    }

    /**
     * 8-connected edge-seeded BFS strictly confined to the outer 6% rim band,
     * removing dark scanner shadows, fold/clip blotches, and isolated edge dust
     * without cutting interior plots or dag numbers.
     */
    fun applyAutoBorderClean(
        alpha: ByteArray,
        w: Int,
        h: Int,
        isTile: Boolean,
        fullBaseWidthPx: Int,
        fullBaseHeightPx: Int,
        tileBaseLeft: Float,
        tileBaseTop: Float,
        tileBaseRight: Float,
        tileBaseBottom: Float,
    ) {
        if (w < 16 || h < 16 || fullBaseWidthPx <= 0 || fullBaseHeightPx <= 0) return

        val rimRatio = 0.06f
        val dustRatio = 0.028f
        val rimLeft = fullBaseWidthPx * rimRatio
        val rimRight = fullBaseWidthPx * (1f - rimRatio)
        val rimTop = fullBaseHeightPx * rimRatio
        val rimBottom = fullBaseHeightPx * (1f - rimRatio)

        val dustLeft = fullBaseWidthPx * dustRatio
        val dustRight = fullBaseWidthPx * (1f - dustRatio)
        val dustTop = fullBaseHeightPx * dustRatio
        val dustBottom = fullBaseHeightPx * (1f - dustRatio)

        val spanX = (tileBaseRight - tileBaseLeft).coerceAtLeast(1f)
        val spanY = (tileBaseBottom - tileBaseTop).coerceAtLeast(1f)
        val stepX = spanX / w.toFloat()
        val stepY = spanY / h.toFloat()

        val edgeTolX = fullBaseWidthPx * 0.004f
        val edgeTolY = fullBaseHeightPx * 0.004f
        val touchLeft = !isTile || tileBaseLeft <= edgeTolX
        val touchRight = !isTile || tileBaseRight >= fullBaseWidthPx - edgeTolX
        val touchTop = !isTile || tileBaseTop <= edgeTolY
        val touchBottom = !isTile || tileBaseBottom >= fullBaseHeightPx - edgeTolY

        fun inOuterRim(x: Int, y: Int): Boolean {
            val gx = tileBaseLeft + (x + 0.5f) * stepX
            val gy = tileBaseTop + (y + 0.5f) * stepY
            return gx <= rimLeft || gx >= rimRight || gy <= rimTop || gy >= rimBottom
        }

        // alpha == 0 serves as the visited set, keeping memory overhead minimal
        var queue = IntArray(min(w * h, max(4096, (w + h) * 16)))
        var head = 0
        var tail = 0

        fun enqueue(idx: Int) {
            if ((alpha[idx].toInt() and 0xFF) == 0) return
            alpha[idx] = 0
            if (tail >= queue.size) {
                queue = queue.copyOf(min(w * h, queue.size * 2))
            }
            if (tail < queue.size) queue[tail++] = idx
        }

        val seedDepth = if (isTile) 4 else 3
        if (touchTop) {
            for (y in 0 until min(seedDepth, h)) {
                val row = y * w
                for (x in 0 until w) enqueue(row + x)
            }
        }
        if (touchBottom) {
            for (y in max(0, h - seedDepth) until h) {
                val row = y * w
                for (x in 0 until w) enqueue(row + x)
            }
        }
        if (touchLeft) {
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until min(seedDepth, w)) enqueue(row + x)
            }
        }
        if (touchRight) {
            for (y in 0 until h) {
                val row = y * w
                for (x in max(0, w - seedDepth) until w) enqueue(row + x)
            }
        }

        while (head < tail) {
            val idx = queue[head++]
            val cx = idx % w
            val cy = idx / w
            val y0 = max(0, cy - 1)
            val y1 = min(h - 1, cy + 1)
            val x0 = max(0, cx - 1)
            val x1 = min(w - 1, cx + 1)
            for (ny in y0..y1) {
                val nRow = ny * w
                for (nx in x0..x1) {
                    val nIdx = nRow + nx
                    if ((alpha[nIdx].toInt() and 0xFF) > 0 && inOuterRim(nx, ny)) {
                        enqueue(nIdx)
                    }
                }
            }
        }

        fun maybeWipeDust(x: Int, y: Int, row: Int, up: Int, dn: Int) {
            val a = alpha[row + x].toInt() and 0xFF
            if (a in 1..165) {
                val xl = max(0, x - 1)
                val xr = min(w - 1, x + 1)
                var strong = 0
                if ((alpha[up + xl].toInt() and 0xFF) >= 150) strong++
                if ((alpha[up + x].toInt() and 0xFF) >= 150) strong++
                if ((alpha[up + xr].toInt() and 0xFF) >= 150) strong++
                if ((alpha[row + xl].toInt() and 0xFF) >= 150) strong++
                if ((alpha[row + xr].toInt() and 0xFF) >= 150) strong++
                if ((alpha[dn + xl].toInt() and 0xFF) >= 150) strong++
                if ((alpha[dn + x].toInt() and 0xFF) >= 150) strong++
                if ((alpha[dn + xr].toInt() and 0xFF) >= 150) strong++
                if (strong <= 2) alpha[row + x] = 0
            }
        }

        for (y in 0 until h) {
            val gy = tileBaseTop + (y + 0.5f) * stepY
            val row = y * w
            val up = max(0, y - 1) * w
            val dn = min(h - 1, y + 1) * w
            if (gy <= dustTop || gy >= dustBottom) {
                for (x in 0 until w) maybeWipeDust(x, y, row, up, dn)
            } else {
                for (x in 0 until w) {
                    val gx = tileBaseLeft + (x + 0.5f) * stepX
                    if (gx <= dustLeft) maybeWipeDust(x, y, row, up, dn) else break
                }
                for (x in w - 1 downTo 0) {
                    val gx = tileBaseLeft + (x + 0.5f) * stepX
                    if (gx >= dustRight) maybeWipeDust(x, y, row, up, dn) else break
                }
            }
        }
    }
}
