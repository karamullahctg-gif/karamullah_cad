package com.example.ui.digitize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.components.AppUserGuideSheet
import com.example.ui.components.GuideTool
import com.example.ui.common.MeasuredPlot
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
internal fun MapDigitizeOverlaysAndDialogs(
    state: MapDigitizeUiState,
    vm: MapDigitizeViewModel,
    onOpenPlanning: (MeasuredPlot) -> Unit,
) {
    val context = LocalContext.current

    // History Bottom Sheet (unified with Pantagraph & Auto Dag)
    if (state.showHistorySheet) {
        MapDigitizeHistorySheet(
            entries = state.historyEntries,
            searchQuery = state.historySearchQuery,
            onSearchChange = vm::setHistorySearchQuery,
            onOpenHistory = vm::openHistoryEntry,
            onDeleteHistory = vm::deleteHistoryEntry,
            onDismiss = { vm.setShowHistorySheet(false) },
        )
    }

    // Contextual User Guide Sheet
    if (state.showGuideSheet) {
        AppUserGuideSheet(
            initialTool = GuideTool.MAP_DIGITIZE,
            onDismiss = { vm.setShowGuideSheet(false) },
        )
    }

    // Bottom sheets & dialogs
    if (state.showScaleSheet) {
        DigitizeScaleSheet(state, { vm.setShowScaleSheet(false) }, vm::applyScalePreset, vm::startScaleLineMode)
    }
    if (state.showDisplaySheet) {
        DigitizeDisplaySheet(
            settings = state.display,
            hasActiveCrop = state.activeRoiNorm != null,
            onDismiss = { vm.setShowDisplaySheet(false) },
            onChange = vm::updateDisplaySettings,
            onRescanWithSettings = { vm.startWholeSheetScan() },
            onRescanFullSheet = { vm.scanFullSheet() },
        )
    }
    if (state.showPlotDetailSheet && state.selectedPlot != null) {
        val plot = state.selectedPlot!!
        DigitizePlotDetailSheet(
            plot = plot,
            state = state,
            onDismiss = { vm.openPlotDetailSheet(false) },
            onSaveNumber = { num -> vm.savePlotNumber(plot.id, num) },
            onExportSinglePdf = { vm.exportSelectedOrAll("pdf", listOf(plot)) },
            onExportSingleDxf = { vm.exportSelectedOrAll("dxf", listOf(plot)) },
            onSendToPlanning = {
                vm.openPlotDetailSheet(false)
                onOpenPlanning(vm.buildPlotForPlanning(plot))
            },
            onDeletePlot = { vm.requestDeleteSinglePlot(plot.id) },
        )
    }
    if (state.showReviewDialog) {
        DigitizeReviewDialog(
            queue = state.reviewQueuePlots,
            allPlots = state.plots,
            thumbnail = state.activeThumbnailBitmap,
            onSelectPlot = vm::selectReviewPlot,
            onSaveAndNext = { id, num -> vm.savePlotNumber(id, num, clearReview = true) },
            onDismiss = vm::closeReviewQueue,
        )
    }
    if (state.showExportSheet) {
        DigitizeExportSheet(
            state = state,
            onDismiss = { vm.setShowExportSheet(false) },
            onScopeChange = vm::setExportScope,
            onPaperChange = vm::setExportPaper,
            onIncludeAreaChange = vm::setExportIncludeArea,
            onOpenPrintStudio = {
                vm.setShowExportSheet(false)
                vm.setShowPrintStudio(true)
            },
            onExport = { fmt -> vm.exportSelectedOrAll(fmt) },
        )
    }
    if (state.showPrintStudio) {
        val studioPlots = when {
            state.exportScope == DigitizeExportScope.SELECTED_PLOTS && state.multiSelectedIds.isNotEmpty() ->
                state.plots.filter { it.id in state.multiSelectedIds }
            state.exportScope == DigitizeExportScope.SELECTED_PLOTS && state.selectedPlot != null ->
                listOfNotNull(state.selectedPlot)
            else -> state.plots
        }
        MapDigitizePrintStudioSheet(
            fileName = state.fileName,
            scaleLabelBn = state.scaleDisplayLabelBn,
            plots = studioPlots,
            annotations = state.annotations,
            feetPerPx = state.feetPerPx,
            settings = state.printSettings,
            onSettingsChange = vm::updatePrintSettings,
            onSavePdf = {
                vm.setShowPrintStudio(false)
                vm.exportSelectedOrAll("pdf", overridePlots = studioPlots, overridePrintSettings = state.printSettings)
            },
            onDismiss = { vm.setShowPrintStudio(false) },
        )
    }

    // CAD Text annotation input dialog
    if (state.pendingTextPoint != null) {
        var noteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = vm::clearPendingTextPoint,
            containerColor = PureWhite,
            title = { Text("নকশায় নোট লিখুন", fontWeight = FontWeight.Bold, color = SurveyNavy) },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(48) },
                    label = { Text("যেমন: রাস্তা, খাল, পুকুর") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("digitize_annotation_text_input"),
                )
            },
            dismissButton = { TextButton(onClick = vm::clearPendingTextPoint) { Text("বাতিল") } },
            confirmButton = {
                Button(
                    onClick = { vm.addTextAnnotation(noteText) },
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                ) { Text("বসান") }
            },
        )
    }

    // Auto-number overwrite confirmation dialog
    if (state.showAutoNumberDialog) {
        AlertDialog(
            onDismissRequest = vm::dismissAutoNumberDialog,
            containerColor = PureWhite,
            title = { Text("ক্রমিক দাগ নম্বর", fontWeight = FontWeight.Bold, color = SurveyNavy) },
            text = { Text("কিছু প্লটে আগেই দাগ নম্বর বসানো আছে। শুধু ফাঁকা দাগগুলোতে বসাবেন, নাকি সবগুলো নতুন করে সাজাবেন?", color = BodyInk) },
            dismissButton = {
                TextButton(onClick = { vm.autoNumberAllPlots(onlyBlank = true) }) { Text("শুধু ফাঁকাগুলো") }
            },
            confirmButton = {
                Button(
                    onClick = { vm.autoNumberAllPlots(onlyBlank = false) },
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                ) { Text("সব নতুন করে") }
            },
        )
    }

    // Delete single plot confirmation
    val pendingDelId = state.pendingDeletePlotId
    if (pendingDelId != null) {
        AlertDialog(
            onDismissRequest = vm::cancelDeleteSinglePlot,
            containerColor = PureWhite,
            title = { Text("প্লট মুছে ফেলবেন?", fontWeight = FontWeight.Bold, color = SurveyNavy) },
            text = { Text("এই ডিজিটাল প্লটটি তালিকা থেকে বাদ যাবে (প্রয়োজনে Undo করা যাবে)।", color = BodyInk) },
            dismissButton = { TextButton(onClick = vm::cancelDeleteSinglePlot) { Text("বাতিল") } },
            confirmButton = {
                Button(
                    onClick = { vm.deleteSinglePlot(pendingDelId) },
                    colors = ButtonDefaults.buttonColors(containerColor = MapRed),
                ) { Text("মুছুন") }
            },
        )
    }

    // Delete multi-selected plots confirmation
    if (state.showDeleteMultiConfirm) {
        AlertDialog(
            onDismissRequest = vm::cancelDeleteMulti,
            containerColor = PureWhite,
            title = { Text("${toBengaliDigits(state.multiSelectedIds.size)}টি প্লট মুছবেন?", fontWeight = FontWeight.Bold, color = SurveyNavy) },
            text = { Text("নির্বাচিত সবগুলো প্লট একসাথে মুছে যাবে (প্রয়োজনে Undo করা যাবে)।", color = BodyInk) },
            dismissButton = { TextButton(onClick = vm::cancelDeleteMulti) { Text("বাতিল") } },
            confirmButton = {
                Button(
                    onClick = vm::deleteMultiSelectedPlots,
                    colors = ButtonDefaults.buttonColors(containerColor = MapRed),
                ) { Text("মুছুন") }
            },
        )
    }

    // 2-point scale line distance input dialog with Link / Feet / Meter units
    if (state.pendingScaleLinePx != null) {
        var distUnit by remember { mutableStateOf(DigitizeCalibrationUnit.LINK) }
        var distText by remember { mutableStateOf("100") }
        val parsedVal = distText.toFloatOrNull()
        val distFeet = (parsedVal ?: 0f) * distUnit.feetFactor
        val isValid = parsedVal != null && parsedVal > 0f && distFeet > 0.1f
        AlertDialog(
            onDismissRequest = vm::clearPendingScaleLine,
            containerColor = PureWhite,
            title = { Text("স্কেল দাগের আসল মাপ", fontWeight = FontWeight.Bold, color = SurveyNavy) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DigitizeCalibrationUnit.entries.forEach { u ->
                            FilterChip(
                                selected = distUnit == u,
                                onClick = {
                                    distUnit = u
                                    distText = when (u) {
                                        DigitizeCalibrationUnit.LINK -> "100"
                                        DigitizeCalibrationUnit.FEET -> "66"
                                        DigitizeCalibrationUnit.METER -> "20"
                                    }
                                },
                                label = { Text(u.labelBn, fontSize = 11.5.sp) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = distText,
                        onValueChange = { distText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("মাপ (${distUnit.labelBn})") },
                        isError = distText.isNotEmpty() && !isValid,
                        supportingText = if (distText.isNotEmpty() && !isValid) {
                            { Text("সঠিক ধনাত্মক মাপ লিখুন (০.১ ফুটের বেশি)", color = MapRed, fontSize = 11.5.sp) }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("digitize_scale_line_input"),
                    )
                }
            },
            dismissButton = { TextButton(onClick = vm::clearPendingScaleLine) { Text("বাতিল") } },
            confirmButton = {
                Button(
                    enabled = isValid,
                    onClick = { parsedVal?.let { vm.applyScaleLineCalibration(it, distUnit) } },
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    modifier = Modifier.testTag("digitize_scale_line_confirm_button"),
                ) {
                    Text("ক্যালিব্রেট করুন")
                }
            },
        )
    }

    // Saved export feedback dialog
    val exported = state.lastExport
    if (exported != null) {
        AlertDialog(
            onDismissRequest = vm::dismissExportFeedback,
            containerColor = PureWhite,
            icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MapGreen) },
            title = { Text("সেভ হয়েছে!", fontWeight = FontWeight.Bold, color = SurveyNavy) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(exported.formatLabel, fontWeight = FontWeight.SemiBold, color = BodyInk)
                    Text(exported.fileName, fontSize = 12.5.sp, color = BodyInk)
                    Text("ফোল্ডার: ${exported.locationLabel}", fontSize = 12.sp, color = MutedText)
                }
            },
            dismissButton = { TextButton(onClick = vm::dismissExportFeedback) { Text("বন্ধ") } },
            confirmButton = {
                if (exported.shareUriString != null) {
                    Button(
                        onClick = {
                            val mime = when {
                                exported.fileName.endsWith(".dxf") -> "application/dxf"
                                exported.fileName.endsWith(".svg") -> "image/svg+xml"
                                exported.fileName.endsWith(".csv") -> "text/csv"
                                exported.fileName.endsWith(".png") -> "image/png"
                                exported.fileName.endsWith(".jpg") || exported.fileName.endsWith(".jpeg") -> "image/jpeg"
                                exported.fileName.endsWith(".kmz") -> "application/vnd.google-earth.kmz"
                                else -> "application/pdf"
                            }
                            MapDigitizeExportHelper.shareExport(context, exported.shareUriString, mime)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    ) { Text("শেয়ার করুন") }
                } else {
                    TextButton(onClick = vm::dismissExportFeedback) { Text("ঠিক আছে") }
                }
            },
        )
    }
}

@Composable
internal fun ModeSegmentPill(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    selectedBg: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) selectedBg else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    selected -> PureWhite
                    enabled -> MutedText
                    else -> MutedText.copy(alpha = 0.45f)
                },
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                color = when {
                    selected -> PureWhite
                    enabled -> BodyInk
                    else -> MutedText.copy(alpha = 0.5f)
                },
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.5.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun ToolbarChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    bg: Color = SoftCanvasTint,
    border: Color = SubtleBorder,
    contentColor: Color = BodyInk,
    activeBg: Color = SurveyNavy,
    activeBorder: Color = SurveyNavy,
    enabled: Boolean = true,
    testTag: String? = null,
    onClick: () -> Unit,
) {
    val resolvedBg = if (active) activeBg else bg
    val resolvedBorder = if (active) activeBorder else border
    val resolvedContent = when {
        !enabled -> MutedText.copy(alpha = 0.45f)
        active -> PureWhite
        else -> contentColor
    }
    val baseModifier = Modifier
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(50))
        .clickable(enabled = enabled, onClick = onClick)
    Surface(
        color = resolvedBg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (enabled) resolvedBorder else SubtleBorder),
        modifier = if (testTag != null) baseModifier.testTag(testTag) else baseModifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = resolvedContent,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                color = resolvedContent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}
