package com.example.ui.mapnoksha

import com.example.ui.common.MeasureTool
import com.example.ui.common.MeasuredPlot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.osmdroid.util.GeoPoint

private data class MeasureSnapshot(
    val plots: List<MeasuredPlot>,
    val activePlotIndex: Int,
    val tapePoints: List<GeoPoint>,
)

/**
 * Encapsulates plot/tape drawing, dragging, and undo/redo stacks for [MapNokshaViewModel].
 */
internal class MapNokshaMeasureController(
    private val uiState: MutableStateFlow<MapNokshaUiState>,
    private val onPersistHistory: () -> Unit,
) {
    private val undoStack = ArrayDeque<MeasureSnapshot>()
    private val redoStack = ArrayDeque<MeasureSnapshot>()

    fun clearStacks() {
        undoStack.clear()
        redoStack.clear()
    }

    private fun pushSnapshot(state: MapNokshaUiState) {
        undoStack.addLast(
            MeasureSnapshot(
                plots = state.plots.map { it.copy(points = it.points.toList()) },
                activePlotIndex = state.activePlotIndex,
                tapePoints = state.tapePoints.toList(),
            )
        )
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
    }

    fun onMapTapped(point: GeoPoint) {
        val current = uiState.value
        when (current.measureTool) {
            MeasureTool.PAN_ZOOM -> return
            MeasureTool.PLOT_AREA -> {
                pushSnapshot(current)
                val updatedPlots = current.plots.toMutableList()
                val idx = current.activePlotIndex.coerceIn(0, updatedPlots.lastIndex)
                val target = updatedPlots[idx]
                updatedPlots[idx] = target.copy(points = target.points + point)
                uiState.update {
                    it.copy(
                        plots = updatedPlots,
                        canUndoMeasure = undoStack.isNotEmpty(),
                        canRedoMeasure = false,
                    )
                }
                if (updatedPlots[idx].points.size >= 3) onPersistHistory()
            }
            MeasureTool.TAPE_DISTANCE -> {
                pushSnapshot(current)
                uiState.update {
                    it.copy(
                        tapePoints = it.tapePoints + point,
                        canUndoMeasure = undoStack.isNotEmpty(),
                        canRedoMeasure = false,
                    )
                }
            }
        }
    }

    fun onPlotVertexDragged(plotIndex: Int, vertexIndex: Int, newPoint: GeoPoint) {
        uiState.update { current ->
            if (plotIndex !in current.plots.indices) return@update current
            val plot = current.plots[plotIndex]
            if (vertexIndex !in plot.points.indices) return@update current
            val updatedPts = plot.points.toMutableList().apply { set(vertexIndex, newPoint) }
            val updatedPlots = current.plots.toMutableList().apply {
                set(plotIndex, plot.copy(points = updatedPts))
            }
            current.copy(plots = updatedPlots)
        }
    }

    fun onTapeVertexDragged(vertexIndex: Int, newPoint: GeoPoint) {
        uiState.update { current ->
            if (vertexIndex !in current.tapePoints.indices) return@update current
            val updated = current.tapePoints.toMutableList().apply { set(vertexIndex, newPoint) }
            current.copy(tapePoints = updated)
        }
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val current = uiState.value
        redoStack.addLast(
            MeasureSnapshot(
                plots = current.plots.map { it.copy(points = it.points.toList()) },
                activePlotIndex = current.activePlotIndex,
                tapePoints = current.tapePoints.toList(),
            )
        )
        val prev = undoStack.removeLast()
        uiState.update {
            it.copy(
                plots = prev.plots,
                activePlotIndex = prev.activePlotIndex.coerceIn(0, prev.plots.lastIndex),
                tapePoints = prev.tapePoints,
                canUndoMeasure = undoStack.isNotEmpty(),
                canRedoMeasure = redoStack.isNotEmpty(),
            )
        }
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        val current = uiState.value
        undoStack.addLast(
            MeasureSnapshot(
                plots = current.plots.map { it.copy(points = it.points.toList()) },
                activePlotIndex = current.activePlotIndex,
                tapePoints = current.tapePoints.toList(),
            )
        )
        val next = redoStack.removeLast()
        uiState.update {
            it.copy(
                plots = next.plots,
                activePlotIndex = next.activePlotIndex.coerceIn(0, next.plots.lastIndex),
                tapePoints = next.tapePoints,
                canUndoMeasure = undoStack.isNotEmpty(),
                canRedoMeasure = redoStack.isNotEmpty(),
            )
        }
    }

    fun addNewPlot() {
        val current = uiState.value
        pushSnapshot(current)
        val newPlot = MapNokshaRestoreHelper.newPlot(current.plots.size + 1)
        uiState.update {
            it.copy(
                plots = it.plots + newPlot,
                activePlotIndex = it.plots.size,
                measureTool = MeasureTool.PLOT_AREA,
                canUndoMeasure = undoStack.isNotEmpty(),
                canRedoMeasure = false,
            )
        }
    }

    fun selectPlot(index: Int) {
        uiState.update {
            it.copy(
                activePlotIndex = index.coerceIn(0, it.plots.lastIndex),
                measureTool = MeasureTool.PLOT_AREA,
            )
        }
    }

    fun clearActivePlot() {
        val current = uiState.value
        pushSnapshot(current)
        if (current.measureTool == MeasureTool.TAPE_DISTANCE) {
            uiState.update {
                it.copy(
                    tapePoints = emptyList(),
                    canUndoMeasure = undoStack.isNotEmpty(),
                    canRedoMeasure = false,
                )
            }
            onPersistHistory()
            return
        }
        val updatedPlots = current.plots.toMutableList()
        val idx = current.activePlotIndex.coerceIn(0, updatedPlots.lastIndex)
        updatedPlots[idx] = updatedPlots[idx].copy(points = emptyList())
        uiState.update {
            it.copy(
                plots = updatedPlots,
                canUndoMeasure = undoStack.isNotEmpty(),
                canRedoMeasure = false,
            )
        }
        onPersistHistory()
    }
}
