package com.example.ui.digitize

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.toBengaliDigits
import com.example.ui.mapnoksha.MeasuredPlot
import kotlinx.coroutines.delay

@Composable
fun MapDigitizeScreen(
    onBackToHub: () -> Unit,
    onOpenPlanning: (MeasuredPlot) -> Unit,
    vm: MapDigitizeViewModel = viewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) vm.loadFromUri(uri)
    }

    val openPickerWithBetaCheck = {
        if (state.hasAcceptedBetaNotice) {
            filePicker.launch(arrayOf("application/pdf", "image/*"))
        } else {
            vm.showBetaDialog()
        }
    }

    BackHandler {
        when {
            state.activeEditMode -> vm.toggleEditMode()
            state.screenMode == DigitizeScreenMode.WORKSPACE -> vm.backToLanding()
            else -> onBackToHub()
        }
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        if (state.statusMessage != null || state.errorMessage != null) {
            delay(3600)
            vm.clearTransientMessages()
        }
    }

    if (state.screenMode == DigitizeScreenMode.LANDING) {
        MapDigitizeLandingScreen(
            isLoadingFile = state.isLoadingFile,
            hasPreviousSession = state.sourceBitmap != null,
            showBetaDialog = state.showBetaDialog,
            historyEntries = state.historyEntries,
            onBack = onBackToHub,
            onPickFile = openPickerWithBetaCheck,
            onResumeWorkspace = vm::returnToWorkspace,
            onOpenHistory = vm::openHistoryEntry,
            onDeleteHistory = vm::deleteHistoryEntry,
            onAcceptBetaAndPick = { dontShowAgain ->
                vm.acceptBetaNotice(dontShowAgain)
                filePicker.launch(arrayOf("application/pdf", "image/*"))
            },
            onDismissBeta = vm::dismissBetaDialog,
        )
        return
    }

    val gold = Color(0xFFFACC15)
    val topBarBg = if (state.activeEditMode) Color(0xFF1F2937) else Color(0xFF0F172A)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(state.display.theme.canvasBgArgb))
            .navigationBarsPadding(),
    ) {
        // Top Header Bar
        Surface(color = topBarBg, shadowElevation = 4.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (state.activeEditMode) vm.toggleEditMode() else vm.backToLanding() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.fileName.substringBeforeLast('.').ifBlank { "নকশা ডিজিটালাইজড" },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${toBengaliDigits(state.plots.size)}টি প্লট • মোট ${MapDigitizeFormatter.formatDecimal(state.totalDecimal)} শতক",
                        color = gold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (state.isPdfFile && state.pdfPageCount > 1) {
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { vm.switchPdfPage((state.pdfPageIndex + 1) % state.pdfPageCount) },
                    ) {
                        Text(
                            text = "পৃ. ${toBengaliDigits(state.pdfPageIndex + 1)}/${toBengaliDigits(state.pdfPageCount)}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
                Surface(
                    color = if (state.activeEditMode) Color(0xFFDC2626) else gold,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { vm.toggleEditMode() }
                        .testTag("digitize_toggle_edit_mode"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (state.activeEditMode) Icons.Filled.GridOn else Icons.Filled.Edit,
                            contentDescription = null,
                            tint = if (state.activeEditMode) Color.White else Color(0xFF0F172A),
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (state.activeEditMode) "Digitize-এ ফিরুন" else "Edit",
                            color = if (state.activeEditMode) Color.White else Color(0xFF0F172A),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                IconButton(
                    onClick = { vm.saveCurrentSession(showToast = true) },
                    enabled = state.plots.isNotEmpty() && !state.isScanning,
                    modifier = Modifier.testTag("digitize_save_session"),
                ) {
                    Icon(Icons.Filled.Save, contentDescription = "সেশন সংরক্ষণ", tint = gold)
                }
                IconButton(onClick = { vm.setShowExportSheet(true) }, modifier = Modifier.testTag("digitize_open_export")) {
                    Icon(Icons.Filled.FileDownload, contentDescription = "এক্সপোর্ট / প্রিন্ট", tint = Color.White)
                }
            }
        }

        // Scale banner (honest wording clarifying default preset until user confirms/calibrates)
        if (!state.scaleBannerDismissed && !state.isScanning && !state.activeEditMode && state.plots.isNotEmpty()) {
            Surface(color = Color(0xFFFDE68A), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "ডিফল্ট স্কেল: ${state.scaleDisplayLabelBn} — মিলিয়ে নিন",
                        color = Color(0xFF451A03),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.setShowScaleSheet(true) }) {
                        Text("বদলান", color = Color(0xFF92400E), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    TextButton(onClick = vm::dismissScaleBanner) {
                        Text("ঠিক আছে", color = Color(0xFF0F172A), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Multi-select action bar
        if (state.multiSelectedIds.isNotEmpty()) {
            Surface(color = Color(0xFF1D4ED8), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${toBengaliDigits(state.multiSelectedIds.size)}টি নির্বাচিত",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        vm.exportSelectedOrAll("dxf", state.plots.filter { it.id in state.multiSelectedIds })
                    }) { Text("DXF", color = gold, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = vm::requestDeleteMulti) {
                        Text("মুছুন", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = vm::clearMultiSelection) {
                        Text("বাদ দিন", color = Color.White)
                    }
                }
            }
        }

        // Main Interactive Canvas
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            MapDigitizeCanvas(
                state = state,
                onTapImage = vm::handleCanvasTap,
                onBeginVertexDrag = vm::beginVertexDrag,
                onMoveVertex = vm::movePlotVertex,
                onCompareSplitChange = vm::setCompareSplitFraction,
                onViewportChanged = vm::updateHdTile,
            )

            // Live overlapping-tile scan progress card with Cancel button
            if (state.isScanning) {
                Surface(
                    color = Color(0xF20F172A),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.2.dp, gold.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            progress = { state.scanProgress.coerceIn(0f, 1f) },
                            color = gold,
                            trackColor = Color.White.copy(alpha = 0.2f),
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(26.dp),
                        )
                        Column {
                            Text(
                                text = "${state.scanStageLabelBn} ${toBengaliDigits((state.scanProgress * 100).toInt())}%",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            )
                            if (state.scanTotalTiles > 0) {
                                Text(
                                    text = "টাইল ${toBengaliDigits(state.scanCompletedTiles)}/${toBengaliDigits(state.scanTotalTiles)}",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        TextButton(onClick = vm::cancelScan) {
                            Text("বাতিল", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Status / error toast pill
            val toastText = state.errorMessage ?: state.statusMessage
            if (toastText != null && !state.isScanning) {
                Surface(
                    color = if (state.errorMessage != null) Color(0xFF991B1B) else Color(0xE60F172A),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, if (state.errorMessage != null) Color(0xFFFCA5A5) else gold.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp, start = 16.dp, end = 16.dp),
                ) {
                    Text(
                        text = toastText,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }

            if (state.isExporting || state.isLoadingFile) {
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = gold, strokeWidth = 2.6.dp, modifier = Modifier.size(22.dp))
                        Text(
                            if (state.isExporting) "ফাইল তৈরি হচ্ছে..." else "নকশা লোড হচ্ছে...",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // Bottom Scrollable Toolbar (Digitize Mode vs Edit Mode)
        Surface(color = Color(0xFF0F172A), tonalElevation = 6.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.activeEditMode) {
                    ToolbarChip(Icons.Filled.TouchApp, "সিলেক্ট", state.activeEditTool == DigitizeEditTool.SELECT) { vm.setEditTool(DigitizeEditTool.SELECT) }
                    ToolbarChip(Icons.Filled.SelectAll, "একাধিক", state.activeEditTool == DigitizeEditTool.MULTI_SELECT) { vm.setEditTool(DigitizeEditTool.MULTI_SELECT) }
                    ToolbarChip(Icons.Filled.OpenWith, "পয়েন্ট সরান", state.activeEditTool == DigitizeEditTool.MOVE_POINT) { vm.setEditTool(DigitizeEditTool.MOVE_POINT) }
                    ToolbarChip(Icons.Filled.AddCircleOutline, "পয়েন্ট যোগ", state.activeEditTool == DigitizeEditTool.ADD_POINT) { vm.setEditTool(DigitizeEditTool.ADD_POINT) }
                    ToolbarChip(Icons.Filled.RemoveCircleOutline, "পয়েন্ট মুছুন", state.activeEditTool == DigitizeEditTool.DELETE_POINT) { vm.setEditTool(DigitizeEditTool.DELETE_POINT) }
                    ToolbarChip(Icons.Filled.Timeline, "লাইন", state.activeEditTool == DigitizeEditTool.DRAW_LINE) { vm.setEditTool(DigitizeEditTool.DRAW_LINE) }
                    ToolbarChip(Icons.Filled.RadioButtonUnchecked, "বৃত্ত", state.activeEditTool == DigitizeEditTool.DRAW_CIRCLE) { vm.setEditTool(DigitizeEditTool.DRAW_CIRCLE) }
                    ToolbarChip(Icons.Filled.TextFields, "নোট", state.activeEditTool == DigitizeEditTool.ADD_TEXT) { vm.setEditTool(DigitizeEditTool.ADD_TEXT) }
                    if (state.annotations.isNotEmpty()) {
                        ToolbarChip(Icons.Filled.DeleteOutline, "নোট মুছুন", false, accent = Color(0xFFEF4444)) { vm.clearAllAnnotations() }
                    }
                    ToolbarChip(Icons.Filled.Straighten, "স্কেল দাগ", state.activeEditTool == DigitizeEditTool.SCALE_LINE) { vm.setEditTool(DigitizeEditTool.SCALE_LINE) }
                    ToolbarChip(Icons.AutoMirrored.Filled.Undo, "Undo", false, enabled = state.canUndo) { vm.undo() }
                    ToolbarChip(Icons.AutoMirrored.Filled.Redo, "Redo", false, enabled = state.canRedo) { vm.redo() }
                } else {
                    ToolbarChip(Icons.Filled.FormatListNumbered, "Auto নম্বর", false) { vm.requestAutoNumberPlots() }
                    val qCount = state.reviewQueuePlots.size
                    ToolbarChip(
                        icon = Icons.Filled.WarningAmber,
                        label = if (qCount > 0) "দেখে নিন (${toBengaliDigits(qCount)})" else "দেখে নিন",
                        active = qCount > 0,
                        accent = Color(0xFFEF4444),
                    ) { vm.openReviewQueue() }
                    ToolbarChip(Icons.Filled.Layers, "মূল স্ক্যান", state.display.showRawScan) { vm.toggleRawScan() }
                    ToolbarChip(Icons.Filled.Compare, "আগে-পরে", state.showCompareSlider) { vm.toggleCompareSlider() }
                    ToolbarChip(Icons.Filled.Tag, "নম্বর", state.display.showPlotNumbers) { vm.togglePlotNumbers() }
                    ToolbarChip(Icons.Filled.GridOn, "শতক", state.display.showAreaDecimal) { vm.toggleAreaDecimal() }
                    ToolbarChip(Icons.Filled.Straighten, "বাহুর মাপ", state.display.showEdgeLengths) { vm.toggleEdgeLengths() }
                    ToolbarChip(Icons.Filled.Palette, "রং সেটিং", false) { vm.setShowDisplaySheet(true) }
                    ToolbarChip(Icons.Filled.Straighten, "স্কেল", false) { vm.setShowScaleSheet(true) }
                    ToolbarChip(Icons.Filled.PictureAsPdf, "Print Studio", false) { vm.setShowPrintStudio(true) }
                    if (state.canUndo) ToolbarChip(Icons.AutoMirrored.Filled.Undo, "Undo", false) { vm.undo() }
                    if (state.canRedo) ToolbarChip(Icons.AutoMirrored.Filled.Redo, "Redo", false) { vm.redo() }
                }
            }
        }
    }

    // Bottom sheets & dialogs
    if (state.showScaleSheet) {
        DigitizeScaleSheet(state, { vm.setShowScaleSheet(false) }, vm::applyScalePreset, vm::startScaleLineMode)
    }
    if (state.showDisplaySheet) {
        DigitizeDisplaySheet(state.display, { vm.setShowDisplaySheet(false) }, vm::updateDisplaySettings, vm::startWholeSheetScan)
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
            title = { Text("নকশায় নোট লিখুন", fontWeight = FontWeight.Bold) },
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
                Button(onClick = { vm.addTextAnnotation(noteText) }) { Text("বসান") }
            },
        )
    }

    // Auto-number overwrite confirmation dialog
    if (state.showAutoNumberDialog) {
        AlertDialog(
            onDismissRequest = vm::dismissAutoNumberDialog,
            title = { Text("ক্রমিক দাগ নম্বর", fontWeight = FontWeight.Bold) },
            text = { Text("কিছু প্লটে আগেই দাগ নম্বর বসানো আছে। শুধু ফাঁকা দাগগুলোতে বসাবেন, নাকি সবগুলো নতুন করে সাজাবেন?") },
            dismissButton = {
                TextButton(onClick = { vm.autoNumberAllPlots(onlyBlank = true) }) { Text("শুধু ফাঁকাগুলো") }
            },
            confirmButton = {
                Button(onClick = { vm.autoNumberAllPlots(onlyBlank = false) }) { Text("সব নতুন করে") }
            },
        )
    }

    // Delete single plot confirmation
    val pendingDelId = state.pendingDeletePlotId
    if (pendingDelId != null) {
        AlertDialog(
            onDismissRequest = vm::cancelDeleteSinglePlot,
            title = { Text("প্লট মুছে ফেলবেন?", fontWeight = FontWeight.Bold) },
            text = { Text("এই ডিজিটাল প্লটটি তালিকা থেকে বাদ যাবে (প্রয়োজনে Undo করা যাবে)।") },
            dismissButton = { TextButton(onClick = vm::cancelDeleteSinglePlot) { Text("বাতিল") } },
            confirmButton = {
                Button(
                    onClick = { vm.deleteSinglePlot(pendingDelId) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                ) { Text("মুছুন") }
            },
        )
    }

    // Delete multi-selected plots confirmation
    if (state.showDeleteMultiConfirm) {
        AlertDialog(
            onDismissRequest = vm::cancelDeleteMulti,
            title = { Text("${toBengaliDigits(state.multiSelectedIds.size)}টি প্লট মুছবেন?", fontWeight = FontWeight.Bold) },
            text = { Text("নির্বাচিত সবগুলো প্লট একসাথে মুছে যাবে (প্রয়োজনে Undo করা যাবে)।") },
            dismissButton = { TextButton(onClick = vm::cancelDeleteMulti) { Text("বাতিল") } },
            confirmButton = {
                Button(
                    onClick = vm::deleteMultiSelectedPlots,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                ) { Text("মুছুন") }
            },
        )
    }

    // 2-point scale line distance input dialog with Link / Feet / Meter units
    if (state.pendingScaleLinePx != null) {
        var distUnit by remember { mutableStateOf(DigitizeCalibrationUnit.LINK) }
        var distText by remember { mutableStateOf("100") }
        AlertDialog(
            onDismissRequest = vm::clearPendingScaleLine,
            title = { Text("স্কেল দাগের আসল মাপ", fontWeight = FontWeight.Bold) },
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
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                }
            },
            dismissButton = { TextButton(onClick = vm::clearPendingScaleLine) { Text("বাতিল") } },
            confirmButton = {
                Button(onClick = { distText.toFloatOrNull()?.let { vm.applyScaleLineCalibration(it, distUnit) } }) {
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
            icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF059669)) },
            title = { Text("সেভ হয়েছে!", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(exported.formatLabel, fontWeight = FontWeight.SemiBold)
                    Text(exported.fileName, fontSize = 12.5.sp)
                    Text("ফোল্ডার: ${exported.locationLabel}", fontSize = 12.sp, color = Color(0xFF64748B))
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
                                else -> "application/pdf"
                            }
                            MapDigitizeExportHelper.shareExport(context, exported.shareUriString, mime)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F172A)),
                    ) { Text("শেয়ার করুন") }
                } else {
                    TextButton(onClick = vm::dismissExportFeedback) { Text("ঠিক আছে") }
                }
            },
        )
    }
}

@Composable
private fun ToolbarChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color = Color(0xFFFACC15),
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        color = if (active) accent.copy(alpha = 0.2f) else Color(0xFF1E293B),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (active) accent else Color(0xFF334155)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    !enabled -> Color(0xFF475569)
                    active -> accent
                    else -> Color(0xFFE2E8F0)
                },
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                color = when {
                    !enabled -> Color(0xFF475569)
                    active -> accent
                    else -> Color(0xFFCBD5E1)
                },
                fontSize = 10.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
