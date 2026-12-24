package com.example.ui.autodag

import com.example.model.PointFData
import com.example.model.toBengaliDigits
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import kotlin.math.hypot

/**
 * Extension actions on AutoDagViewModel for the pro video-inspired workflows:
 * - 2-point scale calibration dialog confirmation
 * - Live RF denominator stepping (e.g., 3960 -> 3990)
 * - Manual polygon draw mode ("দাগ পরিমাপ")
 * - In-canvas 2-point polygon split ("২ বিন্দুতে ভাগ")
 * - Interactive CAD Print Studio & metadata update
 */
internal fun AutoDagViewModel.confirmScaleCalibration(distance: Float, unit: AutoDagCalibrationUnit) {
    val px = uiStateMutable.value.pendingScaleLinePx ?: return
    val knownFeet = (distance * unit.feetFactor).coerceAtLeast(1f)
    val newPxPerChain = (px / knownFeet * 66f).coerceIn(8f, 2500f)
    val feetPerPx = 66f / newPxPerChain
    uiStateMutable.update {
        it.copy(
            pendingScaleLinePx = null,
            scaleLinePoints = emptyList(),
            calibrationDistance = distance.coerceIn(1f, 5000f),
            calibrationUnit = unit,
            pxPerChain = newPxPerChain,
            isScaleAutoFromPdf = false,
            activeTool = AutoDagToolMode.AUTO_FILL,
            statusMessage = "স্কেল সফলভাবে ক্যালিব্রেট হয়েছে! (1px = ${AutoDagFormatter.formatPx(feetPerPx, 3)} ফুট)",
        )
    }
}

internal fun AutoDagViewModel.dismissScaleCalibration() {
    uiStateMutable.update { it.copy(pendingScaleLinePx = null, scaleLinePoints = emptyList()) }
}

internal fun AutoDagViewModel.adjustRfDenominator(targetRf: Int) {
    uiStateMutable.update {
        val clampedRf = targetRf.coerceIn(200, 25000)
        val basePx = it.baselinePxPerChain
        val newPx = (basePx * (it.scalePreset.rfDenominator / clampedRf.toFloat())).coerceIn(8f, 2500f)
        it.copy(pxPerChain = newPx, isScaleAutoFromPdf = false)
    }
}

internal fun AutoDagViewModel.undoLastManualPoint() {
    uiStateMutable.update {
        if (it.manualDrawPoints.isEmpty()) it
        else it.copy(manualDrawPoints = it.manualDrawPoints.dropLast(1))
    }
}

internal fun AutoDagViewModel.clearManualDraw() {
    uiStateMutable.update { it.copy(manualDrawPoints = emptyList()) }
}

internal fun AutoDagViewModel.finishManualPlot() {
    val state = uiStateMutable.value
    if (state.manualDrawPoints.size < 3) {
        uiStateMutable.update { it.copy(statusMessage = "দাগ সম্পন্ন করতে অন্তত ৩টি কোণা নির্বাচন করুন") }
        return
    }
    pushUndoSnapshotInternal()
    val num = state.nextPlotNumber
    val color = AUTO_DAG_PLOT_COLORS[state.plots.size % AUTO_DAG_PLOT_COLORS.size]
    val newPlot = AutoDagPlot(
        number = num,
        label = "দাগ ${toBengaliDigits(num.toString())}",
        colorArgb = color,
        points = state.manualDrawPoints,
    )
    uiStateMutable.update {
        it.copy(
            plots = it.plots + newPlot,
            selectedPlotId = newPlot.id,
            selectedColorArgb = color,
            nextPlotNumber = num + 1,
            manualDrawPoints = emptyList(),
            statusMessage = "${newPlot.label} (${AutoDagFormatter.formatArea(newPlot.areaSqFeet(it.feetPerPx), it.displaySettings.areaUnit)})",
        )
    }
}

internal fun AutoDagViewModel.toggleSplitMode() {
    uiStateMutable.update {
        if (it.selectedPlot == null) return@update it
        val next = !it.isSplitMode
        it.copy(
            isSplitMode = next,
            splitFirstPoint = null,
            isAddVertexMode = false,
            isDeleteVertexMode = false,
            isManualDiagonalMode = false,
            manualDiagonalStartVertex = -1,
            activeTool = if (next) AutoDagToolMode.AUTO_FILL else it.activeTool,
            statusMessage = if (next) "দাগের ১ম বিন্দুতে ট্যাপ করুন (যেখান থেকে ভাগ করবেন)" else null,
        )
    }
}

internal fun AutoDagViewModel.handleSplitTap(plot: AutoDagPlot, rawTap: PointFData) {
    val snapped = AutoDagSplitHelper.snapToPolygonBoundary(plot.points, rawTap, 42f)
    val first = uiStateMutable.value.splitFirstPoint
    if (first == null) {
        uiStateMutable.update {
            it.copy(
                splitFirstPoint = snapped,
                statusMessage = "এখন ২য় বিন্দুতে ট্যাপ করুন (বিপরীত বাহুতে)",
            )
        }
        return
    }
    val dist = hypot(snapped.x - first.x, snapped.y - first.y)
    if (dist < 10f) {
        uiStateMutable.update { it.copy(statusMessage = "২য় বিন্দুটি আরেকটু দূরে নির্বাচন করুন") }
        return
    }
    val split = AutoDagSplitHelper.splitPolygonByLine(plot.points, first, snapped)
    if (split == null) {
        uiStateMutable.update {
            it.copy(splitFirstPoint = null, statusMessage = "লাইনটি দাগের ২টি বাহু ছেদ করেনি—আবার চেষ্টা করুন")
        }
        return
    }
    pushUndoSnapshotInternal()
    val state = uiStateMutable.value
    val num1 = state.nextPlotNumber
    val num2 = num1 + 1
    val c1 = plot.colorArgb
    val colorCandidates = AUTO_DAG_PLOT_COLORS.filterNot { it == c1 }
    val c2 = colorCandidates[(state.plots.size + 1) % colorCandidates.size]
    val baseLabel = plot.label.replace(Regex("\\s*\\(বণ্টন\\s+[০-৯0-9]+\\)$"), "").trim().ifBlank { plot.label }
    val p1 = AutoDagPlot(number = num1, label = "$baseLabel (বণ্টন ১)", colorArgb = c1, points = split.first)
    val p2 = AutoDagPlot(number = num2, label = "$baseLabel (বণ্টন ২)", colorArgb = c2, points = split.second)
    val updatedPlots = state.plots.flatMap { p -> if (p.id == plot.id) listOf(p1, p2) else listOf(p) }
    uiStateMutable.update {
        it.copy(
            plots = updatedPlots,
            selectedPlotId = p1.id,
            nextPlotNumber = num2 + 1,
            isSplitMode = false,
            splitFirstPoint = null,
            statusMessage = "দাগ সফলভাবে ২ ভাগে বণ্টন হয়েছে!",
        )
    }
}

internal fun AutoDagViewModel.setShowPrintStudio(show: Boolean) {
    uiStateMutable.update { it.copy(showPrintStudio = show) }
}

internal fun AutoDagViewModel.updatePrintSettings(transform: (AutoDagPrintSettings) -> AutoDagPrintSettings) {
    uiStateMutable.update { it.copy(printSettings = transform(it.printSettings)) }
}

internal fun AutoDagViewModel.updateSessionMetadata(title: String, mouza: String, owner: String) {
    uiStateMutable.update {
        it.copy(
            sessionTitle = title.trim().ifBlank { it.sessionTitle },
            mouzaName = mouza.trim(),
            ownerName = owner.trim(),
        )
    }
}

internal fun AutoDagViewModel.triggerExportCadPdf() {
    val state = uiStateMutable.value
    if (state.isExportingPdf || state.sourceBitmap == null) return
    viewModelScope.launch {
        uiStateMutable.update {
            it.copy(
                isExportingPdf = true,
                showReportSheet = false,
                statusMessage = "প্রিন্ট স্টুডিও PDF তৈরি হচ্ছে...",
            )
        }
        runCatching {
            AutoDagCadPdfExporter.exportCadPdf(getApplication(), state)
        }.onSuccess { result ->
            uiStateMutable.update { it.copy(isExportingPdf = false, lastPdfExport = result) }
        }.onFailure { err ->
            uiStateMutable.update {
                it.copy(isExportingPdf = false, errorMessage = "PDF তৈরি করা যায়নি: ${err.message ?: ""}")
            }
        }
    }
}

internal fun AutoDagViewModel.setShowTriangulationSheet(show: Boolean) {
    uiStateMutable.update { it.copy(showTriangulationSheet = show) }
}

internal fun AutoDagViewModel.setSelectedPlotShowDiagonals(show: Boolean) {
    val sel = uiStateMutable.value.selectedPlot ?: return
    pushUndoSnapshotInternal()
    uiStateMutable.update {
        it.copy(plots = it.plots.map { p -> if (p.id == sel.id) p.copy(showDiagonals = show) else p })
    }
}

internal fun AutoDagViewModel.setSelectedPlotTriangulationStyle(style: TriangulationStyle) {
    val sel = uiStateMutable.value.selectedPlot ?: return
    pushUndoSnapshotInternal()
    uiStateMutable.update {
        it.copy(
            plots = it.plots.map { p ->
                if (p.id == sel.id) p.copy(triangulationStyle = style, showDiagonals = true) else p
            }
        )
    }
}

internal fun AutoDagViewModel.setSelectedPlotFanCorner(index: Int) {
    val sel = uiStateMutable.value.selectedPlot ?: return
    pushUndoSnapshotInternal()
    uiStateMutable.update {
        it.copy(
            plots = it.plots.map { p ->
                if (p.id == sel.id) p.copy(fanCornerIndex = index.coerceIn(0, (p.points.size - 1).coerceAtLeast(0)), showDiagonals = true) else p
            }
        )
    }
}

internal fun AutoDagViewModel.toggleManualDiagonalMode() {
    uiStateMutable.update {
        if (it.selectedPlot == null) return@update it
        val next = !it.isManualDiagonalMode
        it.copy(
            isManualDiagonalMode = next,
            manualDiagonalStartVertex = -1,
            isAddVertexMode = false,
            isDeleteVertexMode = false,
            isSplitMode = false,
            splitFirstPoint = null,
            activeTool = if (next) AutoDagToolMode.AUTO_FILL else it.activeTool,
            statusMessage = if (next) "কর্ণ আঁকতে দাগের ১ম কোণায় ট্যাপ করুন" else null,
        )
    }
}

internal fun AutoDagViewModel.clearSelectedPlotManualDiagonals() {
    val sel = uiStateMutable.value.selectedPlot ?: return
    pushUndoSnapshotInternal()
    uiStateMutable.update {
        it.copy(
            plots = it.plots.map { p -> if (p.id == sel.id) p.copy(manualDiagonals = emptyList()) else p },
            statusMessage = "ম্যানুয়াল কর্ণ মুছে ফেলা হয়েছে",
        )
    }
}

internal fun AutoDagViewModel.handleManualDiagonalTap(plot: AutoDagPlot, tap: PointFData) {
    val idx = AutoDagGeometryHelper.nearestVertexIndex(plot, tap)
    if (idx < 0) {
        uiStateMutable.update { it.copy(statusMessage = "দাগের যেকোনো একটি কোণার কাছে ট্যাপ করুন") }
        return
    }
    val start = uiStateMutable.value.manualDiagonalStartVertex
    if (start < 0) {
        uiStateMutable.update {
            it.copy(
                manualDiagonalStartVertex = idx,
                statusMessage = "${AutoDagTriangulationHelper.cornerLetter(idx)} নির্বাচিত — এখন অন্য কোণায় ট্যাপ করুন",
            )
        }
        return
    }
    val n = plot.points.size
    if (start == idx || (start + 1) % n == idx || (idx + 1) % n == start) {
        uiStateMutable.update {
            it.copy(
                manualDiagonalStartVertex = -1,
                statusMessage = "পাশাপাশি নয় এমন ২টি কোণা নির্বাচন করুন",
            )
        }
        return
    }
    pushUndoSnapshotInternal()
    val pair = if (start < idx) start to idx else idx to start
    uiStateMutable.update {
        it.copy(
            plots = it.plots.map { p ->
                if (p.id == plot.id) p.copy(
                    showDiagonals = true,
                    manualDiagonals = (p.manualDiagonals + pair).distinct(),
                ) else p
            },
            manualDiagonalStartVertex = -1,
            statusMessage = "কর্ণ ${AutoDagTriangulationHelper.cornerLetter(pair.first)}–${AutoDagTriangulationHelper.cornerLetter(pair.second)} যোগ হয়েছে!",
        )
    }
}

internal fun AutoDagViewModel.triggerExportFormat(format: AutoDagExportFormat) {
    val state = uiStateMutable.value
    if (state.plots.isEmpty() && format != AutoDagExportFormat.PNG && format != AutoDagExportFormat.JPG) {
        uiStateMutable.update { it.copy(statusMessage = "${format.labelBn} তৈরি করতে অন্তত ১টি দাগ চিহ্নিত করুন") }
        return
    }
    viewModelScope.launch {
        uiStateMutable.update { it.copy(statusMessage = "${format.labelBn} তৈরি হচ্ছে...") }
        runCatching {
            AutoDagCadExportHelper.exportAndShare(getApplication(), state, format)
        }.onSuccess { fileName ->
            uiStateMutable.update { it.copy(statusMessage = "সংরক্ষিত ও শেয়ার প্রস্তুত: $fileName") }
        }.onFailure { err ->
            uiStateMutable.update { it.copy(errorMessage = "${format.labelBn} তৈরি করা যায়নি: ${err.message ?: ""}") }
        }
    }
}
