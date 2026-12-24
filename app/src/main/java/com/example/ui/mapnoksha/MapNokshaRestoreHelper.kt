package com.example.ui.mapnoksha

import com.example.ui.common.DEFAULT_PLOT_COLORS
import com.example.ui.common.MapWorkspaceMode
import com.example.ui.common.MeasuredPlot
import android.app.Application
import android.net.Uri
import com.example.model.toBengaliDigits
import com.example.processing.MapImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Heavy history restoration and sheet-loading pipelines extracted from [MapNokshaViewModel]
 * to keep ViewModel methods short and easy to audit.
 */
internal object MapNokshaRestoreHelper {

    data class RestoredHistoryResult(
        val statePatch: (MapNokshaUiState) -> MapNokshaUiState,
        val refLum: Float,
    )

    suspend fun loadHistoryEntry(
        context: Application,
        entry: MapNokshaHistoryEntry,
        cleanOuterBorder: Boolean,
    ): RestoredHistoryResult {
        val loaded = withContext(Dispatchers.IO) {
            MapImageProcessor.loadFromUri(context, Uri.parse(entry.sheetUri!!), slotNumber = 99, cacheKey = entry.id.take(12))
        }
        val scaledSource = withContext(Dispatchers.Default) {
            MapNokshaTileHelper.downscaleIfNeeded(loaded.bitmap, maxDim = 2200)
        }
        val inkStyle = NokshaInkStyle.fromId(entry.colorId)
        val display = withContext(Dispatchers.Default) {
            MapNokshaTileHelper.buildDisplayBitmap(
                source = scaledSource,
                style = inkStyle,
                refLum = loaded.referencePaperLum,
                cleanBorder = cleanOuterBorder,
            )
        }
        val restoredExtras = MapNokshaHistoryHelper.loadExtraLayersFromEntry(context, entry, cleanOuterBorder)
        val restoredMode = runCatching { MapNokshaMode.valueOf(entry.modeName) }.getOrDefault(MapNokshaMode.TWO_POINT)
        val restoredPlots = entry.plots.ifEmpty {
            listOf(MeasuredPlot(id = "plot_1", label = "দাগ ১", colorArgb = DEFAULT_PLOT_COLORS.first()))
        }
        return RestoredHistoryResult(
            refLum = loaded.referencePaperLum,
            statePatch = {
                it.copy(
                    sessionId = entry.id,
                    sheetFileName = entry.title,
                    sheetUriString = entry.sheetUri,
                    isSampleSheet = entry.isSample,
                    mode = restoredMode,
                    sheetInkStyle = inkStyle,
                    sourceBitmap = scaledSource,
                    displayBitmap = display,
                    cachedPdfPath = loaded.cachedPdfPath,
                    pdfPageWidthPt = loaded.pdfPageWidthPt,
                    pdfPageHeightPt = loaded.pdfPageHeightPt,
                    referencePaperLum = loaded.referencePaperLum,
                    sheetHdTile = null,
                    mapHdTile = null,
                    mapBlendRatio = entry.mapBlendRatio,
                    sheetPoints = entry.sheetPoints,
                    mapPoints = entry.mapPoints,
                    overlayAdjustment = OverlayAdjustment(
                        offsetEastMeters = entry.adjustOffsetEastM,
                        offsetNorthMeters = entry.adjustOffsetNorthM,
                        rotationDeg = entry.adjustRotationDeg,
                        scaleFactor = entry.adjustScaleFactor.coerceIn(0.75f, 1.30f),
                    ),
                    activeLayerTag = entry.activeLayerTag,
                    isActiveLayerLocked = entry.isActiveLayerLocked,
                    activeSheetScale = entry.activeSheetScale,
                    canUndoAdjust = false,
                    showAdjustPanel = false,
                    extraSheets = restoredExtras,
                    isAddingExtraSheet = false,
                    plots = restoredPlots,
                    activePlotIndex = 0,
                    tapePoints = emptyList(),
                    canUndoMeasure = false,
                    canRedoMeasure = false,
                    step = MapNokshaStep.MAP,
                    workspaceMode = MapWorkspaceMode.OVERLAY,
                    isOverlayVisible = true,
                    isLoading = false,
                    fitToOverlayVersion = it.fitToOverlayVersion + 1,
                    statusMessage = "‘${entry.title}’ (${toBengaliDigits(restoredExtras.size + 1)} লেয়ার) হিস্ট্রি থেকে খোলা হয়েছে",
                )
            },
        )
    }

    fun newPlot(nextNumber: Int): MeasuredPlot = MeasuredPlot(
        id = "plot_${UUID.randomUUID().toString().take(6)}",
        label = "দাগ ${toBengaliDigits(nextNumber)}",
        colorArgb = DEFAULT_PLOT_COLORS[(nextNumber - 1) % DEFAULT_PLOT_COLORS.size],
    )
}
