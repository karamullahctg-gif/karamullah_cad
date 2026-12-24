package com.example.ui.autodag

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.AppUserGuideSheet
import com.example.ui.components.ExportPdfSuccessDialog
import com.example.ui.components.GuideTool
import com.example.ui.common.MeasuredPlot
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapOrange
import com.example.ui.theme.MapOrangeSoftBg
import com.example.ui.theme.MapPurple
import com.example.ui.theme.MapRed
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy
import kotlin.math.abs

@Composable
fun AutoDagScreen(
    onBackToHub: () -> Unit,
    onOpenPlanning: (MeasuredPlot) -> Unit,
    vm: AutoDagViewModel = viewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current
    val snackbarHostState = remember { SnackbarHostState() }
    val cameraController = remember { AutoDagCameraController() }
    var zoomPercent by remember { mutableIntStateOf(100) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }

    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadFromUri(uri)
    }
    val imageOrTiffLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadFromUri(uri)
    }
    val anyDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadFromUri(uri)
    }

    val openAnyDoc = { anyDocLauncher.launch(arrayOf("application/pdf", "image/*", "*/*")) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearMessages()
        }
    }

    if (state.showPrintStudio) {
        AutoDagPrintStudioScreen(
            state = state,
            onUpdatePrintSettings = vm::updatePrintSettings,
            onUpdateMetadata = vm::updateSessionMetadata,
            onExportPdf = vm::triggerExportCadPdf,
            onExportCsv = vm::triggerExportCsv,
            onDismiss = { vm.setShowPrintStudio(false) },
        )
    } else {
        BackHandler { onBackToHub() }

        val hasSheet = state.sourceBitmap != null

        Scaffold(
            containerColor = PureWhite,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { _ ->
            Column(modifier = Modifier.fillMaxSize()) {
                AutoDagTopHeader(
                    state = state,
                    onBack = onBackToHub,
                    onOpenHistory = { vm.setShowHistorySheet(true) },
                    onOpenScale = { vm.setShowScaleSheet(true) },
                    onSelectTool = vm::setToolMode,
                    onUndo = vm::undo,
                    onRedo = vm::redo,
                    onPickNewMap = openAnyDoc,
                    onToggleMenu = vm::setShowOverflowMenu,
                    onOpenPrintStudio = { vm.setShowPrintStudio(true) },
                    onSharePdf = vm::triggerExportPdf,
                    onShareCsv = vm::triggerExportCsv,
                    onSave = { vm.setShowSaveDialog(true) },
                    onOpenGuide = { vm.setShowGuideSheet(true) },
                    onReset = { vm.setShowResetConfirm(true) },
                    onToggleSnap = vm::toggleMagneticSnap,
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .zIndex(1f),
                ) {
                    if (!hasSheet) {
                        AutoDagEmptyCanvasOverlay(
                            isLoading = state.isLoading,
                            errorMessage = state.errorMessage,
                            historyCount = state.historyEntries.size,
                            onPickAnyDocument = openAnyDoc,
                            onPickPdf = { pdfLauncher.launch(arrayOf("application/pdf")) },
                            onPickImageOrTiff = { imageOrTiffLauncher.launch(arrayOf("image/*")) },
                            onOpenHistory = { vm.setShowHistorySheet(true) },
                        )

                        // Muted right-side zoom buttons matching Pantagraph empty canvas state
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp, bottom = 72.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            FloatingCircleAction(Icons.Filled.Add, SurveyNavy, "জুম ইন", "autodag_btn_zoom_in", enabled = false) {}
                            FloatingCircleAction(Icons.Filled.Remove, SurveyNavy, "জুম আউট", "autodag_btn_zoom_out", enabled = false) {}
                            FloatingCircleAction(Icons.Filled.FitScreen, SurveyNavy, "পুরো নকশা দেখুন", "autodag_btn_fit", enabled = false) {}
                        }
                    } else {
                        AutoDagCanvas(
                            state = state,
                            cameraController = cameraController,
                            onTapImage = { x, y, alreadySnapped -> vm.onCanvasTap(x, y, alreadySnapped) },
                            onDragVertexStart = vm::startVertexDrag,
                            onDragVertex = vm::dragVertex,
                            onDragVertexEnd = vm::endVertexDrag,
                            onRequestHdTile = vm::requestHdTile,
                            onCompareSplitChange = vm::setCompareSplitFraction,
                            onZoomPercentChange = { zoomPercent = it },
                            onSelectActiveVertex = vm::setActiveVertexIndex,
                            onCancelTileScan = vm::cancelTileScan,
                        )

                        // Contextual guidance banners floating cleanly below the header strip
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(top = 8.dp, start = 12.dp, end = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AnimatedVisibility(
                                visible = state.activeTool == AutoDagToolMode.SCALE_LINE,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                Surface(
                                    color = Color(0xFFFFF8E1),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                    shadowElevation = 2.dp,
                                ) {
                                    Text(
                                        text = if (state.scaleLinePoints.isEmpty())
                                            "স্কেল দাগ বা পরিচিত বাহুর ১ম বিন্দুতে ট্যাপ করুন"
                                        else
                                            "এখন ২য় বিন্দুতে ট্যাপ করুন — দৈর্ঘ্য লেখার পপআপ আসবে",
                                        color = Color(0xFF92400E),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = state.isSplitMode,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                Surface(
                                    color = Color(0xFFFFEBEE),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MapRed.copy(alpha = 0.6f)),
                                    shadowElevation = 2.dp,
                                ) {
                                    Text(
                                        text = if (state.splitFirstPoint == null)
                                            "২ বিন্দুতে ভাগ: ১ম বাহুতে ট্যাপ করুন"
                                        else
                                            "এখন বিপরীত বাহুতে ২য় বিন্দু ট্যাপ করুন",
                                        color = MapRed,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = state.isManualDiagonalMode,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                Surface(
                                    color = Color(0xFFEFF6FF),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.6f)),
                                    shadowElevation = 2.dp,
                                ) {
                                    Text(
                                        text = if (state.manualDiagonalStartVertex < 0)
                                            "ম্যানুয়াল কর্ণ: ১ম কোণায় ট্যাপ করুন"
                                        else
                                            "এখন বিপরীত কোণায় ট্যাপ করুন",
                                        color = MapBlue,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    )
                                }
                            }

                            if (state.activeTool == AutoDagToolMode.TAPE && state.tapePoints.isNotEmpty()) {
                                Surface(
                                    color = MapOrangeSoftBg,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, MapOrange.copy(alpha = 0.5f)),
                                    shadowElevation = 2.dp,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "ফিতা: ${AutoDagFormatter.formatLength(state.tapeTotalFeet, state.displaySettings.lengthUnit)}",
                                            color = MapOrange,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                        )
                                        Surface(
                                            color = PureWhite,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .clickable(onClick = vm::clearTape),
                                        ) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = "ফিতা মুছুন",
                                                tint = MapOrange,
                                                modifier = Modifier.padding(4.dp).size(14.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            if (state.pdfPageCount > 1) {
                                AutoDagPageChip(
                                    pageIndex = state.pdfPageIndex,
                                    pageCount = state.pdfPageCount,
                                    onPrev = { vm.requestPageChange(state.pdfPageIndex - 1) },
                                    onNext = { vm.requestPageChange(state.pdfPageIndex + 1) },
                                )
                            }
                        }

                        // Right-side floating shortcut buttons positioned cleanly below top edge & above active bottom bar
                        val hasContextualBar = state.activeTool == AutoDagToolMode.MANUAL_DRAW || state.selectedPlot != null
                        val dynamicBottomPad = if (hasContextualBar) {
                            with(density) { bottomBarHeightPx.toDp() }.coerceAtLeast(62.dp) + 8.dp
                        } else {
                            10.dp
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(
                                    top = 12.dp,
                                    bottom = dynamicBottomPad,
                                    end = 8.dp,
                                )
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            FloatingCircleAction(Icons.Filled.Settings, SurveyNavy, "ডিসপ্লে সেটিংস", "autodag_btn_settings") {
                                vm.setShowDisplaySheet(true)
                            }
                            FloatingCircleAction(Icons.Filled.FitScreen, SurveyNavy, "পুরো নকশা দেখুন", "autodag_btn_fit") {
                                cameraController.fit()
                            }
                            FloatingCircleAction(Icons.Filled.Add, SurveyNavy, "জুম ইন", "autodag_btn_zoom_in") {
                                cameraController.zoomIn()
                            }
                            FloatingCircleAction(Icons.Filled.Remove, SurveyNavy, "জুম আউট", "autodag_btn_zoom_out") {
                                cameraController.zoomOut()
                            }
                            FloatingCircleAction(Icons.Filled.AutoFixHigh, MapBlue, "নকশা ফিল্টার", "autodag_btn_filter") {
                                vm.setShowFilterSheet(true)
                            }
                            FloatingCircleAction(Icons.Filled.Straighten, Color(0xFFD97706), "স্কেল ক্যালিব্রেশন", "autodag_btn_scale") {
                                vm.setShowScaleSheet(true)
                            }
                            FloatingCircleAction(Icons.Filled.Tune, MapPurple, "বর্ডার সেন্সিটিভিটি", "autodag_btn_border") {
                                vm.setShowBorderSheet(true)
                            }
                            FloatingCircleAction(
                                Icons.Filled.GridOn,
                                if (state.isTileScanning) Color(0xFFD97706) else Color(0xFF008F63),
                                "ওভারল্যাপিং টাইল স্ক্যান",
                                "autodag_btn_tile_scan",
                            ) {
                                vm.startOverlappingTileScan()
                            }
                            FloatingCircleAction(
                                Icons.Filled.Compare,
                                if (state.showCompareSlider) Color(0xFFD97706) else SurveyNavy,
                                "আগে-পরে তুলনা",
                                "autodag_btn_compare",
                            ) {
                                vm.toggleCompareSlider()
                            }
                        }

                        if (state.isProcessingFill || state.isApplyingFilter || state.isExportingPdf || state.isLoading) {
                            Surface(
                                color = SurveyNavy.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.align(Alignment.Center).padding(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(color = PureWhite, strokeWidth = 2.5.dp, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = when {
                                            state.isLoading -> "নকশা লোড হচ্ছে..."
                                            state.isExportingPdf -> "PDF তৈরি হচ্ছে..."
                                            state.isApplyingFilter -> "ফিল্টার প্রয়োগ হচ্ছে..."
                                            else -> "দাগের সীমানা শনাক্ত হচ্ছে..."
                                        },
                                        color = PureWhite,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    // Bottom stacked overlay: Snackbar + Zoom/HD pill + single-line contextual bar
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                    ) {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        if (hasSheet) {
                            val showZoomPill = abs(zoomPercent - 100) >= 8 || state.hdTile != null || state.isRenderingHdTile
                            if (showZoomPill) {
                                AutoDagZoomHdPill(
                                    zoomPercent = zoomPercent,
                                    hdTile = state.hdTile,
                                    isRenderingHdTile = state.isRenderingHdTile,
                                    onFitSheet = { cameraController.fit() },
                                    modifier = Modifier
                                        .align(Alignment.Start)
                                        .padding(start = 10.dp, bottom = 6.dp),
                                )
                            }
                            val selForDelete = state.selectedPlot
                            val canQuickDeleteCorner = selForDelete != null &&
                                state.activeVertexIndex in selForDelete.points.indices &&
                                selForDelete.points.size > 3 &&
                                !state.isTileScanning
                            AnimatedVisibility(
                                visible = canQuickDeleteCorner,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .padding(end = 10.dp, bottom = 6.dp),
                            ) {
                                Surface(
                                    color = Color(0xFFDC2626),
                                    shape = RoundedCornerShape(50),
                                    shadowElevation = 4.dp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            selForDelete?.let { p ->
                                                vm.deleteVertexAt(p.id, state.activeVertexIndex)
                                            }
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "নির্বাচিত কোণা মুছুন",
                                            tint = PureWhite,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "কোণা মুছুন",
                                            color = PureWhite,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }
                            if (state.activeTool == AutoDagToolMode.MANUAL_DRAW) {
                                AutoDagManualDrawBar(
                                    pointCount = state.manualDrawPoints.size,
                                    onUndoPoint = vm::undoLastManualPoint,
                                    onClear = vm::clearManualDraw,
                                    onFinish = vm::finishManualPlot,
                                    modifier = Modifier.onSizeChanged { bottomBarHeightPx = it.height },
                                )
                            } else state.selectedPlot?.let { selected ->
                                AutoDagSelectedPlotBar(
                                    plot = selected,
                                    isAddVertexMode = state.isAddVertexMode,
                                    isDeleteVertexMode = state.isDeleteVertexMode,
                                    isSplitMode = state.isSplitMode,
                                    onFocus = vm::triggerFocusSelectedPlot,
                                    onSendToPlanning = { onOpenPlanning(selected.toMeasuredPlotForPlanning(state.feetPerPx)) },
                                    onToggleDiagonals = vm::toggleSelectedDiagonals,
                                    onToggleSplit = vm::toggleSplitMode,
                                    onToggleAddVertex = vm::toggleAddVertexMode,
                                    onToggleDeleteVertex = vm::toggleDeleteVertexMode,
                                    onClose = vm::clearSelectedPlot,
                                    modifier = Modifier.onSizeChanged { bottomBarHeightPx = it.height },
                                )
                            }
                        }
                    }
                }

                // Single-line horizontally scrollable bottom pill bar (matches Pantagraph!)
                AutoDagBottomSummaryBar(
                    state = state,
                    onPickNewMap = openAnyDoc,
                    onOpenHistory = { vm.setShowHistorySheet(true) },
                    onOpenScale = { vm.setShowScaleSheet(true) },
                    onOpenGuide = { vm.setShowGuideSheet(true) },
                    onOpenPlots = { vm.setShowPlotsSheet(true) },
                    onOpenReport = { vm.setShowReportSheet(true) },
                    onOpenPrintStudio = { vm.setShowPrintStudio(true) },
                    onSave = { vm.setShowSaveDialog(true) },
                    onReset = { vm.setShowResetConfirm(true) },
                )
            }
        }
    }

    if (state.showHistorySheet) {
        AutoDagHistorySheet(
            entries = state.historyEntries,
            searchQuery = state.historySearchQuery,
            areaUnit = state.displaySettings.areaUnit,
            onSearchChange = vm::setHistorySearchQuery,
            onRefresh = vm::refreshHistory,
            onOpenEntry = vm::openHistoryEntry,
            onDeleteEntry = vm::deleteHistoryEntry,
            onDismiss = { vm.setShowHistorySheet(false) },
        )
    }

    if (state.showDisplaySheet) {
        AutoDagDisplaySheet(
            settings = state.displaySettings,
            onUpdate = vm::updateDisplaySettings,
            onOpenFilter = { vm.setShowDisplaySheet(false); vm.setShowFilterSheet(true) },
            onOpenScale = { vm.setShowDisplaySheet(false); vm.setShowScaleSheet(true) },
            onOpenBorder = { vm.setShowDisplaySheet(false); vm.setShowBorderSheet(true) },
            onDismiss = { vm.setShowDisplaySheet(false) },
        )
    }
    if (state.showFilterSheet) {
        AutoDagFilterSheet(
            sourceBitmap = state.sourceBitmap,
            preset = state.filterPreset,
            brightness = state.brightness,
            contrast = state.contrast,
            onSelectPreset = vm::selectFilterPreset,
            onBrightnessChange = vm::setFilterBrightness,
            onContrastChange = vm::setFilterContrast,
            onDismiss = { vm.setShowFilterSheet(false) },
        )
    }
    if (state.showScaleSheet) {
        AutoDagScaleSheet(
            preset = state.scalePreset,
            pxPerChain = state.pxPerChain,
            effectiveRfDenominator = state.effectiveRfDenominator,
            isAutoFromPdf = state.isScaleAutoFromPdf,
            calibrationDistance = state.calibrationDistance,
            calibrationUnit = state.calibrationUnit,
            onSelectPreset = vm::setScalePreset,
            onAdjustPxPerChain = vm::adjustPxPerChain,
            onAdjustRfDenominator = vm::adjustRfDenominator,
            onCalibrationDistanceChange = vm::setCalibrationDistance,
            onCalibrationUnitChange = vm::setCalibrationUnit,
            onStartScaleLine = {
                vm.setShowScaleSheet(false)
                vm.setToolMode(AutoDagToolMode.SCALE_LINE)
            },
            onDismiss = { vm.setShowScaleSheet(false) },
        )
    }
    if (state.showBorderSheet) {
        AutoDagBorderSheet(
            threshold = state.borderThreshold,
            selectedColorArgb = state.selectedPlot?.colorArgb ?: state.selectedColorArgb,
            onThresholdChange = vm::setBorderThreshold,
            onSelectColor = vm::recolorSelectedPlot,
            onDismiss = { vm.setShowBorderSheet(false) },
        )
    }
    if (state.showPlotsSheet) {
        AutoDagPlotsListSheet(
            state = state,
            onSelectPlot = { id -> vm.selectPlot(id, focusCamera = true); vm.setShowPlotsSheet(false) },
            onRenamePlot = vm::renamePlot,
            onDeletePlot = vm::deletePlot,
            onSendToPlanning = { plot ->
                vm.setShowPlotsSheet(false)
                onOpenPlanning(plot.toMeasuredPlotForPlanning(state.feetPerPx))
            },
            onSaveSession = { vm.setShowPlotsSheet(false); vm.setShowSaveDialog(true) },
            onDismiss = { vm.setShowPlotsSheet(false) },
        )
    }
    if (state.showReportSheet) {
        AutoDagReportSheet(
            state = state,
            onOpenPrintStudio = { vm.setShowReportSheet(false); vm.setShowPrintStudio(true) },
            onExportPdf = vm::triggerExportPdf,
            onExportCsv = vm::triggerExportCsv,
            onExportFormat = { fmt -> vm.setShowReportSheet(false); vm.triggerExportFormat(fmt) },
            onDismiss = { vm.setShowReportSheet(false) },
        )
    }
    if (state.showSaveDialog) {
        AutoDagSaveSessionDialog(
            initialTitle = state.sessionTitle,
            initialMouza = state.mouzaName,
            initialOwner = state.ownerName,
            onSave = vm::saveSessionToHistory,
            onDismiss = { vm.setShowSaveDialog(false) },
        )
    }
    if (state.pendingPageSwitchIndex != null) {
        AlertDialog(
            onDismissRequest = vm::dismissPendingPageSwitch,
            title = { Text("অন্য পৃষ্ঠায় যাবেন?", fontWeight = FontWeight.Bold) },
            text = { Text("পৃষ্ঠা পরিবর্তন করলে বর্তমান পৃষ্ঠার অসংরক্ষিত দাগগুলো ক্যানভাস থেকে সরে যাবে। আগে হিস্ট্রিতে সেভ করে নিতে পারেন।") },
            confirmButton = {
                TextButton(onClick = vm::confirmPendingPageSwitch) {
                    Text("পৃষ্ঠা বদলান", color = MapBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissPendingPageSwitch) { Text("বাতিল") }
            },
        )
    }
    if (state.showResetConfirm) {
        AlertDialog(
            onDismissRequest = { vm.setShowResetConfirm(false) },
            title = { Text("সব দাগ মুছে ফেলবেন?", fontWeight = FontWeight.Bold) },
            text = { Text("বর্তমান নকশার সব চিহ্নিত দাগ ও ফিতার মাপ রিসেট হবে।") },
            confirmButton = {
                TextButton(onClick = vm::resetAllPlots) {
                    Text("রিসেট করুন", color = MapRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.setShowResetConfirm(false) }) { Text("বাতিল") }
            },
        )
    }
    state.lastPdfExport?.let { result ->
        ExportPdfSuccessDialog(
            result = result,
            onDismiss = vm::dismissPdfExportDialog,
            onShareWhatsApp = { AutoDagExportHelper.sharePdf(context, result.shareUri, "com.whatsapp") },
            onShareOther = { AutoDagExportHelper.sharePdf(context, result.shareUri, null) },
        )
    }
    state.pendingScaleLinePx?.let { measuredPx ->
        AutoDagScaleCalibrationDialog(
            measuredPx = measuredPx,
            initialDistance = state.calibrationDistance,
            initialUnit = state.calibrationUnit,
            onConfirm = vm::confirmScaleCalibration,
            onDismiss = vm::dismissScaleCalibration,
        )
    }
    if (state.showTriangulationSheet) {
        state.selectedPlot?.let { selPlot ->
            AutoDagTriangulationSheet(
                plot = selPlot,
                feetPerPx = state.feetPerPx,
                lengthUnit = state.displaySettings.lengthUnit,
                isManualDiagonalMode = state.isManualDiagonalMode,
                onToggleShowDiagonals = vm::setSelectedPlotShowDiagonals,
                onSelectStyle = vm::setSelectedPlotTriangulationStyle,
                onSelectFanCorner = vm::setSelectedPlotFanCorner,
                onToggleManualMode = vm::toggleManualDiagonalMode,
                onClearManualDiagonals = vm::clearSelectedPlotManualDiagonals,
                onDismiss = { vm.setShowTriangulationSheet(false) },
            )
        }
    }
    if (state.showGuideSheet) {
        AppUserGuideSheet(
            initialTool = GuideTool.AUTO_DAG,
            onDismiss = { vm.setShowGuideSheet(false) },
        )
    }
}
