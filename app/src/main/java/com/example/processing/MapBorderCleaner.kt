package com.example.processing

import android.graphics.Bitmap
import android.graphics.Color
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
}
