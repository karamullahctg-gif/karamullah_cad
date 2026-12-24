package com.example.ui.autodag

import android.graphics.Bitmap
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Dedicated Sauvola-inspired smart overlapping tile scanner for Auto Dag.
 *
 * Uses a single-pass scaled workspace bitmap, a 64-bit integral image of luminance and
 * squared luminance (mean + local variance), overlapping tile windows for zero seam
 * artifacts, night-mode inversion support, isolated 1px speckle removal, and real-time
 * 0% -> 100% progress reporting with cancellation checks per tile.
 */
internal object AutoDagAdaptiveTileScanner {

    private const val MAX_SCAN_WORK_DIM = 2400

    data class ScanProgress(
        val tileRectNorm: RectF,
        val completedTiles: Int,
        val totalTiles: Int,
        val progress: Float,
        val stageLabelBn: String,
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

    suspend fun scanSheet(
        bitmap: Bitmap,
        threshold: Int,
        isInverted: Boolean,
        onProgress: (ScanProgress) -> Unit,
    ): TiledScanResult? = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@withContext null

        val srcW = bitmap.width
        val srcH = bitmap.height
        val safeThresh = threshold.coerceIn(20, 235)
        val (cols, rows) = computeGridSize(srcW, srcH)
        val totalTiles = cols * rows

        onProgress(
            ScanProgress(
                tileRectNorm = RectF(0f, 0f, 1f, 1f),
                completedTiles = 0,
                totalTiles = totalTiles,
                progress = 0.03f,
                stageLabelBn = "নকশা প্রস্তুত হচ্ছে...",
            )
        )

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

        val cellW = ww.toFloat() / cols
        val cellH = wh.toFloat() / rows
        val pad = max(16, min(32, min(ww, wh) / 38))
        val winRadius = max(11, min(22, min(ww, wh) / 48))

        // Sauvola parameter tuning driven by user borderThreshold (default 125).
        // Higher threshold => more sensitive (catches fainter lines).
        val kVal = (0.34f - ((safeThresh - 20) / 215f) * 0.24f).coerceIn(0.08f, 0.34f)
        val contrastFloor = ((240 - safeThresh) * 0.20f).coerceIn(10f, 38f)
        val hardInkFloor = (safeThresh * 0.44f).toInt().coerceIn(20, 112)
        val hardWhiteCeil = (255 - hardInkFloor).coerceIn(143, 235)
        val minStdForInk = 6.0

        var done = 0
        try {
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    coroutineContext.ensureActive()

                    val coreL = (c * cellW).roundToInt().coerceIn(0, ww - 1)
                    val coreT = (r * cellH).roundToInt().coerceIn(0, wh - 1)
                    val coreR = if (c == cols - 1) ww else ((c + 1) * cellW).roundToInt().coerceIn(coreL + 1, ww)
                    val coreB = if (r == rows - 1) wh else ((r + 1) * cellH).roundToInt().coerceIn(coreT + 1, wh)

                    val tileL = (coreL - pad).coerceAtLeast(0)
                    val tileT = (coreT - pad).coerceAtLeast(0)
                    val tileR = (coreR + pad).coerceAtMost(ww)
                    val tileB = (coreB + pad).coerceAtMost(wh)
                    val tw = (tileR - tileL).coerceAtLeast(1)
                    val th = (tileB - tileT).coerceAtLeast(1)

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
                            progress = 0.05f + (done.toFloat() / totalTiles.toFloat()) * 0.85f,
                            stageLabelBn = "আলো ও কালি বিশ্লেষণ...",
                        )
                    )

                    val pixels = IntArray(tw * th)
                    workBmp.getPixels(pixels, 0, tw, tileL, tileT, tw, th)

                    val lum = IntArray(tw * th)
                    for (i in pixels.indices) {
                        val px = pixels[i]
                        val rawLum = (77 * ((px ushr 16) and 0xFF) +
                            150 * ((px ushr 8) and 0xFF) +
                            29 * (px and 0xFF)) ushr 8
                        // Normalize night mode by flipping luminance so dark-ink Sauvola math works identically
                        lum[i] = if (isInverted) 255 - rawLum else rawLum
                    }

                    // Build (tw+1) x (th+1) integral images for luminance & squared luminance
                    val iw = tw + 1
                    val intSum = LongArray(iw * (th + 1))
                    val intSqSum = LongArray(iw * (th + 1))
                    for (y in 0 until th) {
                        val lumRow = y * tw
                        val prevOff = y * iw
                        val curOff = (y + 1) * iw
                        var rSum = 0L
                        var rSq = 0L
                        for (x in 0 until tw) {
                            val v = lum[lumRow + x].toLong()
                            rSum += v
                            rSq += v * v
                            intSum[curOff + x + 1] = intSum[prevOff + x + 1] + rSum
                            intSqSum[curOff + x + 1] = intSqSum[prevOff + x + 1] + rSq
                        }
                    }

                    val hardDarkLimit = if (isInverted) (255 - hardWhiteCeil) else hardInkFloor

                    // Evaluate only the seamless core region while using padded window statistics
                    for (gy in coreT until coreB) {
                        val ly = gy - tileT
                        val y0 = max(0, ly - winRadius)
                        val y1 = min(th - 1, ly + winRadius)
                        val r0 = y0 * iw
                        val r1 = (y1 + 1) * iw
                        val localRow = ly * tw
                        val dstRow = gy * ww

                        for (gx in coreL until coreR) {
                            val lx = gx - tileL
                            val x0 = max(0, lx - winRadius)
                            val x1 = min(tw - 1, lx + winRadius)
                            val count = ((x1 - x0 + 1) * (y1 - y0 + 1)).toDouble()

                            val sum = (intSum[r1 + x1 + 1] - intSum[r0 + x1 + 1] - intSum[r1 + x0] + intSum[r0 + x0]).toDouble()
                            val sqSum = (intSqSum[r1 + x1 + 1] - intSqSum[r0 + x1 + 1] - intSqSum[r1 + x0] + intSqSum[r0 + x0]).toDouble()

                            val mean = sum / count
                            val variance = (sqSum / count) - (mean * mean)
                            val std = if (variance > 0.0) sqrt(variance) else 0.0

                            val v = lum[localRow + lx]
                            val sauvolaT = mean * (1.0 + kVal * (std / 128.0 - 1.0))
                            val isDarkCore = v < hardDarkLimit
                            val isAdaptiveInk = std >= minStdForInk &&
                                v < sauvolaT &&
                                (mean - v) >= contrastFloor

                            rawBorder[dstRow + gx] = isDarkCore || isAdaptiveInk
                        }
                    }

                    done++
                    yield()
                }
            }
        } finally {
            if (workBmp !== bitmap && !workBmp.isRecycled) workBmp.recycle()
        }

        coroutineContext.ensureActive()
        onProgress(
            ScanProgress(
                tileRectNorm = RectF(0f, 0f, 1f, 1f),
                completedTiles = totalTiles,
                totalTiles = totalTiles,
                progress = 0.94f,
                stageLabelBn = "ধূলিকণা পরিষ্কার হচ্ছে...",
            )
        )
        removeIsolatedSpecks(rawBorder, ww, wh)

        onProgress(
            ScanProgress(
                tileRectNorm = RectF(0f, 0f, 1f, 1f),
                completedTiles = totalTiles,
                totalTiles = totalTiles,
                progress = 1f,
                stageLabelBn = "স্ক্যান সম্পন্ন!",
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

    /** Clears isolated 1px speckles with <= 1 inked 8-neighbor so flood-fill never snags on scan dust. */
    private fun removeIsolatedSpecks(mask: BooleanArray, w: Int, h: Int) {
        if (w < 3 || h < 3) return
        val toClear = ArrayList<Int>(512)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!mask[i]) continue
                var n = 0
                if (mask[i - 1]) n++
                if (mask[i + 1]) n++
                if (mask[i - w]) n++
                if (mask[i + w]) n++
                if (mask[i - w - 1]) n++
                if (mask[i - w + 1]) n++
                if (mask[i + w - 1]) n++
                if (mask[i + w + 1]) n++
                if (n <= 1) toClear.add(i)
            }
        }
        for (k in 0 until toClear.size) {
            mask[toClear[k]] = false
        }
    }
}
