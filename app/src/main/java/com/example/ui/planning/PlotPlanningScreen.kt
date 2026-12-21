package com.example.ui.planning

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Polyline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.toBengaliDigits
import com.example.ui.components.AppUserGuideSheet
import com.example.ui.components.GuideTool
import com.example.ui.mapnoksha.MeasuredPlot
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PlotPlanningScreen(
    importedPlot: MeasuredPlot? = null,
    onConsumeImportedPlot: () -> Unit = {},
    onBack: () -> Unit,
    vm: PlotPlanningViewModel = viewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val bridge = remember { PlanningCameraBridge() }
    var isAddNoteMode by remember { mutableStateOf(false) }
    var showHelpSheet by remember { mutableStateOf(false) }

    LaunchedEffect(importedPlot) {
        if (importedPlot != null && importedPlot.points.size >= 3) {
            vm.importFromMapPlot(importedPlot)
            onConsumeImportedPlot()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearStatusMessage()
        }
    }

    BackHandler(enabled = state.activeTab == PlanningTab.TABLE) { vm.setTab(PlanningTab.CANVAS) }
    BackHandler(enabled = state.activeTab == PlanningTab.CANVAS, onBack = onBack)

    Scaffold(
        containerColor = PureWhite,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Modern Top Header Bar + Segmented Tabs
            Surface(color = PureWhite, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = SoftCanvasTint,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(12.dp)).clickable(onClick = onBack).testTag("planning_back_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান", tint = SurveyNavy, modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "প্লট প্ল্যানিং",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.5.sp),
                                color = SurveyNavy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.projectName,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = vm::undo, enabled = state.canUndo) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = if (state.canUndo) SurveyNavy else MutedText.copy(alpha = 0.35f))
                        }
                        IconButton(onClick = vm::redo, enabled = state.canRedo) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", tint = if (state.canRedo) SurveyNavy else MutedText.copy(alpha = 0.35f))
                        }
                        IconButton(onClick = { vm.setShowProjectsSheet(true) }, modifier = Modifier.testTag("planning_projects_button")) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = "প্রজেক্ট লাইব্রেরি", tint = SurveyNavy)
                        }
                        IconButton(onClick = { vm.setShowPrintDialog(true) }, modifier = Modifier.testTag("planning_pdf_button")) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = "PDF প্রিন্ট স্টুডিও", tint = SurveyNavy)
                        }
                        Box {
                            IconButton(onClick = { vm.setShowOverflowMenu(true) }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "আরও অপশন", tint = SurveyNavy)
                            }
                            DropdownMenu(expanded = state.showOverflowMenu, onDismissRequest = { vm.setShowOverflowMenu(false) }) {
                                DropdownMenuItem(
                                    text = { Text("ব্যবহার নির্দেশিকা", color = SurveyNavy, fontWeight = FontWeight.SemiBold) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, tint = SurveyNavy) },
                                    onClick = { vm.setShowOverflowMenu(false); showHelpSheet = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("প্রজেক্ট সেভ / ওপেন") },
                                    leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = SurveyNavy) },
                                    onClick = { vm.setShowProjectsSheet(true) },
                                )
                                DropdownMenuItem(
                                    text = { Text("স্মার্ট অটো ভাগবণ্টন") },
                                    leadingIcon = { Icon(Icons.Filled.GridView, contentDescription = null, tint = MapGreen) },
                                    onClick = { vm.setShowSubdivideSheet(true) },
                                )
                                DropdownMenuItem(
                                    text = { Text("CSV মাপের তালিকা শেয়ার") },
                                    leadingIcon = { Icon(Icons.Filled.TableChart, contentDescription = null, tint = MapBlue) },
                                    onClick = {
                                        vm.setShowOverflowMenu(false)
                                        PlotPlanningPdfExporter.exportAndShareCsv(context, state)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("মূল দাগে ফিরুন") },
                                    leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                    onClick = { vm.setShowConfirmResetDialog(true) },
                                )
                                DropdownMenuItem(
                                    text = { Text("সব প্লট মুছুন", color = MapRed) },
                                    leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MapRed) },
                                    onClick = { vm.setShowConfirmClearDialog(true) },
                                )
                            }
                        }
                    }

                    // 2 Primary Tabs
                    Surface(
                        color = SegmentedTrackBg,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            PlanningTab.entries.forEach { tab ->
                                val selected = state.activeTab == tab
                                val bg by animateColorAsState(if (selected) SurveyNavy else Color.Transparent, tween(160), label = "plan_tab")
                                Surface(
                                    color = bg,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().clip(RoundedCornerShape(12.dp)).clickable { vm.setTab(tab) }.testTag("planning_tab_${tab.name.lowercase()}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (tab == PlanningTab.CANVAS) Icons.Filled.Palette else Icons.Filled.TableChart,
                                            contentDescription = null,
                                            tint = if (selected) PureWhite else MutedText,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = tab.labelBn,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                                            color = if (selected) PureWhite else BodyInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.activeTab == PlanningTab.TABLE) {
                PlotPlanningTableTab(
                    state = state,
                    onFilterChange = vm::setTableFilter,
                    onSearchChange = vm::setTableSearchQuery,
                    onTogglePlotSelection = vm::toggleTableSelection,
                    onToggleSelectAll = vm::toggleSelectAllTable,
                    onDeleteSelected = vm::deleteSelectedTablePlots,
                    onExportSelectedPdf = {
                        PlotPlanningPdfExporter.exportAndSharePdf(
                            context,
                            state,
                            state.printOptions.copy(selectedOnly = true),
                        )
                    },
                    onExportCsv = { PlotPlanningPdfExporter.exportAndShareCsv(context, state) },
                    onFocusPlot = vm::focusPlotFromTable,
                    onClearAll = { vm.setShowConfirmClearDialog(true) },
                    onPrintPdf = { vm.setShowPrintDialog(true) },
                    modifier = Modifier.weight(1f),
                )
            } else {
                // Canvas & Drawing Workspace
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    PlotPlanningCanvas(
                        state = state,
                        bridge = bridge,
                        isAddNoteMode = isAddNoteMode,
                        onCanvasTap = vm::onCanvasTap,
                        onVertexDragStart = vm::onVertexDragStart,
                        onVertexDragged = vm::onVertexDragged,
                        onVertexDragEnd = vm::onVertexDragEnd,
                        onWholePlotDragStart = vm::onWholePlotDragStart,
                        onWholePlotDragged = vm::onWholePlotDragged,
                        onWholePlotDragEnd = vm::onWholePlotDragEnd,
                        onAddNoteTap = { pt ->
                            isAddNoteMode = false
                            vm.onTapForNote(pt)
                        },
                        onAutoCloseDrawing = vm::finishDrawing,
                        onDeleteVertex = vm::deleteVertexOnSelectedPlot,
                        modifier = Modifier.fillMaxSize().testTag("planning_canvas"),
                    )

                    if (state.plots.isEmpty() && state.drawingPoints.isEmpty() && state.activeTool != PlanningTool.DRAW_PLOT && !isAddNoteMode) {
                        Surface(
                            color = PureWhite.copy(alpha = 0.96f),
                            shape = RoundedCornerShape(20.dp),
                            shadowElevation = 4.dp,
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp)
                                .widthIn(max = 360.dp)
                                .testTag("planning_empty_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = SurveyNavy,
                                    modifier = Modifier.size(34.dp),
                                )
                                Text(
                                    text = "নতুন প্লট দিয়ে শুরু করুন",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = SurveyNavy,
                                )
                                Text(
                                    text = "বাহুর মাপ লিখে, টেমপ্লেট নিয়ে, ক্যানভাসে এঁকে অথবা ম্যাপে নকশা থেকে জমি এনে কাজ শুরু করুন।",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                    color = MutedText,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        color = MapGreen,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { vm.setShowDesignBySidesDialog(true) }
                                            .testTag("planning_empty_design_sides"),
                                    ) {
                                        Text(
                                            text = "বাহু ডিজাইন",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = PureWhite,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        )
                                    }
                                    Surface(
                                        color = SurveyNavy,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { vm.setShowAddTemplateSheet(true) }
                                            .testTag("planning_empty_template"),
                                    ) {
                                        Text(
                                            text = "+ টেমপ্লেট",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = PureWhite,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        )
                                    }
                                    Surface(
                                        color = Color(0xFFE3F2FD),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFF90CAF9)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { vm.setTool(PlanningTool.DRAW_PLOT) }
                                            .testTag("planning_empty_draw"),
                                    ) {
                                        Text(
                                            text = "আঁকুন",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = Color(0xFF0277BD),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Top Floating Scrollable Sub-Toolbar Pill
                    Surface(
                        color = PureWhite.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = 4.dp,
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SubToolbarPill("মুভ", Icons.Filled.PanTool, if (state.activeTool == PlanningTool.MOVE && !isAddNoteMode) SoftCanvasTint else PureWhite, SurveyNavy, SubtleBorder) { isAddNoteMode = false; vm.setTool(PlanningTool.MOVE) }
                            SubToolbarPill("ভাগবণ্টন", Icons.Filled.GridView, SurveyNavy, PureWhite, SurveyNavy) { vm.setShowSubdivideSheet(true) }
                            SubToolbarPill("বাহু ডিজাইন", Icons.Filled.AutoAwesome, MapGreen, PureWhite, MapGreen) { vm.setShowDesignBySidesDialog(true) }
                            SubToolbarPill("+ প্লট", null, SurveyNavy, PureWhite, SurveyNavy) { vm.setShowAddTemplateSheet(true) }
                            SubToolbarPill("ড্র মোড", Icons.Filled.Polyline, if (state.activeTool == PlanningTool.DRAW_PLOT) Color(0xFF0288D1) else PureWhite, if (state.activeTool == PlanningTool.DRAW_PLOT) PureWhite else Color(0xFF0288D1), Color(0xFF90CAF9)) { isAddNoteMode = false; vm.setTool(PlanningTool.DRAW_PLOT) }
                            SubToolbarPill("ফিতা মাপ", Icons.Filled.Straighten, if (state.activeTool == PlanningTool.TAPE_MEASURE) Color(0xFFD98200) else Color(0xFFFFF8E1), if (state.activeTool == PlanningTool.TAPE_MEASURE) PureWhite else Color(0xFF9A5B00), Color(0xFFFFD54F)) { isAddNoteMode = false; vm.setTool(PlanningTool.TAPE_MEASURE) }
                            SubToolbarPill(if (state.snapEnabled) "স্ন্যাপ: চালু" else "স্ন্যাপ: বন্ধ", Icons.Filled.OpenWith, if (state.snapEnabled) Color(0xFFE6F7F1) else PureWhite, if (state.snapEnabled) MapGreen else MutedText, if (state.snapEnabled) MapGreen.copy(alpha = 0.4f) else SubtleBorder, vm::toggleSnap)
                            SubToolbarPill(if (state.showAngles) "কোণ: চালু" else "কোণ: বন্ধ", Icons.Filled.ChangeHistory, if (state.showAngles) Color(0xFFF3E5F5) else PureWhite, if (state.showAngles) Color(0xFF6A1B9A) else BodyInk, if (state.showAngles) Color(0xFFCE93D8) else SubtleBorder, vm::toggleAngles)
                            SubToolbarPill(if (state.showBearings) "দিক: চালু" else "দিক: বন্ধ", Icons.Filled.Explore, if (state.showBearings) Color(0xFFEDF4FF) else PureWhite, if (state.showBearings) MapBlue else BodyInk, if (state.showBearings) MapBlue.copy(alpha = 0.4f) else SubtleBorder, vm::toggleBearings)
                            SubToolbarPill("একক: ${state.unit.labelBn}", Icons.Filled.Tune, PureWhite, SurveyNavy, SubtleBorder, vm::cycleUnit)
                            SubToolbarPill(if (state.northAngleDeg == 0f) "উত্তর দিক" else "উত্তর: ${toBengaliDigits(state.northAngleDeg.toInt())}°", Icons.Filled.Navigation, Color(0xFFFFF1F2), MapRed, Color(0xFFFFCDD2), vm::rotateNorthStep)
                            SubToolbarPill(if (state.showGrid) "গ্রিড: চালু" else "গ্রিড: বন্ধ", Icons.Filled.GridOn, PureWhite, BodyInk, SubtleBorder, vm::toggleGrid)
                            SubToolbarPill(if (state.showDiagonals) "কর্ণ: চালু" else "কর্ণ: বন্ধ", Icons.Filled.ChangeHistory, if (state.showDiagonals) Color(0xFFEFF6FF) else PureWhite, if (state.showDiagonals) Color(0xFF1565C0) else BodyInk, Color(0xFF90CAF9), vm::toggleDiagonals)
                        }
                    }

                    // Live Area Summary Badge + Self-Intersection Alert top-left
                    Column(
                        modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 66.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            color = PureWhite.copy(alpha = 0.94f),
                            shape = RoundedCornerShape(50),
                            shadowElevation = 2.dp,
                            border = BorderStroke(1.dp, SubtleBorder),
                        ) {
                            val totalDecimal = state.totalAreaSqFeet / 435.6
                            val roadDecimal = state.totalRoadAreaSqFeet / 435.6
                            val summary = if (roadDecimal > 0.01) {
                                "${toBengaliDigits(state.nonRoadPlotCount)} প্লট • ${toBengaliDigits("%.2f".format(totalDecimal))} শ. • রাস্তা ${toBengaliDigits("%.2f".format(roadDecimal))} শ."
                            } else {
                                "${toBengaliDigits(state.nonRoadPlotCount)} প্লট • মোট ${toBengaliDigits("%.2f".format(totalDecimal))} শতক"
                            }
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.2.sp),
                                color = SurveyNavy,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                        if (state.hasAnySelfIntersection) {
                            Surface(color = Color(0xFFFFEBEE), shape = RoundedCornerShape(50), border = BorderStroke(1.dp, MapRed)) {
                                Text(
                                    text = "⚠ সীমানা ক্রস করেছে — কোণা ঠিক করুন",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.5.sp),
                                    color = MapRed,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    // Right-side Floating Controls (Live North Compass, Hand, +, -, Fit)
                    Column(
                        modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 68.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        NorthCompassChip(angleDeg = state.northAngleDeg, onClick = vm::rotateNorthStep)
                        RoundCanvasBtn(Icons.Filled.PanTool, "মুভ", { isAddNoteMode = false; vm.setTool(PlanningTool.MOVE) })
                        RoundCanvasBtn(Icons.Filled.Add, "জুম ইন", { bridge.zoomBy(1.25f) })
                        RoundCanvasBtn(Icons.Filled.Remove, "জুম আউট", { bridge.zoomBy(0.8f) })
                        RoundCanvasBtn(Icons.Filled.FitScreen, "ফিট", vm::requestCameraReset)
                    }

                    // Bottom-left Dynamic Ground Scale Bar
                    GroundScaleBarBadge(
                        scalePxPerFoot = bridge.scale,
                        unit = state.unit,
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 74.dp),
                    )

                    // Floating Selected Plot Quick-Action Pill (only when in normal MOVE / MOVE_WHOLE_PLOT)
                    val selPlot = state.selectedPlot
                    val showQuickBar = selPlot != null && !isAddNoteMode &&
                        (state.activeTool == PlanningTool.MOVE || state.activeTool == PlanningTool.MOVE_WHOLE_PLOT)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showQuickBar,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        selPlot?.let { plot ->
                            val dec = PlotGeometryEngine.areaSqFeet(plot.points) / 435.6
                            Surface(
                                color = PureWhite.copy(alpha = 0.96f),
                                shape = RoundedCornerShape(16.dp),
                                shadowElevation = 6.dp,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color(plot.colorArgb)))
                                    Column(modifier = Modifier.weight(1f).clickable { vm.setShowPlotEditDialog(true) }.padding(horizontal = 4.dp)) {
                                        Text(plot.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp), color = SurveyNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(if (plot.isRoad) "রাস্তা" else "${toBengaliDigits("%.2f".format(dec))} শতক", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp), color = MutedText)
                                    }
                                    val movingWhole = state.activeTool == PlanningTool.MOVE_WHOLE_PLOT
                                    IconButton(onClick = { vm.setTool(if (movingWhole) PlanningTool.MOVE else PlanningTool.MOVE_WHOLE_PLOT) }) {
                                        Icon(Icons.Filled.OpenWith, contentDescription = "পুরো প্লট সরান", tint = if (movingWhole) MapGreen else SurveyNavy, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { vm.setShowPlotEditDialog(true) }, modifier = Modifier.testTag("planning_quick_edit_button")) {
                                        Icon(Icons.Filled.Edit, contentDescription = "নাম ও রঙ এডিট", tint = SurveyNavy, modifier = Modifier.size(19.dp))
                                    }
                                    IconButton(onClick = vm::duplicateSelectedPlot) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = "কপি করুন", tint = SurveyNavy, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = vm::deleteSelectedPlot) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Contextual Bottom Mode Banner (Tape / Custom Draw / Cut / Split / Note)
                    when {
                        state.activeTool == PlanningTool.TAPE_MEASURE -> {
                            DarkModeStatusBar(
                                icon = Icons.Filled.Straighten,
                                iconBg = Color(0xFFD98200),
                                title = "দূরত্ব পরিমাপ:",
                                subtitle = if (state.tapePoints.size >= 2) PlotGeometryEngine.formatTapeMultiUnit(state.tapeDistanceFeet) else "২য় বিন্দুতে ট্যাপ করুন",
                                onUndo = vm::undoDrawingPoint,
                                secondaryLabel = "মুছুন",
                                onSecondary = vm::clearTape,
                                primaryLabel = "বন্ধ",
                                primaryColor = Color(0xFF0288D1),
                                onPrimary = { vm.setTool(PlanningTool.MOVE) },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                        state.activeTool == PlanningTool.DRAW_PLOT || state.activeTool == PlanningTool.DRAW_ROAD -> {
                            DarkModeStatusBar(
                                icon = Icons.Filled.Edit,
                                iconBg = Color(0xFF0288D1),
                                title = if (state.activeTool == PlanningTool.DRAW_ROAD) "রাস্তা আঁকার মোড (${toBengaliDigits("%.0f".format(state.defaultRoadWidthFt))}')" else "কাস্টম ড্রয়িং মোড",
                                subtitle = if (state.activeTool == PlanningTool.DRAW_PLOT && state.drawingPoints.size >= 3) {
                                    "${toBengaliDigits(state.drawingPoints.size)}টি বিন্দু • ১ম সবুজ বিন্দুতে ট্যাপ করলে অটো-যুক্ত হবে"
                                } else {
                                    "${toBengaliDigits(state.drawingPoints.size)}টি বিন্দু চিহ্নিত হয়েছে"
                                },
                                onUndo = vm::undoDrawingPoint,
                                secondaryLabel = null,
                                onSecondary = {},
                                primaryLabel = "সম্পন্ন",
                                primaryColor = MapGreen,
                                onPrimary = vm::finishDrawing,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                        state.activeTool == PlanningTool.SPLIT_TWO_POINT || state.activeTool == PlanningTool.DIRECT_CUT -> {
                            DarkModeStatusBar(
                                icon = Icons.Filled.ContentCut,
                                iconBg = MapRed,
                                title = "প্লট কাটার মোড",
                                subtitle = if (state.splitPoints.isEmpty()) "কাটিং লাইনের ১ম বিন্দুতে ট্যাপ করুন" else "টেনে লাইন দেখে ২য় বিন্দুতে ট্যাপ করুন",
                                onUndo = vm::undoDrawingPoint,
                                secondaryLabel = null,
                                onSecondary = {},
                                primaryLabel = "বাতিল",
                                primaryColor = Color(0xFF475569),
                                onPrimary = { vm.setTool(PlanningTool.MOVE) },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                        state.activeTool == PlanningTool.ADD_VERTEX -> {
                            DarkModeStatusBar(
                                icon = Icons.Filled.AddLocationAlt,
                                iconBg = MapGreen,
                                title = "বিন্দু যোগ মোড",
                                subtitle = "নির্বাচিত প্লটের বাহুতে ট্যাপ করে নতুন কোণা দিন",
                                onUndo = {},
                                secondaryLabel = null,
                                onSecondary = {},
                                primaryLabel = "বন্ধ",
                                primaryColor = Color(0xFF475569),
                                onPrimary = { vm.setTool(PlanningTool.MOVE) },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                        state.activeTool == PlanningTool.DELETE_VERTEX -> {
                            DarkModeStatusBar(
                                icon = Icons.Filled.RemoveCircleOutline,
                                iconBg = MapRed,
                                title = "বিন্দু মুছুন মোড",
                                subtitle = "যে কোণা/বাহু মুছতে চান লাল বিন্দুতে ট্যাপ করুন (কমপক্ষে ৩টি থাকবে)",
                                onUndo = vm::undo,
                                secondaryLabel = null,
                                onSecondary = {},
                                primaryLabel = "বন্ধ",
                                primaryColor = Color(0xFF475569),
                                onPrimary = { vm.setTool(PlanningTool.MOVE) },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                        isAddNoteMode -> {
                            DarkModeStatusBar(
                                icon = Icons.Filled.TextFields,
                                iconBg = Color(0xFF0288D1),
                                title = "টেক্সট নোট মোড",
                                subtitle = "যেখানে লিখতে চান ক্যানভাসে ট্যাপ করুন",
                                onUndo = {},
                                secondaryLabel = null,
                                onSecondary = {},
                                primaryLabel = "বাতিল",
                                primaryColor = Color(0xFF475569),
                                onPrimary = { isAddNoteMode = false },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                    }
                }

                // Bottom Scrollable Icon Toolbar
                Surface(color = PureWhite, shadowElevation = 10.dp, modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BottomToolTile("অটো বণ্টন", Icons.Filled.GridView, SurveyNavy, Color(0xFFF3F6FA)) { vm.setShowSubdivideSheet(true) }
                        BottomToolTile("সরাসরি কাটুন", Icons.Filled.ContentCut, MapRed, Color(0xFFFFF1F2)) { isAddNoteMode = false; vm.setTool(PlanningTool.DIRECT_CUT) }
                        BottomToolTile("২-বিন্দু ভাগ", Icons.Filled.LinearScale, Color(0xFF0277BD), Color(0xFFEFF6FF)) { isAddNoteMode = false; vm.setTool(PlanningTool.SPLIT_TWO_POINT) }
                        BottomToolTile("পুরো সরান", Icons.Filled.OpenWith, if (state.activeTool == PlanningTool.MOVE_WHOLE_PLOT) PureWhite else MapGreen, if (state.activeTool == PlanningTool.MOVE_WHOLE_PLOT) MapGreen else Color(0xFFE8F5E9)) { isAddNoteMode = false; vm.setTool(if (state.activeTool == PlanningTool.MOVE_WHOLE_PLOT) PlanningTool.MOVE else PlanningTool.MOVE_WHOLE_PLOT) }
                        BottomToolTile("ত্রিভুজ কর্ণ", Icons.Filled.ChangeHistory, Color(0xFF1565C0), Color(0xFFEFF6FF), vm::toggleDiagonals)
                        BottomToolTile("বিন্দু যোগ", Icons.Filled.AddLocationAlt, MapGreen, Color(0xFFE8F5E9)) { isAddNoteMode = false; vm.setTool(PlanningTool.ADD_VERTEX) }
                        BottomToolTile(
                            label = "বিন্দু মুছুন",
                            icon = Icons.Filled.RemoveCircleOutline,
                            tint = if (state.activeTool == PlanningTool.DELETE_VERTEX) PureWhite else MapRed,
                            bg = if (state.activeTool == PlanningTool.DELETE_VERTEX) MapRed else Color(0xFFFFF1F2),
                        ) { isAddNoteMode = false; vm.setTool(if (state.activeTool == PlanningTool.DELETE_VERTEX) PlanningTool.MOVE else PlanningTool.DELETE_VERTEX) }
                        BottomToolTile("রাস্তা আঁকুন", Icons.Filled.ForkRight, Color(0xFF334155), Color(0xFFF1F5F9)) { isAddNoteMode = false; vm.setTool(PlanningTool.DRAW_ROAD) }
                        BottomToolTile("টেক্সট", Icons.Filled.TextFields, Color(0xFF0288D1), Color(0xFFEFF6FF)) { isAddNoteMode = true; vm.setTool(PlanningTool.MOVE) }
                        BottomToolTile("বাহু ডিজাইন", Icons.Filled.AutoAwesome, MapGreen, Color(0xFFE8F5E9)) { vm.setShowDesignBySidesDialog(true) }
                        BottomToolTile("মূল দাগ", Icons.Filled.Refresh, Color(0xFFD97706), Color(0xFFFFF8E1)) { vm.setShowConfirmResetDialog(true) }
                    }
                }
            }
        }
    }

    // Sheets & Dialogs
    if (showHelpSheet) {
        AppUserGuideSheet(initialTool = GuideTool.PLOT_PLANNING, onDismiss = { showHelpSheet = false })
    }
    if (state.showSubdivideSheet) {
        state.selectedPlot?.let { target ->
            SmartSubdivideSheet(
                plot = target,
                initialRoadWidthFt = state.defaultRoadWidthFt,
                onApply = vm::applySmartSubdivision,
                onDismiss = { vm.setShowSubdivideSheet(false) },
            )
        }
    }
    if (state.showAddTemplateSheet) {
        AddPlotTemplateSheet(
            onOpenDesignBySides = { vm.setShowDesignBySidesDialog(true) },
            onStartCustomDraw = {
                vm.setShowAddTemplateSheet(false)
                vm.setTool(PlanningTool.DRAW_PLOT)
            },
            onSelectTemplate = vm::addTemplatePlot,
            onDismiss = { vm.setShowAddTemplateSheet(false) },
        )
    }
    if (state.showDesignBySidesDialog) {
        val targetPlot = state.selectedPlot?.takeUnless { it.isRoad }
        DesignBySidesDialog(
            hasSelectedPlot = targetPlot != null,
            selectedPlotLabel = targetPlot?.label,
            onCreate = vm::addPlotFromSides,
            onDismiss = { vm.setShowDesignBySidesDialog(false) },
        )
    }
    if (state.showAddNoteDialog) {
        AddNoteDialog(onConfirm = vm::addNote, onDismiss = vm::dismissAddNoteDialog)
    }
    if (state.showPlotEditDialog) {
        state.selectedPlot?.let { sel ->
            PlotQuickEditDialog(
                plot = sel,
                unit = state.unit,
                northAngleDeg = state.northAngleDeg,
                onSave = vm::updateSelectedPlotStyle,
                onDuplicate = vm::duplicateSelectedPlot,
                onDelete = vm::deleteSelectedPlot,
                onDismiss = { vm.setShowPlotEditDialog(false) },
            )
        }
    }
    if (state.showProjectsSheet) {
        PlotProjectsSheet(
            currentName = state.projectName,
            projects = state.savedProjects,
            onSaveProject = vm::saveProjectLocally,
            onOpenProject = vm::openSavedProject,
            onDeleteProject = vm::deleteSavedProject,
            onDismiss = { vm.setShowProjectsSheet(false) },
        )
    }
    if (state.showPrintDialog) {
        PlotPrintOptionsDialog(
            options = state.printOptions,
            hasSelectedRows = state.selectedTableIds.isNotEmpty(),
            onExport = { opts ->
                vm.updatePrintOptions(opts)
                vm.setShowPrintDialog(false)
                PlotPlanningPdfExporter.exportAndSharePdf(context, state, opts)
            },
            onDismiss = { vm.setShowPrintDialog(false) },
        )
    }
    if (state.showConfirmClearDialog) {
        ConfirmActionDialog(
            title = "সব প্লট মুছে ফেলবেন?",
            message = "ক্যানভাসের সব প্লট ও নোট মুছে যাবে। প্রয়োজনে আগে ‘প্রজেক্ট লাইব্রেরি’ থেকে সেভ করে নিন।",
            confirmLabel = "সব মুছুন",
            onConfirm = vm::clearAllPlotsConfirmed,
            onDismiss = { vm.setShowConfirmClearDialog(false) },
        )
    }
    if (state.showConfirmResetDialog) {
        ConfirmActionDialog(
            title = "মূল দাগে ফিরে যাবেন?",
            message = "বর্তমান সব ভাগবণ্টন বাদ দিয়ে মূল দাগে ফিরিয়ে নেওয়া হবে। (Undo দিয়ে ফিরে আসা যাবে)",
            confirmLabel = "হ্যাঁ, ফিরুন",
            confirmColor = SurveyNavy,
            onConfirm = vm::resetToOriginalPlotConfirmed,
            onDismiss = { vm.setShowConfirmResetDialog(false) },
        )
    }
}

@Composable
private fun NorthCompassChip(angleDeg: Float, onClick: () -> Unit) {
    Surface(
        color = PureWhite.copy(alpha = 0.96f),
        shape = CircleShape,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.minimumInteractiveComponentSize().size(44.dp).clip(CircleShape).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(34.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f - 3f
                val rad = Math.toRadians((angleDeg - 90f).toDouble())
                val tip = Offset(c.x + (cos(rad) * r).toFloat(), c.y + (sin(rad) * r).toFloat())
                val tail = Offset(c.x - (cos(rad) * (r * 0.7f)).toFloat(), c.y - (sin(rad) * (r * 0.7f)).toFloat())
                drawLine(Color(0xFF94A3B8), c, tail, strokeWidth = 3f, cap = StrokeCap.Round)
                drawLine(Color(0xFFDC2626), c, tip, strokeWidth = 4f, cap = StrokeCap.Round)
                drawCircle(Color(0xFF0A2447), radius = 3.2f, center = c)
            }
            Text(
                text = "উ",
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFDC2626),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 1.dp),
            )
        }
    }
}

@Composable
private fun GroundScaleBarBadge(scalePxPerFoot: Float, unit: PlanningUnit, modifier: Modifier = Modifier) {
    val feetChoices = listOf(2.0, 5.0, 10.0, 20.0, 50.0, 100.0)
    val chosenFeet = feetChoices.firstOrNull { it * scalePxPerFoot >= 56f } ?: 10.0
    val barWidthDp = with(LocalDensity.current) { (chosenFeet * scalePxPerFoot).toFloat().coerceIn(36f, 120f).toDp() }
    Surface(
        color = PureWhite.copy(alpha = 0.88f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(unit.format(chosenFeet), fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
            Box(modifier = Modifier.width(barWidthDp).height(4.dp).background(SurveyNavy, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun SubToolbarPill(label: String, icon: ImageVector?, bg: Color, fg: Color, border: Color, onClick: () -> Unit) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, border),
        modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.8.sp), color = fg, maxLines = 1)
        }
    }
}

@Composable
private fun RoundCanvasBtn(icon: ImageVector, cd: String, onClick: () -> Unit) {
    Surface(
        color = PureWhite,
        shape = CircleShape,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.minimumInteractiveComponentSize().clip(CircleShape).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
            Icon(icon, contentDescription = cd, tint = SurveyNavy, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun BottomToolTile(label: String, icon: ImageVector, tint: Color, bg: Color, onClick: () -> Unit) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.25f)),
        modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.8.sp), color = if (bg == MapGreen || bg == MapRed) PureWhite else SurveyNavy, maxLines = 1)
        }
    }
}

@Composable
private fun DarkModeStatusBar(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    subtitle: String,
    onUndo: () -> Unit,
    secondaryLabel: String?,
    onSecondary: () -> Unit,
    primaryLabel: String,
    primaryColor: Color,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(color = SurveyNavy, shape = RoundedCornerShape(20.dp), shadowElevation = 8.dp, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(color = iconBg, shape = CircleShape, modifier = Modifier.size(36.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp)) }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = PureWhite, maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp), color = PureWhite.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (secondaryLabel != null) {
                IconButton(onClick = onUndo) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = PureWhite, modifier = Modifier.size(19.dp)) }
                Text(
                    text = secondaryLabel,
                    color = PureWhite.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.minimumInteractiveComponentSize().clickable(onClick = onSecondary).padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            Surface(
                color = primaryColor,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = onPrimary),
            ) {
                Text(primaryLabel, color = PureWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }
    }
}
