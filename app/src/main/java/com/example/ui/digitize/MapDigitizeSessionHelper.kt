package com.example.ui.digitize

import android.content.Context
import android.graphics.RectF
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import com.example.ui.common.AutoDagFileLoader
import kotlin.math.hypot

/**
 * Helper keeping MapDigitizeViewModel concise (<= 800 lines):
 * handles history entry mapping, CAD annotation tap state, and export dispatch.
 */
internal object MapDigitizeSessionHelper {

    fun buildHistoryEntry(st: MapDigitizeUiState): DigitizeHistoryEntry = DigitizeHistoryEntry(
        id = st.sessionId,
        fileName = st.fileName,
        cachedSourcePath = st.cachedSourcePath,
        sourceMimeType = st.sourceMimeType,
        isPdf = st.isPdfFile,
        pdfPageIndex = st.pdfPageIndex,
        pdfPageCount = st.pdfPageCount,
        pdfPageWidthPt = st.pdfPageWidthPt,
        pdfPageHeightPt = st.pdfPageHeightPt,
        scalePresetId = st.scalePreset.id,
        rfDenominator = st.rfDenominator,
        pxPerFoot = st.pxPerFoot,
        timestampMillis = System.currentTimeMillis(),
        plotCount = st.plots.size,
        totalDecimal = st.totalDecimal,
        plots = st.plots,
        annotations = st.annotations,
        roiLeft = st.activeRoiNorm?.left,
        roiTop = st.activeRoiNorm?.top,
        roiRight = st.activeRoiNorm?.right,
        roiBottom = st.activeRoiNorm?.bottom,
    )

    fun applyHistoryEntry(
        current: MapDigitizeUiState,
        entry: DigitizeHistoryEntry,
        loaded: AutoDagFileLoader.LoadedSheet,
    ): MapDigitizeUiState {
        val preset = DigitizeScalePreset.entries.firstOrNull { it.id == entry.scalePresetId }
            ?: DigitizeScalePreset.CUSTOM
        val restoredRoi = if (
            entry.roiLeft != null && entry.roiTop != null &&
            entry.roiRight != null && entry.roiBottom != null &&
            entry.roiRight > entry.roiLeft + 0.05f && entry.roiBottom > entry.roiTop + 0.05f
        ) {
            RectF(entry.roiLeft, entry.roiTop, entry.roiRight, entry.roiBottom)
        } else null
        return current.copy(
            sessionId = entry.id,
            fileName = entry.fileName,
            cachedSourcePath = entry.cachedSourcePath,
            sourceMimeType = entry.sourceMimeType,
            isPdfFile = loaded.isPdf,
            pdfPageCount = loaded.pageCount,
            pdfPageIndex = loaded.pageIndex,
            pdfPageWidthPt = loaded.pdfPageWidthPt,
            pdfPageHeightPt = loaded.pdfPageHeightPt,
            sourceBitmap = loaded.bitmap,
            activeThumbnailBitmap = null,
            isLoadingFile = false,
            plots = entry.plots,
            selectedPlotId = null,
            multiSelectedIds = emptySet(),
            activeEditMode = false,
            activeEditTool = DigitizeEditTool.SELECT,
            showCompareSlider = false,
            annotations = entry.annotations,
            pendingAnnotationStart = null,
            pendingTextPoint = null,
            scalePreset = preset,
            rfDenominator = entry.rfDenominator,
            pxPerFoot = entry.pxPerFoot,
            scaleBannerDismissed = true,
            hasUnsavedChanges = false,
            canUndo = false,
            canRedo = false,
            activeRoiNorm = restoredRoi,
            suggestedRoiNorm = restoredRoi,
            fitCameraVersion = current.fitCameraVersion + 1,
            statusMessage = "সংরক্ষিত সেশন খোলা হয়েছে (${toBengaliDigits(entry.plots.size)}টি প্লট)",
        )
    }

    fun resolveExportTargets(
        st: MapDigitizeUiState,
        overridePlots: List<DigitizePlot>?,
    ): List<DigitizePlot> = overridePlots ?: when {
        st.exportScope == DigitizeExportScope.SELECTED_PLOTS && st.multiSelectedIds.isNotEmpty() ->
            st.plots.filter { it.id in st.multiSelectedIds }
        st.exportScope == DigitizeExportScope.SELECTED_PLOTS && st.selectedPlot != null ->
            listOfNotNull(st.selectedPlot)
        else -> st.plots
    }

    fun handleAnnotationTap(
        st: MapDigitizeUiState,
        tap: PointFData,
        onBeforeMutate: () -> Unit,
    ): MapDigitizeUiState? {
        if (!st.activeEditMode) return null
        return when (st.activeEditTool) {
            DigitizeEditTool.DRAW_LINE, DigitizeEditTool.DRAW_CIRCLE -> {
                val start = st.pendingAnnotationStart
                if (start == null) {
                    val prompt = if (st.activeEditTool == DigitizeEditTool.DRAW_LINE) {
                        "লাইনের শেষ প্রান্তে ট্যাপ করুন"
                    } else {
                        "বৃত্তের ব্যাসার্ধের বিন্দুতে ট্যাপ করুন"
                    }
                    st.copy(pendingAnnotationStart = tap, statusMessage = prompt)
                } else {
                    val dist = hypot(tap.x - start.x, tap.y - start.y)
                    if (dist < 2f) return st.copy(pendingAnnotationStart = null)
                    onBeforeMutate()
                    val type = if (st.activeEditTool == DigitizeEditTool.DRAW_LINE) {
                        DigitizeAnnotationType.LINE
                    } else {
                        DigitizeAnnotationType.CIRCLE
                    }
                    val ann = DigitizeAnnotation(
                        type = type,
                        p1 = start,
                        p2 = tap,
                        colorArgb = if (type == DigitizeAnnotationType.LINE) 0xFF38BDF8.toInt() else 0xFFF472B6.toInt(),
                    )
                    val doneMsg = if (type == DigitizeAnnotationType.LINE) "লাইন যোগ হয়েছে" else "বৃত্ত যোগ হয়েছে"
                    st.copy(
                        annotations = st.annotations + ann,
                        pendingAnnotationStart = null,
                        statusMessage = doneMsg,
                    )
                }
            }
            DigitizeEditTool.ADD_TEXT -> st.copy(pendingTextPoint = tap)
            else -> null
        }
    }

    suspend fun performExport(
        context: Context,
        st: MapDigitizeUiState,
        format: String,
        targetPlots: List<DigitizePlot>,
        overridePrintSettings: DigitizePrintSettings?,
    ): DigitizeExportFeedback {
        val printSettings = overridePrintSettings ?: st.printSettings.copy(
            paper = st.exportPaper,
            showAreaLabel = st.exportIncludeArea,
        )
        return when (format) {
            "dxf" -> MapDigitizeExportHelper.exportDxf(
                context, st.fileName, targetPlots, st.feetPerPx, st.exportIncludeArea, st.annotations,
                rfDenominator = st.rfDenominator, scaleSource = st.scaleSource,
            )
            "dxf_points" -> MapDigitizeExportHelper.exportPointOnlyDxf(
                context, st.fileName, targetPlots, st.feetPerPx,
                rfDenominator = st.rfDenominator, scaleSource = st.scaleSource,
            )
            "svg" -> MapDigitizeExportHelper.exportSvg(
                context, st.fileName, targetPlots, st.feetPerPx, st.display.theme, st.exportIncludeArea, st.annotations,
            )
            "png" -> MapDigitizeExportHelper.exportPng(
                context, st.fileName, targetPlots, st.feetPerPx, st.display.theme, st.exportIncludeArea, st.annotations,
            )
            "png_transparent" -> MapDigitizeExportHelper.exportTransparentPng(
                context, st.fileName, targetPlots, st.feetPerPx, st.display.theme, st.exportIncludeArea, st.annotations,
            )
            "jpg" -> MapDigitizeExportHelper.exportJpg(
                context, st.fileName, targetPlots, st.feetPerPx, st.display.theme, st.exportIncludeArea, st.annotations,
            )
            "kmz" -> MapDigitizeExportHelper.exportKmz(
                context, st.fileName, targetPlots, st.feetPerPx,
                rfDenominator = st.rfDenominator, scaleSource = st.scaleSource,
            )
            "csv" -> MapDigitizeExportHelper.exportCsv(
                context, st.fileName, targetPlots, st.feetPerPx,
                rfDenominator = st.rfDenominator, scaleSource = st.scaleSource,
            )
            else -> MapDigitizeExportHelper.exportPdf(
                context = context,
                fileName = st.fileName,
                scaleLabelBn = st.scaleDisplayLabelBn,
                plots = targetPlots,
                feetPerPx = st.feetPerPx,
                printSettings = printSettings,
                annotations = st.annotations,
            )
        }
    }

    fun formatAnnotationCountMsg(count: Int): String =
        "${toBengaliDigits(count)}টি নোট/চিহ্ন মুছে ফেলা হয়েছে"
}
