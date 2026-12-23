package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.HybridPdfExporter
import com.example.data.SurveyReportGenerator
import com.example.model.AppStep
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.processing.ChainAlignmentHelper
import com.example.ui.components.AddMapDialog
import com.example.ui.components.AlignmentQualityReportDialog
import com.example.ui.components.BottomToolBar
import com.example.ui.components.CrossfadeOpacityBar
import com.example.ui.components.ExportPdfSuccessDialog
import com.example.ui.components.FineTunePanel
import com.example.ui.components.HelpDialog
import com.example.ui.components.HistoryDialog
import com.example.ui.components.InkSettingsBottomSheet
import com.example.ui.components.LayerOptionsBottomSheet
import com.example.ui.components.MapCanvasView
import com.example.ui.components.MapScaleDialog
import com.example.ui.components.MapSetupDialog
import com.example.ui.components.MeasureToolPanel
import com.example.ui.components.OriginalExportCenterSheet
import com.example.ui.components.SurveyReportPreviewDialog
import com.example.ui.components.TopControlsHeader
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SurveyNavy

@Composable
fun PantographScreen(
    vm: PantographViewModel = viewModel(),
    onBackToHub: (() -> Unit)? = null,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val slot = state.pendingPickerSlot ?: if (state.step == AppStep.MAP_2) 2 else 1
            vm.loadUriIntoSlot(slot, uri)
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val slot = state.pendingPickerSlot ?: if (state.step == AppStep.MAP_2) 2 else 1
            vm.loadUriIntoSlot(slot, uri)
        }
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearMessages()
        }
    }

    BackHandler(enabled = state.isFullScreenCanvas) {
        vm.toggleFullScreenCanvas()
    }
    BackHandler(enabled = !state.isFullScreenCanvas && state.cropModeEnabled) {
        vm.clearCropRegion()
    }
    BackHandler(enabled = !state.isFullScreenCanvas && !state.cropModeEnabled && onBackToHub != null) {
        when (state.step) {
            AppStep.PANTOGRAPH -> vm.selectStep(AppStep.MAP_2)
            AppStep.MAP_2 -> vm.selectStep(AppStep.MAP_1)
            AppStep.MAP_1 -> onBackToHub?.invoke()
        }
    }

    Scaffold(
        containerColor = PureWhite,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { _ ->
        val anchorLayer = state.activeAnchorLayer
        val targetLayer = state.activeTargetLayer
        val activeLayerSlot = when (state.step) {
            AppStep.MAP_1 -> anchorLayer.slotNumber
            AppStep.MAP_2 -> targetLayer.slotNumber
            AppStep.PANTOGRAPH -> null
        }
        val canvasMode = if (state.step == AppStep.PANTOGRAPH) state.mode else state.activeEditMode
        val canvasMap1 = if (state.step == AppStep.PANTOGRAPH) state.map1 else {
            anchorLayer.copy(points = state.activeAnchorDisplayPoints)
        }
        val canvasMap2 = if (state.step == AppStep.PANTOGRAPH) state.map2 else targetLayer
        val anchorTabLabel = "নকশা ${toBengaliDigits(anchorLayer.slotNumber)}"
        val targetTabLabel = "নকশা ${toBengaliDigits(targetLayer.slotNumber)}"

        Column(modifier = Modifier.fillMaxSize()) {
            // Solid opaque header strictly above canvas
            TopControlsHeader(
                mode = canvasMode,
                step = state.step,
                map1 = canvasMap1,
                map2 = canvasMap2,
                isFullScreen = state.isFullScreenCanvas,
                onToggleFullScreen = { vm.toggleFullScreenCanvas() },
                onBackClick = {
                    when {
                        state.isLoading -> Unit
                        state.isFullScreenCanvas -> vm.toggleFullScreenCanvas()
                        state.cropModeEnabled -> vm.clearCropRegion()
                        state.measureModeEnabled -> vm.toggleMeasureMode()
                        state.showFineTuneSheet -> vm.setShowFineTuneSheet(false)
                        state.step == AppStep.PANTOGRAPH -> vm.selectStep(AppStep.MAP_2)
                        state.step == AppStep.MAP_2 -> vm.selectStep(AppStep.MAP_1)
                        else -> onBackToHub?.invoke() ?: vm.fitCurrentView()
                    }
                },
                onHistoryClick = { vm.setShowHistory(true) },
                onHelpClick = { vm.setShowHelp(true) },
                onResetClick = { vm.resetCurrentPins() },
                onModeSelect = { vm.selectMode(it) },
                onSwapClick = { vm.swapMaps() },
                onAutoPantographClick = {
                    val slotToConfigure = when {
                        targetLayer.isLoaded -> targetLayer.slotNumber
                        state.map2.isLoaded -> 2
                        else -> 1
                    }
                    vm.openSetupDialog(slotToConfigure)
                },
                onScaleClick = { vm.setShowScaleDialog(true) },
                onStepSelect = { vm.selectStep(it) },
                anchorTabLabel = anchorTabLabel,
                targetTabLabel = targetTabLabel,
                anchorPointsCount = if (state.step == AppStep.PANTOGRAPH) state.map1.points.size else state.activeAnchorDisplayPoints.size,
                targetPointsCount = if (state.step == AppStep.PANTOGRAPH) state.map2.points.size else targetLayer.points.size,
                layers = state.layers,
                activeLayerSlot = activeLayerSlot,
                onLayerTabSelect = { vm.selectLayerTab(it) },
            )

            // Strictly clipped Map Viewport Box
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .zIndex(1f),
            ) {
                val activeLayer = state.activeLayerForSingleView
                val activeCamera = if (state.step == AppStep.PANTOGRAPH) state.pantographCamera else activeLayer.camera

                MapCanvasView(
                    step = state.step,
                    mode = canvasMode,
                    map1 = canvasMap1,
                    map2 = canvasMap2,
                    extraLayers = state.extraLayers,
                    camera = activeCamera,
                    highResTile = state.highResTile,
                    secondaryHighResTile = state.secondaryHighResTile,
                    extraHighResTiles = state.extraHighResTiles,
                    fineTune = state.fineTune,
                    showCrosshair = state.inkSettings.showCrosshair,
                    rubberSheetEnabled = state.rubberSheetEnabled,
                    ransacProtectionEnabled = state.ransacProtectionEnabled,
                    outlierIndices = if (state.step == AppStep.PANTOGRAPH) {
                        state.qualityReport?.outlierIndices ?: emptySet()
                    } else emptySet(),
                    measureModeEnabled = state.measureModeEnabled,
                    measureResult = if (state.measureModeEnabled) state.measurementResult else null,
                    cropModeEnabled = state.cropModeEnabled,
                    cropHideOutside = state.cropHideOutside,
                    cropRegionBase = state.cropRegionBase,
                    cornerSnapEnabled = state.cornerSnapEnabled,
                    cameraBridge = vm.liveCameraBridge,
                    onCropRegionChanged = { vm.updateCropRegionBase(it) },
                    onViewportChanged = { w, h -> vm.onViewportChanged(w, h) },
                    onCameraChanged = { vm.updateCamera(it) },
                )

                // Empty state card when active anchor or target map is not yet chosen
                val showEmptyCard = !state.isLoading && (
                    (state.step == AppStep.MAP_1 && !anchorLayer.isLoaded) ||
                        (state.step == AppStep.MAP_2 && !targetLayer.isLoaded)
                    )
                if (showEmptyCard) {
                    val emptySlot = if (state.step == AppStep.MAP_1) anchorLayer.slotNumber else targetLayer.slotNumber
                    EmptyMapSlotCard(
                        emptySlot = emptySlot,
                        onPickClick = { vm.openAddMapDialog(slotNumber = emptySlot) },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                // Dark floating crop instruction bar (matching reference screenshot)
                if (state.step == AppStep.PANTOGRAPH && state.cropModeEnabled) {
                    CropInstructionBar(
                        onBringHere = { vm.bringCropBoxHere() },
                        onClose = { vm.clearCropRegion() },
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                }

                // Floating top-left active map badge matching reference screenshot
                val badgeLayer = if (state.step == AppStep.MAP_2) targetLayer else anchorLayer
                if ((badgeLayer.isLoaded || state.step == AppStep.PANTOGRAPH) && !(state.step == AppStep.PANTOGRAPH && state.cropModeEnabled)) {
                    ActiveMapBadgePill(
                        state = state,
                        badgeLayer = badgeLayer,
                        onClick = {
                            if (state.step != AppStep.PANTOGRAPH) {
                                vm.openAddMapDialog(badgeLayer.slotNumber)
                            } else if (state.qualityReport != null) {
                                vm.setShowQualityReportDialog(true)
                            }
                        },
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                }

                // Floating right-side zoom/fit/undo stack matching reference screenshot
                val hasActiveStepPoints = when (state.step) {
                    AppStep.MAP_1 -> state.activeAnchorDisplayPoints.isNotEmpty()
                    AppStep.MAP_2 -> targetLayer.points.isNotEmpty()
                    AppStep.PANTOGRAPH -> false
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 12.dp, top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (hasActiveStepPoints) {
                        MapControlSquareButton(
                            icon = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "শেষ পয়েন্ট বাতিল",
                            tint = PureWhite,
                            containerColor = SurveyNavy,
                            onClick = { vm.undoLastPoint() },
                            testTag = "undo_point_button",
                        )
                    }
                    MapControlSquareButton(
                        icon = Icons.Filled.Add,
                        contentDescription = "জুম ইন",
                        onClick = { vm.zoomBy(1.38f) },
                        testTag = "zoom_in_button",
                    )
                    MapControlSquareButton(
                        icon = Icons.Filled.Remove,
                        contentDescription = "জুম আউট",
                        onClick = { vm.zoomBy(0.72f) },
                        testTag = "zoom_out_button",
                    )
                    MapControlSquareButton(
                        icon = Icons.Filled.FitScreen,
                        contentDescription = "পুরো নকশা দেখুন",
                        onClick = { vm.fitCurrentView() },
                        testTag = "fit_screen_button",
                    )
                }

                // Floating primary action pill at bottom center of canvas
                val showPrimaryCta = !state.measureModeEnabled && when (state.step) {
                    AppStep.MAP_1 -> anchorLayer.isLoaded
                    AppStep.MAP_2 -> targetLayer.isLoaded
                    AppStep.PANTOGRAPH -> state.map1.isLoaded && !state.showFineTuneSheet
                }
                val fullScreenBottomInset = if (state.isFullScreenCanvas) Modifier.navigationBarsPadding() else Modifier
                if (showPrimaryCta && !state.isLoading) {
                    PantographPrimaryCta(
                        state = state,
                        activeLayer = activeLayer,
                        onCreateCroppedReport = { vm.openReportDialog(it) },
                        onExportPng = { vm.exportPng() },
                        onOpenExportSheet = { vm.setShowExportSheet(true) },
                        onPinCrosshairPoint = { vm.pinCurrentCrosshairPoint() },
                        onSelectStep = { vm.selectStep(it) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(fullScreenBottomInset),
                    )
                }

                // Non-blocking floating Measure panel (distance / area in feet, links, meters, decimal, katha, bigha)
                if (state.measureModeEnabled && !state.isLoading) {
                    BackHandler { vm.toggleMeasureMode() }
                    val mScaleLabel = "স্কেল: ${formatMouzaScaleShort(state.activeMeasureLayer.scaleInchesPerMile)}"
                    MeasureToolPanel(
                        measureMode = state.measureMode,
                        result = state.measurementResult,
                        scaleLabel = mScaleLabel,
                        livePreviewLengthText = state.liveMeasurePreviewText,
                        onModeSelect = { vm.setMeasureMode(it) },
                        onAddVertex = { vm.addMeasureVertexAtCrosshair() },
                        onUndoVertex = { vm.undoMeasureVertex() },
                        onClearVertices = { vm.clearMeasureVertices() },
                        onOpenScaleDialog = { vm.setShowScaleDialog(true) },
                        onClose = { vm.toggleMeasureMode() },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(fullScreenBottomInset),
                    )
                }

                // Non-blocking floating Fine-Tune panel so both maps remain crisp & interactive
                if (state.showFineTuneSheet && state.step == AppStep.PANTOGRAPH && !state.measureModeEnabled && !state.isLoading) {
                    BackHandler { vm.setShowFineTuneSheet(false) }
                    FineTunePanel(
                        fineTune = state.fineTune,
                        precision = state.fineTunePrecision,
                        splitScale = state.splitFineTuneScale,
                        map2Visible = state.map2.isVisible,
                        onPrecisionSelect = { vm.setFineTunePrecision(it) },
                        onToggleSplitScale = { vm.toggleSplitFineTuneScale() },
                        onToggleMap2Visibility = { vm.toggleLayerVisibility(2) },
                        onNudge = { dx, dy, dsx, dsy, dr -> vm.nudgeFineTune(dx, dy, dsx, dsy, dr) },
                        onReset = { vm.resetFineTune() },
                        onClose = { vm.setShowFineTuneSheet(false) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(fullScreenBottomInset),
                    )
                }

                // Smooth loading overlay while rendering high-res PDF/Image
                if (state.isLoading) {
                    BackHandler(enabled = true) { /* Block back navigation during active load/export */ }
                    Surface(
                        color = PureWhite.copy(alpha = 0.88f),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(color = SurveyNavy)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = state.loadingMessage,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = SurveyNavy,
                            )
                        }
                    }
                }
            }

            // Solid bottom toolbar strictly below clipped canvas (collapses in Full-Screen mode)
            AnimatedVisibility(
                visible = !state.isFullScreenCanvas,
                enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (state.step == AppStep.PANTOGRAPH && state.map1.isLoaded && state.map2.isLoaded) {
                        CrossfadeOpacityBar(
                            balance = state.crossfadeBalance,
                            map1Color = state.map1.colorOption.composeColor,
                            map2Color = state.map2.colorOption.composeColor,
                            onBalanceChange = { vm.setCrossfadeBalance(it) },
                        )
                    }
                    val inkFilterActive = state.showInkSheet ||
                        kotlin.math.abs(state.inkSettings.cleanliness - 0.32f) > 0.01f ||
                        state.inkSettings.autoCleanBorder ||
                        state.inkSettings.edgeTrimPercent > 0.001f ||
                        state.inkSettings.boldStroke ||
                        state.inkSettings.showPlotHighlight
                    val fineTuneActive = state.showFineTuneSheet || !state.fineTune.isIdentity
                    BottomToolBar(
                        step = state.step,
                        mode = state.mode,
                        layers = state.layers,
                        activeLayerSlot = activeLayerSlot,
                        showCrosshair = state.inkSettings.showCrosshair,
                        cornerSnapEnabled = state.cornerSnapEnabled,
                        rubberSheetEnabled = state.rubberSheetEnabled,
                        measureModeEnabled = state.measureModeEnabled,
                        cropModeEnabled = state.cropModeEnabled,
                        cropHideOutside = state.cropHideOutside,
                        inkFilterActive = inkFilterActive,
                        fineTuneActive = fineTuneActive,
                        alignHint = state.alignHint,
                        onAddMapClick = { vm.openAddMapDialog(null) },
                        onLayerChipClick = { slot -> vm.openColorSheet(slot) },
                        onInkFilterClick = { vm.setShowInkSheet(true) },
                        onFineTuneClick = { vm.setShowFineTuneSheet(true) },
                        onToggleAlignHint = { vm.toggleAlignHint() },
                        onToggleCornerSnap = { vm.toggleCornerSnap() },
                        onToggleRubberSheet = { vm.toggleRubberSheet() },
                        onToggleMeasureMode = { vm.toggleMeasureMode() },
                        onToggleCropMode = { vm.toggleCropMode() },
                        onToggleCropHideOutside = { vm.toggleCropHideOutside() },
                        onOpenReportClick = { vm.openReportDialog(null) },
                        onToggleCrosshair = {
                            vm.updateInkSettings(
                                state.inkSettings.copy(showCrosshair = !state.inkSettings.showCrosshair),
                                reprocess = false,
                            )
                        },
                    )
                }
            }
        }
    }

    // Dialogs & Bottom Sheets
    if (state.showAddMapDialog) {
        val targetSlot = state.pendingPickerSlot ?: 2
        AddMapDialog(
            targetSlot = targetSlot,
            selectedScale = state.pendingPickerScale,
            onSelectScale = vm::setPendingPickerScale,
            onDismiss = { vm.dismissAddMapDialog() },
            onPickPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
            onPickImage = {
                imagePickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
        )
    }

    val setupSlot = state.setupDialogSlot
    if (setupSlot != null) {
        val targetForSetup = state.layers.firstOrNull { it.slotNumber == setupSlot }
        if (targetForSetup != null && targetForSetup.isLoaded) {
            val anchorCandidates = ChainAlignmentHelper.getValidAnchorCandidates(setupSlot, state.layers)
            MapSetupDialog(
                targetLayer = targetForSetup,
                anchorCandidates = anchorCandidates,
                onDismiss = { vm.dismissSetupDialog() },
                onConfirmMap1Scale = { scale -> vm.applyMap1Scale(scale) },
                onConfirmPlacement = { scale, anchorSlot, placement, alignMode, goToManualPins ->
                    vm.applyLayerSetup(
                        slotNumber = setupSlot,
                        scale = scale,
                        anchorSlot = anchorSlot,
                        placement = placement,
                        alignMode = alignMode,
                        goToManualPins = goToManualPins,
                    )
                },
            )
        }
    }

    val colorSheetSlot = state.activeColorSheetSlot
    if (colorSheetSlot != null) {
        val layer = state.layers.firstOrNull { it.slotNumber == colorSheetSlot }
        if (layer != null) {
            LayerOptionsBottomSheet(
                layer = layer,
                onDismiss = { vm.dismissColorSheet() },
                onColorSelect = { vm.changeLayerColor(colorSheetSlot, it) },
                onOpacityChange = { vm.updateLayerOpacity(colorSheetSlot, it) },
                onVisibilityChange = { vm.toggleLayerVisibility(colorSheetSlot) },
                onLensCorrectionChange = { k1, k2 -> vm.updateLayerLensDistortion(colorSheetSlot, k1, k2) },
                onEditPlacement = { vm.openSetupDialog(colorSheetSlot) },
                onEditPoints = { vm.editLayerPoints(colorSheetSlot) },
                onResetPoints = { vm.resetLayerPoints(colorSheetSlot) },
                onRemoveLayer = { vm.removeLayer(colorSheetSlot) },
                onReplaceMap = { vm.openAddMapDialog(colorSheetSlot) },
            )
        }
    }

    if (state.showInkSheet) {
        InkSettingsBottomSheet(
            settings = state.inkSettings,
            onDismiss = { vm.setShowInkSheet(false) },
            onChange = { next, reprocess -> vm.updateInkSettings(next, reprocess) },
        )
    }

    if (state.showHistoryDialog) {
        HistoryDialog(
            history = state.history,
            onDismiss = { vm.setShowHistory(false) },
            onSaveCurrent = { vm.saveCurrentSession() },
            onDelete = { vm.deleteSession(it) },
        )
    }

    if (state.showHelpDialog) {
        HelpDialog(onDismiss = { vm.setShowHelp(false) })
    }

    if (state.showScaleDialog) {
        MapScaleDialog(
            map1 = state.map1,
            map2 = state.map2,
            onDismiss = { vm.setShowScaleDialog(false) },
            onSaveScales = { s1, s2 -> vm.saveMapScales(s1, s2) },
        )
    }

    val qReportForDialog = state.qualityReport
    if (state.showQualityReportDialog && qReportForDialog != null) {
        AlignmentQualityReportDialog(
            report = qReportForDialog,
            ransacProtectionEnabled = state.ransacProtectionEnabled,
            onToggleRansacProtection = { vm.toggleRansacProtection() },
            onRemoveOutliers = { badSet -> vm.removeOutlierPoints(badSet) },
            onDismiss = { vm.setShowQualityReportDialog(false) },
        )
    }

    val pdfExport = state.lastPdfExport
    if (pdfExport != null) {
        ExportPdfSuccessDialog(
            result = pdfExport,
            onDismiss = { vm.dismissPdfExportDialog() },
            onShareWhatsApp = { HybridPdfExporter.sharePdfToWhatsApp(context, pdfExport.shareUri) },
            onShareOther = { HybridPdfExporter.sharePdfGeneric(context, pdfExport.shareUri) },
        )
    }

    if (state.showExportSheet) {
        OriginalExportCenterSheet(
            layers = state.layers,
            isBusy = state.isLoading,
            onExportCombinedDownload = {
                vm.setShowExportSheet(false)
                vm.exportHybridPdf()
            },
            onExportCombinedWhatsApp = { vm.exportHybridPdfDirectWhatsApp() },
            onExportBundleDownload = { vm.exportFullBundle(shareToWhatsApp = false) },
            onExportBundleWhatsApp = { vm.exportFullBundle(shareToWhatsApp = true) },
            onExportSingleDownload = { layer -> vm.exportSingleLayerOriginal(layer, shareToWhatsApp = false) },
            onExportSingleWhatsApp = { layer -> vm.exportSingleLayerOriginal(layer, shareToWhatsApp = true) },
            onOpenA4Report = {
                vm.setShowExportSheet(false)
                vm.openReportDialog(null)
            },
            onDismiss = { vm.setShowExportSheet(false) },
        )
    }

    if (state.showReportDialog) {
        SurveyReportPreviewDialog(
            scope = state.reportScope,
            hasCropRegion = state.cropRegionBase != null,
            metadata = state.reportMetadata,
            reportResult = state.reportResult,
            isGenerating = state.isGeneratingReport,
            onScopeChange = { vm.setReportScope(it) },
            onSaveMetadata = { vm.updateReportMetadata(it) },
            onDownloadClick = { vm.downloadCurrentReport() },
            onWhatsAppShareClick = {
                state.reportResult?.let { rep ->
                    HybridPdfExporter.sharePdfToWhatsApp(context, rep.contentUri)
                }
            },
            onPrintClick = {
                state.reportResult?.let { rep ->
                    SurveyReportGenerator.printPdfFile(context, rep.file, rep.fileName)
                }
            },
            onDismiss = { vm.dismissReportDialog() },
        )
    }
}
