package com.example.ui.autodag

import com.example.ui.common.AutoDagFileLoader
import android.net.Uri
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.viewModelScope
import com.example.model.toBengaliDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * File loading, PDF page switching, history persistence, tile scanning, and export helpers
 * extracted from [AutoDagViewModel] to keep each file concise and focused.
 */
internal fun AutoDagViewModel.loadFromUriImpl(uri: Uri) {
    viewModelScope.launch {
        uiStateMutable.update { it.copy(isLoading = true, errorMessage = null) }
        runCatching {
            withContext(Dispatchers.IO) {
                AutoDagFileLoader.loadFromUri(getApplication(), uri, 0)
            }
        }.onSuccess { loaded ->
            cancelTileScanInternal()
            hdTileControllerInternal.clear()
            clearUndoRedoStacksInternal()
            val baseTitle = loaded.displayName.substringBeforeLast('.').ifBlank { "নকশা" }
            val autoPdfScale = loaded.pdfPageWidthPt > 1f
            val computedPxPerChain = AutoDagScalePreset.computePxPerChain(
                uiStateMutable.value.scalePreset,
                loaded.pdfPageWidthPt,
                loaded.bitmap.width,
            )
            uiStateMutable.update {
                it.copy(
                    screenMode = AutoDagScreenMode.WORKSPACE,
                    sessionId = UUID.randomUUID().toString(),
                    sessionTitle = baseTitle,
                    mouzaName = baseTitle,
                    ownerName = "",
                    fileName = loaded.displayName,
                    cachedSourcePath = loaded.cachedFilePath,
                    sourceMimeType = loaded.mimeType,
                    sourceBitmap = loaded.bitmap,
                    filteredBitmap = loaded.bitmap,
                    hdTile = null,
                    isRenderingHdTile = false,
                    isPdfFile = loaded.isPdf,
                    pdfPageCount = loaded.pageCount,
                    pdfPageIndex = loaded.pageIndex,
                    pdfPageWidthPt = loaded.pdfPageWidthPt,
                    pdfPageHeightPt = loaded.pdfPageHeightPt,
                    isScaleAutoFromPdf = autoPdfScale,
                    pxPerChain = computedPxPerChain,
                    activeTool = AutoDagToolMode.AUTO_FILL,
                    filterPreset = AutoDagFilterPreset.NORMAL,
                    brightness = 0f,
                    contrast = 1.0f,
                    plots = emptyList(),
                    selectedPlotId = null,
                    isAddVertexMode = false,
                    isDeleteVertexMode = false,
                    isSplitMode = false,
                    splitFirstPoint = null,
                    isManualDiagonalMode = false,
                    manualDiagonalStartVertex = -1,
                    manualDrawPoints = emptyList(),
                    showPrintStudio = false,
                    printPreviewPdfPath = null,
                    printPreviewPageCount = 0,
                    nextPlotNumber = 101,
                    tapePoints = emptyList(),
                    scaleLinePoints = emptyList(),
                    pendingScaleLinePx = null,
                    pendingPageSwitchIndex = null,
                    canUndo = false,
                    canRedo = false,
                    isLoading = false,
                    isTileScanning = false,
                    scanProgress = 0f,
                    scanTileRectNorm = null,
                    showCompareSlider = false,
                    showHistorySheet = false,
                    showScaleSheet = true,
                    fitCameraVersion = it.fitCameraVersion + 1,
                    statusMessage = if (autoPdfScale)
                        "‘${loaded.displayName}’ লোড হয়েছে (আসল PDF স্কেল অটো-সেট)"
                    else "‘${loaded.displayName}’ লোড হয়েছে—প্রথমে স্কেল নিশ্চিত করুন",
                )
            }
        }.onFailure { err ->
            uiStateMutable.update {
                it.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "নকশা লোড করা যায়নি",
                )
            }
        }
    }
}

internal fun AutoDagViewModel.loadPageImpl(newPageIndex: Int, clearPlots: Boolean) {
    val state = uiStateMutable.value
    val path = state.cachedSourcePath
    if (path.isBlank() || newPageIndex == state.pdfPageIndex) return
    viewModelScope.launch {
        uiStateMutable.update { it.copy(isLoading = true) }
        runCatching {
            withContext(Dispatchers.IO) {
                AutoDagFileLoader.loadFromCachedFile(
                    getApplication(), File(path), state.fileName, state.sourceMimeType, newPageIndex
                )
            }
        }.onSuccess { loaded ->
            cancelTileScanInternal()
            hdTileControllerInternal.clear()
            val computed = if (loaded.pdfPageWidthPt > 1f) {
                AutoDagScalePreset.computePxPerChain(state.scalePreset, loaded.pdfPageWidthPt, loaded.bitmap.width)
            } else state.pxPerChain
            if (clearPlots) clearUndoRedoStacksInternal()
            uiStateMutable.update {
                it.copy(
                    sourceBitmap = loaded.bitmap,
                    filteredBitmap = loaded.bitmap,
                    hdTile = null,
                    isRenderingHdTile = false,
                    pdfPageIndex = loaded.pageIndex,
                    pdfPageCount = loaded.pageCount,
                    pdfPageWidthPt = loaded.pdfPageWidthPt,
                    pdfPageHeightPt = loaded.pdfPageHeightPt,
                    isScaleAutoFromPdf = loaded.pdfPageWidthPt > 1f,
                    pxPerChain = computed,
                    plots = if (clearPlots) emptyList() else it.plots,
                    selectedPlotId = if (clearPlots) null else it.selectedPlotId,
                    tapePoints = if (clearPlots) emptyList() else it.tapePoints,
                    manualDrawPoints = if (clearPlots) emptyList() else it.manualDrawPoints,
                    isAddVertexMode = false,
                    isDeleteVertexMode = false,
                    isSplitMode = false,
                    splitFirstPoint = null,
                    isManualDiagonalMode = false,
                    manualDiagonalStartVertex = -1,
                    scaleLinePoints = emptyList(),
                    pendingScaleLinePx = null,
                    isTileScanning = false,
                    scanProgress = 0f,
                    scanTileRectNorm = null,
                    showCompareSlider = false,
                    showPrintStudio = false,
                    printPreviewPdfPath = null,
                    printPreviewPageCount = 0,
                    canUndo = if (clearPlots) false else it.canUndo,
                    canRedo = if (clearPlots) false else it.canRedo,
                    isLoading = false,
                    fitCameraVersion = it.fitCameraVersion + 1,
                )
            }
            scheduleFilterApplyInternal(immediate = true)
        }.onFailure { err ->
            uiStateMutable.update { it.copy(isLoading = false, errorMessage = err.message) }
        }
    }
}

internal fun AutoDagViewModel.openHistoryEntryImpl(entry: AutoDagHistoryEntry) {
    val file = File(entry.sourceFilePath)
    if (!file.exists()) {
        uiStateMutable.update { it.copy(errorMessage = "সংরক্ষিত নকশা ফাইলটি পাওয়া যায়নি") }
        return
    }
    viewModelScope.launch {
        uiStateMutable.update { it.copy(isLoading = true, errorMessage = null) }
        runCatching {
            withContext(Dispatchers.IO) {
                val loaded = AutoDagFileLoader.loadFromCachedFile(
                    getApplication(), file, entry.sourceDisplayName, entry.sourceMimeType, entry.pdfPageIndex
                )
                val preset = AutoDagFilterPreset.fromId(entry.filterPresetId)
                val filtered = AutoDagImageFilter.applyFilter(loaded.bitmap, preset, entry.brightness, entry.contrast)
                Triple(loaded, preset, filtered)
            }
        }.onSuccess { (loaded, preset, filtered) ->
            cancelTileScanInternal()
            hdTileControllerInternal.clear()
            clearUndoRedoStacksInternal()
            val nextNum = (entry.plots.maxOfOrNull { it.number } ?: 100) + 1
            uiStateMutable.update {
                it.copy(
                    screenMode = AutoDagScreenMode.WORKSPACE,
                    sessionId = entry.id,
                    sessionTitle = entry.title,
                    mouzaName = entry.mouzaName,
                    ownerName = entry.ownerName,
                    fileName = loaded.displayName,
                    cachedSourcePath = loaded.cachedFilePath,
                    sourceMimeType = loaded.mimeType,
                    sourceBitmap = loaded.bitmap,
                    filteredBitmap = filtered,
                    hdTile = null,
                    isRenderingHdTile = false,
                    isPdfFile = loaded.isPdf,
                    pdfPageCount = loaded.pageCount,
                    pdfPageIndex = loaded.pageIndex,
                    pdfPageWidthPt = loaded.pdfPageWidthPt.takeIf { w -> w > 1f } ?: entry.pdfPageWidthPt,
                    pdfPageHeightPt = loaded.pdfPageHeightPt.takeIf { h -> h > 1f } ?: entry.pdfPageHeightPt,
                    isScaleAutoFromPdf = loaded.pdfPageWidthPt > 1f || entry.pdfPageWidthPt > 1f,
                    scalePreset = AutoDagScalePreset.fromInches(entry.scaleInchesPerMile),
                    pxPerChain = entry.pxPerChain.coerceAtLeast(8f),
                    borderThreshold = entry.borderThreshold.coerceIn(20, 235),
                    filterPreset = preset,
                    brightness = entry.brightness,
                    contrast = entry.contrast,
                    plots = entry.plots,
                    selectedPlotId = entry.plots.firstOrNull()?.id,
                    nextPlotNumber = nextNum,
                    isAddVertexMode = false,
                    isDeleteVertexMode = false,
                    isSplitMode = false,
                    splitFirstPoint = null,
                    isManualDiagonalMode = false,
                    manualDiagonalStartVertex = -1,
                    manualDrawPoints = emptyList(),
                    showPrintStudio = false,
                    printPreviewPdfPath = null,
                    printPreviewPageCount = 0,
                    isTileScanning = false,
                    scanProgress = 0f,
                    scanTileRectNorm = null,
                    showCompareSlider = false,
                    tapePoints = emptyList(),
                    scaleLinePoints = emptyList(),
                    pendingScaleLinePx = null,
                    canUndo = false,
                    canRedo = false,
                    isLoading = false,
                    showHistorySheet = false,
                    fitCameraVersion = it.fitCameraVersion + 1,
                    statusMessage = "‘${entry.title}’ হিস্ট্রি থেকে খোলা হয়েছে",
                )
            }
        }.onFailure { err ->
            uiStateMutable.update {
                it.copy(isLoading = false, errorMessage = err.message ?: "হিস্ট্রি খোলা যায়নি")
            }
        }
    }
}

internal fun AutoDagViewModel.deleteHistoryEntryImpl(entryId: String) {
    val activePath = uiStateMutable.value.cachedSourcePath
    viewModelScope.launch {
        val updated = withContext(Dispatchers.IO) {
            historyRepoInternal.delete(entryId, activeSourcePath = activePath)
        }
        uiStateMutable.update { it.copy(historyEntries = updated) }
    }
}

internal fun AutoDagViewModel.saveSessionToHistoryImpl(title: String, mouzaName: String, ownerName: String) {
    val state = uiStateMutable.value
    val entry = AutoDagHistoryEntry(
        id = state.sessionId,
        title = title.ifBlank { state.sessionTitle.ifBlank { "নকশা সেশন" } },
        mouzaName = mouzaName.trim(),
        ownerName = ownerName.trim(),
        sourceFilePath = state.cachedSourcePath,
        sourceDisplayName = state.fileName,
        sourceMimeType = state.sourceMimeType,
        pdfPageIndex = state.pdfPageIndex,
        pdfPageWidthPt = state.pdfPageWidthPt,
        pdfPageHeightPt = state.pdfPageHeightPt,
        timestampMillis = System.currentTimeMillis(),
        scaleInchesPerMile = state.scalePreset.inchesPerMile,
        pxPerChain = state.pxPerChain,
        borderThreshold = state.borderThreshold,
        filterPresetId = state.filterPreset.id,
        brightness = state.brightness,
        contrast = state.contrast,
        plotCount = state.plots.size,
        totalDecimal = state.totalDecimal,
        plots = state.plots,
    )
    viewModelScope.launch {
        val updated = withContext(Dispatchers.IO) { historyRepoInternal.upsert(entry) }
        uiStateMutable.update {
            it.copy(
                sessionTitle = entry.title,
                mouzaName = entry.mouzaName,
                ownerName = entry.ownerName,
                historyEntries = updated,
                showSaveDialog = false,
                statusMessage = "হিস্ট্রিতে ‘${entry.title}’ সংরক্ষিত হয়েছে",
            )
        }
    }
}

internal fun AutoDagViewModel.triggerExportPdfImpl() {
    val state = uiStateMutable.value
    if (state.isExportingPdf || state.sourceBitmap == null) return
    viewModelScope.launch {
        uiStateMutable.update {
            it.copy(
                isExportingPdf = true,
                showReportSheet = false,
                statusMessage = "উচ্চ রেজুলেশন PDF তৈরি হচ্ছে...",
            )
        }
        runCatching {
            AutoDagExportHelper.exportPdf(getApplication(), state)
        }.onSuccess { result ->
            uiStateMutable.update { it.copy(isExportingPdf = false, lastPdfExport = result) }
        }.onFailure { err ->
            uiStateMutable.update {
                it.copy(isExportingPdf = false, errorMessage = "PDF তৈরি করা যায়নি: ${err.message ?: ""}")
            }
        }
    }
}

internal fun AutoDagViewModel.triggerExportCsvImpl() {
    val state = uiStateMutable.value
    if (state.plots.isEmpty()) {
        uiStateMutable.update { it.copy(statusMessage = "CSV শেয়ার করতে অন্তত ১টি দাগ চিহ্নিত করুন") }
        return
    }
    viewModelScope.launch {
        runCatching {
            AutoDagExportHelper.shareCsv(getApplication(), state)
        }.onFailure { err ->
            uiStateMutable.update { it.copy(errorMessage = "CSV তৈরি করা যায়নি: ${err.message ?: ""}") }
        }
    }
}

internal fun AutoDagViewModel.startOverlappingTileScanImpl() {
    val state = uiStateMutable.value
    val bmp = state.filteredBitmap ?: state.sourceBitmap ?: return
    if (state.isTileScanning) {
        cancelTileScanInternal()
        uiStateMutable.update {
            it.copy(
                isTileScanning = false,
                scanProgress = 0f,
                scanTileRectNorm = null,
                statusMessage = "স্মার্ট টাইল স্ক্যান বাতিল করা হয়েছে",
            )
        }
        return
    }
    val thresh = state.borderThreshold
    val isNight = state.filterPreset == AutoDagFilterPreset.NIGHT
    val sealGaps = state.displaySettings.sealSmallGaps

    cancelTileScanInternal()
    val job = viewModelScope.launch {
        uiStateMutable.update {
            it.copy(
                isTileScanning = true,
                scanProgress = 0f,
                scanCompletedTiles = 0,
                scanTotalTiles = 0,
                scanTileRectNorm = null,
                scanStageLabelBn = "নকশা প্রস্তুত হচ্ছে...",
            )
        }
        try {
            val result = AutoDagAdaptiveTileScanner.scanSheet(
                bitmap = bmp,
                threshold = thresh,
                isInverted = isNight,
                onProgress = { p ->
                    uiStateMutable.update { cur ->
                        cur.copy(
                            scanProgress = p.progress,
                            scanCompletedTiles = p.completedTiles,
                            scanTotalTiles = p.totalTiles,
                            scanTileRectNorm = p.tileRectNorm,
                            scanStageLabelBn = p.stageLabelBn,
                        )
                    }
                },
            )

            if (result != null) {
                AutoDagFloodFillEngine.installTiledScanResult(result, sealGaps)
                uiStateMutable.update {
                    it.copy(
                        isTileScanning = false,
                        scanProgress = 1f,
                        scanTileRectNorm = null,
                        scanStageLabelBn = "স্ক্যান সম্পন্ন!",
                        statusMessage = "স্মার্ট টাইল স্ক্যান সম্পন্ন (${toBengaliDigits(result.tileCount)}টি ওভারল্যাপিং ভাগ) — এখন দাগের ভেতরে ট্যাপ করুন",
                    )
                }
            } else {
                uiStateMutable.update {
                    it.copy(
                        isTileScanning = false,
                        scanProgress = 0f,
                        scanTileRectNorm = null,
                        errorMessage = "টাইল স্ক্যান সম্পন্ন করা যায়নি",
                    )
                }
            }
        } catch (_: CancellationException) {
            uiStateMutable.update {
                it.copy(
                    isTileScanning = false,
                    scanProgress = 0f,
                    scanTileRectNorm = null,
                    statusMessage = "স্মার্ট টাইল স্ক্যান বাতিল করা হয়েছে",
                )
            }
        } catch (_: Exception) {
            uiStateMutable.update {
                it.copy(
                    isTileScanning = false,
                    scanProgress = 0f,
                    scanTileRectNorm = null,
                    errorMessage = "টাইল স্ক্যান সম্পন্ন করা যায়নি",
                )
            }
        }
    }
    setTileScanJobInternal(job)
}
