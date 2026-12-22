package com.example.ui.autodag

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.min

/**
 * Pure Android ColorMatrix image enhancement processor for Mouza sheets.
 * Produces clean, high-contrast scanned outlines for easier viewing and flood-fill accuracy.
 */
object AutoDagImageFilter {

    fun isIdentity(preset: AutoDagFilterPreset, brightness: Float, contrast: Float): Boolean =
        preset == AutoDagFilterPreset.NORMAL &&
            kotlin.math.abs(brightness) < 0.5f &&
            kotlin.math.abs(contrast - 1.0f) < 0.01f

    fun buildColorMatrix(
        preset: AutoDagFilterPreset,
        brightness: Float,
        contrast: Float,
    ): ColorMatrix {
        val matrix = ColorMatrix()

        // Step 1: Preset base transformation
        when (preset) {
            AutoDagFilterPreset.NORMAL -> Unit
            AutoDagFilterPreset.DOC_SCAN,
            AutoDagFilterPreset.BLACK_WHITE,
            -> {
                matrix.setSaturation(0f)
            }
            AutoDagFilterPreset.HIGH_CONTRAST -> {
                matrix.setSaturation(0.25f)
            }
            AutoDagFilterPreset.BRIGHTEN -> Unit
            AutoDagFilterPreset.NIGHT -> {
                matrix.setSaturation(0f)
                matrix.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            -1f, 0f, 0f, 0f, 255f,
                            0f, -1f, 0f, 0f, 255f,
                            0f, 0f, -1f, 0f, 255f,
                            0f, 0f, 0f, 1f, 0f,
                        )
                    )
                )
            }
        }

        // Step 2: Contrast around midpoint (128) + Brightness shift
        val c = contrast.coerceIn(0.4f, 3.0f)
        val t = (-0.5f * c + 0.5f) * 255f + brightness.coerceIn(-100f, 100f)
        val bcMatrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        matrix.postConcat(bcMatrix)
        return matrix
    }

    fun applyFilter(
        source: Bitmap,
        preset: AutoDagFilterPreset,
        brightness: Float,
        contrast: Float,
    ): Bitmap {
        if (source.isRecycled) return source
        if (isIdentity(preset, brightness, contrast)) return source

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(preset, brightness, contrast))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        if (preset == AutoDagFilterPreset.BLACK_WHITE) {
            applyBinaryThreshold(out, 150)
        }
        return out
    }

    fun createPreviewThumbnail(source: Bitmap, maxDim: Int = 360): Bitmap {
        if (source.isRecycled) return source
        val scale = min(1f, maxDim.toFloat() / maxOf(source.width, source.height).coerceAtLeast(1))
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    private fun applyBinaryThreshold(bitmap: Bitmap, threshold: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val row = IntArray(w)
        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                val lum = (77 * ((p ushr 16) and 0xFF) +
                    150 * ((p ushr 8) and 0xFF) +
                    29 * (p and 0xFF)) ushr 8
                row[x] = if (lum < threshold) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
            bitmap.setPixels(row, 0, w, 0, y, w, 1)
        }
    }
}
