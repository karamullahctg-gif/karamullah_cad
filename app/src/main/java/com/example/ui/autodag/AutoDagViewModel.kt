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
import java.io.File
import java.util.UUID
import kotlin.math.hypot

private data class AutoDagSnapshot(
    val plots: List<AutoDagPlot>,
    val selectedPlotId: String?,
    val nextPlotNumber: Int,
    val tapePoints: List<PointFData>,
)

class AutoDagViewModel(application: Application) : AndroidViewModel(application) {

    private val historyRepo = AutoDagHistoryRepository(application)
    private val undoStack = ArrayDeque<AutoDagSnapshot>()
    private val redoStack = ArrayDeque<AutoDagSnapshot>()
    private var filterJob: Job? = null
    private var dragSnapshotPushed = false

    private val _uiState = MutableStateFlow(
        AutoDagUiState(historyEntries = historyRepo.loadAll())
    )
    val uiState: StateFlow<AutoDagUiState> = _uiState.asStateFlow()

    private fun snapshotOf(s: AutoDagUiState) = AutoDagSnapshot(
        plots = s.plots.map { it.copy(points = it.points.toList()) },
        selectedPlotId = s.selectedPlotId,
        nextPlotNumber = s.nextPlotNumber,
        tapePoints = s.tapePoints.toList(),
    )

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
        _uiState.update { it.copy(historyEntries = historyRepo.loadAll()) }
    }

    fun loadFromUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                withContext(Dispatchers.IO) {
                    AutoDagFileLoader.loadFromUri(getApplication(), uri, 0)
                }
            }.onSuccess { loaded ->
                undoStack.clear()
                redoStack.clear()
                val baseTitle = loaded.displayName.substringBeforeLast('.').ifBlank { "নকশা" }
                _uiState.update {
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
                        isPdfFile = loaded.isPdf,
                        pdfPageCount = loaded.pageCount,
                        pdfPageIndex = loaded.pageIndex,
                        activeTool = AutoDagToolMode.AUTO_FILL,
                        filterPreset = AutoDagFilterPreset.NORMAL,
                        brightness = 0f,
                        contrast = 1.0f,
                        plots = emptyList(),
                        selectedPlotId = null,
                        isAddVertexMode = false,
                        nextPlotNumber = 101,
                        tapePoints = emptyList(),
                        scaleLinePoints = emptyList(),
                        canUndo = false,
                        canRedo = false,
                        isLoading = false,
                        fitCameraVersion = it.fitCameraVersion + 1,
                        statusMessage = "‘${loaded.displayName}’ লোড হয়েছে—দাগের ভেতরে ট্যাপ করুন",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "নকশা লোড করা যায়নি",
                    )
                }
            }
        }
    }

    fun loadPage(newPageIndex: Int) {
        val state = _uiState.value
        val path = state.cachedSourcePath
        if (path.isBlank() || newPageIndex == state.pdfPageIndex) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                withContext(Dispatchers.IO) {
                    AutoDagFileLoader.loadFromCachedFile(
                        getApplication(),
                        File(path),
                        state.fileName,
                        state.sourceMimeType,
                        newPageIndex,
                    )
                }
            }.onSuccess { loaded ->
                _uiState.update {
                    it.copy(
                        sourceBitmap = loaded.bitmap,
                        filteredBitmap = loaded.bitmap,
                        pdfPageIndex = loaded.pageIndex,
                        pdfPageCount = loaded.pageCount,
                        isLoading = false,
                        fitCameraVersion = it.fitCameraVersion + 1,
                    )
                }
                scheduleFilterApply(immediate = true)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }

    fun openHistoryEntry(entry: AutoDagHistoryEntry) {
        val file = File(entry.sourceFilePath)
        if (!file.exists()) {
            _uiState.update { it.copy(errorMessage = "সংরক্ষিত নকশা ফাইলটি পাওয়া যায়নি") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                withContext(Dispatchers.IO) {
                    val loaded = AutoDagFileLoader.loadFromCachedFile(
                        getApplication(),
                        file,
                        entry.sourceDisplayName,
                        entry.sourceMimeType,
                        0,
                    )
                    val preset = AutoDagFilterPreset.fromId(entry.filterPresetId)
                    val filtered = AutoDagImageFilter.applyFilter(
                        loaded.bitmap,
                        preset,
                        entry.brightness,
                        entry.contrast,
                    )
                    Triple(loaded, preset, filtered)
                }
            }.onSuccess { (loaded, preset, filtered) ->
                undoStack.clear()
                redoStack.clear()
                val nextNum = (entry.plots.maxOfOrNull { it.number } ?: 100) + 1
                _uiState.update {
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
                        isPdfFile = loaded.isPdf,
                        pdfPageCount = loaded.pageCount,
                        pdfPageIndex = loaded.pageIndex,
                        scalePreset = AutoDagScalePreset.fromInches(entry.scaleInchesPerMile),
                        pxPerChain = entry.pxPerChain.coerceAtLeast(10f),
                        borderThreshold = entry.borderThreshold.coerceIn(20, 235),
                        filterPreset = preset,
                        brightness = entry.brightness,
                        contrast = entry.contrast,
                        plots = entry.plots,
                        selectedPlotId = entry.plots.firstOrNull()?.id,
                        nextPlotNumber = nextNum,
                        isAddVertexMode = false,
                        tapePoints = emptyList(),
                        scaleLinePoints = emptyList(),
                        canUndo = false,
                        canRedo = false,
                        isLoading = false,
                        fitCameraVersion = it.fitCameraVersion + 1,
                        statusMessage = "‘${entry.title}’ হিস্ট্রি থেকে খোলা হয়েছে",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = err.message ?: "হিস্ট্রি খোলা যায়নি")
                }
            }
        }
    }

    fun deleteHistoryEntry(entryId: String) {
        _uiState.update { it.copy(historyEntries = historyRepo.delete(entryId)) }
    }

    fun saveSessionToHistory(title: String, mouzaName: String, ownerName: String) {
        val state = _uiState.value
        val entry = AutoDagHistoryEntry(
            id = state.sessionId,
            title = title.ifBlank { state.sessionTitle.ifBlank { "নকশা সেশন" } },
            mouzaName = mouzaName.trim(),
            ownerName = ownerName.trim(),
            sourceFilePath = state.cachedSourcePath,
            sourceDisplayName = state.fileName,
            sourceMimeType = state.sourceMimeType,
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
        val updated = historyRepo.upsert(entry)
        _uiState.update {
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

    fun setToolMode(mode: AutoDagToolMode) {
        _uiState.update {
            it.copy(
                activeTool = mode,
                isAddVertexMode = if (mode == AutoDagToolMode.AUTO_FILL) it.isAddVertexMode else false,
                scaleLinePoints = if (mode == AutoDagToolMode.SCALE_LINE) it.scaleLinePoints else emptyList(),
            )
        }
    }

    fun onCanvasTap(imageX: Float, imageY: Float) {
        val state = _uiState.value
        val bmp = state.filteredBitmap ?: state.sourceBitmap ?: return
        if (imageX < 0f || imageY < 0f || imageX > bmp.width || imageY > bmp.height) return

        when (state.activeTool) {
            AutoDagToolMode.PAN -> {
                // Allow tapping inside an existing plot to select it
                val hit = findPlotContaining(state.plots, imageX, imageY)
                _uiState.update { it.copy(selectedPlotId = hit?.id) }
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
                            statusMessage = "এখন ২য় বিন্দুতে ট্যাপ করুন (১ চেইন / ১০০ লিঙ্ক)",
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
                                scaleLinePoints = emptyList(),
                                pxPerChain = distPx,
                                activeTool = AutoDagToolMode.AUTO_FILL,
                                statusMessage = "স্কেল সেট হয়েছে: ১ চেইন = ${AutoDagFormatter.formatPx(distPx)} px",
                            )
                        }
                    }
                }
            }
            AutoDagToolMode.AUTO_FILL -> {
                if (state.isAddVertexMode && state.selectedPlot != null) {
                    insertVertexOnPlot(state.selectedPlot!!, PointFData(imageX, imageY))
                    return
                }
                // Check if user tapped an already detected plot to select it instead of duplicating
                val hit = findPlotContaining(state.plots, imageX, imageY)
                if (hit != null) {
                    _uiState.update { it.copy(selectedPlotId = hit.id) }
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
                AutoDagFloodFillEngine.detectPlotPolygon(
                    bitmap = bmp,
                    tapX = imageX,
                    tapY = imageY,
                    borderThreshold = state.borderThreshold,
                    isInvertedMode = state.filterPreset == AutoDagFilterPreset.NIGHT,
                )
            }
            when (result) {
                is AutoDagFloodFillEngine.FillResult.Success -> {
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
                            statusMessage = "${newPlot.label} (${AutoDagFormatter.formatDecimal(newPlot.areaDecimal(it.feetPerPx))} শতক)",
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
                activeTool = if (next) AutoDagToolMode.AUTO_FILL else it.activeTool,
                statusMessage = if (next) "দাগের যেকোনো বাহুর কাছে ট্যাপ করে নতুন বিন্দু যোগ করুন" else null,
            )
        }
    }

    private fun insertVertexOnPlot(plot: AutoDagPlot, tap: PointFData) {
        if (plot.points.size < 3) return
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in plot.points.indices) {
            val a = plot.points[i]
            val b = plot.points[(i + 1) % plot.points.size]
            val d = pointToSegmentDist(tap, a, b)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i + 1
            }
        }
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
        val sel = _uiState.value.selectedPlot ?: return
        pushUndoSnapshot()
        _uiState.update {
            it.copy(
                plots = it.plots.map { p ->
                    if (p.id == sel.id) p.copy(showDiagonals = !p.showDiagonals) else p
                }
            )
        }
    }

    fun clearSelectedPlot() = _uiState.update { it.copy(selectedPlotId = null, isAddVertexMode = false) }
    fun selectPlot(plotId: String, focusCamera: Boolean = false) = _uiState.update {
        it.copy(
            selectedPlotId = plotId,
            focusPlotVersion = if (focusCamera) it.focusPlotVersion + 1 else it.focusPlotVersion,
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
            it.copy(
                plots = remaining,
                selectedPlotId = if (it.selectedPlotId == plotId) null else it.selectedPlotId,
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
                tapePoints = emptyList(),
                scaleLinePoints = emptyList(),
                nextPlotNumber = 101,
                showResetConfirm = false,
                statusMessage = "সব দাগ ও মাপ রিসেট করা হয়েছে",
            )
        }
    }

    fun setScalePreset(preset: AutoDagScalePreset) {
        _uiState.update {
            it.copy(scalePreset = preset, pxPerChain = preset.defaultPxPerChain)
        }
    }

    fun adjustPxPerChain(newVal: Float) {
        _uiState.update { it.copy(pxPerChain = newVal.coerceIn(10f, 1200f)) }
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
            _uiState.update { it.copy(filteredBitmap = processed, isApplyingFilter = false) }
        }
    }

    fun triggerExportPdf() {
        val state = _uiState.value
        if (state.isExportingPdf || state.sourceBitmap == null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExportingPdf = true,
                    showReportSheet = false,
                    statusMessage = "উচ্চ রেজুলেশন PDF তৈরি হচ্ছে...",
                )
            }
            runCatching {
                AutoDagExportHelper.exportPdf(getApplication(), state)
            }.onSuccess { result ->
                _uiState.update { it.copy(isExportingPdf = false, lastPdfExport = result) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isExportingPdf = false, errorMessage = "PDF তৈরি করা যায়নি: ${err.message ?: ""}")
                }
            }
        }
    }

    fun dismissPdfExportDialog() = _uiState.update { it.copy(lastPdfExport = null) }
    fun clearMessages() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    fun setShowDisplaySheet(show: Boolean) = _uiState.update { it.copy(showDisplaySheet = show) }
    fun setShowFilterSheet(show: Boolean) = _uiState.update { it.copy(showFilterSheet = show) }
    fun setShowScaleSheet(show: Boolean) = _uiState.update { it.copy(showScaleSheet = show) }
    fun setShowBorderSheet(show: Boolean) = _uiState.update { it.copy(showBorderSheet = show) }
    fun setShowPlotsSheet(show: Boolean) = _uiState.update { it.copy(showPlotsSheet = show) }
    fun setShowReportSheet(show: Boolean) = _uiState.update { it.copy(showReportSheet = show) }
    fun setShowSaveDialog(show: Boolean) = _uiState.update { it.copy(showSaveDialog = show) }
    fun setShowResetConfirm(show: Boolean) = _uiState.update { it.copy(showResetConfirm = show) }
    fun setShowGuideSheet(show: Boolean) = _uiState.update { it.copy(showGuideSheet = show) }

    private fun findPlotContaining(plots: List<AutoDagPlot>, x: Float, y: Float): AutoDagPlot? =
        plots.lastOrNull { plot ->
            val pts = plot.points
            if (pts.size < 3) return@lastOrNull false
            var inside = false
            var j = pts.lastIndex
            for (i in pts.indices) {
                val pi = pts[i]
                val pj = pts[j]
                val intersects = ((pi.y > y) != (pj.y > y)) &&
                    (x < (pj.x - pi.x) * (y - pi.y) / ((pj.y - pi.y).takeIf { kotlin.math.abs(it) > 1e-5f } ?: 1e-5f) + pi.x)
                if (intersects) inside = !inside
                j = i
            }
            inside
        }

    private fun pointToSegmentDist(p: PointFData, a: PointFData, b: PointFData): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-4f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }
}
