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
 * Dedicated 100% offline GIS-grade overlapping tile scanner for Map Digitize.
 *
 * Improvements from deep audit:
 * 1. Decodes ROI crops & Pass-2 leak regions directly from the full-resolution cached PDF/raster
 *    file via [MapDigitizeRegionDecoder] so cropping recovers TRUE native detail.
 * 2. Uses a bright-biased paper background estimate (bgMean + 0.52 * bgStd) so dense plot clusters
 *    never wash out thin interior walls.
 * 3. Supports BOTH 1px and 2px-wide anti-aliased diagonal walls inside the 4-orientation ridge detector.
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
        val cropOffsetX: Float,
        val cropOffsetY: Float,
        val cropWidthPx: Float,
        val cropHeightPx: Float,
        val toSourceScaleX: Float,
        val toSourceScaleY: Float,
        val rawBorder: BooleanArray,
        val blueInkMask: BooleanArray,
        val debugMask: DigitizeDebugMask?,
        val tileCount: Int,
        val usedFullResDisk: Boolean,
    ) {
        val avgScaleToSource: Float
            get() = (toSourceScaleX + toSourceScaleY) * 0.5f
    }

    data class ScanOptions(
        val roiRectNorm: RectF? = null,
        val sourceRef: DigitizeSourceRef? = null,
        val maxDimOverride: Int? = null,
        val sensitivityBoost: Int = 0,
        val aggressiveRidge: Boolean = false,
        val safeMarginFraction: Float = 0.012f,
        val visualPauseMs: Long = 10L,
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

    /**
     * Suggests a generous initial crop rectangle centered around the main inked map content.
     */
    suspend fun estimateInitialRoi(bitmap: Bitmap): RectF = withContext(Dispatchers.Default) {
        val defaultRect = RectF(0.04f, 0.04f, 0.96f, 0.96f)
        if (bitmap.isRecycled || bitmap.width < 64 || bitmap.height < 64) return@withContext defaultRect

        val sampleW = 160
        val sampleH = ((bitmap.height.toFloat() / bitmap.width.toFloat()) * sampleW).roundToInt().coerceIn(80, 240)
        val thumb = runCatching {
            Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)
        }.getOrNull() ?: return@withContext defaultRect

        try {
            val px = IntArray(sampleW * sampleH)
            thumb.getPixels(px, 0, sampleW, 0, 0, sampleW, sampleH)
            val lum = IntArray(sampleW * sampleH)
            var sumLum = 0L
            for (i in px.indices) {
                val c = px[i]
                val v = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
                lum[i] = v
                sumLum += v
            }
            val avg = (sumLum / px.size.coerceAtLeast(1)).toFloat()
            val edgeDrop = 20f

            val gridX = 16
            val gridY = 16
            val cellCounts = IntArray(gridX * gridY)
            for (y in 2 until sampleH - 2) {
                val gy = ((y * gridY) / sampleH).coerceIn(0, gridY - 1)
                val row = y * sampleW
                for (x in 2 until sampleW - 2) {
                    val v = lum[row + x]
                    val dx = kotlin.math.abs(v - lum[row + x - 1]) + kotlin.math.abs(v - lum[row + x + 1])
                    val dy = kotlin.math.abs(v - lum[row + x - sampleW]) + kotlin.math.abs(v - lum[row + x + sampleW])
                    if (v < avg - edgeDrop * 0.6f && (dx + dy) >= 24) {
                        val gx = ((x * gridX) / sampleW).coerceIn(0, gridX - 1)
                        cellCounts[gy * gridX + gx]++
                    }
                }
            }
            var maxCell = 0
            for (cnt in cellCounts) if (cnt > maxCell) maxCell = cnt
            if (maxCell < 8) return@withContext defaultRect

            val thresh = max(5, (maxCell * 0.14f).roundToInt())
            var minGx = gridX
            var maxGx = -1
            var minGy = gridY
            var maxGy = -1
            for (gy in 0 until gridY) {
                for (gx in 0 until gridX) {
                    if (cellCounts[gy * gridX + gx] >= thresh) {
                        if (gx < minGx) minGx = gx
                        if (gx > maxGx) maxGx = gx
                        if (gy < minGy) minGy = gy
                        if (gy > maxGy) maxGy = gy
                    }
                }
            }
            if (maxGx < minGx || maxGy < minGy) return@withContext defaultRect

            val padX = 0.045f
            val padY = 0.045f
            val l = (minGx.toFloat() / gridX - padX).coerceIn(0f, 0.85f)
            val t = (minGy.toFloat() / gridY - padY).coerceIn(0f, 0.85f)
            val r = ((maxGx + 1).toFloat() / gridX + padX).coerceIn(l + 0.12f, 1f)
            val b = ((maxGy + 1).toFloat() / gridY + padY).coerceIn(t + 0.12f, 1f)
            RectF(l, t, r, b)
        } finally {
            if (thumb !== bitmap && !thumb.isRecycled) thumb.recycle()
        }
    }

    suspend fun scanSheet(
        bitmap: Bitmap,
        threshold: Int,
        options: ScanOptions = ScanOptions(),
        onProgress: (ScanProgress) -> Unit,
    ): TiledScanResult? = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) return@withContext null

        val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
        val defaultMaxDim = if (maxHeapMb >= 256L) 2200 else 1600
        val maxWorkDim = (options.maxDimOverride ?: defaultMaxDim).coerceIn(320, 2400)

        // True full-resolution disk crop when sourceRef is available
        val decoded = MapDigitizeRegionDecoder.decodeRegion(
            fallbackBitmap = bitmap,
            sourceRef = options.sourceRef,
            roiRectNorm = options.roiRectNorm,
            maxWorkDim = maxWorkDim,
            safeMarginFraction = options.safeMarginFraction,
        )

        val workBmp = decoded.bitmap
        val srcW = bitmap.width.toFloat().coerceAtLeast(1f)
        val srcH = bitmap.height.toFloat().coerceAtLeast(1f)
        val ww = workBmp.width
        val wh = workBmp.height
        val rawBorder = BooleanArray(ww * wh)
        val weakBorder = BooleanArray(ww * wh)
        val blueInkMask = BooleanArray(ww * wh)
        val globalPaper = MapDigitizeScanBoostHelper.computeGlobalPaperBaseline(workBmp)
        var bluePixelCount = 0
        val paperChromaHist = IntArray(511)
        val inkChromaHist = IntArray(511)
        var paperCount = 0L
        var inkCount = 0L
        var inkChromaMax = -256
        val safeThresh = (threshold + options.sensitivityBoost).coerceIn(40, 235)

        val (cols, rows) = computeGridSize(ww, wh)
        val totalTiles = cols * rows
        val cellW = ww.toFloat() / cols
        val cellH = wh.toFloat() / rows

        val bgRadius = max(20, min(38, min(ww, wh) / 26))
        val winRadius = max(9, min(19, min(ww, wh) / 56))
        val overlapPad = bgRadius + 6

        val minContrastDrop = ((238 - safeThresh) * 0.132f).coerceIn(4.8f, 28f)
        val sauvolaK = (0.088f + (215 - safeThresh) * 0.00080f).coerceIn(0.055f, 0.22f)
        val ridgeMinDiff = ((236 - safeThresh) * 0.084f).coerceIn(
            if (options.aggressiveRidge) 3.4f else 4.2f,
            16f,
        )
        val hardNormInkFloor = (safeThresh * 0.89f).coerceIn(74f, 182f)
        val minStdToBoost = 3.2f

        var done = 0
        try {
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val coreL = (c * cellW).roundToInt().coerceIn(0, ww - 1)
                    val coreT = (r * cellH).roundToInt().coerceIn(0, wh - 1)
                    val coreR = if (c == cols - 1) ww else ((c + 1) * cellW).roundToInt().coerceIn(coreL + 1, ww)
                    val coreB = if (r == rows - 1) wh else ((r + 1) * cellH).roundToInt().coerceIn(coreT + 1, wh)

                    val normRect = RectF(
                        (decoded.baseOffsetX + coreL * decoded.toSourceScaleX) / srcW,
                        (decoded.baseOffsetY + coreT * decoded.toSourceScaleY) / srcH,
                        (decoded.baseOffsetX + coreR * decoded.toSourceScaleX) / srcW,
                        (decoded.baseOffsetY + coreB * decoded.toSourceScaleY) / srcH,
                    )

                    onProgress(
                        ScanProgress(
                            tileRectNorm = normRect,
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
                    val rawSumInt = IntArray(iw * (th + 1))
                    val rawSqInt = LongArray(iw * (th + 1))
                    val rawLum = IntArray(tw * th)
                    val pureLum = IntArray(tw * th)
                    val blueChroma = IntArray(tw * th)

                    val pureLumHist = IntArray(256)

                    // Pre-grayscale pure luminance + cool-ink weighted grayscale
                    for (ty in 0 until th) {
                        val srcRow = ty * tw
                        val prevRow = ty * iw
                        val curRow = (ty + 1) * iw
                        var rSum = 0
                        var rSq = 0L
                        for (tx in 0 until tw) {
                            val px = pixels[srcRow + tx]
                            val red = (px ushr 16) and 0xFF
                            val grn = (px ushr 8) and 0xFF
                            val blu = px and 0xFF
                            val lum = (77 * red + 150 * grn + 29 * blu) ushr 8
                            val maxRg = max(red, grn)
                            blueChroma[srcRow + tx] = blu - maxRg
                            pureLum[srcRow + tx] = lum
                            pureLumHist[lum]++
                            val minCh = min(red, min(grn, blu))
                            val v = (lum * 6 + minCh * 4) / 10
                            rawLum[srcRow + tx] = v
                            rSum += v
                            rSq += (v * v).toLong()
                            rawSumInt[curRow + tx + 1] = rawSumInt[prevRow + tx + 1] + rSum
                            rawSqInt[curRow + tx + 1] = rawSqInt[prevRow + tx + 1] + rSq
                        }
                    }

                    // Estimate per-tile pure paper RGB from the brightest ~30% of pixels
                    // so aged yellow/cream paper casts are neutralized before blue-ink separation.
                    val brightTarget = ((tw * th) * 0.70).toLong().coerceAtLeast(1L)
                    var lumAcc = 0L
                    var brightCutoff = 180
                    for (v in 0..255) {
                        lumAcc += pureLumHist[v]
                        if (lumAcc >= brightTarget) {
                            brightCutoff = v
                            break
                        }
                    }
                    var pRSum = 0L
                    var pGSum = 0L
                    var pBSum = 0L
                    var pCnt = 0L
                    for (i in pixels.indices) {
                        if (pureLum[i] >= brightCutoff) {
                            val px = pixels[i]
                            pRSum += (px ushr 16) and 0xFF
                            pGSum += (px ushr 8) and 0xFF
                            pBSum += px and 0xFF
                            pCnt++
                        }
                    }
                    val paperR = if (pCnt > 0L) (pRSum.toFloat() / pCnt).coerceIn(40f, 255f) else 200f
                    val paperG = if (pCnt > 0L) (pGSum.toFloat() / pCnt).coerceIn(40f, 255f) else 200f
                    val rawPaperB = if (pCnt > 0L) (pBSum.toFloat() / pCnt).coerceIn(40f, 255f) else 200f
                    val wb = MapDigitizeScanBoostHelper.blendWhiteBalanceScale(globalPaper, paperR, paperG, rawPaperB)
                    val wbScaleR = wb.r
                    val wbScaleG = wb.g
                    val wbScaleB = wb.b

                    // Bright-biased flat-field normalization:
                    // paperBg = bgMean + 0.52 * bgStd prevents dark lines inside dense plot clusters
                    // from dragging down the estimated paper brightness!
                    val normLum = IntArray(tw * th)
                    val paperBgArr = FloatArray(tw * th)
                    val normSumInt = IntArray(iw * (th + 1))
                    val normSqInt = LongArray(iw * (th + 1))

                    for (ty in 0 until th) {
                        val by0 = max(0, ty - bgRadius)
                        val by1 = min(th - 1, ty + bgRadius)
                        val br0 = by0 * iw
                        val br1 = (by1 + 1) * iw
                        val rowOff = ty * tw
                        val prevRow = ty * iw
                        val curRow = (ty + 1) * iw
                        var rSum = 0
                        var rSq = 0L
                        for (tx in 0 until tw) {
                            val bx0 = max(0, tx - bgRadius)
                            val bx1 = min(tw - 1, tx + bgRadius)
                            val bArea = (bx1 - bx0 + 1) * (by1 - by0 + 1)
                            val bs = rawSumInt[br1 + bx1 + 1] - rawSumInt[br0 + bx1 + 1] -
                                rawSumInt[br1 + bx0] + rawSumInt[br0 + bx0]
                            val bsq = rawSqInt[br1 + bx1 + 1] - rawSqInt[br0 + bx1 + 1] -
                                rawSqInt[br1 + bx0] + rawSqInt[br0 + bx0]
                            val bMean = bs.toFloat() / bArea.toFloat()
                            val bVar = ((bsq.toDouble() / bArea.toDouble()) - (bMean * bMean)).coerceAtLeast(0.0).toFloat()
                            val bStd = sqrt(bVar).coerceAtMost(38f)
                            val paperBg = (bMean + bStd * 0.52f).coerceIn(48f, 250f)
                            paperBgArr[rowOff + tx] = paperBg

                            val vRaw = rawLum[rowOff + tx]
                            val vNorm = ((vRaw * 220f) / paperBg).roundToInt().coerceIn(0, 255)
                            normLum[rowOff + tx] = vNorm
                            rSum += vNorm
                            rSq += (vNorm * vNorm).toLong()
                            normSumInt[curRow + tx + 1] = normSumInt[prevRow + tx + 1] + rSum
                            normSqInt[curRow + tx + 1] = normSqInt[prevRow + tx + 1] + rSq
                        }
                    }

                    // Soft Sauvola + 4-orientation thin/2px dark-line ridge detector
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
                        val canRidgeY = ty in 2 until (th - 2)
                        for (tx in localCoreL until localCoreR) {
                            val x0 = max(0, tx - winRadius)
                            val x1 = min(tw - 1, tx + winRadius)
                            val area = (x1 - x0 + 1) * (y1 - y0 + 1)
                            val s = normSumInt[r1 + x1 + 1] - normSumInt[r0 + x1 + 1] -
                                normSumInt[r1 + x0] + normSumInt[r0 + x0]
                            val sq = normSqInt[r1 + x1 + 1] - normSqInt[r0 + x1 + 1] -
                                normSqInt[r1 + x0] + normSqInt[r0 + x0]
                            val mean = s.toFloat() / area.toFloat()
                            val variance = ((sq.toDouble() / area.toDouble()) - (mean * mean)).coerceAtLeast(0.0).toFloat()
                            val std = sqrt(variance)
                            val v = normLum[lumRow + tx]

                            val sauvolaDrop = mean * sauvolaK * (1f - (std / 128f)).coerceIn(-0.10f, 0.78f)
                            val neededDrop = if (std < minStdToBoost) {
                                max(minContrastDrop * 0.85f, sauvolaDrop)
                            } else {
                                max(minContrastDrop * 0.62f, min(minContrastDrop * 1.45f, sauvolaDrop))
                            }

                            val localIdx = lumRow + tx
                            val px = pixels[localIdx]
                            val wbR = ((px ushr 16) and 0xFF) * wbScaleR
                            val wbG = ((px ushr 8) and 0xFF) * wbScaleG
                            val wbB = (px and 0xFF) * wbScaleB
                            val wbChroma = (wbB - max(wbR, wbG)).roundToInt().coerceIn(-255, 255)
                            val rawChroma = blueChroma[localIdx]
                            val pLum = pureLum[localIdx].toFloat()
                            val pBg = paperBgArr[localIdx]
                            if (options.maxDimOverride == null) {
                                if (pLum >= pBg - 8f) {
                                    paperChromaHist[(rawChroma + 255).coerceIn(0, 510)]++
                                    paperCount++
                                } else if (pLum < pBg - 20f) {
                                    inkChromaHist[(wbChroma + 255).coerceIn(0, 510)]++
                                    inkCount++
                                    if (wbChroma > inkChromaMax) inkChromaMax = wbChroma
                                }
                            }
                            // Protect dark anti-aliased black wall cores/edges from JPEG blue ringing while
                            // excluding both strong blue digit cores (> 18) and faded blue digit edges (> 12, non-black-core).
                            val isDarkBlackWallCore = pLum < pBg * 0.34f
                            val isBlueInk = !isDarkBlackWallCore &&
                                pLum < (pBg - 20f) &&
                                (wbChroma > 18 || (wbChroma > 12 && pLum > pBg * 0.46f))
                            if (isBlueInk) {
                                blueInkMask[dstRow + tx] = true
                                rawBorder[dstRow + tx] = false
                                weakBorder[dstRow + tx] = false
                                bluePixelCount++
                                continue
                            }

                            var isInk = v < hardNormInkFloor || (mean - v) >= neededDrop
                            var isWeakInk = isInk || (mean - v) >= neededDrop * 0.68f

                            if (!isInk && canRidgeY && tx in 2 until (tw - 2) && v < mean - 2.4f) {
                                if (isDarkRidge4Dir(normLum, localIdx, tw, ridgeMinDiff)) {
                                    isInk = true
                                    isWeakInk = true
                                } else if (isDarkRidge4Dir(normLum, localIdx, tw, ridgeMinDiff * 0.72f)) {
                                    isWeakInk = true
                                }
                            }
                            rawBorder[dstRow + tx] = isInk
                            weakBorder[dstRow + tx] = isWeakInk
                        }
                    }

                    done++
                    onProgress(
                        ScanProgress(
                            tileRectNorm = normRect,
                            completedTiles = done,
                            totalTiles = totalTiles,
                            progress = done.toFloat() / totalTiles.toFloat(),
                        )
                    )
                    yield()
                    if (options.visualPauseMs > 0L) delay(options.visualPauseMs)
                }
            }
        } finally {
            if (decoded.ownsBitmap && !workBmp.isRecycled) workBmp.recycle()
        }

        // Dual-threshold hysteresis: keep faint wall segments connected to strong walls while discarding isolated dust
        val linkedBorder = MapDigitizeScanBoostHelper.applyHysteresis(rawBorder, weakBorder, ww, wh)
        var linkedWallCount = 0
        for (i in linkedBorder.indices) if (linkedBorder[i]) linkedWallCount++

        // Build pre-bridge, pre-close debug overlay: GREEN = linkedBorder (walls), RED = blueInkMask (digits)
        val debugMask = if (options.maxDimOverride == null) {
            runCatching {
                val pxOut = IntArray(ww * wh)
                val green = 0xFF00C853.toInt()
                val red = 0xFFFF1744.toInt()
                for (i in pxOut.indices) {
                    pxOut[i] = when {
                        blueInkMask[i] -> red
                        linkedBorder[i] -> green
                        else -> 0x00000000
                    }
                }
                val bmp = Bitmap.createBitmap(ww, wh, Bitmap.Config.ARGB_8888)
                bmp.setPixels(pxOut, 0, ww, 0, 0, ww, wh)
                val paperChromaMedian = histogramPercentile(paperChromaHist, paperCount, 0.50)
                val inkChromaP50 = histogramPercentile(inkChromaHist, inkCount, 0.50)
                val inkChromaP95 = histogramPercentile(inkChromaHist, inkCount, 0.95)
                val safeInkMax = if (inkCount > 0L) inkChromaMax else 0
                DigitizeDebugMask(
                    bitmap = bmp,
                    baseLeft = decoded.baseOffsetX,
                    baseTop = decoded.baseOffsetY,
                    baseRight = decoded.baseOffsetX + decoded.baseCropW,
                    baseBottom = decoded.baseOffsetY + decoded.baseCropH,
                    wallPixelCount = linkedWallCount,
                    bluePixelCount = bluePixelCount,
                    paperChromaMedian = paperChromaMedian,
                    inkChromaP50 = inkChromaP50,
                    inkChromaP95 = inkChromaP95,
                    inkChromaMax = safeInkMax,
                )
            }.getOrNull()
        } else null

        TiledScanResult(
            ww = ww,
            wh = wh,
            cropOffsetX = decoded.baseOffsetX,
            cropOffsetY = decoded.baseOffsetY,
            cropWidthPx = decoded.baseCropW,
            cropHeightPx = decoded.baseCropH,
            toSourceScaleX = decoded.toSourceScaleX,
            toSourceScaleY = decoded.toSourceScaleY,
            rawBorder = linkedBorder,
            blueInkMask = blueInkMask,
            debugMask = debugMask,
            tileCount = totalTiles,
            usedFullResDisk = decoded.usedFullResDisk,
        )
    }

    /**
     * Checks 4 line orientations (H, V, +45°, -45°) with BOTH 1px and 2px perpendicular flank offsets
     * so faint thin AND anti-aliased 2px-wide diagonal walls trigger reliably.
     */
    private fun isDarkRidge4Dir(lum: IntArray, idx: Int, w: Int, minDiff: Float): Boolean {
        val c = lum[idx].toFloat()

        // Horizontal (flanks at ±1 and ±2 vertically)
        val hAlong = (lum[idx - 1] + lum[idx + 1]) * 0.5f
        val hTop = max(lum[idx - w], lum[idx - 2 * w]).toFloat()
        val hBot = max(lum[idx + w], lum[idx + 2 * w]).toFloat()
        if (hTop - c >= minDiff && hBot - c >= minDiff && hAlong <= c + minDiff * 0.85f) return true

        // Vertical (flanks at ±1 and ±2 horizontally)
        val vAlong = (lum[idx - w] + lum[idx + w]) * 0.5f
        val vL = max(lum[idx - 1], lum[idx - 2]).toFloat()
        val vR = max(lum[idx + 1], lum[idx + 2]).toFloat()
        if (vL - c >= minDiff && vR - c >= minDiff && vAlong <= c + minDiff * 0.85f) return true

        // +45° diagonal (checks ±1 and ±2 perpendicular offsets so 2px anti-aliased walls register)
        val d1Along = (lum[idx - w + 1] + lum[idx + w - 1]) * 0.5f
        val d1A = max(lum[idx - w - 1], lum[idx - 2 * w - 2]).toFloat()
        val d1B = max(lum[idx + w + 1], lum[idx + 2 * w + 2]).toFloat()
        if (d1A - c >= minDiff && d1B - c >= minDiff && d1Along <= c + minDiff * 0.85f) return true

        // -45° diagonal
        val d2Along = (lum[idx - w - 1] + lum[idx + w + 1]) * 0.5f
        val d2A = max(lum[idx - w + 1], lum[idx - 2 * w + 2]).toFloat()
        val d2B = max(lum[idx + w - 1], lum[idx + 2 * w - 2]).toFloat()
        if (d2A - c >= minDiff && d2B - c >= minDiff && d2Along <= c + minDiff * 0.85f) return true

        return false
    }

    private fun histogramPercentile(hist: IntArray, total: Long, fraction: Double): Int {
        if (total <= 0L) return 0
        val target = (total * fraction).toLong().coerceAtLeast(1L)
        var acc = 0L
        for (i in hist.indices) {
            acc += hist[i]
            if (acc >= target) return i - 255
        }
        return 0
    }
}
