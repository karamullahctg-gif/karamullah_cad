package com.example.ui.autodag

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot

class AutoDagViewModel(application: Application) : AndroidViewModel(application) {

    internal val historyRepoInternal = AutoDagHistoryRepository(application)
    private val undoStack = ArrayDeque<AutoDagSnapshot>()
    private val redoStack = ArrayDeque<AutoDagSnapshot>()
    private var filterJob: Job? = null
    private var tileScanJob: Job? = null
    private var dragSnapshotPushed = false

    internal val uiStateMutable = MutableStateFlow(
        AutoDagUiState(historyEntries = historyRepoInternal.loadAll())
    )
    val uiState: StateFlow<AutoDagUiState> = uiStateMutable.asStateFlow()

    private val _uiState get() = uiStateMutable
    internal val hdTileControllerInternal = AutoDagHdTileController(application, viewModelScope, uiStateMutable)

    internal fun clearUndoRedoStacksInternal() {
        undoStack.clear()
        redoStack.clear()
    }

    internal fun cancelTileScanInternal() {
        tileScanJob?.cancel()
    }

    internal fun setTileScanJobInternal(job: Job) {
        tileScanJob = job
    }

    internal fun scheduleFilterApplyInternal(immediate: Boolean) = scheduleFilterApply(immediate)

    fun requestHdTile(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredScreenW: Float,
        desiredScreenH: Float,
        zoomRatioToFit: Float,
    ) = hdTileControllerInternal.scheduleUpdate(
        baseLeft, baseTop, baseRight, baseBottom, desiredScreenW, desiredScreenH, zoomRatioToFit
    )

    private fun snapshotOf(s: AutoDagUiState) = AutoDagSnapshot(
        plots = s.plots.map { it.copy(points = it.points.toList()) },
        selectedPlotId = s.selectedPlotId,
        nextPlotNumber = s.nextPlotNumber,
        tapePoints = s.tapePoints.toList(),
    )

    internal fun pushUndoSnapshotInternal() = pushUndoSnapshot()

    private fun pushUndoSnapshot() {
        undoStack.addLast(snapshotOf(_uiState.value))
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        _uiState.update { it.copy(canUndo = true, canRedo = false) }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.addLast(snapshotOf(_uiState.value))
        val prev = undoStack.removeLast()
        _uiState.update {
            it.copy(
                plots = prev.plots,
                selectedPlotId = prev.selectedPlotId,
                nextPlotNumber = prev.nextPlotNumber,
                tapePoints = prev.tapePoints,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.addLast(snapshotOf(_uiState.value))
        val next = redoStack.removeLast()
        _uiState.update {
            it.copy(
                plots = next.plots,
                selectedPlotId = next.selectedPlotId,
                nextPlotNumber = next.nextPlotNumber,
                tapePoints = next.tapePoints,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
    }

    fun backToHome() {
        _uiState.update { it.copy(screenMode = AutoDagScreenMode.HOME) }
    }

    fun resumeWorkspace() {
        if (_uiState.value.sourceBitmap != null) {
            _uiState.update { it.copy(screenMode = AutoDagScreenMode.WORKSPACE) }
        }
    }

    fun setHistorySearchQuery(q: String) {
        _uiState.update { it.copy(historySearchQuery = q) }
    }

    fun refreshHistory() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { historyRepoInternal.loadAll() }
            _uiState.update { it.copy(historyEntries = loaded) }
        }
    }

    fun loadFromUri(uri: Uri) = loadFromUriImpl(uri)

    fun requestPageChange(newPageIndex: Int) {
        val state = _uiState.value
        if (newPageIndex !in 0 until state.pdfPageCount || newPageIndex == state.pdfPageIndex) return
        if (state.plots.isNotEmpty() || state.tapePoints.isNotEmpty()) {
            _uiState.update { it.copy(pendingPageSwitchIndex = newPageIndex) }
        } else {
            loadPage(newPageIndex, clearPlots = true)
        }
    }

    fun confirmPendingPageSwitch() {
        val target = _uiState.value.pendingPageSwitchIndex ?: return
        _uiState.update { it.copy(pendingPageSwitchIndex = null) }
        loadPage(target, clearPlots = true)
    }

    fun dismissPendingPageSwitch() = _uiState.update { it.copy(pendingPageSwitchIndex = null) }

    fun loadPage(newPageIndex: Int, clearPlots: Boolean = false) = loadPageImpl(newPageIndex, clearPlots)

    fun openHistoryEntry(entry: AutoDagHistoryEntry) = openHistoryEntryImpl(entry)

    fun deleteHistoryEntry(entryId: String) = deleteHistoryEntryImpl(entryId)

    fun saveSessionToHistory(title: String, mouzaName: String, ownerName: String) =
        saveSessionToHistoryImpl(title, mouzaName, ownerName)

    fun setToolMode(mode: AutoDagToolMode) {
        _uiState.update {
            val keepAutoFillModes = mode == AutoDagToolMode.AUTO_FILL
            it.copy(
                activeTool = mode,
                isAddVertexMode = if (keepAutoFillModes) it.isAddVertexMode else false,
                isDeleteVertexMode = if (keepAutoFillModes) it.isDeleteVertexMode else false,
                isSplitMode = if (keepAutoFillModes) it.isSplitMode else false,
                splitFirstPoint = if (keepAutoFillModes) it.splitFirstPoint else null,
                isManualDiagonalMode = if (keepAutoFillModes) it.isManualDiagonalMode else false,
                manualDiagonalStartVertex = if (keepAutoFillModes) it.manualDiagonalStartVertex else -1,
                scaleLinePoints = if (mode == AutoDagToolMode.SCALE_LINE) it.scaleLinePoints else emptyList(),
                pendingScaleLinePx = if (mode == AutoDagToolMode.SCALE_LINE) it.pendingScaleLinePx else null,
            )
        }
    }

    fun onCanvasTap(imageX: Float, imageY: Float, alreadySnapped: Boolean = false) {
        val state = _uiState.value
        val bmp = state.filteredBitmap ?: state.sourceBitmap ?: return
        if (imageX < 0f || imageY < 0f || imageX > bmp.width || imageY > bmp.height) return

        when (state.activeTool) {
            AutoDagToolMode.PAN -> {
                val hit = AutoDagGeometryHelper.findPlotContaining(state.plots, imageX, imageY)
                _uiState.update { it.copy(selectedPlotId = hit?.id) }
            }
            AutoDagToolMode.MANUAL_DRAW -> {
                val raw = PointFData(imageX, imageY)
                val snapped = if (!alreadySnapped && state.displaySettings.enableMagneticSnap) {
                    val others = state.plots.flatMap { it.points } + state.manualDrawPoints
                    AutoDagFloodFillEngine.findMagneticSnapTarget(
                        bitmap = bmp,
                        candidate = raw,
                        otherVertices = others,
                        borderThreshold = state.borderThreshold,
                        isInvertedMode = state.filterPreset == AutoDagFilterPreset.NIGHT,
                    ) ?: raw
                } else raw
                _uiState.update { it.copy(manualDrawPoints = it.manualDrawPoints + snapped) }
            }
            AutoDagToolMode.TAPE -> {
                pushUndoSnapshot()
                _uiState.update {
                    it.copy(tapePoints = it.tapePoints + PointFData(imageX, imageY))
                }
            }
            AutoDagToolMode.SCALE_LINE -> {
                val pts = state.scaleLinePoints
                if (pts.isEmpty() || pts.size >= 2) {
                    _uiState.update {
                        it.copy(
                            scaleLinePoints = listOf(PointFData(imageX, imageY)),
                            pendingScaleLinePx = null,
                            statusMessage = "এখন স্কেল দাগের ২য় বিন্দুতে ট্যাপ করুন",
                        )
                    }
                } else {
                    val p1 = pts[0]
                    val p2 = PointFData(imageX, imageY)
                    val distPx = hypot(p2.x - p1.x, p2.y - p1.y)
                    if (distPx < 10f) {
                        _uiState.update { it.copy(statusMessage = "দুটি বিন্দু আরেকটু দূরে নির্বাচন করুন") }
                    } else {
                        _uiState.update {
                            it.copy(
                                scaleLinePoints = listOf(p1, p2),
                                pendingScaleLinePx = distPx,
                            )
                        }
                    }
                }
            }
            AutoDagToolMode.AUTO_FILL -> {
                val sel = state.selectedPlot
                if (state.isSplitMode && sel != null) {
                    handleSplitTap(sel, PointFData(imageX, imageY))
                    return
                }
                if (state.isManualDiagonalMode && sel != null) {
                    handleManualDiagonalTap(sel, PointFData(imageX, imageY))
                    return
                }
                if (state.isDeleteVertexMode && sel != null) {
                    val idx = AutoDagGeometryHelper.nearestVertexIndex(sel, PointFData(imageX, imageY))
                    if (idx >= 0) deleteVertexAt(sel.id, idx)
                    return
                }
                if (state.isAddVertexMode && sel != null) {
                    insertVertexOnPlot(sel, PointFData(imageX, imageY))
                    return
                }
                val hit = AutoDagGeometryHelper.findPlotContaining(state.plots, imageX, imageY)
                if (hit != null) {
                    val alreadyCurrent = hit.id == state.selectedPlotId
                    _uiState.update {
                        it.copy(
                            selectedPlotId = hit.id,
                            statusMessage = if (alreadyCurrent) {
                                "‘${hit.label}’ আগেই সিলেক্টেড আছে"
                            } else {
                                "‘${hit.label}’ আগেই যুক্ত আছে (২য় বার যোগ হবে না)"
                            },
                        )
                    }
                    return
                }
                runAutoFill(imageX, imageY)
            }
        }
    }

    private fun runAutoFill(imageX: Float, imageY: Float) {
        val state = _uiState.value
        val bmp = state.filteredBitmap ?: state.sourceBitmap ?: return
        if (state.isProcessingFill) return

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingFill = true, errorMessage = null) }
            val result = withContext(Dispatchers.Default) {
                val isNight = state.filterPreset == AutoDagFilterPreset.NIGHT
                val tile = state.hdTile
                val hdResult = if (tile != null &&
                    !tile.bitmap.isRecycled &&
                    imageX >= tile.baseLeft && imageX <= tile.baseRight &&
                    imageY >= tile.baseTop && imageY <= tile.baseBottom &&
                    (tile.baseRight - tile.baseLeft) > 1f &&
                    (tile.baseBottom - tile.baseTop) > 1f
                ) {
                    val tileBmp = tile.bitmap
                    val spanX = tile.baseRight - tile.baseLeft
                    val spanY = tile.baseBottom - tile.baseTop
                    val tx = ((imageX - tile.baseLeft) / spanX) * tileBmp.width
                    val ty = ((imageY - tile.baseTop) / spanY) * tileBmp.height
                    val r = AutoDagFloodFillEngine.detectPlotPolygon(
                        bitmap = tileBmp,
                        tapX = tx,
                        tapY = ty,
                        borderThreshold = state.borderThreshold,
                        isInvertedMode = isNight,
                        sealSmallGaps = state.displaySettings.sealSmallGaps,
                        isHdTile = true,
                        rejectIfTouchesEdgeMargin = 4,
                    )
                    if (r is AutoDagFloodFillEngine.FillResult.Success) {
                        val mapped = r.polygon.map { pt ->
                            PointFData(
                                x = tile.baseLeft + (pt.x / tileBmp.width) * spanX,
                                y = tile.baseTop + (pt.y / tileBmp.height) * spanY,
                            )
                        }
                        AutoDagFloodFillEngine.FillResult.Success(mapped)
                    } else {
                        null
                    }
                } else {
                    null
                }
                hdResult ?: AutoDagFloodFillEngine.detectPlotPolygon(
                    bitmap = bmp,
                    tapX = imageX,
                    tapY = imageY,
                    borderThreshold = state.borderThreshold,
                    isInvertedMode = isNight,
                    sealSmallGaps = state.displaySettings.sealSmallGaps,
                )
            }
            when (result) {
                is AutoDagFloodFillEngine.FillResult.Success -> {
                    val duplicate = AutoDagGeometryHelper.findOverlappingPlot(_uiState.value.plots, result.polygon)
                    if (duplicate != null) {
                        _uiState.update {
                            it.copy(
                                isProcessingFill = false,
                                selectedPlotId = duplicate.id,
                                statusMessage = "এই দাগটি আগেই ‘${duplicate.label}’ হিসেবে যুক্ত আছে (২য় বার সিলেক্ট করা হয়নি)",
                            )
                        }
                        return@launch
                    }
                    pushUndoSnapshot()
                    val num = _uiState.value.nextPlotNumber
                    val color = AUTO_DAG_PLOT_COLORS[_uiState.value.plots.size % AUTO_DAG_PLOT_COLORS.size]
                    val newPlot = AutoDagPlot(
                        number = num,
                        label = "দাগ ${toBengaliDigits(num.toString())}",
                        colorArgb = color,
                        points = result.polygon,
                    )
                    _uiState.update {
                        it.copy(
                            isProcessingFill = false,
                            plots = it.plots + newPlot,
                            selectedPlotId = newPlot.id,
                            selectedColorArgb = color,
                            nextPlotNumber = num + 1,
                            statusMessage = "${newPlot.label} (${AutoDagFormatter.formatArea(newPlot.areaSqFeet(it.feetPerPx), it.displaySettings.areaUnit)})",
                        )
                    }
                }
                is AutoDagFloodFillEngine.FillResult.Error -> {
                    _uiState.update {
                        it.copy(isProcessingFill = false, statusMessage = result.messageBn)
                    }
                }
            }
        }
    }

    fun startVertexDrag() {
        dragSnapshotPushed = false
    }

    fun dragVertex(plotId: String, vertexIndex: Int, rawX: Float, rawY: Float) {
        val state = _uiState.value
        val targetPlot = state.plots.firstOrNull { it.id == plotId } ?: return
        if (vertexIndex !in targetPlot.points.indices) return
        if (!dragSnapshotPushed) {
            pushUndoSnapshot()
            dragSnapshotPushed = true
        }
        val bmp = state.filteredBitmap ?: state.sourceBitmap
        val clamped = PointFData(
            rawX.coerceIn(0f, (bmp?.width ?: 4000).toFloat()),
            rawY.coerceIn(0f, (bmp?.height ?: 4000).toFloat()),
        )
        val snapped = if (state.displaySettings.enableMagneticSnap) {
            val others = buildList {
                state.plots.forEach { p ->
                    p.points.forEachIndexed { idx, pt ->
                        if (!(p.id == plotId && idx == vertexIndex)) add(pt)
                    }
                }
            }
            AutoDagFloodFillEngine.findMagneticSnapTarget(
                bitmap = bmp,
                candidate = clamped,
                otherVertices = others,
                borderThreshold = state.borderThreshold,
                isInvertedMode = state.filterPreset == AutoDagFilterPreset.NIGHT,
            ) ?: clamped
        } else {
            clamped
        }
        val updatedPts = targetPlot.points.toMutableList().apply { this[vertexIndex] = snapped }
        _uiState.update {
            it.copy(
                plots = it.plots.map { p -> if (p.id == plotId) p.copy(points = updatedPts) else p }
            )
        }
    }

    fun endVertexDrag() {
        dragSnapshotPushed = false
    }

    fun toggleAddVertexMode() {
        _uiState.update {
            val next = !it.isAddVertexMode
            it.copy(
                isAddVertexMode = next,
                isDeleteVertexMode = false,
                isSplitMode = false,
                splitFirstPoint = null,
                isManualDiagonalMode = false,
                manualDiagonalStartVertex = -1,
                activeTool = if (next) AutoDagToolMode.AUTO_FILL else it.activeTool,
                statusMessage = if (next) "দাগের যেকোনো বাহুর কাছে ট্যাপ করে নতুন বিন্দু যোগ করুন" else null,
            )
        }
    }

    fun toggleDeleteVertexMode() {
        _uiState.update {
            val next = !it.isDeleteVertexMode
            it.copy(
                isDeleteVertexMode = next,
                isAddVertexMode = false,
                isSplitMode = false,
                splitFirstPoint = null,
                isManualDiagonalMode = false,
                manualDiagonalStartVertex = -1,
                activeTool = if (next) AutoDagToolMode.AUTO_FILL else it.activeTool,
                statusMessage = if (next) "যে কোণার বিন্দুটি বাদ দিতে চান সেটিতে ট্যাপ করুন" else null,
            )
        }
    }

    fun deleteVertexAt(plotId: String, vertexIndex: Int) {
        val plot = _uiState.value.plots.firstOrNull { it.id == plotId } ?: return
        if (plot.points.size <= 3) {
            _uiState.update { it.copy(statusMessage = "সর্বনিম্ন ৩টি কোণার বিন্দু থাকতে হবে") }
            return
        }
        pushUndoSnapshot()
        val updated = plot.points.toMutableList().apply { removeAt(vertexIndex) }
        _uiState.update {
            it.copy(
                plots = it.plots.map { p -> if (p.id == plot.id) p.copy(points = updated) else p },
                activeVertexIndex = -1,
                statusMessage = "কোণার বিন্দু বাদ দেওয়া হয়েছে",
            )
        }
    }

    private fun insertVertexOnPlot(plot: AutoDagPlot, tap: PointFData) {
        if (plot.points.size < 3) return
        val bestIdx = AutoDagGeometryHelper.nearestEdgeInsertIndex(plot, tap)
        pushUndoSnapshot()
        val updated = plot.points.toMutableList().apply { add(bestIdx, tap) }
        _uiState.update {
            it.copy(
                plots = it.plots.map { p -> if (p.id == plot.id) p.copy(points = updated) else p },
                isAddVertexMode = false,
                statusMessage = "নতুন কোণার বিন্দু যোগ করা হয়েছে",
            )
        }
    }

    fun toggleSelectedDiagonals() {
        if (_uiState.value.selectedPlot != null) {
            _uiState.update { it.copy(showTriangulationSheet = true) }
        }
    }

    fun clearSelectedPlot() = _uiState.update {
        it.copy(
            selectedPlotId = null, activeVertexIndex = -1, isAddVertexMode = false, isDeleteVertexMode = false,
            isSplitMode = false, splitFirstPoint = null, isManualDiagonalMode = false, manualDiagonalStartVertex = -1,
        )
    }
    fun selectPlot(plotId: String, focusCamera: Boolean = false) = _uiState.update {
        it.copy(
            selectedPlotId = plotId,
            activeVertexIndex = if (it.selectedPlotId == plotId) it.activeVertexIndex else -1,
            focusPlotVersion = if (focusCamera) it.focusPlotVersion + 1 else it.focusPlotVersion,
        )
    }

    fun setActiveVertexIndex(index: Int) = _uiState.update {
        it.copy(activeVertexIndex = index)
    }

    fun toggleMagneticSnap() = _uiState.update {
        val next = !it.displaySettings.enableMagneticSnap
        it.copy(
            displaySettings = it.displaySettings.copy(enableMagneticSnap = next),
            statusMessage = if (next) "স্ন্যাপ চালু: কোণা ও আইলে স্বয়ংক্রিয়ভাবে লাগবে" else "স্ন্যাপ বন্ধ: এখন যেখানে ইচ্ছা পয়েন্ট দিতে পারবেন",
        )
    }

    fun triggerFocusSelectedPlot() {
        if (_uiState.value.selectedPlot != null) {
            _uiState.update { it.copy(focusPlotVersion = it.focusPlotVersion + 1) }
        }
    }

    fun renamePlot(plotId: String, newLabel: String) {
        if (newLabel.isBlank()) return
        pushUndoSnapshot()
        _uiState.update {
            it.copy(plots = it.plots.map { p -> if (p.id == plotId) p.copy(label = newLabel.trim()) else p })
        }
    }

    fun recolorSelectedPlot(colorArgb: Int) {
        val selId = _uiState.value.selectedPlotId
        if (selId != null) {
            pushUndoSnapshot()
            _uiState.update {
                it.copy(
                    selectedColorArgb = colorArgb,
                    plots = it.plots.map { p -> if (p.id == selId) p.copy(colorArgb = colorArgb) else p },
                )
            }
        } else {
            _uiState.update { it.copy(selectedColorArgb = colorArgb) }
        }
    }

    fun deletePlot(plotId: String) {
        pushUndoSnapshot()
        _uiState.update {
            val remaining = it.plots.filterNot { p -> p.id == plotId }
            val deletedSelected = it.selectedPlotId == plotId
            it.copy(
                plots = remaining,
                selectedPlotId = if (deletedSelected) null else it.selectedPlotId,
                isAddVertexMode = if (deletedSelected) false else it.isAddVertexMode,
                isDeleteVertexMode = if (deletedSelected) false else it.isDeleteVertexMode,
                isSplitMode = if (deletedSelected) false else it.isSplitMode,
                splitFirstPoint = if (deletedSelected) null else it.splitFirstPoint,
                isManualDiagonalMode = if (deletedSelected) false else it.isManualDiagonalMode,
                manualDiagonalStartVertex = if (deletedSelected) -1 else it.manualDiagonalStartVertex,
            )
        }
    }

    fun clearTape() {
        if (_uiState.value.tapePoints.isEmpty()) return
        pushUndoSnapshot()
        _uiState.update { it.copy(tapePoints = emptyList()) }
    }

    fun resetAllPlots() {
        pushUndoSnapshot()
        _uiState.update {
            it.copy(
                plots = emptyList(),
                selectedPlotId = null,
                isAddVertexMode = false,
                isDeleteVertexMode = false,
                isSplitMode = false,
                splitFirstPoint = null,
                isManualDiagonalMode = false,
                manualDiagonalStartVertex = -1,
                manualDrawPoints = emptyList(),
                tapePoints = emptyList(),
                scaleLinePoints = emptyList(),
                pendingScaleLinePx = null,
                nextPlotNumber = 101,
                showResetConfirm = false,
                statusMessage = "সব দাগ ও মাপ রিসেট করা হয়েছে",
            )
        }
    }

    fun setScalePreset(preset: AutoDagScalePreset) {
        _uiState.update {
            val w = it.filteredBitmap?.width ?: it.sourceBitmap?.width ?: 0
            val px = AutoDagScalePreset.computePxPerChain(preset, it.pdfPageWidthPt, w)
            it.copy(
                scalePreset = preset,
                pxPerChain = px,
                isScaleAutoFromPdf = it.pdfPageWidthPt > 1f,
            )
        }
    }

    fun adjustPxPerChain(newVal: Float) {
        _uiState.update { it.copy(pxPerChain = newVal.coerceIn(8f, 2500f), isScaleAutoFromPdf = false) }
    }

    fun setCalibrationDistance(distance: Float) {
        _uiState.update { it.copy(calibrationDistance = distance.coerceIn(1f, 5000f)) }
    }

    fun setCalibrationUnit(unit: AutoDagCalibrationUnit) {
        _uiState.update { it.copy(calibrationUnit = unit) }
    }

    fun setBorderThreshold(threshold: Int) {
        _uiState.update { it.copy(borderThreshold = threshold.coerceIn(20, 235)) }
    }

    fun updateDisplaySettings(transform: (AutoDagDisplaySettings) -> AutoDagDisplaySettings) {
        _uiState.update { it.copy(displaySettings = transform(it.displaySettings)) }
    }

    fun selectFilterPreset(preset: AutoDagFilterPreset) {
        _uiState.update {
            it.copy(
                filterPreset = preset,
                brightness = preset.brightness,
                contrast = preset.contrast,
            )
        }
        scheduleFilterApply(immediate = true)
    }

    fun setFilterBrightness(value: Float) {
        _uiState.update { it.copy(brightness = value.coerceIn(-80f, 80f)) }
        scheduleFilterApply(immediate = false)
    }

    fun setFilterContrast(value: Float) {
        _uiState.update { it.copy(contrast = value.coerceIn(0.5f, 2.6f)) }
        scheduleFilterApply(immediate = false)
    }

    private fun scheduleFilterApply(immediate: Boolean) {
        val src = _uiState.value.sourceBitmap ?: return
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            if (!immediate) delay(90)
            val s = _uiState.value
            _uiState.update { it.copy(isApplyingFilter = true) }
            val processed = withContext(Dispatchers.Default) {
                AutoDagImageFilter.applyFilter(src, s.filterPreset, s.brightness, s.contrast)
            }
            _uiState.update { it.copy(filteredBitmap = processed, hdTile = null, isApplyingFilter = false) }
            hdTileControllerInternal.refreshLastIfZoomed()
        }
    }

    fun triggerExportPdf() = triggerExportPdfImpl()

    fun triggerExportCsv() = triggerExportCsvImpl()

    fun dismissPdfExportDialog() = _uiState.update { it.copy(lastPdfExport = null) }
    fun clearMessages() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    fun setShowOverflowMenu(show: Boolean) = _uiState.update { it.copy(showOverflowMenu = show) }
    fun setShowDisplaySheet(show: Boolean) = _uiState.update { it.copy(showDisplaySheet = show) }
    fun setShowFilterSheet(show: Boolean) = _uiState.update { it.copy(showFilterSheet = show) }
    fun setShowScaleSheet(show: Boolean) = _uiState.update { it.copy(showScaleSheet = show) }
    fun setShowBorderSheet(show: Boolean) = _uiState.update { it.copy(showBorderSheet = show) }
    fun setShowPlotsSheet(show: Boolean) = _uiState.update { it.copy(showPlotsSheet = show) }
    fun setShowReportSheet(show: Boolean) = _uiState.update { it.copy(showReportSheet = show) }
    fun setShowSaveDialog(show: Boolean) = _uiState.update { it.copy(showSaveDialog = show) }
    fun setShowResetConfirm(show: Boolean) = _uiState.update { it.copy(showResetConfirm = show) }
    fun startOverlappingTileScan() = startOverlappingTileScanImpl()

    fun cancelTileScan() {
        cancelTileScanInternal()
        _uiState.update {
            it.copy(
                isTileScanning = false,
                scanProgress = 0f,
                scanTileRectNorm = null,
                statusMessage = "স্মার্ট টাইল স্ক্যান বাতিল করা হয়েছে",
            )
        }
    }

    fun toggleCompareSlider() {
        _uiState.update {
            if (it.sourceBitmap == null) it
            else it.copy(showCompareSlider = !it.showCompareSlider)
        }
    }

    fun setCompareSplitFraction(fraction: Float) {
        _uiState.update { it.copy(compareSplitFraction = fraction.coerceIn(0.08f, 0.92f)) }
    }

    fun setShowGuideSheet(show: Boolean) = _uiState.update { it.copy(showGuideSheet = show) }
    fun setShowHistorySheet(show: Boolean) = _uiState.update { it.copy(showHistorySheet = show) }
}
