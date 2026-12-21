package com.example.processing

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Brown-Conrady radial camera lens distortion corrector for smartphone photos of Mouza maps.
 *
 * Corrects outward barrel distortion (k1 < 0, typical of wide-angle phone cameras) and inward
 * pincushion distortion (k1 > 0) using inverse mapping with smooth bilinear interpolation:
 *   x_src = cx + (x_dst - cx) * (1 + k1 * r^2 + k2 * r^4)
 *   y_src = cy + (y_dst - cy) * (1 + k1 * r^2 + k2 * r^4)
 * where r is normalized by the half-diagonal so corners correspond to r = 1.0.
 */
object LensDistortionCorrector {

    fun isIdentity(k1: Float, k2: Float): Boolean = abs(k1) < 0.002f && abs(k2) < 0.002f

    fun undistort(
        source: Bitmap,
        k1: Float,
        k2: Float = 0f,
    ): Bitmap {
        if (isIdentity(k1, k2)) return source

        val w = source.width
        val h = source.height
        if (w <= 4 || h <= 4) return source

        val cx = (w - 1) * 0.5f
        val cy = (h - 1) * 0.5f
        val maxR = hypot(cx, cy).coerceAtLeast(1f)
        val invMaxR2 = 1f / (maxR * maxR)

        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val dstPixels = IntArray(w * h)

        val white = 0xFFFFFFFF.toInt()
        val wMinus1 = w - 1
        val hMinus1 = h - 1

        // Precompute dx^2 for horizontal speed
        val dxArr = FloatArray(w) { it - cx }
        val dx2Arr = FloatArray(w) { dxArr[it] * dxArr[it] }

        var rowOffset = 0
        for (y in 0 until h) {
            val dy = y - cy
            val dy2 = dy * dy
            for (x in 0 until w) {
                val r2 = (dx2Arr[x] + dy2) * invMaxR2
                val factor = 1f + k1 * r2 + k2 * r2 * r2
                val sx = cx + dxArr[x] * factor
                val sy = cy + dy * factor

                if (sx < 0f || sx > wMinus1 || sy < 0f || sy > hMinus1) {
                    dstPixels[rowOffset + x] = white
                    continue
                }

                val x0 = floor(sx).toInt()
                val y0 = floor(sy).toInt()
                val x1 = if (x0 < wMinus1) x0 + 1 else x0
                val y1 = if (y0 < hMinus1) y0 + 1 else y0
                val fx = sx - x0
                val fy = sy - y0
                val ifx = 1f - fx
                val ify = 1f - fy

                val w00 = ifx * ify
                val w10 = fx * ify
                val w01 = ifx * fy
                val w11 = fx * fy

                val p00 = srcPixels[y0 * w + x0]
                val p10 = srcPixels[y0 * w + x1]
                val p01 = srcPixels[y1 * w + x0]
                val p11 = srcPixels[y1 * w + x1]

                val a = (((p00 ushr 24) and 0xFF) * w00 +
                    ((p10 ushr 24) and 0xFF) * w10 +
                    ((p01 ushr 24) and 0xFF) * w01 +
                    ((p11 ushr 24) and 0xFF) * w11).toInt().coerceIn(0, 255)
                val r = (((p00 ushr 16) and 0xFF) * w00 +
                    ((p10 ushr 16) and 0xFF) * w10 +
                    ((p01 ushr 16) and 0xFF) * w01 +
                    ((p11 ushr 16) and 0xFF) * w11).toInt().coerceIn(0, 255)
                val g = (((p00 ushr 8) and 0xFF) * w00 +
                    ((p10 ushr 8) and 0xFF) * w10 +
                    ((p01 ushr 8) and 0xFF) * w01 +
                    ((p11 ushr 8) and 0xFF) * w11).toInt().coerceIn(0, 255)
                val b = ((p00 and 0xFF) * w00 +
                    (p10 and 0xFF) * w10 +
                    (p01 and 0xFF) * w01 +
                    (p11 and 0xFF) * w11).toInt().coerceIn(0, 255)

                dstPixels[rowOffset + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            rowOffset += w
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dstPixels, 0, w, 0, 0, w, h)
        return out
    }
}
