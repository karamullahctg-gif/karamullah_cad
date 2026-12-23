package com.example.ui.autodag

import android.graphics.Bitmap
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Overlapping smart tiled border-mask scanner for large Mouza sheets.
 *
 * Divides the sheet into a dynamic overlapping grid, processes one compact tile at a time
 * (tiny RAM footprint, local adaptive + global luminance blending to prevent seam lines),
 * reports live scanning progress for the sliding yellow box overlay, and produces a crisp
 * full-sheet border mask installed straight into [AutoDagFloodFillEngine].
 */
internal object AutoDagTileScanEngine {

    private const val MAX_SCAN_WORK_DIM = 2400

    data class ScanProgress(
        val tileRectNorm: RectF,
        val completedTiles: Int,
        val totalTiles: Int,
        val progress: Float,
    )

    data class TiledScanResult(
        val bitmap: Bitmap,
        val threshold: Int,
        val isInverted: Boolean,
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
            longest >= 2800 -> 6
            longest >= 1900 -> 5
            longest >= 1200 -> 4
            else -> 3
        }
        val cols = if (aspect >= 1.25f) baseCols else max(3, (baseCols * aspect).roundToInt())
        val rows = if (aspect >= 1.25f) max(3, (baseCols / aspect).roundToInt()) else baseCols
        return cols.coerceIn(3, 8) to rows.coerceIn(3, 8)
    }

    suspend fun scanSheetInOverlappingTiles(
        bitmap: Bitmap,
        threshold: Int,
        isInverted: Boolean,
        visualPauseMs: Long = 28L,
        onProgress: (ScanProgress) -> Unit,
    ): TiledScanResult? = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@withContext null

        val srcW = bitmap.width
        val srcH = bitmap.height
        val scale = min(1f, MAX_SCAN_WORK_DIM.toFloat() / max(srcW, srcH).coerceAtLeast(1))
        val workBmp = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (srcW * scale).roundToInt().coerceAtLeast(1),
                (srcH * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }

        val ww = workBmp.width
        val wh = workBmp.height
        val rawBorder = BooleanArray(ww * wh)
        val safeThresh = threshold.coerceIn(20, 235)

        val (cols, rows) = computeGridSize(srcW, srcH)
        val totalTiles = cols * rows
        val cellW = ww.toFloat() / cols
        val cellH = wh.toFloat() / rows
        val padX = (cellW * 0.18f).roundToInt().coerceAtLeast(8)
        val padY = (cellH * 0.18f).roundToInt().coerceAtLeast(8)

        // Pre-compute global paper luminance once (coarse sample) so adjacent tiles never shift tone/seam
        val globalPaperLum = estimateGlobalPaperLum(workBmp, ww, wh, isInverted)

        var done = 0
        // Pass 1: estimate a compact local paper luminance grid for smooth seam-free blending
        val tileThreshGrid = FloatArray(rows * cols)
        try {
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val coreL = (c * cellW).roundToInt().coerceIn(0, ww - 1)
                    val coreT = (r * cellH).roundToInt().coerceIn(0, wh - 1)
                    val coreR = if (c == cols - 1) ww else ((c + 1) * cellW).roundToInt().coerceIn(coreL + 1, ww)
                    val coreB = if (r == rows - 1) wh else ((r + 1) * cellH).roundToInt().coerceIn(coreT + 1, wh)
                    val tileL = (coreL - padX).coerceAtLeast(0)
                    val tileT = (coreT - padY).coerceAtLeast(0)
                    val tileR = (coreR + padX).coerceAtMost(ww)
                    val tileB = (coreB + padY).coerceAtMost(wh)
                    val tw = (tileR - tileL).coerceAtLeast(1)
                    val th = (tileB - tileT).coerceAtLeast(1)
                    val samplePixels = IntArray(tw * th)
                    workBmp.getPixels(samplePixels, 0, tw, tileL, tileT, tw, th)
                    val localPaperLum = estimateTilePaperLum(samplePixels, isInverted)
                    val refPaperLum = globalPaperLum * 0.75f + localPaperLum * 0.25f
                    val paperDelta = (refPaperLum - globalPaperLum).coerceIn(-22f, 22f)
                    val tVal = if (isInverted) {
                        (safeThresh - paperDelta * 0.45f).coerceIn(20f, 235f)
                    } else {
                        (safeThresh + paperDelta * 0.45f).coerceIn(20f, 235f)
                    }
                    tileThreshGrid[r * cols + c] = tVal
                }
            }

            // Pass 2: apply bilinearly interpolated threshold per tile core so adjacent tiles never show seams
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val coreL = (c * cellW).roundToInt().coerceIn(0, ww - 1)
                    val coreT = (r * cellH).roundToInt().coerceIn(0, wh - 1)
                    val coreR = if (c == cols - 1) ww else ((c + 1) * cellW).roundToInt().coerceIn(coreL + 1, ww)
                    val coreB = if (r == rows - 1) wh else ((r + 1) * cellH).roundToInt().coerceIn(coreT + 1, wh)
                    val tw = (coreR - coreL).coerceAtLeast(1)
                    val th = (coreB - coreT).coerceAtLeast(1)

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

                    val tilePixels = IntArray(tw * th)
                    workBmp.getPixels(tilePixels, 0, tw, coreL, coreT, tw, th)

                    for (y in coreT until coreB) {
                        val fy = ((y + 0.5f) / cellH - 0.5f).coerceIn(0f, (rows - 1).toFloat())
                        val r0 = fy.toInt()
                        val r1 = min(rows - 1, r0 + 1)
                        val ty = fy - r0
                        val srcRowOff = (y - coreT) * tw
                        val dstRowOff = y * ww
                        for (x in coreL until coreR) {
                            val fx = ((x + 0.5f) / cellW - 0.5f).coerceIn(0f, (cols - 1).toFloat())
                            val c0 = fx.toInt()
                            val c1 = min(cols - 1, c0 + 1)
                            val tx = fx - c0
                            val topT = tileThreshGrid[r0 * cols + c0] * (1f - tx) + tileThreshGrid[r0 * cols + c1] * tx
                            val botT = tileThreshGrid[r1 * cols + c0] * (1f - tx) + tileThreshGrid[r1 * cols + c1] * tx
                            val effectiveThresh = (topT * (1f - ty) + botT * ty).roundToInt().coerceIn(20, 235)

                            val px = tilePixels[srcRowOff + (x - coreL)]
                            val lum = (77 * ((px ushr 16) and 0xFF) +
                                150 * ((px ushr 8) and 0xFF) +
                                29 * (px and 0xFF)) ushr 8
                            rawBorder[dstRowOff + x] = if (isInverted) {
                                lum > (255 - effectiveThresh)
                            } else {
                                lum < effectiveThresh
                            }
                        }
                    }

                    done++
                    yield()
                    if (visualPauseMs > 0L) delay(visualPauseMs)
                }
            }
        } finally {
            if (workBmp !== bitmap && !workBmp.isRecycled) workBmp.recycle()
        }

        onProgress(
            ScanProgress(
                tileRectNorm = RectF(0f, 0f, 1f, 1f),
                completedTiles = totalTiles,
                totalTiles = totalTiles,
                progress = 1f,
            )
        )

        TiledScanResult(
            bitmap = bitmap,
            threshold = safeThresh,
            isInverted = isInverted,
            ww = ww,
            wh = wh,
            scale = scale,
            rawBorder = rawBorder,
            tileCount = totalTiles,
        )
    }

    private fun estimateGlobalPaperLum(bmp: Bitmap, w: Int, h: Int, isInverted: Boolean): Float {
        val step = max(1, max(w, h) / 96)
        val hist = IntArray(256)
        var count = 0
        var y = 0
        val row = IntArray(w)
        while (y < h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val c = row[x]
                val lum = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
                hist[lum]++
                count++
                x += step
            }
            y += step
        }
        if (count == 0) return if (isInverted) 20f else 225f
        val targetRank = (count * if (isInverted) 0.15f else 0.85f).roundToInt().coerceIn(0, count - 1)
        var acc = 0
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= targetRank) return i.toFloat()
        }
        return if (isInverted) 20f else 225f
    }

    private fun estimateTilePaperLum(pixels: IntArray, isInverted: Boolean): Float {
        val step = max(1, pixels.size / 1024)
        val hist = IntArray(256)
        var count = 0
        var i = 0
        while (i < pixels.size) {
            val c = pixels[i]
            val lum = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
            hist[lum]++
            count++
            i += step
        }
        if (count == 0) return if (isInverted) 20f else 225f
        val targetRank = (count * if (isInverted) 0.15f else 0.85f).roundToInt().coerceIn(0, count - 1)
        var acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= targetRank) return v.toFloat()
        }
        return if (isInverted) 20f else 225f
    }
}
