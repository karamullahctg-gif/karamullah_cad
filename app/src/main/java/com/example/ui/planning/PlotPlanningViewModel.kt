package com.example.ui.planning

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.toBengaliDigits
import com.example.ui.mapnoksha.MeasuredPlot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private data class PlanningSnapshot(
    val plots: List<PlanningPlot>,
    val notes: List<PlanningNote>,
    val selectedPlotIndex: Int,
)

class PlotPlanningViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(PlotPlanningUiState())
    val uiState: StateFlow<PlotPlanningUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<PlanningSnapshot>()
    private val redoStack = ArrayDeque<PlanningSnapshot>()
    private var dragOriginPoints: List<PlanningPoint>? = null

    init {
        loadProjectLibrary()
        loadSavedOrDefault()
    }

    fun importFromMapPlot(mapPlot: MeasuredPlot?) {
        if (mapPlot == null || mapPlot.points.size < 3) return
        val converted = PlotGeometryEngine.fromMeasuredMapPlot(mapPlot)
        undoStack.clear()
        redoStack.clear()
        _uiState.update {
            it.copy(
                projectName = mapPlot.label.ifBlank { "ম্যাপ প্লট" },
                plots = listOf(converted),
                originalPlots = listOf(converted),
                notes = emptyList(),
                selectedPlotIndex = 0,
                selectedTableIds = emptySet(),
                activeTab = PlanningTab.CANVAS,
                activeTool = PlanningTool.MOVE,
                drawingPoints = emptyList(),
                tapePoints = emptyList(),
                splitPoints = emptyList(),
                canUndo = false,
                canRedo = false,
                cameraResetVersion = it.cameraResetVersion + 1,
                statusMessage = "‘${converted.label}’ ম্যাপ থেকে প্ল্যানিং স্টুডিওতে আনা হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    private fun pushSnapshot(state: PlotPlanningUiState) {
        undoStack.addLast(
            PlanningSnapshot(
                plots = state.plots.map { it.copy(points = it.points.toList()) },
                notes = state.notes.toList(),
                selectedPlotIndex = state.selectedPlotIndex,
            )
        )
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val current = _uiState.value
        redoStack.addLast(
            PlanningSnapshot(
                plots = current.plots.map { it.copy(points = it.points.toList()) },
                notes = current.notes.toList(),
                selectedPlotIndex = current.selectedPlotIndex,
            )
        )
        val prev = undoStack.removeLast()
        _uiState.update {
            it.copy(
                plots = prev.plots,
                notes = prev.notes,
                selectedPlotIndex = prev.selectedPlotIndex.coerceIn(0, (prev.plots.size - 1).coerceAtLeast(0)),
                selectedTableIds = it.selectedTableIds.intersect(prev.plots.map { p -> p.id }.toSet()),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        persistCurrentStateSilent()
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val current = _uiState.value
        undoStack.addLast(
            PlanningSnapshot(
                plots = current.plots.map { it.copy(points = it.points.toList()) },
                notes = current.notes.toList(),
                selectedPlotIndex = current.selectedPlotIndex,
            )
        )
        val next = redoStack.removeLast()
        _uiState.update {
            it.copy(
                plots = next.plots,
                notes = next.notes,
                selectedPlotIndex = next.selectedPlotIndex.coerceIn(0, (next.plots.size - 1).coerceAtLeast(0)),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        persistCurrentStateSilent()
    }

    // ── Tabs, Toggles & Tools ──────────────────────────────────────────────
    fun setTab(tab: PlanningTab) = _uiState.update { it.copy(activeTab = tab) }
    fun setTableFilter(filter: PlanningTableFilter) = _uiState.update { it.copy(tableFilter = filter) }
    fun setTableSearchQuery(query: String) = _uiState.update { it.copy(tableSearchQuery = query) }

    fun setTool(tool: PlanningTool) = _uiState.update {
        it.copy(
            activeTool = tool,
            drawingPoints = if (tool == PlanningTool.DRAW_PLOT || tool == PlanningTool.DRAW_ROAD) it.drawingPoints else emptyList(),
            splitPoints = if (tool == PlanningTool.SPLIT_TWO_POINT || tool == PlanningTool.DIRECT_CUT) it.splitPoints else emptyList(),
        )
    }

    fun cycleUnit() {
        _uiState.update { it.copy(unit = it.unit.next()) }
        persistCurrentStateSilent()
    }

    fun rotateNorthStep() {
        _uiState.update { it.copy(northAngleDeg = (it.northAngleDeg + 45f) % 360f) }
        persistCurrentStateSilent()
    }

    fun resetNorth() {
        _uiState.update { it.copy(northAngleDeg = 0f) }
        persistCurrentStateSilent()
    }

    fun toggleGrid() = _uiState.update { it.copy(showGrid = !it.showGrid) }
    fun toggleDiagonals() = _uiState.update { it.copy(showDiagonals = !it.showDiagonals) }
    fun toggleAngles() {
        _uiState.update { it.copy(showAngles = !it.showAngles) }
        persistCurrentStateSilent()
    }
    fun toggleBearings() {
        _uiState.update { it.copy(showBearings = !it.showBearings) }
        persistCurrentStateSilent()
    }
    fun toggleSnap() {
        _uiState.update {
            val next = !it.snapEnabled
            it.copy(
                snapEnabled = next,
                statusMessage = if (next) "কর্নার ও গ্রিড স্ন্যাপ চালু হয়েছে" else "স্ন্যাপ বন্ধ করা হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    fun setDefaultRoadWidth(widthFt: Double) {
        _uiState.update { it.copy(defaultRoadWidthFt = widthFt.coerceIn(4.0, 40.0)) }
        persistCurrentStateSilent()
    }

    fun requestCameraReset() = _uiState.update { it.copy(cameraResetVersion = it.cameraResetVersion + 1) }
    fun focusPlotFromTable(plotId: String) {
        val idx = _uiState.value.plots.indexOfFirst { it.id == plotId }
        if (idx >= 0) {
            _uiState.update {
                it.copy(
                    selectedPlotIndex = idx,
                    activeTab = PlanningTab.CANVAS,
                    activeTool = PlanningTool.MOVE,
                )
            }
        }
    }

    fun setShowSubdivideSheet(show: Boolean) = _uiState.update { it.copy(showSubdivideSheet = show, showOverflowMenu = false) }
    fun setShowAddTemplateSheet(show: Boolean) = _uiState.update { it.copy(showAddTemplateSheet = show, showOverflowMenu = false) }
    fun setShowDesignBySidesDialog(show: Boolean) = _uiState.update { it.copy(showDesignBySidesDialog = show, showAddTemplateSheet = false) }
    fun setShowPlotEditDialog(show: Boolean) = _uiState.update { it.copy(showPlotEditDialog = show) }
    fun setShowProjectsSheet(show: Boolean) = _uiState.update { it.copy(showProjectsSheet = show, showOverflowMenu = false) }
    fun setShowPrintDialog(show: Boolean) = _uiState.update { it.copy(showPrintDialog = show, showOverflowMenu = false) }
    fun setShowConfirmClearDialog(show: Boolean) = _uiState.update { it.copy(showConfirmClearDialog = show, showOverflowMenu = false) }
    fun setShowConfirmResetDialog(show: Boolean) = _uiState.update { it.copy(showConfirmResetDialog = show, showOverflowMenu = false) }
    fun setShowOverflowMenu(show: Boolean) = _uiState.update { it.copy(showOverflowMenu = show) }
    fun dismissAddNoteDialog() = _uiState.update { it.copy(showAddNoteDialog = false, pendingNotePosition = null) }
    fun clearStatusMessage() = _uiState.update { it.copy(statusMessage = null) }

    fun updatePrintOptions(opts: PlanningPrintOptions) {
        _uiState.update { it.copy(printOptions = opts) }
        persistCurrentStateSilent()
    }

    // ── Canvas Tap & Drag Interactions ─────────────────────────────────────
    fun onCanvasTap(worldPt: PlanningPoint) {
        val current = _uiState.value
        when (current.activeTool) {
            PlanningTool.MOVE, PlanningTool.MOVE_WHOLE_PLOT -> {
                val hitIdx = current.plots.indexOfLast { PlotGeometryEngine.pointInPolygon(worldPt, it.points) }
                if (hitIdx >= 0) _uiState.update { it.copy(selectedPlotIndex = hitIdx) }
            }
            PlanningTool.DRAW_PLOT, PlanningTool.DRAW_ROAD -> {
                _uiState.update { it.copy(drawingPoints = it.drawingPoints + worldPt) }
            }
            PlanningTool.TAPE_MEASURE -> {
                _uiState.update { it.copy(tapePoints = it.tapePoints + worldPt) }
            }
            PlanningTool.SPLIT_TWO_POINT, PlanningTool.DIRECT_CUT -> {
                val nextPts = current.splitPoints + worldPt
                if (nextPts.size >= 2) {
                    applyLineSplit(nextPts[0], nextPts[1])
                } else {
                    _uiState.update { it.copy(splitPoints = nextPts) }
                }
            }
            PlanningTool.ADD_VERTEX -> {
                insertVertexOnNearestEdge(worldPt)
            }
            PlanningTool.DELETE_VERTEX -> {
                deleteNearestVertexOnSelectedPlot(worldPt)
            }
        }
    }

    fun onVertexDragged(plotIndex: Int, vertexIndex: Int, newPoint: PlanningPoint) {
        _uiState.update { current ->
            if (plotIndex !in current.plots.indices) return@update current
            val plot = current.plots[plotIndex]
            if (vertexIndex !in plot.points.indices) return@update current
            val pts = plot.points.toMutableList().apply { set(vertexIndex, newPoint) }
            val updated = current.plots.toMutableList().apply { set(plotIndex, plot.copy(points = pts)) }
            current.copy(plots = updated, selectedPlotIndex = plotIndex)
        }
    }

    fun onVertexDragStart() {
        pushSnapshot(_uiState.value)
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false) }
    }

    fun onVertexDragEnd() = persistCurrentStateSilent()

    fun onWholePlotDragStart(plotIndex: Int) {
        val current = _uiState.value
        val plot = current.plots.getOrNull(plotIndex) ?: return
        dragOriginPoints = plot.points.toList()
        pushSnapshot(current)
        _uiState.update { it.copy(selectedPlotIndex = plotIndex, canUndo = undoStack.isNotEmpty(), canRedo = false) }
    }

    fun onWholePlotDragged(plotIndex: Int, totalDx: Double, totalDy: Double) {
        val origin = dragOriginPoints ?: return
        _uiState.update { current ->
            if (plotIndex !in current.plots.indices) return@update current
            val plot = current.plots[plotIndex]
            val moved = origin.map { PlanningPoint(it.x + totalDx, it.y + totalDy) }
            val updated = current.plots.toMutableList().apply { set(plotIndex, plot.copy(points = moved)) }
            current.copy(plots = updated)
        }
    }

    fun onWholePlotDragEnd() {
        dragOriginPoints = null
        persistCurrentStateSilent()
    }

    fun onTapForNote(worldPt: PlanningPoint) {
        _uiState.update { it.copy(showAddNoteDialog = true, pendingNotePosition = worldPt) }
    }

    fun addNote(text: String) {
        val current = _uiState.value
        val pos = current.pendingNotePosition ?: PlanningPoint(0.0, 0.0)
        if (text.isBlank()) {
            dismissAddNoteDialog()
            return
        }
        pushSnapshot(current)
        _uiState.update {
            it.copy(
                notes = it.notes + PlanningNote(text = text.trim(), x = pos.x, y = pos.y),
                showAddNoteDialog = false,
                pendingNotePosition = null,
                activeTool = PlanningTool.MOVE,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "টেক্সট নোট যোগ হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    fun undoDrawingPoint() {
        _uiState.update { current ->
            when (current.activeTool) {
                PlanningTool.DRAW_PLOT, PlanningTool.DRAW_ROAD ->
                    current.copy(drawingPoints = current.drawingPoints.dropLast(1))
                PlanningTool.TAPE_MEASURE ->
                    current.copy(tapePoints = current.tapePoints.dropLast(1))
                PlanningTool.SPLIT_TWO_POINT, PlanningTool.DIRECT_CUT ->
                    current.copy(splitPoints = current.splitPoints.dropLast(1))
                else -> current
            }
        }
    }

    fun clearTape() = _uiState.update { it.copy(tapePoints = emptyList()) }

    fun finishDrawing() {
        val current = _uiState.value
        if (current.activeTool == PlanningTool.DRAW_ROAD) {
            if (current.drawingPoints.size < 2) {
                _uiState.update { it.copy(statusMessage = "রাস্তা আঁকতে কমপক্ষে ২টি বিন্দু দিন") }
                return
            }
            val roadCount = current.plots.count { it.isRoad } + 1
            val roadPlot = PlotGeometryEngine.buildRoadStripFromPolyline(
                current.drawingPoints,
                widthFt = current.defaultRoadWidthFt,
                label = "রাস্তা ${toBengaliDigits(roadCount)}",
            ) ?: return
            pushSnapshot(current)
            _uiState.update {
                it.copy(
                    plots = it.plots + roadPlot,
                    selectedPlotIndex = it.plots.size,
                    drawingPoints = emptyList(),
                    activeTool = PlanningTool.MOVE,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = false,
                    statusMessage = "নতুন রাস্তা (${toBengaliDigits("%.0f".format(current.defaultRoadWidthFt))}') যোগ হয়েছে",
                )
            }
            persistCurrentStateSilent()
            return
        }
        if (current.drawingPoints.size < 3) {
            _uiState.update { it.copy(statusMessage = "প্লট তৈরি করতে কমপক্ষে ৩টি বিন্দু দিন") }
            return
        }
        pushSnapshot(current)
        val n = current.nonRoadPlotCount + 1
        val palette = PLANNING_FILL_PALETTE[(n - 1) % PLANNING_FILL_PALETTE.size]
        val newPlot = PlanningPlot(
            label = "প্লট ${toBengaliDigits(n)}",
            subLabel = "কাস্টম ড্রয়িং",
            colorArgb = palette.first,
            strokeArgb = palette.second,
            points = PlotGeometryEngine.ensureConsistentWinding(current.drawingPoints),
        )
        _uiState.update {
            it.copy(
                plots = it.plots + newPlot,
                selectedPlotIndex = it.plots.size,
                drawingPoints = emptyList(),
                activeTool = PlanningTool.MOVE,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "‘${newPlot.label}’ তৈরি হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    private fun applyLineSplit(a: PlanningPoint, b: PlanningPoint) {
        val current = _uiState.value
        val idx = current.selectedPlotIndex.coerceIn(0, (current.plots.size - 1).coerceAtLeast(0))
        val target = current.plots.getOrNull(idx) ?: return
        val result = PlotGeometryEngine.splitPlotByLine(target, a, b)
        if (result.size < 2) {
            _uiState.update {
                it.copy(
                    splitPoints = emptyList(),
                    statusMessage = "কাটিং লাইনটি প্লটের ভেতর দিয়ে যায়নি — আবার চেষ্টা করুন",
                )
            }
            return
        }
        pushSnapshot(current)
        val newList = current.plots.toMutableList().apply {
            removeAt(idx)
            addAll(idx, result)
        }
        val origA = PlotGeometryEngine.areaSqFeet(target.points)
        val sumA = result.sumOf { PlotGeometryEngine.areaSqFeet(it.points) }
        val diff = kotlin.math.abs(origA - sumA)
        _uiState.update {
            it.copy(
                plots = newList,
                selectedPlotIndex = idx,
                splitPoints = emptyList(),
                activeTool = PlanningTool.MOVE,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "প্লট ২ ভাগে ভাগ হয়েছে (মিল যাচাই ±${toBengaliDigits("%.2f".format(diff))} ব.ফু.)",
            )
        }
        persistCurrentStateSilent()
    }

    private fun insertVertexOnNearestEdge(pt: PlanningPoint) {
        val current = _uiState.value
        val idx = current.selectedPlotIndex.coerceIn(0, (current.plots.size - 1).coerceAtLeast(0))
        val plot = current.plots.getOrNull(idx) ?: return
        if (plot.points.size < 3) return
        var bestEdge = 0
        var bestDist = Double.MAX_VALUE
        for (i in plot.points.indices) {
            val a = plot.points[i]
            val b = plot.points[(i + 1) % plot.points.size]
            val d = PlotGeometryEngine.pointToSegmentDistance(pt, a, b)
            if (d < bestDist) {
                bestDist = d
                bestEdge = i
            }
        }
        pushSnapshot(current)
        val pts = plot.points.toMutableList().apply { add(bestEdge + 1, pt) }
        val updated = current.plots.toMutableList().apply { set(idx, plot.copy(points = pts)) }
        _uiState.update {
            it.copy(
                plots = updated,
                activeTool = PlanningTool.MOVE,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "নতুন বিন্দু যোগ হয়েছে — টেনে ঠিক করতে পারেন",
            )
        }
        persistCurrentStateSilent()
    }

    fun deleteVertexOnSelectedPlot(vertexIndex: Int) {
        val current = _uiState.value
        val idx = current.selectedPlotIndex.coerceIn(0, (current.plots.size - 1).coerceAtLeast(0))
        val plot = current.plots.getOrNull(idx) ?: return
        if (vertexIndex !in plot.points.indices) return
        if (plot.points.size <= 3) {
            _uiState.update {
                it.copy(statusMessage = "প্লটে কমপক্ষে ৩টি বিন্দু থাকতে হবে — আর মুছা যাবে না")
            }
            return
        }
        pushSnapshot(current)
        val pts = plot.points.toMutableList().apply { removeAt(vertexIndex) }
        val updated = current.plots.toMutableList().apply { set(idx, plot.copy(points = pts)) }
        _uiState.update {
            it.copy(
                plots = updated,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "১টি বিন্দু/বাহু মুছে ফেলা হয়েছে (মোট ${toBengaliDigits(pts.size)}টি কোণা বাকি)",
            )
        }
        persistCurrentStateSilent()
    }

    private fun deleteNearestVertexOnSelectedPlot(pt: PlanningPoint) {
        val current = _uiState.value
        val idx = current.selectedPlotIndex.coerceIn(0, (current.plots.size - 1).coerceAtLeast(0))
        val plot = current.plots.getOrNull(idx) ?: return
        val nearestIdx = plot.points.indices.minByOrNull { PlotGeometryEngine.distance(plot.points[it], pt) } ?: return
        deleteVertexOnSelectedPlot(nearestIdx)
    }

    // ── Quick Plot Edit Actions ────────────────────────────────────────────
    fun updateSelectedPlotStyle(label: String, subLabel: String, fillArgb: Int, strokeArgb: Int) {
        val current = _uiState.value
        val idx = current.selectedPlotIndex
        val plot = current.plots.getOrNull(idx) ?: return
        pushSnapshot(current)
        val updated = current.plots.toMutableList().apply {
            set(
                idx,
                plot.copy(
                    label = label.trim().ifBlank { plot.label },
                    subLabel = subLabel.trim(),
                    colorArgb = fillArgb,
                    strokeArgb = strokeArgb,
                )
            )
        }
        _uiState.update {
            it.copy(
                plots = updated,
                showPlotEditDialog = false,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "‘${label.trim().ifBlank { plot.label }}’ আপডেট হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    fun duplicateSelectedPlot() {
        val current = _uiState.value
        val plot = current.selectedPlot ?: return
        pushSnapshot(current)
        val copyPlot = plot.copy(
            id = UUID.randomUUID().toString(),
            label = "${plot.label} (কপি)",
            points = plot.points.map { PlanningPoint(it.x + 8.0, it.y + 8.0) },
        )
        _uiState.update {
            it.copy(
                plots = it.plots + copyPlot,
                selectedPlotIndex = it.plots.size,
                showPlotEditDialog = false,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "‘${copyPlot.label}’ তৈরি হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    fun deleteSelectedPlot() {
        val current = _uiState.value
        val idx = current.selectedPlotIndex
        val plot = current.plots.getOrNull(idx) ?: return
        pushSnapshot(current)
        val updated = current.plots.toMutableList().apply { removeAt(idx) }
        _uiState.update {
            it.copy(
                plots = updated,
                selectedPlotIndex = (idx - 1).coerceAtLeast(0),
                selectedTableIds = it.selectedTableIds - plot.id,
                showPlotEditDialog = false,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "‘${plot.label}’ মুছে ফেলা হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    fun deleteSelectedTablePlots() {
        val current = _uiState.value
        if (current.selectedTableIds.isEmpty()) return
        pushSnapshot(current)
        val removedCount = current.plots.count { it.id in current.selectedTableIds }
        val remaining = current.plots.filterNot { it.id in current.selectedTableIds }
        _uiState.update {
            it.copy(
                plots = remaining,
                selectedPlotIndex = 0,
                selectedTableIds = emptySet(),
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "${toBengaliDigits(removedCount)}টি প্লট মুছে ফেলা হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    // ── Smart Subdivision, Templates & Side-Length Design ──────────────────
    fun applySmartSubdivision(
        refEdgeIndex: Int?,
        weights: List<Double>,
        customNames: List<String>,
        roadOption: RoadOption,
        roadWidthFt: Double,
        keepSerial: Boolean,
    ) {
        val current = _uiState.value
        val idx = current.selectedPlotIndex.coerceIn(0, (current.plots.size - 1).coerceAtLeast(0))
        val target = current.plots.getOrNull(idx) ?: return
        val res = PlotGeometryEngine.subdividePlotDetailed(
            plot = target,
            refEdgeIndex = refEdgeIndex,
            weights = weights,
            customNames = customNames,
            roadOption = roadOption,
            roadWidthFt = roadWidthFt,
            keepSerial = keepSerial,
        )
        if (res.pieces.size == 1 && res.pieces.first().id == target.id) {
            _uiState.update {
                it.copy(
                    statusMessage = res.warningBn ?: "প্লটটি ভাগ করা যায়নি — অন্য বাহু বা মাপ চেষ্টা করুন।",
                )
            }
            return
        }
        pushSnapshot(current)
        val updated = current.plots.toMutableList().apply {
            removeAt(idx)
            addAll(idx, res.pieces)
        }
        val checkMsg = "মিল যাচাই: ±${toBengaliDigits("%.2f".format(res.errorSqFt))} ব.ফু."
        val status = if (res.warningBn != null) {
            "ভাগ সম্পন্ন ($checkMsg) • ${res.warningBn}"
        } else {
            "‘${target.label}’ নিখুঁতভাবে ভাগ হয়েছে ($checkMsg)"
        }
        _uiState.update {
            it.copy(
                plots = updated,
                selectedPlotIndex = idx,
                defaultRoadWidthFt = roadWidthFt,
                showSubdivideSheet = false,
                activeTool = PlanningTool.MOVE,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = status,
            )
        }
        persistCurrentStateSilent()
    }

    fun addTemplatePlot(template: PlotTemplate) {
        val current = _uiState.value
        pushSnapshot(current)
        val offset = (current.plots.size % 4) * 14.0
        val newPlot = PlotGeometryEngine.buildTemplate(
            template = template,
            plotNumber = current.nonRoadPlotCount + 1,
            offsetX = offset,
            offsetY = offset * 0.5,
        )
        _uiState.update {
            it.copy(
                plots = it.plots + newPlot,
                selectedPlotIndex = it.plots.size,
                showAddTemplateSheet = false,
                cameraResetVersion = it.cameraResetVersion + 1,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "‘${newPlot.label}’ যোগ হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    fun addPlotFromSides(label: String, sides: List<Double>, diagonalFt: Double?, replaceSelected: Boolean = false) {
        val current = _uiState.value
        val targetIdx = current.selectedPlotIndex
        val existingPlot = if (replaceSelected) current.plots.getOrNull(targetIdx)?.takeUnless { it.isRoad } else null
        val fallbackLabel = existingPlot?.label ?: "প্লট ${toBengaliDigits(current.nonRoadPlotCount + 1)}"
        val result = PlotGeometryEngine.buildPolygonFromSidesDetailed(
            sides = sides,
            label = label.trim().ifBlank { fallbackLabel },
            diagonalFt = diagonalFt,
            offsetX = if (existingPlot != null) 0.0 else (current.plots.size % 3) * 16.0,
            offsetY = 0.0,
        )
        val built = result.plot
        if (built == null) {
            _uiState.update { it.copy(statusMessage = result.messageBn) }
            return
        }
        pushSnapshot(current)
        if (existingPlot != null) {
            val oldCx = existingPlot.points.map { it.x }.average()
            val oldCy = existingPlot.points.map { it.y }.average()
            val newCx = built.points.map { it.x }.average()
            val newCy = built.points.map { it.y }.average()
            val recentered = built.points.map { PlanningPoint(it.x + (oldCx - newCx), it.y + (oldCy - newCy)) }
            val replaced = existingPlot.copy(
                label = built.label,
                points = recentered,
            )
            val updated = current.plots.toMutableList().apply { set(targetIdx, replaced) }
            _uiState.update {
                it.copy(
                    plots = updated,
                    selectedPlotIndex = targetIdx,
                    showDesignBySidesDialog = false,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = false,
                    statusMessage = "‘${replaced.label}’ নতুন বাহুতে আপডেট হয়েছে",
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    plots = it.plots + built,
                    selectedPlotIndex = it.plots.size,
                    showDesignBySidesDialog = false,
                    cameraResetVersion = it.cameraResetVersion + 1,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = false,
                    statusMessage = result.messageBn,
                )
            }
        }
        persistCurrentStateSilent()
    }

    fun toggleTableSelection(plotId: String) {
        _uiState.update { current ->
            val set = current.selectedTableIds.toMutableSet()
            if (!set.add(plotId)) set.remove(plotId)
            current.copy(selectedTableIds = set)
        }
    }

    fun toggleSelectAllTable(visibleIds: List<String>) {
        _uiState.update { current ->
            val targetSet = visibleIds.toSet()
            val allVisibleSelected = targetSet.isNotEmpty() && targetSet.all { it in current.selectedTableIds }
            val next = if (allVisibleSelected) {
                current.selectedTableIds - targetSet
            } else {
                current.selectedTableIds + targetSet
            }
            current.copy(selectedTableIds = next)
        }
    }

    fun resetToOriginalPlotConfirmed() {
        val current = _uiState.value
        pushSnapshot(current)
        _uiState.update {
            it.copy(
                plots = current.originalPlots.map { p -> p.copy(points = p.points.toList()) },
                selectedPlotIndex = 0,
                selectedTableIds = emptySet(),
                activeTool = PlanningTool.MOVE,
                showConfirmResetDialog = false,
                showOverflowMenu = false,
                cameraResetVersion = it.cameraResetVersion + 1,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "মূল দাগে ফিরিয়ে আনা হয়েছে",
            )
        }
        persistCurrentStateSilent()
    }

    fun clearAllPlotsConfirmed() {
        val current = _uiState.value
        pushSnapshot(current)
        _uiState.update {
            it.copy(
                plots = emptyList(),
                notes = emptyList(),
                selectedPlotIndex = 0,
                selectedTableIds = emptySet(),
                drawingPoints = emptyList(),
                tapePoints = emptyList(),
                splitPoints = emptyList(),
                showConfirmClearDialog = false,
                showOverflowMenu = false,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false,
                statusMessage = "সব প্লট মুছে ফেলা হয়েছে — নতুন প্লট যোগ করুন",
            )
        }
        persistCurrentStateSilent()
    }

    // ── Local Offline Full Persistence & Multi-Project Library ─────────────
    fun saveProjectLocally(customName: String? = null) {
        viewModelScope.launch {
            val s = _uiState.value
            val finalName = customName?.trim()?.takeIf { it.isNotBlank() } ?: s.projectName
            val payload = encodeStateJson(s.copy(projectName = finalName))
            prefs.edit().putString(KEY_ACTIVE_STATE, payload).apply()

            // Upsert into multi-project library
            val existing = s.savedProjects.toMutableList()
            val totalDec = s.totalAreaSqFeet / 435.6
            val newEntry = SavedPlanningProject(
                id = existing.firstOrNull { it.name == finalName }?.id ?: UUID.randomUUID().toString(),
                name = finalName,
                timestampMillis = System.currentTimeMillis(),
                plotCount = s.nonRoadPlotCount,
                totalDecimal = totalDec,
                payloadJson = payload,
            )
            existing.removeAll { it.id == newEntry.id }
            existing.add(0, newEntry)
            val trimmed = existing.take(20)
            persistProjectLibrary(trimmed)
            _uiState.update {
                it.copy(
                    projectName = finalName,
                    savedProjects = trimmed,
                    statusMessage = "‘$finalName’ ফোনে সংরক্ষিত হয়েছে",
                )
            }
        }
    }

    fun openSavedProject(project: SavedPlanningProject) {
        decodeStateJson(project.payloadJson)?.let { restored ->
            undoStack.clear()
            redoStack.clear()
            prefs.edit().putString(KEY_ACTIVE_STATE, project.payloadJson).apply()
            _uiState.update {
                restored.copy(
                    savedProjects = it.savedProjects,
                    showProjectsSheet = false,
                    canUndo = false,
                    canRedo = false,
                    cameraResetVersion = it.cameraResetVersion + 1,
                    statusMessage = "‘${project.name}’ খোলা হয়েছে",
                )
            }
        }
    }

    fun deleteSavedProject(projectId: String) {
        val updated = _uiState.value.savedProjects.filterNot { it.id == projectId }
        persistProjectLibrary(updated)
        _uiState.update { it.copy(savedProjects = updated, statusMessage = "সংরক্ষিত প্রজেক্ট মুছে ফেলা হয়েছে") }
    }

    private fun persistCurrentStateSilent() {
        val payload = encodeStateJson(_uiState.value)
        prefs.edit().putString(KEY_ACTIVE_STATE, payload).apply()
    }

    private fun encodeStateJson(s: PlotPlanningUiState): String = JSONObject().apply {
        put("projectName", s.projectName)
        put("unit", s.unit.name)
        put("northAngleDeg", s.northAngleDeg.toDouble())
        put("snapEnabled", s.snapEnabled)
        put("showAngles", s.showAngles)
        put("showBearings", s.showBearings)
        put("roadWidthFt", s.defaultRoadWidthFt)
        put("mouza", s.printOptions.mouzaName)
        put("jl", s.printOptions.jlNo)
        put("surveyNote", s.printOptions.surveyorNote)
        put("plots", encodePlotsArray(s.plots))
        put("originalPlots", encodePlotsArray(s.originalPlots))
        put("notes", JSONArray().apply {
            s.notes.forEach { n ->
                put(JSONObject().put("id", n.id).put("text", n.text).put("x", n.x).put("y", n.y))
            }
        })
    }.toString()

    private fun encodePlotsArray(plots: List<PlanningPlot>): JSONArray = JSONArray().apply {
        plots.forEach { p ->
            put(
                JSONObject().apply {
                    put("id", p.id)
                    put("label", p.label)
                    put("sub", p.subLabel)
                    put("fill", p.colorArgb)
                    put("stroke", p.strokeArgb)
                    put("road", p.isRoad)
                    put("pts", JSONArray().apply {
                        p.points.forEach { pt -> put(JSONObject().put("x", pt.x).put("y", pt.y)) }
                    })
                }
            )
        }
    }

    private fun decodePlotsArray(arr: JSONArray?): List<PlanningPlot> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ptsArr = o.optJSONArray("pts") ?: continue
                val pts = buildList {
                    for (j in 0 until ptsArr.length()) {
                        val po = ptsArr.optJSONObject(j) ?: continue
                        add(PlanningPoint(po.optDouble("x"), po.optDouble("y")))
                    }
                }
                if (pts.size >= 3) {
                    add(
                        PlanningPlot(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            label = o.optString("label", "প্লট ${i + 1}"),
                            subLabel = o.optString("sub", ""),
                            colorArgb = o.optInt("fill", PLANNING_FILL_PALETTE[0].first),
                            strokeArgb = o.optInt("stroke", PLANNING_FILL_PALETTE[0].second),
                            points = pts,
                            isRoad = o.optBoolean("road", false),
                        )
                    )
                }
            }
        }
    }

    private fun decodeStateJson(raw: String): PlotPlanningUiState? = runCatching {
        val o = JSONObject(raw)
        val plots = decodePlotsArray(o.optJSONArray("plots"))
        val orig = decodePlotsArray(o.optJSONArray("originalPlots")).ifEmpty { plots }
        val notesArr = o.optJSONArray("notes")
        val notes = buildList {
            if (notesArr != null) {
                for (i in 0 until notesArr.length()) {
                    val no = notesArr.optJSONObject(i) ?: continue
                    add(
                        PlanningNote(
                            id = no.optString("id", UUID.randomUUID().toString()),
                            text = no.optString("text", ""),
                            x = no.optDouble("x"),
                            y = no.optDouble("y"),
                        )
                    )
                }
            }
        }
        val unit = runCatching { PlanningUnit.valueOf(o.optString("unit", PlanningUnit.FEET.name)) }.getOrDefault(PlanningUnit.FEET)
        PlotPlanningUiState(
            projectName = o.optString("projectName", "নতুন প্ল্যানিং প্রজেক্ট"),
            unit = unit,
            northAngleDeg = o.optDouble("northAngleDeg", 0.0).toFloat(),
            snapEnabled = o.optBoolean("snapEnabled", true),
            showAngles = o.optBoolean("showAngles", false),
            showBearings = o.optBoolean("showBearings", false),
            defaultRoadWidthFt = o.optDouble("roadWidthFt", 8.0),
            plots = plots,
            originalPlots = orig,
            notes = notes,
            printOptions = PlanningPrintOptions(
                mouzaName = o.optString("mouza", ""),
                jlNo = o.optString("jl", ""),
                surveyorNote = o.optString("surveyNote", ""),
            ),
        )
    }.getOrNull()

    private fun loadSavedOrDefault() {
        val activeRaw = prefs.getString(KEY_ACTIVE_STATE, null)
        if (activeRaw != null) {
            decodeStateJson(activeRaw)?.let { restored ->
                _uiState.update { restored.copy(savedProjects = it.savedProjects) }
                return
            }
        }
        // Backward compatibility: migrate legacy plots-only JSON
        val legacyRaw = prefs.getString(KEY_PLOTS_LEGACY, null) ?: return
        runCatching {
            val loaded = decodePlotsArray(JSONArray(legacyRaw))
            if (loaded.isNotEmpty()) {
                _uiState.update { it.copy(plots = loaded, originalPlots = loaded) }
            }
        }
    }

    private fun persistProjectLibrary(list: List<SavedPlanningProject>) {
        val arr = JSONArray().apply {
            list.forEach { p ->
                put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("ts", p.timestampMillis)
                        put("count", p.plotCount)
                        put("dec", p.totalDecimal)
                        put("payload", p.payloadJson)
                    }
                )
            }
        }
        prefs.edit().putString(KEY_PROJECT_LIBRARY, arr.toString()).apply()
    }

    private fun loadProjectLibrary() {
        val raw = prefs.getString(KEY_PROJECT_LIBRARY, null) ?: return
        runCatching {
            val arr = JSONArray(raw)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        SavedPlanningProject(
                            id = o.optString("id"),
                            name = o.optString("name", "প্রজেক্ট ${i + 1}"),
                            timestampMillis = o.optLong("ts"),
                            plotCount = o.optInt("count"),
                            totalDecimal = o.optDouble("dec"),
                            payloadJson = o.optString("payload"),
                        )
                    )
                }
            }
            _uiState.update { it.copy(savedProjects = list) }
        }
    }

    companion object {
        private const val PREFS_NAME = "plot_planning_prefs"
        private const val KEY_PLOTS_LEGACY = "saved_plots_json"
        private const val KEY_ACTIVE_STATE = "active_state_v2_json"
        private const val KEY_PROJECT_LIBRARY = "project_library_v2_json"
    }
}
