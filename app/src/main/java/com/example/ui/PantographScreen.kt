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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.HybridPdfExporter
import com.example.data.ReportViewScope
import com.example.data.SurveyReportGenerator
import com.example.ui.components.OriginalExportCenterSheet
import com.example.ui.components.SurveyReportPreviewDialog
import com.example.model.AppStep
import com.example.model.TransformMode
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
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
import com.example.ui.components.MeasureToolPanel
import com.example.ui.components.TopControlsHeader
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
fun PantographScreen(
    vm: PantographViewModel = viewModel(),
    onBackToHub: (() -> Unit)? = null,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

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
        Column(modifier = Modifier.fillMaxSize()) {
            // Solid opaque header strictly above canvas
            TopControlsHeader(
                mode = state.mode,
                step = state.step,
                map1 = state.map1,
                map2 = state.map2,
                isFullScreen = state.isFullScreenCanvas,
                onToggleFullScreen = { vm.toggleFullScreenCanvas() },
                onBackClick = {
                    when (state.step) {
                        AppStep.PANTOGRAPH -> vm.selectStep(AppStep.MAP_2)
                        AppStep.MAP_2 -> vm.selectStep(AppStep.MAP_1)
                        AppStep.MAP_1 -> onBackToHub?.invoke() ?: vm.fitCurrentView()
                    }
                },
                onHistoryClick = { vm.setShowHistory(true) },
                onHelpClick = { vm.setShowHelp(true) },
                onResetClick = { vm.resetCurrentPins() },
                onModeSelect = { vm.selectMode(it) },
                onSwapClick = { vm.swapMaps() },
                onAutoPantographClick = { vm.runAutoPantograph() },
                onScaleClick = { vm.setShowScaleDialog(true) },
                onStepSelect = { vm.selectStep(it) },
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
                    mode = state.mode,
                    map1 = state.map1,
                    map2 = state.map2,
                    extraLayers = state.extraLayers,
                    camera = activeCamera,
                    highResTile = state.highResTile,
                    secondaryHighResTile = state.secondaryHighResTile,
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

                // Empty state card when Map 1 or Map 2 is not yet chosen
                val showEmptyCard = !state.isLoading && (
                    (state.step == AppStep.MAP_1 && !state.map1.isLoaded) ||
                        (state.step == AppStep.MAP_2 && !state.map2.isLoaded)
                    )
                if (showEmptyCard) {
                    val emptySlot = if (state.step == AppStep.MAP_1) 1 else 2
                    Surface(
                        color = PureWhite,
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 4.dp,
                        border = BorderStroke(1.dp, InfoBannerBorder),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                color = InfoBannerBg,
                                shape = CircleShape,
                                modifier = Modifier.size(56.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.UploadFile,
                                        contentDescription = null,
                                        tint = SurveyNavy,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                            Text(
                                text = "নকশা ${toBengaliDigits(emptySlot)} নির্বাচন করুন",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = SurveyNavy,
                            )
                            Text(
                                text = if (emptySlot == 1) {
                                    "শুরু করতে আপনার ১ম মৌজা নকশা (PDF বা পরিষ্কার ছবি) আপলোড করুন।"
                                } else {
                                    "তুলনা করার জন্য ২য় মৌজা নকশা (PDF বা পরিষ্কার ছবি) আপলোড করুন।"
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = MutedText,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { vm.openAddMapDialog(slotNumber = emptySlot) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("empty_map${emptySlot}_pick_button"),
                                ) {
                                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("PDF / ছবি নিন")
                                }
                            }
                        }
                    }
                }

                // Dark floating crop instruction bar (matching reference screenshot)
                if (state.step == AppStep.PANTOGRAPH && state.cropModeEnabled) {
                    Surface(
                        color = Color(0xF00A2447),
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = 6.dp,
                        border = BorderStroke(1.2.dp, Color(0xFFF5A623)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 12.dp, top = 12.dp, end = 70.dp)
                            .testTag("crop_instruction_bar"),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Crop,
                                contentDescription = null,
                                tint = Color(0xFFF5A623),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "হলুদ বক্সটি টেনে নির্দিষ্ট দাগের ওপর রাখুন ও সাইজ ঠিক করুন",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = PureWhite,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                color = Color(0xFFF5A623),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { vm.bringCropBoxHere() }
                                    .testTag("crop_bring_here_button"),
                            ) {
                                Text(
                                    text = "এখানে আনুন",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                    ),
                                    color = Color(0xFF0A2447),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    maxLines = 1,
                                )
                            }
                            androidx.compose.material3.IconButton(
                                onClick = { vm.clearCropRegion() },
                                modifier = Modifier.testTag("crop_close_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "এলাকা নির্বাচন বন্ধ করুন",
                                    tint = PureWhite,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                // Floating top-left active map badge matching reference screenshot
                val badgeLayer = if (state.step == AppStep.MAP_2) state.map2 else state.map1
                if ((badgeLayer.isLoaded || state.step == AppStep.PANTOGRAPH) && !(state.step == AppStep.PANTOGRAPH && state.cropModeEnabled)) {
                    Surface(
                        color = PureWhite.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(50),
                        shadowElevation = 3.dp,
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 14.dp, top = 12.dp)
                            .padding(end = 74.dp)
                            .clickable {
                                if (state.step != AppStep.PANTOGRAPH) {
                                    vm.openAddMapDialog(badgeLayer.slotNumber)
                                } else if (state.qualityReport != null) {
                                    vm.setShowQualityReportDialog(true)
                                }
                            }
                            .testTag("active_map_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            if (state.step == AppStep.PANTOGRAPH) {
                                val metrics = state.alignmentMetrics
                                val qReport = state.qualityReport
                                if (state.autoMatchSummary == null && state.map2.isLoaded) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(state.map1.colorOption.composeColor)
                                    )
                                    Text(
                                        text = "+",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MutedText,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(state.map2.colorOption.composeColor)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Layers,
                                        contentDescription = null,
                                        tint = SurveyNavy,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                                val label = when {
                                    state.autoMatchSummary != null -> state.autoMatchSummary!!
                                    metrics != null -> "স্কেল: ${toBengaliDigits("%.2f".format(metrics.scaleRatio))}x"
                                    else -> "প্যান্টাগ্রাফ ওভারলে"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = SurveyNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (qReport != null) {
                                    val hasOutliers = qReport.outlierIndices.isNotEmpty()
                                    val rmseBg = when {
                                        hasOutliers || qReport.rmsePx > 6f -> Color(0xFFFFEFEF)
                                        qReport.rmsePx <= 2f -> Color(0xFFE9F7EF)
                                        else -> Color(0xFFFFF6E5)
                                    }
                                    val rmseTint = when {
                                        hasOutliers || qReport.rmsePx > 6f -> MapRed
                                        qReport.rmsePx <= 2f -> MapGreen
                                        else -> Color(0xFF9A5B00)
                                    }
                                    Surface(
                                        color = rmseBg,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, rmseTint.copy(alpha = 0.35f)),
                                    ) {
                                        Text(
                                            text = when {
                                                hasOutliers -> "${toBengaliDigits(qReport.outlierIndices.size)} ভুল • ${toBengaliDigits("%.1f".format(qReport.rmsePx))}px"
                                                qReport.isTpsActive -> "TPS • ${toBengaliDigits("%.1f".format(qReport.rmsePx))}px"
                                                else -> "RMSE ${toBengaliDigits("%.1f".format(qReport.rmsePx))}px"
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = rmseTint,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                val hdDpi = maxOf(
                                    state.highResTile?.effectiveDpi ?: 0,
                                    state.secondaryHighResTile?.effectiveDpi ?: 0,
                                )
                                if (hdDpi > 0) {
                                    Surface(
                                        color = SurveyNavy,
                                        shape = RoundedCornerShape(50),
                                    ) {
                                        Text(
                                            text = "${toBengaliDigits(hdDpi)} DPI",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = PureWhite,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(badgeLayer.colorOption.composeColor)
                                )
                                Text(
                                    text = "নকশা ${toBengaliDigits(badgeLayer.slotNumber)} (${badgeLayer.colorOption.labelBn})",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = badgeLayer.colorOption.composeColor,
                                    maxLines = 1,
                                )
                                val badgeScale = badgeLayer.scaleInchesPerMile
                                if (badgeScale != null && badgeScale > 0f) {
                                    Surface(
                                        color = InfoBannerBg,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, InfoBannerBorder),
                                    ) {
                                        Text(
                                            text = formatMouzaScaleShort(badgeScale),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = SurveyNavy,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                val tile = state.highResTile
                                if (tile != null && tile.slotNumber == badgeLayer.slotNumber) {
                                    Surface(
                                        color = SurveyNavy,
                                        shape = RoundedCornerShape(50),
                                    ) {
                                        Text(
                                            text = "${toBengaliDigits(tile.effectiveDpi)} DPI",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = PureWhite,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                } else {
                                    Text(
                                        text = badgeLayer.fileName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating right-side zoom/fit/undo stack matching reference screenshot
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 12.dp, top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (state.step != AppStep.PANTOGRAPH && activeLayer.points.isNotEmpty()) {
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

                // Floating crimson primary action pill at bottom center of canvas
                val showPrimaryCta = !state.measureModeEnabled && when (state.step) {
                    AppStep.MAP_1 -> state.map1.isLoaded
                    AppStep.MAP_2 -> state.map2.isLoaded
                    AppStep.PANTOGRAPH -> state.map1.isLoaded && !state.showFineTuneSheet
                }
                val fullScreenBottomInset = if (state.isFullScreenCanvas) Modifier.navigationBarsPadding() else Modifier
                if (showPrimaryCta && !state.isLoading) {
                    if (state.step == AppStep.PANTOGRAPH && state.cropModeEnabled) {
                        Surface(
                            color = SurveyNavy,
                            shape = RoundedCornerShape(50),
                            shadowElevation = 7.dp,
                            border = BorderStroke(1.5.dp, Color(0xFFF5A623)),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .then(fullScreenBottomInset)
                                .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { vm.openReportDialog(ReportViewScope.CROPPED) }
                                .testTag("crop_create_report_cta"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PictureAsPdf,
                                    contentDescription = "চিহ্নিত অংশের A4 রিপোর্ট",
                                    tint = Color(0xFFF5A623),
                                    modifier = Modifier.size(19.dp),
                                )
                                Text(
                                    text = "এই চিহ্নিত অংশের রিপোর্ট তৈরি করুন",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                    ),
                                    color = PureWhite,
                                    maxLines = 1,
                                )
                            }
                        }
                    } else if (state.step == AppStep.PANTOGRAPH) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .then(fullScreenBottomInset)
                                .padding(bottom = 18.dp, start = 14.dp, end = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = SurveyNavy,
                                shape = RoundedCornerShape(50),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { vm.exportPng() }
                                    .testTag("export_png_cta"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Save,
                                        contentDescription = "PNG ছবি সেভ",
                                        tint = PureWhite,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Text(
                                        text = "PNG সেভ",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                        ),
                                        color = PureWhite,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Surface(
                                color = MapGreen,
                                shape = RoundedCornerShape(50),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { vm.setShowExportSheet(true) }
                                    .testTag("export_pdf_share_cta"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PictureAsPdf,
                                        contentDescription = "হাইব্রিড PDF শেয়ার",
                                        tint = PureWhite,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Text(
                                        text = "PDF শেয়ার",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                        ),
                                        color = PureWhite,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    } else {
                        val minPts = state.mode.pointCount
                        val maxPts = state.mode.maxPoints
                        val currentCount = activeLayer.points.size
                        val isMultiOptionalNext =
                            state.mode == TransformMode.MULTI_POINT &&
                                currentCount >= minPts &&
                                currentCount < maxPts
                        val (ctaLabel, ctaColor, ctaIcon) = if (currentCount < maxPts) {
                            Triple(
                                "ক্রসে পয়েন্ট ${toBengaliDigits(currentCount + 1)} বসান",
                                activeLayer.colorOption.composeColor,
                                Icons.Filled.AddCircleOutline,
                            )
                        } else {
                            val nextLabel = if (state.step == AppStep.MAP_1) "নকশা ২-এ যান" else "প্যান্টাগ্রাফ দেখুন"
                            Triple(nextLabel, MapGreen, Icons.Filled.CheckCircle)
                        }

                        if (isMultiOptionalNext) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .then(fullScreenBottomInset)
                                    .padding(bottom = 18.dp, start = 12.dp, end = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = ctaColor,
                                    shape = RoundedCornerShape(50),
                                    shadowElevation = 6.dp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.pinCurrentCrosshairPoint()
                                        }
                                        .testTag("pin_point_cta"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = ctaIcon,
                                            contentDescription = null,
                                            tint = PureWhite,
                                            modifier = Modifier.size(19.dp),
                                        )
                                        Text(
                                            text = "পয়েন্ট ${toBengaliDigits(currentCount + 1)} বসান",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                            ),
                                            color = PureWhite,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Surface(
                                    color = MapGreen,
                                    shape = RoundedCornerShape(50),
                                    shadowElevation = 6.dp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            val nextStep = if (state.step == AppStep.MAP_1) AppStep.MAP_2 else AppStep.PANTOGRAPH
                                            vm.selectStep(nextStep)
                                        }
                                        .testTag("multi_point_next_cta"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = PureWhite,
                                            modifier = Modifier.size(19.dp),
                                        )
                                        Text(
                                            text = "পরবর্তী →",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.5.sp,
                                            ),
                                            color = PureWhite,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(
                                color = ctaColor,
                                shape = RoundedCornerShape(50),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .then(fullScreenBottomInset)
                                    .padding(bottom = 18.dp)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        vm.pinCurrentCrosshairPoint()
                                    }
                                    .testTag("pin_point_cta"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = ctaIcon,
                                        contentDescription = null,
                                        tint = PureWhite,
                                        modifier = Modifier.size(21.dp),
                                    )
                                    Text(
                                        text = ctaLabel,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.5.sp,
                                        ),
                                        color = PureWhite,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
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
                        state.inkSettings.boldStroke ||
                        state.inkSettings.showPlotHighlight
                    val fineTuneActive = state.showFineTuneSheet || !state.fineTune.isIdentity
                    BottomToolBar(
                        step = state.step,
                        mode = state.mode,
                        layers = state.layers,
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

@Composable
private fun MapControlSquareButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = BodyInk,
    containerColor: Color = PureWhite,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 3.dp,
        border = if (containerColor == PureWhite) BorderStroke(1.dp, SubtleBorder) else null,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
