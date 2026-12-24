package com.example.ui.digitize

import android.graphics.Bitmap
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import kotlin.math.hypot

/**
 * Pure state-transition and tap-resolution helpers extracted from [MapDigitizeViewModel]
 * to keep ViewModel orchestration concise and well under the 800-line limit.
 */
internal object MapDigitizeActionHelper {

    sealed interface TapOutcome {
        data class UpdateState(val state: MapDigitizeUiState) : TapOutcome
        data class ReplacePlot(
            val updatedPlot: DigitizePlot,
            val selectedPlotId: String,
            val statusMessage: String,
        ) : TapOutcome
        data class SelectPlot(
            val state: MapDigitizeUiState,
            val plotToLoadThumb: DigitizePlot,
        ) : TapOutcome
        data object NoOp : TapOutcome
    }

    fun buildSourceRef(st: MapDigitizeUiState, bmp: Bitmap): DigitizeSourceRef =
        DigitizeSourceRef(
            cachedSourcePath = st.cachedSourcePath,
            sourceMimeType = st.sourceMimeType,
            isPdf = st.isPdfFile,
            pdfPageIndex = st.pdfPageIndex,
            pdfPageWidthPt = st.pdfPageWidthPt,
            pdfPageHeightPt = st.pdfPageHeightPt,
            baseWidthPx = bmp.width,
            baseHeightPx = bmp.height,
        )

    fun applyScalePresetState(
        st: MapDigitizeUiState,
        preset: DigitizeScalePreset,
        customRf: Int? = null,
        customDpi: Int = 0,
    ): MapDigitizeUiState {
        val rf = (customRf ?: preset.rfDenominator).coerceIn(100, 50000)
        val safeDpi = if (customDpi in 30..2400) customDpi else 0
        val bmpW = st.sourceBitmap?.width ?: 0
        val newPxPerFoot = DigitizeScalePreset.computePxPerFoot(rf, st.pdfPageWidthPt, bmpW, safeDpi)
        val dpiLabel = if (safeDpi > 0) " • ${toBengaliDigits(safeDpi)} DPI" else ""
        return st.copy(
            scalePreset = if (customRf != null) DigitizeScalePreset.CUSTOM else preset,
            rfDenominator = rf,
            scanDpi = safeDpi,
            pxPerFoot = newPxPerFoot,
            scaleSource = when {
                safeDpi >= 30 -> DigitizeScaleSource.DPI_BASED
                st.pdfPageWidthPt > 1f -> DigitizeScaleSource.PDF_VECTOR
                else -> DigitizeScaleSource.DEFAULT_FALLBACK
            },
            showScaleSheet = false,
            scaleBannerDismissed = true,
            hasUnsavedChanges = true,
            statusMessage = "স্কেল সেট হয়েছে: ১ : ${toBengaliDigits(rf)}$dpiLabel",
        )
    }

    fun applyScaleLineCalibrationState(
        st: MapDigitizeUiState,
        distanceValue: Float,
        unit: DigitizeCalibrationUnit,
    ): MapDigitizeUiState? {
        val distanceFeet = distanceValue * unit.feetFactor
        val px = st.pendingScaleLinePx ?: return null
        if (distanceFeet <= 0.1f || px < 2f) return null
        val newPxPerFoot = (px / distanceFeet).coerceIn(0.05f, 120f)
        val ratio = st.pxPerFoot / newPxPerFoot
        val estRf = (st.rfDenominator * ratio).toInt().coerceIn(100, 50000)
        return st.copy(
            pxPerFoot = newPxPerFoot,
            rfDenominator = estRf,
            scalePreset = DigitizeScalePreset.CUSTOM,
            scaleSource = DigitizeScaleSource.CALIBRATED_2PT,
            scaleBannerDismissed = true,
            hasUnsavedChanges = true,
            scaleLinePoints = emptyList(),
            pendingScaleLinePx = null,
            activeEditTool = DigitizeEditTool.SELECT,
            statusMessage = "স্কেল ক্যালিব্রেট হয়েছে (১ : ${toBengaliDigits(estRf)})",
        )
    }

    fun resolveCanvasTap(
        st: MapDigitizeUiState,
        imgX: Float,
        imgY: Float,
        hitRadiusImgPx: Float,
        onBeforeMutate: () -> Unit,
    ): TapOutcome {
        val tap = PointFData(imgX, imgY)

        MapDigitizeSessionHelper.handleAnnotationTap(st, tap, onBeforeMutate)?.let { updated ->
            return TapOutcome.UpdateState(updated)
        }

        if (st.activeEditMode && st.activeEditTool == DigitizeEditTool.SCALE_LINE) {
            val pts = (st.scaleLinePoints + tap).takeLast(2)
            val px = if (pts.size == 2) hypot(pts[1].x - pts[0].x, pts[1].y - pts[0].y) else null
            return TapOutcome.UpdateState(st.copy(scaleLinePoints = pts, pendingScaleLinePx = px))
        }

        if (st.activeEditMode && st.activeEditTool == DigitizeEditTool.ADD_POINT) {
            val sel = st.selectedPlot ?: MapDigitizeGeometryHelper.findPlotAt(st.plots, imgX, imgY)
                ?: return TapOutcome.NoOp
            onBeforeMutate()
            val insertIdx = MapDigitizeGeometryHelper.nearestEdgeInsertIdx(sel, tap)
            val updatedPts = sel.points.toMutableList().apply { add(insertIdx, tap) }
            return TapOutcome.ReplacePlot(
                updatedPlot = sel.copy(points = updatedPts),
                selectedPlotId = sel.id,
                statusMessage = "নতুন পয়েন্ট যোগ হয়েছে",
            )
        }

        if (st.activeEditMode && st.activeEditTool == DigitizeEditTool.DELETE_POINT) {
            val sel = st.selectedPlot ?: MapDigitizeGeometryHelper.findPlotAt(st.plots, imgX, imgY)
                ?: return TapOutcome.NoOp
            if (sel.points.size <= 3) {
                return TapOutcome.UpdateState(st.copy(statusMessage = "প্লটে কমপক্ষে ৩টি কোণা থাকতে হবে"))
            }
            val vIdx = MapDigitizeGeometryHelper.nearestVertexIdx(sel, tap)
            if (vIdx >= 0) {
                val pt = sel.points[vIdx]
                val dist = hypot(pt.x - tap.x, pt.y - tap.y)
                if (dist > hitRadiusImgPx.coerceAtLeast(8f)) {
                    // Allow selecting a different plot instead of deleting a distant corner by mistake
                    val hitOther = MapDigitizeGeometryHelper.findPlotAt(st.plots, imgX, imgY)
                    val nextState = if (hitOther != null && hitOther.id != sel.id) {
                        st.copy(
                            selectedPlotId = hitOther.id,
                            statusMessage = "দাগ ${hitOther.displayNumber} নির্বাচিত হয়েছে — মোছার জন্য কোণায় ট্যাপ করুন",
                        )
                    } else {
                        st.copy(statusMessage = "মুছে ফেলার জন্য নির্দিষ্ট কোণার (লাল বিন্দু) ওপর ট্যাপ করুন")
                    }
                    return TapOutcome.UpdateState(nextState)
                }
                onBeforeMutate()
                val updatedPts = sel.points.toMutableList().apply { removeAt(vIdx) }
                return TapOutcome.ReplacePlot(
                    updatedPlot = sel.copy(points = updatedPts),
                    selectedPlotId = sel.id,
                    statusMessage = "পয়েন্ট মুছে ফেলা হয়েছে",
                )
            }
            return TapOutcome.NoOp
        }

        val hit = MapDigitizeGeometryHelper.findPlotAt(st.plots, imgX, imgY)
        if (st.activeEditMode && st.activeEditTool == DigitizeEditTool.MULTI_SELECT) {
            if (hit != null) {
                val nextSet = st.multiSelectedIds.toMutableSet().apply {
                    if (!add(hit.id)) remove(hit.id)
                }
                return TapOutcome.UpdateState(st.copy(multiSelectedIds = nextSet, selectedPlotId = hit.id))
            }
            return TapOutcome.NoOp
        }

        if (hit == null) {
            return TapOutcome.UpdateState(st.copy(selectedPlotId = null, showPlotDetailSheet = false))
        }

        return TapOutcome.SelectPlot(
            state = st.copy(
                selectedPlotId = hit.id,
                selectedVertexIdx = -1,
                showPlotDetailSheet = !st.activeEditMode,
            ),
            plotToLoadThumb = hit,
        )
    }

    fun movePlotVertexState(
        st: MapDigitizeUiState,
        plotId: String,
        vertexIndex: Int,
        newX: Float,
        newY: Float,
        linkedVertices: List<Pair<String, Int>> = emptyList(),
    ): MapDigitizeUiState {
        val targetMap = HashMap<String, MutableSet<Int>>(linkedVertices.size + 1)
        targetMap.getOrPut(plotId) { HashSet(2) }.add(vertexIndex)
        if (st.snapEnabled) {
            linkedVertices.forEach { (pid, vIdx) ->
                targetMap.getOrPut(pid) { HashSet(2) }.add(vIdx)
            }
        }
        val updated = st.plots.map { p ->
            val vertIndices = targetMap[p.id] ?: return@map p
            var changed = false
            val pts = p.points.toMutableList()
            vertIndices.forEach { vi ->
                if (vi in pts.indices) {
                    pts[vi] = PointFData(newX, newY)
                    changed = true
                }
            }
            if (!changed) return@map p
            // Check self-intersection without reversing indices mid-drag so active vertex handle stays locked
            val selfCross = MapDigitizeStandardsHelper.hasSelfIntersection(pts)
            val clearedCross = !selfCross && p.reviewReasonBn.startsWith("সীমানা নিজেকে ক্রস")
            p.copy(
                points = pts,
                needsReview = if (selfCross) true else if (clearedCross) false else p.needsReview,
                reviewReasonBn = if (selfCross) {
                    "সীমানা নিজেকে ক্রস করেছে — যাচাই করুন"
                } else if (clearedCross) {
                    ""
                } else {
                    p.reviewReasonBn
                },
            )
        }
        return st.copy(plots = updated)
    }

    fun autoNumberPlotsState(st: MapDigitizeUiState, onlyBlank: Boolean): MapDigitizeUiState {
        val usedLabels = if (onlyBlank) {
            st.plots.mapNotNull { it.plotNumber.trim().takeIf(String::isNotEmpty) }.toMutableSet()
        } else {
            mutableSetOf()
        }
        var nextNum = 1
        val renumbered = st.plots.mapIndexed { idx, p ->
            if (onlyBlank && p.plotNumber.isNotBlank()) p
            else {
                var candidate = toBengaliDigits(nextNum++)
                while (!usedLabels.add(candidate)) {
                    candidate = toBengaliDigits(nextNum++)
                }
                p.copy(autoIndex = idx + 1, plotNumber = candidate)
            }
        }
        return st.copy(
            plots = renumbered,
            showAutoNumberDialog = false,
            statusMessage = if (onlyBlank) "ফাঁকা প্লটগুলোতে ইউনিক ক্রমিক নম্বর বসানো হয়েছে"
            else "${toBengaliDigits(renumbered.size)}টি প্লটে ক্রমিক দাগ নম্বর বসানো হয়েছে",
        )
    }

    fun savePlotNumberState(
        st: MapDigitizeUiState,
        plotId: String,
        newNumber: String,
        clearReview: Boolean,
    ): MapDigitizeUiState {
        val updated = st.plots.map { p ->
            if (p.id == plotId) {
                p.copy(
                    plotNumber = newNumber.trim(),
                    needsReview = if (clearReview) false else p.needsReview,
                    reviewReasonBn = if (clearReview) "" else p.reviewReasonBn,
                )
            } else p
        }
        return st.copy(plots = updated, statusMessage = "দাগ নম্বর সংরক্ষণ হয়েছে")
    }
}
