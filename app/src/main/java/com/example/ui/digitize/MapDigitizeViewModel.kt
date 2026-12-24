package com.example.ui.digitize

import android.app.Application
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import com.example.ui.common.AutoDagFileLoader
import com.example.ui.common.MeasuredPlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MapDigitizeViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MapDigitizeUiState())
    val uiState: StateFlow<MapDigitizeUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<DigitizeSnapshot>()
    private val redoStack = ArrayDeque<DigitizeSnapshot>()
    private var scanJob: Job? = null
    private var thumbJob: Job? = null
    private var activeLinkedVertices: List<Pair<String, Int>> = emptyList()
    private val hdTileController = MapDigitizeHdTileController(application, viewModelScope, _uiState)

    init {
        val ctx = getApplication<Application>()
        val savedPrint = MapDigitizeHistoryRepository.loadPrintSettings(ctx)
        _uiState.update {
            it.copy(
                historyEntries = MapDigitizeHistoryRepository.loadEntries(ctx),
                printSettings = savedPrint,
                exportPaper = savedPrint.paper,
                exportIncludeArea = savedPrint.showAreaLabel,
            )
        }
    }

    fun saveCurrentSession(showToast: Boolean = true) {
        val st = _uiState.value
        if (st.cachedSourcePath.isBlank() || st.plots.isEmpty()) return
        val entry = MapDigitizeSessionHelper.buildHistoryEntry(st)
        _uiState.update { it.copy(hasUnsavedChanges = false) }
        viewModelScope.launch(Dispatchers.IO) {
            val updated = MapDigitizeHistoryRepository.saveEntry(getApplication(), entry)
            _uiState.update {
                it.copy(
                    historyEntries = updated,
                    statusMessage = if (showToast) "সেশনটি অফলাইনে সংরক্ষণ হয়েছে" else it.statusMessage,
                )
            }
        }
    }

    /** Persists dirty edits silently (e.g., before leaving screen or switching PDF page). */
    fun flushUnsavedSession() {
        val st = _uiState.value
        if (st.hasUnsavedChanges && st.cachedSourcePath.isNotBlank() && st.plots.isNotEmpty()) {
            saveCurrentSession(showToast = false)
        }
    }

    fun openHistoryEntry(entry: DigitizeHistoryEntry) {
        cancelScan()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFile = true, errorMessage = null) }
            try {
                val loaded = withContext(Dispatchers.IO) {
                    AutoDagFileLoader.loadFromCachedFile(
                        context = getApplication(),
                        file = File(entry.cachedSourcePath),
                        displayName = entry.fileName,
                        mimeType = entry.sourceMimeType,
                        pageIndex = entry.pdfPageIndex,
                    )
                }
                hdTileController.clear()
                undoStack.clear()
                redoStack.clear()
                _uiState.update {
                    MapDigitizeSessionHelper.applyHistoryEntry(it, entry, loaded).copy(
                        showHistorySheet = false,
                        showRoiSelector = false,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isLoadingFile = false, errorMessage = t.message ?: "সংরক্ষিত নকশা ফাইলটি পাওয়া যায়নি")
                }
            }
        }
    }

    fun deleteHistoryEntry(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val removedPath = _uiState.value.historyEntries.firstOrNull { it.id == id }?.cachedSourcePath.orEmpty()
            val updated = MapDigitizeHistoryRepository.deleteEntry(ctx, id)
            val remainingPaths = updated.map { it.cachedSourcePath }.toSet()
            MapDigitizeStorageHelper.cleanupOrphanFile(ctx, removedPath, remainingPaths, _uiState.value.cachedSourcePath)
            _uiState.update { it.copy(historyEntries = updated) }
        }
    }

    fun clearTransientMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun dismissExportFeedback() {
        _uiState.update { it.copy(lastExport = null) }
    }

    fun loadFromUri(uri: Uri) {
        flushUnsavedSession()
        cancelScan()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingFile = true,
                    errorMessage = null,
                    statusMessage = null,
                )
            }
            try {
                val loaded = withContext(Dispatchers.IO) {
                    MapDigitizeStorageHelper.copyAndLoadFromUri(getApplication(), uri, pageIndex = 0)
                }
                applyLoadedSheet(loaded, autoStartScan = true)
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoadingFile = false,
                        errorMessage = t.message ?: "নকশা ফাইলটি খোলা যায়নি",
                    )
                }
            }
        }
    }

    fun switchPdfPage(pageIndex: Int) {
        val st = _uiState.value
        if (!st.isPdfFile || st.cachedSourcePath.isBlank()) return
        val safeIdx = pageIndex.coerceIn(0, (st.pdfPageCount - 1).coerceAtLeast(0))
        if (safeIdx == st.pdfPageIndex) return
        flushUnsavedSession()
        cancelScan()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFile = true, errorMessage = null) }
            try {
                val loaded = withContext(Dispatchers.IO) {
                    AutoDagFileLoader.loadFromCachedFile(
                        context = getApplication(),
                        file = File(st.cachedSourcePath),
                        displayName = st.fileName,
                        mimeType = st.sourceMimeType,
                        pageIndex = safeIdx,
                    )
                }
                applyLoadedSheet(loaded, autoStartScan = true)
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isLoadingFile = false, errorMessage = t.message ?: "পৃষ্ঠাটি খোলা যায়নি")
                }
            }
        }
    }

    private fun applyLoadedSheet(loaded: AutoDagFileLoader.LoadedSheet, autoStartScan: Boolean) {
        hdTileController.clear()
        _uiState.value.debugMask?.bitmap?.takeIf { !it.isRecycled }?.recycle()
        undoStack.clear()
        redoStack.clear()

        val initialPreset = DigitizeScalePreset.INCH_16
        val pxPerFoot = DigitizeScalePreset.computePxPerFoot(
            rfDenominator = initialPreset.rfDenominator,
            pdfPageWidthPt = loaded.pdfPageWidthPt,
            renderedWidthPx = loaded.bitmap.width,
        )

        _uiState.update {
            it.copy(
                sessionId = java.util.UUID.randomUUID().toString(),
                fileName = loaded.displayName,
                cachedSourcePath = loaded.cachedFilePath,
                sourceMimeType = loaded.mimeType,
                isPdfFile = loaded.isPdf,
                pdfPageCount = loaded.pageCount,
                pdfPageIndex = loaded.pageIndex,
                pdfPageWidthPt = loaded.pdfPageWidthPt,
                pdfPageHeightPt = loaded.pdfPageHeightPt,
                sourceBitmap = loaded.bitmap,
                debugMask = null,
                showDebugMask = false,
                activeThumbnailBitmap = null,
                isLoadingFile = false,
                plots = emptyList(),
                selectedPlotId = null,
                multiSelectedIds = emptySet(),
                activeEditMode = false,
                activeEditTool = DigitizeEditTool.SELECT,
                scalePreset = initialPreset,
                rfDenominator = initialPreset.rfDenominator,
                pxPerFoot = pxPerFoot,
                scaleSource = if (loaded.pdfPageWidthPt > 1f) {
                    DigitizeScaleSource.PDF_VECTOR
                } else {
                    DigitizeScaleSource.DEFAULT_FALLBACK
                },
                scaleBannerDismissed = false,
                scaleLinePoints = emptyList(),
                pendingScaleLinePx = null,
                showCompareSlider = false,
                annotations = emptyList(),
                pendingAnnotationStart = null,
                pendingTextPoint = null,
                hasUnsavedChanges = false,
                canUndo = false,
                canRedo = false,
                showHistorySheet = false,
                fitCameraVersion = it.fitCameraVersion + 1,
            )
        }

        if (autoStartScan) {
            viewModelScope.launch {
                val suggested = MapDigitizeTileScanEngine.estimateInitialRoi(loaded.bitmap)
                _uiState.update {
                    it.copy(
                        suggestedRoiNorm = suggested,
                        activeRoiNorm = null,
                        showRoiSelector = true,
                    )
                }
            }
        }
    }

    fun openRoiSelector() {
        val st = _uiState.value
        val bmp = st.sourceBitmap ?: return
        if (st.suggestedRoiNorm != null || st.activeRoiNorm != null) {
            _uiState.update { it.copy(showRoiSelector = true) }
        } else {
            viewModelScope.launch {
                val suggested = MapDigitizeTileScanEngine.estimateInitialRoi(bmp)
                _uiState.update { it.copy(suggestedRoiNorm = suggested, showRoiSelector = true) }
            }
        }
    }

    fun dismissRoiSelector() {
        _uiState.update { it.copy(showRoiSelector = false) }
    }

    fun scanWithRoi(roi: RectF) {
        _uiState.update { it.copy(activeRoiNorm = roi, suggestedRoiNorm = roi, showRoiSelector = false) }
        startWholeSheetScan(overrideRoi = roi)
    }

    fun scanFullSheet() {
        _uiState.update { it.copy(activeRoiNorm = null, showRoiSelector = false) }
        startWholeSheetScan(overrideRoi = null, forceFull = true)
    }

    fun startWholeSheetScan(overrideRoi: RectF? = null, forceFull: Boolean = false) {
        val st = _uiState.value
        val bmp = st.sourceBitmap ?: return
        val roiToUse = if (forceFull) null else (overrideRoi ?: st.activeRoiNorm)
        cancelScan()
        scanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanning = true,
                    showRoiSelector = false,
                    scanStageLabelBn = "কাগজ পরিষ্কার ও কালি বিশ্লেষণ...",
                    scanProgress = 0f,
                    scanCompletedTiles = 0,
                    scanTotalTiles = 0,
                    scanFoundPlots = 0,
                    scanTileRectNorm = null,
                    showCompareSlider = false,
                    errorMessage = null,
                )
            }
            try {
                val sourceRef = MapDigitizeActionHelper.buildSourceRef(st, bmp)
                val result = MapDigitizeVectorEngine.digitizeWholeSheet(
                    bitmap = bmp,
                    borderThreshold = st.display.borderThreshold,
                    sealGapsPasses = st.display.sealGapsStrength,
                    simplifyStrength = st.display.simplifyStrength,
                    roiRectNorm = roiToUse,
                    sourceRef = sourceRef,
                ) { p ->
                    _uiState.update {
                        it.copy(
                            scanStageLabelBn = p.stageLabelBn,
                            scanProgress = p.progress,
                            scanCompletedTiles = p.completedTiles,
                            scanTotalTiles = p.totalTiles,
                            scanFoundPlots = p.foundPlotCount,
                            scanTileRectNorm = p.tileRectNorm,
                        )
                    }
                }
                undoStack.clear()
                redoStack.clear()
                _uiState.value.debugMask?.bitmap?.takeIf { !it.isRecycled && it !== result.debugMask?.bitmap }?.recycle()
                _uiState.update {
                    val dbg = result.debugMask
                    val summary = MapDigitizeScanBoostHelper.formatCleanScanSummary(
                        plotCount = result.plots.size,
                        recoveredBlobCount = result.recoveredBlobCount,
                        reviewCount = result.flaggedCount,
                    )
                    it.copy(
                        isScanning = false,
                        scanTileRectNorm = null,
                        scanProgress = 1f,
                        plots = result.plots,
                        debugMask = dbg,
                        showDebugMask = false,
                        selectedPlotId = null,
                        multiSelectedIds = emptySet(),
                        canUndo = false,
                        canRedo = false,
                        statusMessage = summary,
                        fitCameraVersion = it.fitCameraVersion + 1,
                    )
                }
                if (result.plots.isNotEmpty()) saveCurrentSession(showToast = false)
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        scanTileRectNorm = null,
                        errorMessage = if (t is kotlinx.coroutines.CancellationException) null else (t.message ?: "স্ক্যান ব্যর্থ হয়েছে"),
                    )
                }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update {
            if (it.isScanning) it.copy(isScanning = false, scanTileRectNorm = null, statusMessage = "স্ক্যান বাতিল করা হয়েছে")
            else it
        }
    }

    // ---- Scale & Calibration ----
    fun dismissScaleBanner() = _uiState.update { it.copy(scaleBannerDismissed = true) }
    fun setShowScaleSheet(show: Boolean) = _uiState.update { it.copy(showScaleSheet = show) }

    fun applyScalePreset(preset: DigitizeScalePreset, customRf: Int? = null, customDpi: Int = 0) {
        _uiState.update { MapDigitizeActionHelper.applyScalePresetState(it, preset, customRf, customDpi) }
    }

    fun startScaleLineMode() {
        _uiState.update {
            it.copy(
                showScaleSheet = false,
                activeEditMode = true,
                activeEditTool = DigitizeEditTool.SCALE_LINE,
                scaleLinePoints = emptyList(),
                pendingScaleLinePx = null,
                statusMessage = "নকশার স্কেল দাগের ২ প্রান্তে ট্যাপ করুন",
            )
        }
    }

    fun applyScaleLineCalibration(distanceValue: Float, unit: DigitizeCalibrationUnit = DigitizeCalibrationUnit.FEET) {
        val updated = MapDigitizeActionHelper.applyScaleLineCalibrationState(_uiState.value, distanceValue, unit) ?: return
        _uiState.update { updated }
    }

    fun clearPendingScaleLine() {
        _uiState.update { it.copy(scaleLinePoints = emptyList(), pendingScaleLinePx = null) }
    }

    // ---- Display & Compare ----
    fun toggleRawScan() = _uiState.update { it.copy(display = it.display.copy(showRawScan = !it.display.showRawScan)) }
    fun toggleDebugMask() = _uiState.update { st ->
        if (st.debugMask == null) st else st.copy(showDebugMask = !st.showDebugMask)
    }
    fun togglePlotNumbers() = _uiState.update { it.copy(display = it.display.copy(showPlotNumbers = !it.display.showPlotNumbers)) }
    fun toggleAreaDecimal() = _uiState.update { it.copy(display = it.display.copy(showAreaDecimal = !it.display.showAreaDecimal)) }
    fun toggleEdgeLengths() = _uiState.update { it.copy(display = it.display.copy(showEdgeLengths = !it.display.showEdgeLengths)) }
    fun setShowDisplaySheet(show: Boolean) = _uiState.update { it.copy(showDisplaySheet = show) }
    fun updateDisplaySettings(settings: DigitizeDisplaySettings) = _uiState.update { it.copy(display = settings) }

    fun toggleCompareSlider() {
        _uiState.update {
            it.copy(
                showCompareSlider = !it.showCompareSlider,
                compareSplitFraction = 0.5f,
            )
        }
    }

    fun setCompareSplitFraction(fraction: Float) {
        _uiState.update { it.copy(compareSplitFraction = fraction.coerceIn(0.08f, 0.92f)) }
    }

    // ---- Edit Mode, Selection & Geometry ----
    fun toggleEditMode() {
        _uiState.update {
            val next = !it.activeEditMode
            it.copy(
                activeEditMode = next,
                activeEditTool = DigitizeEditTool.SELECT,
                selectedVertexIdx = -1,
                multiSelectedIds = if (next) it.multiSelectedIds else emptySet(),
                pendingAnnotationStart = null,
                pendingTextPoint = null,
                scaleLinePoints = emptyList(),
                pendingScaleLinePx = null,
                showCompareSlider = false,
            )
        }
    }

    fun updateHdTile(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredScreenW: Float,
        desiredScreenH: Float,
        zoomRatioToFit: Float,
    ) = hdTileController.scheduleUpdate(baseLeft, baseTop, baseRight, baseBottom, desiredScreenW, desiredScreenH, zoomRatioToFit)

    fun setEditTool(tool: DigitizeEditTool) {
        _uiState.update {
            it.copy(
                activeEditTool = tool,
                selectedVertexIdx = if (tool == DigitizeEditTool.MOVE_POINT) it.selectedVertexIdx else -1,
                pendingAnnotationStart = null,
                pendingTextPoint = null,
                scaleLinePoints = if (tool == DigitizeEditTool.SCALE_LINE) it.scaleLinePoints else emptyList(),
                pendingScaleLinePx = if (tool == DigitizeEditTool.SCALE_LINE) it.pendingScaleLinePx else null,
            )
        }
    }

    fun toggleSnapEnabled() {
        _uiState.update {
            val next = !it.snapEnabled
            it.copy(
                snapEnabled = next,
                statusMessage = if (next) "অটো-স্ন্যাপ চালু হয়েছে (পাশের কোণায় বসবে)" else "অটো-স্ন্যাপ বন্ধ (যেকোনো জায়গায় বসানো যাবে)",
            )
        }
    }

    fun addTextAnnotation(rawText: String) {
        val text = rawText.trim().take(48)
        val pt = _uiState.value.pendingTextPoint ?: return
        if (text.isEmpty()) { _uiState.update { it.copy(pendingTextPoint = null) }; return }
        pushUndo()
        val ann = DigitizeAnnotation(type = DigitizeAnnotationType.TEXT, p1 = pt, text = text, colorArgb = 0xFFFDE047.toInt())
        _uiState.update { it.copy(annotations = it.annotations + ann, pendingTextPoint = null, statusMessage = "নোট যোগ হয়েছে") }
    }

    fun clearPendingTextPoint() = _uiState.update { it.copy(pendingTextPoint = null) }
    fun clearAllAnnotations() {
        val count = _uiState.value.annotations.size
        if (count == 0) return
        pushUndo()
        _uiState.update {
            it.copy(annotations = emptyList(), pendingAnnotationStart = null, statusMessage = MapDigitizeSessionHelper.formatAnnotationCountMsg(count))
        }
    }

    fun handleCanvasTap(imgX: Float, imgY: Float, hitRadiusImgPx: Float = 28f) {
        when (val outcome = MapDigitizeActionHelper.resolveCanvasTap(_uiState.value, imgX, imgY, hitRadiusImgPx, ::pushUndo)) {
            is MapDigitizeActionHelper.TapOutcome.UpdateState -> _uiState.update { outcome.state }
            is MapDigitizeActionHelper.TapOutcome.ReplacePlot -> {
                replacePlot(outcome.updatedPlot)
                _uiState.update { it.copy(selectedPlotId = outcome.selectedPlotId, statusMessage = outcome.statusMessage) }
            }
            is MapDigitizeActionHelper.TapOutcome.SelectPlot -> {
                _uiState.update { outcome.state }
                loadPlotThumbnail(outcome.plotToLoadThumb)
            }
            MapDigitizeActionHelper.TapOutcome.NoOp -> Unit
        }
    }

    fun beginVertexDrag() {
        pushUndo()
        val st = _uiState.value
        val pid = st.selectedPlotId
        val vIdx = st.selectedVertexIdx
        activeLinkedVertices = if (st.snapEnabled && pid != null && vIdx >= 0) {
            MapDigitizeGeometryHelper.findLinkedSharedVertices(st.plots, pid, vIdx, tolerancePx = 4.5f)
        } else {
            emptyList()
        }
    }

    fun selectVertex(plotId: String, vertexIndex: Int) {
        activeLinkedVertices = emptyList()
        _uiState.update { it.copy(selectedPlotId = plotId, selectedVertexIdx = vertexIndex) }
    }

    fun deleteSelectedVertex() {
        val st = _uiState.value
        val plot = st.selectedPlot ?: return
        val idx = st.selectedVertexIdx
        if (idx !in plot.points.indices || plot.points.size <= 3) {
            _uiState.update { it.copy(statusMessage = "প্লটে কমপক্ষে ৩টি কোণা থাকতে হবে") }
            return
        }
        pushUndo()
        val updatedPts = plot.points.toMutableList().apply { removeAt(idx) }
        replacePlot(plot.copy(points = updatedPts))
        _uiState.update { it.copy(selectedVertexIdx = -1, statusMessage = "কোণাটি মুছে ফেলা হয়েছে") }
    }

    fun applyDragSelection(ids: Set<String>) {
        if (ids.isEmpty()) return
        _uiState.update {
            val next = it.multiSelectedIds + ids
            it.copy(multiSelectedIds = next, statusMessage = "${toBengaliDigits(next.size)}টি প্লট নির্বাচিত")
        }
    }

    fun openPrintStudioForSelected() = _uiState.update {
        it.copy(exportScope = DigitizeExportScope.SELECTED_PLOTS, showPrintStudio = true)
    }

    fun movePlotVertex(plotId: String, vertexIndex: Int, newX: Float, newY: Float) {
        _uiState.update { st ->
            MapDigitizeActionHelper.movePlotVertexState(
                st = st,
                plotId = plotId,
                vertexIndex = vertexIndex,
                newX = newX,
                newY = newY,
                linkedVertices = activeLinkedVertices,
            )
        }
    }

    fun clearMultiSelection() = _uiState.update { it.copy(multiSelectedIds = emptySet()) }

    fun requestDeleteMulti() = _uiState.update {
        if (it.multiSelectedIds.isNotEmpty()) it.copy(showDeleteMultiConfirm = true) else it
    }
    fun cancelDeleteMulti() = _uiState.update { it.copy(showDeleteMultiConfirm = false) }

    fun deleteMultiSelectedPlots() {
        val ids = _uiState.value.multiSelectedIds
        if (ids.isEmpty()) return
        pushUndo()
        _uiState.update {
            val remaining = MapDigitizePlanarHelper.attachNestedPlotHoles(
                it.plots.filterNot { p -> p.id in ids }
            )
            it.copy(
                plots = remaining,
                multiSelectedIds = emptySet(),
                showDeleteMultiConfirm = false,
                selectedPlotId = if (it.selectedPlotId in ids) null else it.selectedPlotId,
                statusMessage = "${toBengaliDigits(ids.size)}টি প্লট মুছে ফেলা হয়েছে",
            )
        }
    }

    fun requestDeleteSinglePlot(plotId: String) = _uiState.update { it.copy(pendingDeletePlotId = plotId) }
    fun cancelDeleteSinglePlot() = _uiState.update { it.copy(pendingDeletePlotId = null) }

    fun deleteSinglePlot(plotId: String) {
        pushUndo()
        _uiState.update {
            val remaining = MapDigitizePlanarHelper.attachNestedPlotHoles(
                it.plots.filterNot { p -> p.id == plotId }
            )
            it.copy(
                plots = remaining,
                selectedPlotId = null,
                pendingDeletePlotId = null,
                showPlotDetailSheet = false,
                statusMessage = "প্লটটি মুছে ফেলা হয়েছে",
            )
        }
    }

    // ---- Numbering & Review Queue ----
    fun requestAutoNumberPlots() {
        val st = _uiState.value
        if (st.plots.isEmpty()) return
        if (st.plots.any { it.plotNumber.isNotBlank() }) {
            _uiState.update { it.copy(showAutoNumberDialog = true) }
        } else {
            autoNumberAllPlots(onlyBlank = false)
        }
    }

    fun dismissAutoNumberDialog() = _uiState.update { it.copy(showAutoNumberDialog = false) }

    fun autoNumberAllPlots(onlyBlank: Boolean = false) {
        if (_uiState.value.plots.isEmpty()) return
        pushUndo()
        _uiState.update { st -> MapDigitizeActionHelper.autoNumberPlotsState(st, onlyBlank) }
    }

    fun savePlotNumber(plotId: String, newNumber: String, clearReview: Boolean = true) {
        pushUndo()
        _uiState.update { st -> MapDigitizeActionHelper.savePlotNumberState(st, plotId, newNumber, clearReview) }
    }

    fun openPlotDetailSheet(show: Boolean) {
        _uiState.update { it.copy(showPlotDetailSheet = show) }
        if (show) _uiState.value.selectedPlot?.let { loadPlotThumbnail(it) }
    }

    fun openReviewQueue() {
        val queue = _uiState.value.reviewQueuePlots
        if (queue.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "সবগুলো প্লট যাচাই সম্পন্ন!") }
            return
        }
        val first = queue.first()
        _uiState.update {
            it.copy(
                selectedPlotId = first.id,
                showReviewDialog = true,
                focusPlotVersion = it.focusPlotVersion + 1,
            )
        }
        loadPlotThumbnail(first)
    }

    fun closeReviewQueue() = _uiState.update { it.copy(showReviewDialog = false) }

    fun selectReviewPlot(plot: DigitizePlot) {
        _uiState.update { it.copy(selectedPlotId = plot.id, focusPlotVersion = it.focusPlotVersion + 1) }
        loadPlotThumbnail(plot)
    }

    private fun loadPlotThumbnail(plot: DigitizePlot) {
        val bmp = _uiState.value.sourceBitmap
        thumbJob?.cancel()
        thumbJob = viewModelScope.launch(Dispatchers.Default) {
            val crop = MapDigitizeVectorEngine.cropPlotThumbnail(bmp, plot)
            _uiState.update { st -> st.copy(activeThumbnailBitmap = crop) }
        }
    }

    fun buildPlotForPlanning(plot: DigitizePlot): MeasuredPlot =
        plot.toMeasuredPlotForPlanning(_uiState.value.feetPerPx)

    // ---- Undo / Redo ----
    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        val cur = _uiState.value
        redoStack.addLast(DigitizeSnapshot(cur.plots, cur.selectedPlotId, cur.annotations))
        _uiState.update {
            it.copy(
                plots = prev.plots,
                selectedPlotId = prev.selectedPlotId,
                annotations = prev.annotations,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        val cur = _uiState.value
        undoStack.addLast(DigitizeSnapshot(cur.plots, cur.selectedPlotId, cur.annotations))
        _uiState.update {
            it.copy(
                plots = next.plots,
                selectedPlotId = next.selectedPlotId,
                annotations = next.annotations,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
    }

    private fun pushUndo() {
        val cur = _uiState.value
        undoStack.addLast(DigitizeSnapshot(cur.plots, cur.selectedPlotId, cur.annotations))
        if (undoStack.size > 25) undoStack.removeFirst()
        redoStack.clear()
        _uiState.update { it.copy(canUndo = true, canRedo = false, hasUnsavedChanges = true) }
    }

    private fun replacePlot(updatedPlot: DigitizePlot) {
        val validPlot = MapDigitizeStandardsHelper.revalidateEditedPlot(updatedPlot)
        _uiState.update { st ->
            val updated = MapDigitizePlanarHelper.attachNestedPlotHoles(
                st.plots.map { if (it.id == validPlot.id) validPlot else it }
            )
            st.copy(plots = updated, hasUnsavedChanges = true)
        }
    }

    // ---- Export ----
    fun setShowExportSheet(show: Boolean) = _uiState.update { it.copy(showExportSheet = show) }
    fun setShowPrintStudio(show: Boolean) = _uiState.update { it.copy(showPrintStudio = show) }
    fun setShowHistorySheet(show: Boolean) = _uiState.update { it.copy(showHistorySheet = show) }
    fun setHistorySearchQuery(q: String) = _uiState.update { it.copy(historySearchQuery = q) }
    fun setShowGuideSheet(show: Boolean) = _uiState.update { it.copy(showGuideSheet = show) }
    fun updatePrintSettings(s: DigitizePrintSettings) {
        MapDigitizeHistoryRepository.savePrintSettings(getApplication(), s)
        _uiState.update {
            it.copy(printSettings = s, exportPaper = s.paper, exportIncludeArea = s.showAreaLabel)
        }
    }
    fun setExportPaper(paper: DigitizePagePaper) {
        val nextSettings = _uiState.value.printSettings.copy(paper = paper)
        MapDigitizeHistoryRepository.savePrintSettings(getApplication(), nextSettings)
        _uiState.update { it.copy(exportPaper = paper, printSettings = nextSettings) }
    }
    fun setExportScope(scope: DigitizeExportScope) = _uiState.update { it.copy(exportScope = scope) }
    fun setExportIncludeArea(include: Boolean) {
        val nextSettings = _uiState.value.printSettings.copy(showAreaLabel = include)
        MapDigitizeHistoryRepository.savePrintSettings(getApplication(), nextSettings)
        _uiState.update { it.copy(exportIncludeArea = include, printSettings = nextSettings) }
    }

    fun exportSelectedOrAll(
        format: String,
        overridePlots: List<DigitizePlot>? = null,
        overridePrintSettings: DigitizePrintSettings? = null,
    ) {
        val st = _uiState.value
        val targetPlots = MapDigitizeSessionHelper.resolveExportTargets(st, overridePlots)
        if (targetPlots.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "এক্সপোর্ট করার জন্য কোনো প্লট পাওয়া যায়নি") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, showExportSheet = false, errorMessage = null) }
            try {
                val feedback = MapDigitizeSessionHelper.performExport(
                    getApplication(), st, format, targetPlots, overridePrintSettings,
                )
                _uiState.update { it.copy(isExporting = false, lastExport = feedback) }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isExporting = false, errorMessage = t.message ?: "এক্সপোর্ট ব্যর্থ হয়েছে") }
            }
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        thumbJob?.cancel()
        hdTileController.clear()
        _uiState.value.debugMask?.bitmap?.takeIf { !it.isRecycled }?.recycle()
        super.onCleared()
    }
}
