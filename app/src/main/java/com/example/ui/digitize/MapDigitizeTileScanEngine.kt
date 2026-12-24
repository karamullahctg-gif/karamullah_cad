package com.example.ui.digitize

import android.graphics.Bitmap
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Dedicated GIS-grade overlapping tile scanner exclusively for Map Digitize.
 *
 * Uses per-pixel Sauvola-inspired local adaptive thresholding (via tile-local
 * summed-area mean + variance integral images) with generous overlap margins so:
 * - Shaded phone photos, creases, and aged/yellowed sheets keep crisp boundaries.
 * - Flat paper grain never spawns false ink blotches (variance gate).
 * - Zero seam lines occur across tile borders.
 * - Single-pass scaling avoids double-downscale boundary shifting.
 * - Real-time progress reports smoothly from 0% to 100% from the very first tile.
 */
internal object MapDigitizeTileScanEngine {

    data class ScanProgress(
        val tileRectNorm: RectF,
        val completedTiles: Int,
        val totalTiles: Int,
        val progress: Float,
    )

    data class TiledScanResult(
        val ww: Int,
        val wh: Int,
        val scale: Float,
        val rawBorder: BooleanArray,
        val tileCount: Int,
    )

    fun computeGridSize(width: Int, height: Int): Pair<Int, Int> {
        val longest = max(width, height).coerceAtLeast(1)
        val aspect = width.toFloat() / height.toFloat().coerceAtLeast(1f)
        val baseCols = when {
            longest >= 2600 -> 6
            longest >= 1700 -> 5
            longest >= 1100 -> 4
            else -> 3
        }
        val cols = if (aspect >= 1.25f) baseCols else max(3, (baseCols * aspect).roundToInt())
        val rows = if (aspect >= 1.25f) max(3, (baseCols / aspect).roundToInt()) else baseCols
        return cols.coerceIn(3, 7) to rows.coerceIn(3, 7)
    }

    suspend fun scanSheet(
        bitmap: Bitmap,
        threshold: Int,
        visualPauseMs: Long = 14L,
        onProgress: (ScanProgress) -> Unit,
    ): TiledScanResult? = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) return@withContext null

        // Single-pass memory-safe resolution ceiling (eliminates asymmetric 2nd downscale)
        val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
        val maxWorkDim = if (maxHeapMb >= 256L) 2100 else 1600
        val srcW = bitmap.width
        val srcH = bitmap.height
        val scale = min(1f, maxWorkDim.toFloat() / max(srcW, srcH).coerceAtLeast(1))
        val workBmp = if (scale < 0.995f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (srcW * scale).roundToInt().coerceAtLeast(16),
                (srcH * scale).roundToInt().coerceAtLeast(16),
                true,
            )
        } else {
            bitmap
        }

        val ww = workBmp.width
        val wh = workBmp.height
        val rawBorder = BooleanArray(ww * wh)
        val safeThresh = threshold.coerceIn(35, 225)

        val (cols, rows) = computeGridSize(ww, wh)
        val totalTiles = cols * rows
        val cellW = ww.toFloat() / cols
        val cellH = wh.toFloat() / rows

        // Local adaptive window radius & Sauvola parameters derived smoothly from user slider
        val winRadius = max(11, min(25, min(ww, wh) / 48))
        val overlapPad = winRadius + 4
        // Higher slider threshold -> detects fainter lines (smaller contrast drop & higher ink floor)
        val minContrastDrop = ((238 - safeThresh) * 0.22f).coerceIn(9f, 40f)
        val sauvolaK = (0.14f + (210 - safeThresh) * 0.0012f).coerceIn(0.10f, 0.34f)
        val hardInkFloor = (safeThresh * 0.42f).toInt().coerceIn(24, 108)
        val minVarianceToTrust = 22f // flat-paper grain suppression floor (variance of lum)

        var done = 0
        try {
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val coreL = (c * cellW).roundToInt().coerceIn(0, ww - 1)
                    val coreT = (r * cellH).roundToInt().coerceIn(0, wh - 1)
                    val coreR = if (c == cols - 1) ww else ((c + 1) * cellW).roundToInt().coerceIn(coreL + 1, ww)
                    val coreB = if (r == rows - 1) wh else ((r + 1) * cellH).roundToInt().coerceIn(coreT + 1, wh)

                    onProgress(
                        ScanProgress(
                            tileRectNorm = RectF(
                                coreL.toFloat() / ww,
                                coreT.toFloat() / wh,
                                coreR.toFloat() / ww,
                                coreB.toFloat() / wh,
                            ),
                            completedTiles = done,
                            totalTiles = totalTiles,
                            progress = done.toFloat() / totalTiles.toFloat(),
                        )
                    )

                    val tileL = (coreL - overlapPad).coerceAtLeast(0)
                    val tileT = (coreT - overlapPad).coerceAtLeast(0)
                    val tileR = (coreR + overlapPad).coerceAtMost(ww)
                    val tileB = (coreB + overlapPad).coerceAtMost(wh)
                    val tw = (tileR - tileL).coerceAtLeast(1)
                    val th = (tileB - tileT).coerceAtLeast(1)

                    val pixels = IntArray(tw * th)
                    workBmp.getPixels(pixels, 0, tw, tileL, tileT, tw, th)

                    val iw = tw + 1
                    val sumInt = IntArray(iw * (th + 1))
                    val sqInt = LongArray(iw * (th + 1))
                    val lum = IntArray(tw * th)

                    for (ty in 0 until th) {
                        val srcRow = ty * tw
                        val prevRow = ty * iw
                        val curRow = (ty + 1) * iw
                        var rSum = 0
                        var rSq = 0L
                        for (tx in 0 until tw) {
                            val px = pixels[srcRow + tx]
                            val v = (77 * ((px ushr 16) and 0xFF) +
                                150 * ((px ushr 8) and 0xFF) +
                                29 * (px and 0xFF)) ushr 8
                            lum[srcRow + tx] = v
                            rSum += v
                            rSq += (v * v).toLong()
                            sumInt[curRow + tx + 1] = sumInt[prevRow + tx + 1] + rSum
                            sqInt[curRow + tx + 1] = sqInt[prevRow + tx + 1] + rSq
                        }
                    }

                    // Write ONLY core pixels (overlap margin guarantees zero tile seam!)
                    val localCoreL = coreL - tileL
                    val localCoreT = coreT - tileT
                    val localCoreR = coreR - tileL
                    val localCoreB = coreB - tileT

                    for (ty in localCoreT until localCoreB) {
                        val y0 = max(0, ty - winRadius)
                        val y1 = min(th - 1, ty + winRadius)
                        val r0 = y0 * iw
                        val r1 = (y1 + 1) * iw
                        val lumRow = ty * tw
                        val dstRow = (tileT + ty) * ww + tileL
                        for (tx in localCoreL until localCoreR) {
                            val x0 = max(0, tx - winRadius)
                            val x1 = min(tw - 1, tx + winRadius)
                            val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                            val s = sumInt[r1 + x1 + 1] - sumInt[r0 + x1 + 1] - sumInt[r1 + x0] + sumInt[r0 + x0]
                            val sq = sqInt[r1 + x1 + 1] - sqInt[r0 + x1 + 1] - sqInt[r1 + x0] + sqInt[r0 + x0]
                            val mean = s.toFloat() / area.toFloat()
                            val variance = ((sq.toDouble() / area.toDouble()) - (mean * mean)).coerceAtLeast(0.0).toFloat()
                            val std = sqrt(variance)
                            val v = lum[lumRow + tx]

                            // Sauvola dynamic threshold blended safely with minimum contrast drop & hard dark-ink floor
                            val sauvolaDrop = mean * sauvolaK * (1f - (std / 128f)).coerceIn(-0.15f, 0.85f)
                            val neededDrop = if (variance < minVarianceToTrust) {
                                max(minContrastDrop * 1.15f, sauvolaDrop)
                            } else {
                                max(minContrastDrop * 0.72f, min(minContrastDrop * 1.45f, sauvolaDrop))
                            }
                            rawBorder[dstRow + tx] = v < hardInkFloor || (mean - v) >= neededDrop
                        }
                    }

                    done++
                    onProgress(
                        ScanProgress(
                            tileRectNorm = RectF(
                                coreL.toFloat() / ww,
                                coreT.toFloat() / wh,
                                coreR.toFloat() / ww,
                                coreB.toFloat() / wh,
                            ),
                            completedTiles = done,
                            totalTiles = totalTiles,
                            progress = done.toFloat() / totalTiles.toFloat(),
                        )
                    )
                    yield()
                    if (visualPauseMs > 0L) delay(visualPauseMs)
                }
            }
        } finally {
            if (workBmp !== bitmap && !workBmp.isRecycled) workBmp.recycle()
        }

        // Remove isolated 1px dust speckles for crisp, clean contours
        MapDigitizeTopologyHelper.removeIsolatedSpecks(rawBorder, ww, wh)

        TiledScanResult(
            ww = ww,
            wh = wh,
            scale = scale,
            rawBorder = rawBorder,
            tileCount = totalTiles,
        )
    }
}
