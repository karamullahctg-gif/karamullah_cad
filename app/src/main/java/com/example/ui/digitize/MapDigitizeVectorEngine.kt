package com.example.ui.digitize

import android.graphics.Bitmap
import android.graphics.RectF
import com.example.model.PointFData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 100% offline, audited 7-stage Mouza map vectorizer exclusively for Map Digitize:
 * - True full-resolution disk ROI decoding via [DigitizeSourceRef] + [MapDigitizeRegionDecoder].
 * - Bright-biased background normalization + 1px/2px diagonal ridge enhancement.
 * - Zero-neighbor-only dot pre-cleanup -> digit-safe endpoint & 90°-corner bridging
 *   -> distinct 0/1/2-pass closing -> full speckle cleanup.
 * - Cleaned-mask certificate/legend text-box filter.
 * - Guarded Pass-2 Leak Recovery with live smooth progress & anti-shatter checks.
 * - Unified source-space shared-corner topology snapping.
 */
internal object MapDigitizeVectorEngine {

    private const val MAX_DETECTED_PLOTS = 1800

    data class VectorScanProgress(
        val stageLabelBn: String,
        val progress: Float,
        val completedTiles: Int,
        val totalTiles: Int,
        val tileRectNorm: RectF?,
        val foundPlotCount: Int = 0,
    )

    data class VectorScanOutput(
        val plots: List<DigitizePlot>,
        val tileCount: Int,
        val flaggedCount: Int,
        val recoveredBlobCount: Int = 0,
        val usedFullResCrop: Boolean = false,
        val debugMask: DigitizeDebugMask? = null,
    )

    private typealias TempPlotCandidate = MapDigitizeContourHelper.TempPlotCandidate

    suspend fun digitizeWholeSheet(
        bitmap: Bitmap,
        borderThreshold: Int,
        sealGapsPasses: Int,
        simplifyStrength: Int = 1,
        roiRectNorm: RectF? = null,
        sourceRef: DigitizeSourceRef? = null,
        onProgress: (VectorScanProgress) -> Unit,
    ): VectorScanOutput = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return@withContext VectorScanOutput(emptyList(), 0, 0, 0, false)
        }

        // Distinct gap-sealing levels so "হালকা (0)", "মাঝারি (1)", "শক্ত (2)" each behave differently!
        val safePasses = sealGapsPasses.coerceIn(0, 2)
        val bridgeGapPx = when (safePasses) {
            0 -> 3
            1 -> 5
            else -> 7
        }

        // Stage 1: Full-res ROI decode + bright-biased normalization + ridge tile scan (0% -> 48%)
        val tileResult = MapDigitizeTileScanEngine.scanSheet(
            bitmap = bitmap,
            threshold = borderThreshold,
            options = MapDigitizeTileScanEngine.ScanOptions(
                roiRectNorm = roiRectNorm,
                sourceRef = sourceRef,
                visualPauseMs = 10L,
            ),
        ) { p ->
            onProgress(
                VectorScanProgress(
                    stageLabelBn = "কাগজ পরিষ্কার ও কালি বিশ্লেষণ...",
                    progress = (p.progress * 0.48f).coerceIn(0f, 0.48f),
                    completedTiles = p.completedTiles,
                    totalTiles = p.totalTiles,
                    tileRectNorm = p.tileRectNorm,
                )
            )
        } ?: return@withContext VectorScanOutput(emptyList(), 0, 0, 0, false)

        // Stage 2: Zero-neighbor dust removal -> digit-safe bridging -> closing -> speckle cleanup (48% -> 60%)
        onProgress(
            VectorScanProgress(
                stageLabelBn = "ভাঙা আইল ও কোণা জোড়া হচ্ছে...",
                progress = 0.52f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
            )
        )
        MapDigitizeTopologyHelper.removeZeroNeighborDots(tileResult.rawBorder, tileResult.ww, tileResult.wh)
        val blueHealed = MapDigitizeScanBoostHelper.healBlueCrossingGaps(
            border = tileResult.rawBorder,
            blueInkMask = tileResult.blueInkMask,
            w = tileResult.ww,
            h = tileResult.wh,
            maxGapPx = bridgeGapPx,
        )
        yield()
        val bridged = MapDigitizeTopologyHelper.bridgeLineEndpoints(
            mask = blueHealed,
            w = tileResult.ww,
            h = tileResult.wh,
            maxGapPx = bridgeGapPx,
        )
        yield()
        val closed = MapDigitizeTopologyHelper.closeBorderMask(
            src = bridged,
            w = tileResult.ww,
            h = tileResult.wh,
            passes = safePasses,
        )
        MapDigitizeTopologyHelper.removeIsolatedSpecks(closed, tileResult.ww, tileResult.wh)
        yield()

        // Stage 3: Small-plot friendly labeling + raw-ink text-box filter (60% -> 76%)
        val fullCropAreaSrc = tileResult.cropWidthPx.toDouble() * tileResult.cropHeightPx.toDouble()
        val rejectedTextBoxes = ArrayList<RectF>()
        val pass1Candidates = extractCandidates(
            scan = tileResult,
            activeBorder = closed,
            closePasses = safePasses,
            simplifyStrength = simplifyStrength,
            isFocusedPass = false,
            referenceSheetAreaSrc = fullCropAreaSrc,
            rejectedTextBoxes = rejectedTextBoxes,
            onProgress = { frac, found ->
                onProgress(
                    VectorScanProgress(
                        stageLabelBn = "প্লট সীমানা তৈরি হচ্ছে...",
                        progress = 0.60f + frac * 0.16f,
                        completedTiles = tileResult.tileCount,
                        totalTiles = tileResult.tileCount,
                        tileRectNorm = null,
                        foundPlotCount = found,
                    )
                )
            },
        )

        // Stage 4: Guarded Pass-2 Adaptive Leak Recovery with live smooth progress (76% -> 92%)
        val finalCandidates = ArrayList<TempPlotCandidate>(pass1Candidates.size + 48)
        val sortedAreas = pass1Candidates.map { it.areaSqSourcePx }.sorted()
        val medianAreaSrc = if (sortedAreas.isNotEmpty()) sortedAreas[sortedAreas.size / 2] else 0.0
        val cropAreaSrc = tileResult.cropWidthPx.toDouble() * tileResult.cropHeightPx.toDouble()

        val suspects = pass1Candidates
            .mapIndexedNotNull { idx, c ->
                val isSuspect = c.suspectedLeak ||
                    MapDigitizeScanBoostHelper.isSuspectedLeakPolygon(
                        areaSqSrc = c.areaSqSourcePx,
                        medianAreaSrc = medianAreaSrc,
                        cropAreaSrc = cropAreaSrc,
                        points = c.points,
                    )
                if (isSuspect) idx to c else null
            }
            .sortedByDescending { it.second.areaSqSourcePx }
            .take(8)

        val replacedIndices = HashSet<Int>()
        var recoveredBlobs = 0
        if (suspects.isNotEmpty()) {
            val suspectCount = suspects.size.toFloat()
            suspects.forEachIndexed { sIdx, (candIdx, parent) ->
                val baseFrac = 0.76f + (sIdx / suspectCount) * 0.15f
                val sliceSpan = 0.15f / suspectCount
                val recovered = tryRecoverLeakedBlob(
                    bitmap = bitmap,
                    sourceRef = sourceRef,
                    parent = parent,
                    referenceSheetAreaSrc = fullCropAreaSrc,
                    baseThreshold = borderThreshold,
                    baseBridgeGap = bridgeGapPx,
                    simplifyStrength = simplifyStrength,
                    rejectedTextBoxes = rejectedTextBoxes,
                ) { subFrac, subTileRect ->
                    onProgress(
                        VectorScanProgress(
                            stageLabelBn = "মিশে যাওয়া বড় প্লট আলাদা করা হচ্ছে...",
                            progress = (baseFrac + subFrac * sliceSpan).coerceIn(0.76f, 0.91f),
                            completedTiles = tileResult.tileCount,
                            totalTiles = tileResult.tileCount,
                            tileRectNorm = subTileRect ?: MapDigitizeContourHelper.computeNormRect(parent.points, bitmap.width, bitmap.height),
                            foundPlotCount = finalCandidates.size + pass1Candidates.size - replacedIndices.size,
                        )
                    )
                }
                if (recovered.size >= 2) {
                    replacedIndices.add(candIdx)
                    finalCandidates.addAll(recovered)
                    recoveredBlobs++
                }
                yield()
            }
        }

        pass1Candidates.forEachIndexed { idx, c ->
            if (idx !in replacedIndices) {
                finalCandidates.add(c)
            }
        }

        val boxPruned = if (rejectedTextBoxes.isEmpty()) {
            finalCandidates
        } else {
            finalCandidates.filterNot { cand ->
                rejectedTextBoxes.any { box ->
                    val pad = 4f
                    cand.centroidX in (box.left - pad)..(box.right + pad) &&
                        cand.centroidY in (box.top - pad)..(box.bottom + pad)
                }
            }
        }
        val refScaleEarly = if (tileResult.usedFullResDisk) {
            min(tileResult.avgScaleToSource, 1.0f)
        } else {
            tileResult.avgScaleToSource
        }
        val prunedCandidates = MapDigitizeContourHelper.pruneTinyIsolatedMarginShards(
            candidates = boxPruned,
            cropAreaSrc = cropAreaSrc,
            neighborGapPx = (24f * refScaleEarly).coerceIn(14f, 44f),
        )

        // Stage 5: Sort + unified source-space shared-corner topology snap (92% -> 100%)
        onProgress(
            VectorScanProgress(
                stageLabelBn = "কোণা ও জোড়া মেলানো হচ্ছে...",
                progress = 0.94f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
                foundPlotCount = prunedCandidates.size,
            )
        )
        val stripHeight = (tileResult.cropHeightPx / 20f).coerceAtLeast(42f)
        val sorted = prunedCandidates
            .take(MAX_DETECTED_PLOTS)
            .sortedWith(
                compareBy<TempPlotCandidate> { (it.centroidY / stripHeight).toInt() }
                    .thenBy { it.centroidX }
            )

        val initialPlots = sorted.mapIndexed { idx, c ->
            DigitizePlot(
                autoIndex = idx + 1,
                plotNumber = "",
                points = c.points,
                needsReview = c.needsReview,
                reviewReasonBn = c.reasonBn,
            )
        }
        // Unified source-space snap tolerance (consistent across Pass-1 and Pass-2 plots!)
        val refScale = if (tileResult.usedFullResDisk) {
            min(tileResult.avgScaleToSource, 1.0f)
        } else {
            tileResult.avgScaleToSource
        }
        val snapTolPx = (3.2f * refScale).coerceIn(2.0f, 5.8f)
        val topoPlots = MapDigitizePlanarHelper.snapPlanarTopology(initialPlots, snapTolPx)
        val plots = MapDigitizePlanarHelper.attachNestedPlotHoles(topoPlots)

        onProgress(
            VectorScanProgress(
                stageLabelBn = "ডিজিটাল নকশা প্রস্তুত!",
                progress = 1f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
                foundPlotCount = plots.size,
            )
        )

        VectorScanOutput(
            plots = plots,
            tileCount = tileResult.tileCount,
            flaggedCount = plots.count { it.needsReview },
            recoveredBlobCount = recoveredBlobs,
            usedFullResCrop = tileResult.usedFullResDisk,
            debugMask = tileResult.debugMask,
        )
    }

    /**
     * Focused Pass-2 ultra-sensitive scan strictly inside a giant merged blob's bounding box,
     * reading full-resolution source pixels when available and blocking false text-bubble shattering.
     */
    private suspend fun tryRecoverLeakedBlob(
        bitmap: Bitmap,
        sourceRef: DigitizeSourceRef?,
        parent: TempPlotCandidate,
        referenceSheetAreaSrc: Double,
        baseThreshold: Int,
        baseBridgeGap: Int,
        simplifyStrength: Int,
        rejectedTextBoxes: MutableList<RectF>,
        onSubProgress: (Float, RectF?) -> Unit,
    ): List<TempPlotCandidate> {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in parent.points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        val bw = (maxX - minX).coerceAtLeast(1f)
        val bh = (maxY - minY).coerceAtLeast(1f)
        if (bw < 60f || bh < 60f) return emptyList()

        val padX = bw * 0.03f + 6f
        val padY = bh * 0.03f + 6f
        val subRoi = RectF(
            ((minX - padX) / bitmap.width).coerceIn(0f, 0.96f),
            ((minY - padY) / bitmap.height).coerceIn(0f, 0.96f),
            ((maxX + padX) / bitmap.width).coerceIn(0.04f, 1f),
            ((maxY + padY) / bitmap.height).coerceIn(0.04f, 1f),
        )
        if (subRoi.width() < 0.02f || subRoi.height() < 0.02f) return emptyList()

        // 2-step adaptive recovery: first moderate boost, then stronger boost if faint dividers remained merged
        val attempts = arrayOf(
            Triple(22, (baseBridgeGap + 2).coerceAtMost(8), 1),
            Triple(32, (baseBridgeGap + 3).coerceAtMost(9), 2),
        )
        attempts.forEachIndexed { attemptIdx, (boost, gapPx, closePasses) ->
            val sliceStart = attemptIdx * 0.5f
            val subScan = MapDigitizeTileScanEngine.scanSheet(
                bitmap = bitmap,
                threshold = baseThreshold,
                options = MapDigitizeTileScanEngine.ScanOptions(
                    roiRectNorm = subRoi,
                    sourceRef = sourceRef,
                    maxDimOverride = 1500,
                    sensitivityBoost = boost,
                    aggressiveRidge = true,
                    safeMarginFraction = 0.015f,
                    visualPauseMs = 0L,
                ),
            ) { p -> onSubProgress(sliceStart + p.progress * 0.40f, p.tileRectNorm) } ?: return@forEachIndexed

            MapDigitizeTopologyHelper.removeZeroNeighborDots(subScan.rawBorder, subScan.ww, subScan.wh)
            val blueHealed = MapDigitizeScanBoostHelper.healBlueCrossingGaps(
                border = subScan.rawBorder,
                blueInkMask = subScan.blueInkMask,
                w = subScan.ww,
                h = subScan.wh,
                maxGapPx = gapPx,
            )
            val bridged = MapDigitizeTopologyHelper.bridgeLineEndpoints(
                mask = blueHealed,
                w = subScan.ww,
                h = subScan.wh,
                maxGapPx = gapPx,
            )
            val closed = MapDigitizeTopologyHelper.closeBorderMask(
                src = bridged,
                w = subScan.ww,
                h = subScan.wh,
                passes = closePasses,
            )
            MapDigitizeTopologyHelper.removeIsolatedSpecks(closed, subScan.ww, subScan.wh)

            val rawSub = extractCandidates(
                scan = subScan,
                activeBorder = closed,
                closePasses = closePasses,
                simplifyStrength = simplifyStrength,
                isFocusedPass = true,
                referenceSheetAreaSrc = referenceSheetAreaSrc,
                rejectedTextBoxes = rejectedTextBoxes,
                onProgress = { f, _ -> onSubProgress(sliceStart + 0.40f + f * 0.10f, null) },
            )

            val inside = rawSub.filter { child ->
                child.areaSqSourcePx < parent.areaSqSourcePx * 0.90 &&
                    MapDigitizeContourHelper.pointInPolygon(PointFData(child.centroidX, child.centroidY), parent.points)
            }
            // Anti-shatter guard: reject splitting a real big field/pond into dozens of tiny text-stroke bubbles!
            if (inside.size in 2..140) {
                val sortedSubAreas = inside.map { it.areaSqSourcePx }.sorted()
                val medianSubArea = sortedSubAreas[sortedSubAreas.size / 2]
                val minReasonableMedian = max(120.0, parent.areaSqSourcePx * 0.008)
                val coveredArea = inside.sumOf { it.areaSqSourcePx }
                if (medianSubArea >= minReasonableMedian && coveredArea >= parent.areaSqSourcePx * 0.25) {
                    return inside
                }
            }
        }
        return emptyList()
    }

    private suspend fun extractCandidates(
        scan: MapDigitizeTileScanEngine.TiledScanResult,
        activeBorder: BooleanArray,
        closePasses: Int,
        simplifyStrength: Int,
        isFocusedPass: Boolean,
        referenceSheetAreaSrc: Double,
        rejectedTextBoxes: MutableList<RectF>,
        onProgress: (Float, Int) -> Unit,
    ): List<TempPlotCandidate> {
        val ww = scan.ww
        val wh = scan.wh
        val totalPixels = ww * wh
        val offX = scan.cropOffsetX
        val offY = scan.cropOffsetY
        val sx = scan.toSourceScaleX
        val sy = scan.toSourceScaleY

        val minPlotPx = if (isFocusedPass) {
            max(26, (totalPixels * 0.000014).roundToInt())
        } else {
            max(32, (totalPixels * 0.000014).roundToInt())
        }
        val maxPlotPx = (totalPixels * 0.48).roundToInt()

        val labels = IntArray(totalPixels)
        val queue = IntArray(totalPixels)
        MapDigitizeContourHelper.markBorderBackground(activeBorder, labels, queue, ww, wh)

        val candidates = ArrayList<TempPlotCandidate>(256)
        var currentLabel = 0

        for (y in 2 until wh - 2) {
            val rowOff = y * ww
            for (x in 2 until ww - 2) {
                val startIdx = rowOff + x
                if (activeBorder[startIdx] || labels[startIdx] != 0) continue

                currentLabel++
                var head = 0
                var tail = 0
                labels[startIdx] = currentLabel
                queue[tail++] = startIdx

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var touchesEdge = false

                while (head < tail) {
                    val idx = queue[head++]
                    val cx = idx % ww
                    val cy = idx / ww
                    if (cx == 0 || cy == 0 || cx == ww - 1 || cy == wh - 1) touchesEdge = true
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    if (cx > 0) {
                        val n = idx - 1
                        if (!activeBorder[n] && labels[n] == 0) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (cx < ww - 1) {
                        val n = idx + 1
                        if (!activeBorder[n] && labels[n] == 0) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (cy > 0) {
                        val n = idx - ww
                        if (!activeBorder[n] && labels[n] == 0) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (cy < wh - 1) {
                        val n = idx + ww
                        if (!activeBorder[n] && labels[n] == 0) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                }

                val areaPx = tail
                if (touchesEdge || areaPx < minPlotPx || areaPx > maxPlotPx) continue
                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                if (bw < 5 || bh < 5) continue

                val fillRatio = areaPx.toFloat() / (bw * bh).coerceAtLeast(1)
                if (fillRatio < 0.10f && areaPx > minPlotPx * 4) continue

                // Run legend/dag-table/certificate box filter on the UN-THICKENED raw border mask
                // in BOTH Pass-1 and Pass-2 so Bengali text stays crisp and boxes are always caught.
                if (MapDigitizeTopologyHelper.isLikelyTextOrCertificateBox(
                        cleanedBorder = scan.rawBorder,
                        w = ww,
                        h = wh,
                        minX = minX,
                        minY = minY,
                        maxX = maxX,
                        maxY = maxY,
                        areaPx = areaPx,
                        totalPixels = totalPixels,
                    )
                ) {
                    rejectedTextBoxes.add(
                        RectF(offX + minX * sx, offY + minY * sy, offX + maxX * sx, offY + maxY * sy)
                    )
                    continue
                }

                val tight = MapDigitizeTopologyHelper.closePlotRegion(labels, currentLabel, ww, wh, minX, minY, maxX, maxY)
                val contour = MapDigitizeContourHelper.traceOuterContour(labels, currentLabel, ww, wh, tight[0], tight[1], tight[2], tight[3])
                if (contour.size < 5) continue

                val epsScale = when (simplifyStrength.coerceIn(0, 2)) {
                    0 -> 0.62f
                    2 -> 1.40f
                    else -> 0.95f
                }
                val eps = (if (contour.size > 480) 2.5f else 1.75f) * epsScale
                val maxVerts = when (simplifyStrength.coerceIn(0, 2)) {
                    0 -> if (contour.size > 480) 96 else 64
                    2 -> if (contour.size > 480) 36 else 24
                    else -> if (contour.size > 480) 64 else 42
                }
                val simplifiedRaw = MapDigitizeContourHelper.douglasPeuckerClosed(contour, eps, maxVerts)
                val simplified = MapDigitizeTopologyHelper.cleanPolygonVertices(simplifiedRaw, eps)
                if (simplified.size < 3) continue

                val snapped = if (closePasses > 0) {
                    simplified.map { MapDigitizeContourHelper.snapToRawBorder(scan.rawBorder, ww, wh, it, radius = closePasses + 1) }
                } else {
                    simplified
                }
                // Shift inner flood-fill vertices outward onto the local ink border centerline
                val centered = MapDigitizePlanarHelper.shiftToWallCenterline(
                    borderMask = activeBorder,
                    w = ww,
                    h = wh,
                    poly = snapped,
                    maxOffsetPx = 1.5f,
                )
                val validLocal = MapDigitizeStandardsHelper.ensureCcwYUp(
                    MapDigitizeStandardsHelper.removeDuplicateVertices(centered)
                )
                if (validLocal.size < 3) continue

                // Map back cleanly into exact full sourceBitmap coordinates
                val mapped = validLocal.map { PointFData(offX + it.x * sx, offY + it.y * sy) }
                val areaSqSrc = areaPx.toDouble() * sx * sy
                val aspect = max(bw, bh).toFloat() / min(bw, bh).coerceAtLeast(1)
                val isGiant = areaSqSrc > referenceSheetAreaSrc.coerceAtLeast(1.0) * 0.045
                val smallReviewCutoff = max(52, (minPlotPx * 1.35).roundToInt())
                val needsReview = areaPx < smallReviewCutoff || aspect > 7.5f || mapped.size > 46 || isGiant
                val reason = when {
                    isGiant -> "বড়/মিশ্রিত অংশ — যাচাই বা ভাগ করুন"
                    areaPx < smallReviewCutoff -> "ছোট প্লট — নম্বর যাচাই করুন"
                    aspect > 7.5f -> "সরু দাগ/রাস্তা — যাচাই করুন"
                    mapped.size > 46 -> "জটিল সীমানা — যাচাই করুন"
                    else -> ""
                }
                candidates.add(
                    TempPlotCandidate(
                        points = mapped,
                        centroidX = mapped.map { it.x }.average().toFloat(),
                        centroidY = mapped.map { it.y }.average().toFloat(),
                        areaSqSourcePx = areaSqSrc,
                        needsReview = needsReview,
                        reasonBn = reason,
                        suspectedLeak = isGiant,
                    )
                )

                if (candidates.size >= MAX_DETECTED_PLOTS) break
            }
            if (candidates.size >= MAX_DETECTED_PLOTS) break
            if (!isFocusedPass && y % 36 == 0) {
                yield()
                onProgress(y.toFloat() / wh.toFloat(), candidates.size)
            }
        }
        return candidates
    }

    /** Extracts a crisp zoomed-in crop of a plot from the original scanned sheet for manual number entry. */
    fun cropPlotThumbnail(source: Bitmap?, plot: DigitizePlot, targetMaxPx: Int = 420): Bitmap? {
        if (source == null || source.isRecycled || plot.points.size < 3) return null
        val b = plot.bounds()
        val pad = max(b.width(), b.height()) * 0.28f + 16f
        val left = (b.left - pad).roundToInt().coerceIn(0, source.width - 1)
        val top = (b.top - pad).roundToInt().coerceIn(0, source.height - 1)
        val right = (b.right + pad).roundToInt().coerceIn(left + 1, source.width)
        val bottom = (b.bottom + pad).roundToInt().coerceIn(top + 1, source.height)
        val cw = (right - left).coerceAtLeast(1)
        val ch = (bottom - top).coerceAtLeast(1)
        return runCatching {
            val rawCrop = Bitmap.createBitmap(source, left, top, cw, ch)
            val scale = min(targetMaxPx.toFloat() / max(cw, ch), 2.5f)
            if (scale in 0.96f..1.04f) {
                rawCrop
            } else {
                val scaled = Bitmap.createScaledBitmap(
                    rawCrop,
                    (cw * scale).roundToInt().coerceAtLeast(1),
                    (ch * scale).roundToInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== rawCrop) rawCrop.recycle()
                scaled
            }
        }.getOrNull()
    }
}
