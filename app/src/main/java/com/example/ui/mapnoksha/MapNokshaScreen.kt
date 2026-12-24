package com.example.ui.mapnoksha

import com.example.ui.common.MeasureTool
import com.example.ui.common.MapWorkspaceMode
import com.example.ui.common.MeasuredPlot
import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.example.data.HybridPdfExporter
import com.example.ui.components.ExportPdfSuccessDialog
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.toBengaliDigits
import com.example.ui.common.PlotDetailBottomSheet
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import org.osmdroid.util.GeoPoint

@Composable
fun MapNokshaScreen(
    onBackToHub: () -> Unit,
    onOpenPlanning: (MeasuredPlot?) -> Unit = {},
    vm: MapNokshaViewModel = viewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val sheetBridge = remember { SheetViewportBridge() }
    var mapHandle by remember { mutableStateOf<NokshaMapHandle?>(null) }
    val useGoogleMaps = remember(context) { isGoogleMapsAvailable(context) }
    var mapViewportSizePx by remember { mutableStateOf(IntSize.Zero) }

    val gpsTracker = remember { NativeGpsTracker(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var shouldRecenterOnNextFix by remember { mutableStateOf(false) }

    val openLocationSettings = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    val onLiveReading: (LiveGpsReading) -> Unit = remember {
        { reading ->
            val gp = GeoPoint(reading.latitude, reading.longitude)
            vm.updateUserLocation(
                point = gp,
                accuracyMeters = reading.accuracyMeters,
                bearing = reading.bearing,
                providerLabel = reading.providerLabelBn,
            )
            if (shouldRecenterOnNextFix) {
                shouldRecenterOnNextFix = false
                vm.moveMapTo(gp, zoom = 18.0)
            }
        }
    }

    fun centerOnCurrentLocation() {
        vm.setLiveLocationActive(true)
        if (!gpsTracker.isLocationEnabled()) {
            vm.setGpsStatus(GpsStatus.DISABLED)
            vm.showStatusMessage("ফোনের নিজস্ব GPS/Location বন্ধ আছে। চালু করুন।")
            return
        }
        shouldRecenterOnNextFix = true
        if (state.userLocation == null) vm.setGpsStatus(GpsStatus.SEARCHING)
        state.userLocation?.let { cached -> vm.moveMapTo(cached, zoom = 18.0) }
        gpsTracker.requestImmediateFix(onLiveReading)
    }

    DisposableEffect(lifecycleOwner, state.hasLocationPermission, state.isLiveLocationActive) {
        val syncAndStart = {
            if (state.hasLocationPermission && state.isLiveLocationActive) {
                if (gpsTracker.isLocationEnabled()) {
                    if (state.userLocation == null) vm.setGpsStatus(GpsStatus.SEARCHING)
                    gpsTracker.startTracking(onLiveReading)
                } else {
                    vm.setGpsStatus(GpsStatus.DISABLED)
                }
            }
        }
        syncAndStart()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> syncAndStart()
                Lifecycle.Event.ON_PAUSE -> gpsTracker.stopTracking()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            gpsTracker.stopTracking()
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        vm.setLocationPermissionGranted(granted)
        if (granted) centerOnCurrentLocation()
        else vm.showStatusMessage("লাইভ লোকেশন দেখতে Location অনুমতি দিন।")
    }

    LaunchedEffect(Unit) {
        if (gpsTracker.hasLocationPermission()) {
            vm.setLocationPermissionGranted(true)
            vm.setLiveLocationActive(true)
            if (gpsTracker.isLocationEnabled()) {
                if (!state.isGeoReferenced && state.userLocation == null) shouldRecenterOnNextFix = true
                vm.setGpsStatus(GpsStatus.SEARCHING)
                gpsTracker.requestImmediateFix(onLiveReading)
            } else {
                vm.setGpsStatus(GpsStatus.DISABLED)
            }
        }
    }

    LaunchedEffect(state.gpsStatus, state.userLocation) {
        if (state.gpsStatus == GpsStatus.SEARCHING && state.userLocation == null) {
            kotlinx.coroutines.delay(12_000L)
            if (state.gpsStatus == GpsStatus.SEARCHING && state.userLocation == null) {
                vm.showStatusMessage("খোলা আকাশের নিচে যান বা Wi-Fi/Mobile Data চালু রেখে আবার চেষ্টা করুন।")
            }
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) vm.loadSheetFromUri(uri) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) vm.loadSheetFromUri(uri) }

    LaunchedEffect(state.errorMessage, state.statusMessage, state.gpsStatus) {
        val msg = state.errorMessage ?: state.statusMessage
        if (msg != null) {
            val isDisabledPrompt = state.gpsStatus == GpsStatus.DISABLED && msg.contains("GPS")
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = if (isDisabledPrompt) "চালু করুন" else null,
                duration = if (isDisabledPrompt) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) openLocationSettings()
            vm.clearMessages()
        }
    }

    BackHandler(enabled = state.isSearchBarExpanded) {
        focusManager.clearFocus()
        vm.toggleSearchBarExpanded(false)
    }
    BackHandler(enabled = !state.isSearchBarExpanded && state.workspaceMode == MapWorkspaceMode.OVERLAY && state.showAdjustPanel) {
        vm.closeAdjustPanel()
    }
    BackHandler(enabled = !state.isSearchBarExpanded && state.workspaceMode == MapWorkspaceMode.MEASURE && state.showOpacityPopup) {
        vm.toggleOpacityPopup()
    }
    BackHandler(enabled = !state.isSearchBarExpanded && state.workspaceMode == MapWorkspaceMode.MEASURE && !state.showOpacityPopup) {
        vm.setWorkspaceMode(MapWorkspaceMode.OVERLAY)
    }
    BackHandler(enabled = !state.isSearchBarExpanded && state.workspaceMode == MapWorkspaceMode.OVERLAY && !state.showAdjustPanel && state.isFullScreenControls) {
        vm.toggleFullScreenControls()
    }
    BackHandler(enabled = !state.isSearchBarExpanded && state.workspaceMode == MapWorkspaceMode.OVERLAY && !state.showAdjustPanel && !state.isFullScreenControls, onBack = onBackToHub)

    val isMeasureMode = state.workspaceMode == MapWorkspaceMode.MEASURE
    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val requestLocPermissions = {
        locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    Scaffold(
        containerColor = PureWhite,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            MapNokshaTopHeader(
                state = state,
                isMeasureMode = isMeasureMode,
                vm = vm,
                onBackToHub = onBackToHub,
                onOpenPlanning = onOpenPlanning,
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .onSizeChanged { mapViewportSizePx = it },
            ) {
                if (!isMeasureMode && state.step == MapNokshaStep.SHEET) {
                    val bmp = state.displayBitmap
                    if (bmp != null) {
                        MapNokshaSheetCanvas(
                            bitmap = bmp,
                            points = state.sheetPoints,
                            pinColorArgb = state.sheetInkStyle.argb,
                            camera = state.sheetCamera,
                            hasInitialCamera = state.sheetHasInitialCamera,
                            bridge = sheetBridge,
                            onCameraChanged = vm::updateSheetCamera,
                            paperBackingColor = if (state.sheetInkStyle == NokshaInkStyle.YELLOW) {
                                android.graphics.Color.parseColor("#1D283A")
                            } else {
                                android.graphics.Color.WHITE
                            },
                            hdTile = state.sheetHdTile,
                            onRequestHdTile = vm::requestSheetHdTile,
                            modifier = Modifier.fillMaxSize(),
                        )
                        state.sheetHdTile?.let { tile ->
                            Surface(
                                color = Color(0xD90A2447),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 14.dp),
                            ) {
                                Text(
                                    text = "HD • ${toBengaliDigits(tile.effectiveDpi)} DPI",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                                    color = Color(0xFF8CCBFF),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (state.sheetFileName.isNotBlank() && !state.isFullScreenControls) {
                            Surface(
                                color = PureWhite.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(10.dp),
                                shadowElevation = 3.dp,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 12.dp, top = 12.dp, end = 68.dp)
                                    .widthIn(max = 260.dp)
                                    .testTag("sheet_filename_badge"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = state.sheetFileName,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp),
                                        color = BodyInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    } else {
                        EmptySheetPlaceholder(
                            onPickClick = { vm.setShowSourceDialog(true) },
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        )
                    }
                } else {
                    if (useGoogleMaps) {
                        MapNokshaGoogleMapView(
                            state = state,
                            onMapHandleReady = { mapHandle = it },
                            onTapGeoPoint = vm::onMapTappedInMeasureMode,
                            onPlotVertexDragged = vm::onPlotVertexDragged,
                            onTapeVertexDragged = vm::onTapeVertexDragged,
                            onDragFinished = vm::onVertexDragFinished,
                            onRequestHdTile = vm::requestMapHdTile,
                            onViewportChanged = vm::updateCrosshairViewport,
                            modifier = Modifier.fillMaxSize().testTag("google_map_canvas"),
                        )
                    } else {
                        MapNokshaOsmMapView(
                            state = state,
                            onMapHandleReady = { mapHandle = it },
                            onTapGeoPoint = vm::onMapTappedInMeasureMode,
                            onPlotVertexDragged = vm::onPlotVertexDragged,
                            onTapeVertexDragged = vm::onTapeVertexDragged,
                            onDragFinished = vm::onVertexDragFinished,
                            onRequestHdTile = vm::requestMapHdTile,
                            onViewportChanged = vm::updateCrosshairViewport,
                            modifier = Modifier.fillMaxSize().testTag("osm_map_canvas"),
                        )
                    }

                    if (isMeasureMode) {
                        MeasureTopFloatingBar(
                            state = state,
                            onSelectTool = vm::setMeasureTool,
                            onSelectUnit = vm::setDistanceUnit,
                            onUndo = vm::undoMeasure,
                            onRedo = vm::redoMeasure,
                            onToggleOpacityPopup = vm::toggleOpacityPopup,
                            onBlendRatioChanged = vm::updateMapBlendRatio,
                            onOpenExport = { vm.setShowExportSheet(true) },
                            modifier = Modifier.align(Alignment.TopStart),
                        )
                        MeasureBottomSummaryCard(
                            state = state,
                            onSelectPlot = vm::selectPlot,
                            onAddPlot = vm::addNewPlot,
                            onClearActive = vm::clearActivePlot,
                            onCycleAreaUnit = vm::cycleAreaUnit,
                            onUndo = vm::undoMeasure,
                            onToggleTriangulation = vm::toggleTriangulation,
                            onOpenDetails = { vm.setShowPlotDetailSheet(true) },
                            onOpenPlanning = { onOpenPlanning(state.activePlot.takeIf { it.points.size >= 3 }) },
                            onRenameActivePlot = vm::requestRenamePlot,
                            onSwitchToPlotArea = { vm.setMeasureTool(MeasureTool.PLOT_AREA) },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    } else if (!state.isFullScreenControls) {
                        MapTopSearchOverlay(
                            state = state,
                            focusManager = focusManager,
                            vm = vm,
                            onCenterOnCurrentLocation = ::centerOnCurrentLocation,
                            onRequestLocationPermission = requestLocPermissions,
                            modifier = Modifier.align(Alignment.TopStart),
                        )
                        if (!state.showAdjustPanel) {
                            MapScaleBarAndCoords(
                                centerPoint = state.crosshairGeoPoint,
                                zoomLevel = state.currentZoomLevel,
                                showCoordinates = state.showCrosshair,
                                metersPerPx = state.currentMetersPerPx,
                                onCopyCoordinates = { coord ->
                                    clipboardManager.setText(AnnotatedString(coord))
                                    vm.showStatusMessage("স্থানাঙ্ক কপি হয়েছে: $coord")
                                },
                                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 68.dp),
                            )
                        }
                    }
                }

                if (!isMeasureMode && state.showCrosshair && (state.step == MapNokshaStep.MAP || state.hasSheet)) {
                    SurveyCrosshairReticle(modifier = Modifier.fillMaxSize())
                }

                MapRightFloatingControls(
                    state = state,
                    isMeasureMode = isMeasureMode,
                    mapHandle = mapHandle,
                    sheetBridge = sheetBridge,
                    vm = vm,
                    onCenterOnCurrentLocation = ::centerOnCurrentLocation,
                    onRequestLocationPermission = requestLocPermissions,
                    onOpenLocationSettings = { openLocationSettings(); Unit },
                    onOpenPlanning = onOpenPlanning,
                    modifier = Modifier.align(Alignment.TopEnd),
                )

                if (!isMeasureMode && state.hasSheet && !isKeyboardOpen) {
                    if (state.step == MapNokshaStep.SHEET && !state.isFullScreenControls) {
                        val count = state.sheetPoints.size
                        val req = state.requiredPoints
                        FloatingPinCta(
                            label = if (count < req) "নকশায় পয়েন্ট ${toBengaliDigits(count + 1)} বসান" else "ম্যাপ ট্যাবে যান →",
                            icon = if (count < req) Icons.Filled.AddCircleOutline else Icons.Filled.CheckCircle,
                            color = if (count < req) {
                                if (state.sheetInkStyle == NokshaInkStyle.YELLOW) Color(0xFFC58200)
                                else state.sheetInkStyle.composeColor
                            } else MapGreen,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (count < req) vm.pinSheetPoint(sheetBridge.centerImagePoint())
                                else vm.selectStep(MapNokshaStep.MAP)
                            },
                            testTag = "sheet_pin_cta",
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                        )
                    } else if (state.step == MapNokshaStep.MAP) {
                        val count = state.mapPoints.size
                        val req = state.requiredPoints
                        if (count < req && !state.isFullScreenControls) {
                            FloatingPinCta(
                                label = "ম্যাপে পয়েন্ট ${toBengaliDigits(count + 1)} বসান",
                                icon = Icons.Filled.AddCircleOutline,
                                color = SurveyNavy,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val gp = mapHandle?.mapCenterGeoPoint ?: state.mapCameraTarget
                                    vm.pinMapPoint(gp)
                                },
                                testTag = "map_pin_cta",
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                            )
                        } else if (count >= req && state.isGeoReferenced) {
                            if (state.showAdjustPanel) {
                                OverlayAdjustPanel(
                                    adjustment = state.overlayAdjustment,
                                    isLocked = state.isActiveLayerLocked,
                                    canUndo = state.canUndoAdjust,
                                    onNudge = { rightM, upM ->
                                        vm.nudgeOverlay(
                                            screenRightMeters = rightM,
                                            screenUpMeters = upM,
                                            mapOrientationDeg = mapHandle?.mapOrientationDeg ?: 0f,
                                        )
                                    },
                                    onCycleStep = vm::cycleNudgeStep,
                                    onRotateDelta = vm::adjustOverlayRotation,
                                    onRotateSet = vm::setOverlayRotation,
                                    onScaleDelta = vm::adjustOverlayScale,
                                    onScaleSet = vm::setOverlayScale,
                                    onCaptureUndo = vm::captureAdjustUndo,
                                    onUndo = vm::undoOverlayAdjustment,
                                    onToggleLock = vm::toggleActiveLayerLock,
                                    onReset = vm::resetOverlayAdjustment,
                                    onClose = vm::closeAdjustPanel,
                                    containerWidthPx = mapViewportSizePx.width,
                                    containerHeightPx = mapViewportSizePx.height,
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                )
                            } else if (!state.isFullScreenControls || !state.isAdjustButtonHidden) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 14.dp, start = 12.dp, end = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (!state.isFullScreenControls) {
                                        Surface(
                                            color = MapGreen,
                                            shape = RoundedCornerShape(50),
                                            shadowElevation = 5.dp,
                                            modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable(onClick = vm::toggleOverlayVisibility).testTag("map_overlay_status_pill"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(if (state.isOverlayVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, contentDescription = "ওভারলে দেখান/লুকান", tint = PureWhite, modifier = Modifier.size(18.dp))
                                                Text(if (state.isOverlayVisible) "নকশা চালু ✓" else "নকশা দেখান", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp), color = PureWhite, maxLines = 1)
                                            }
                                        }
                                    }
                                    if (!state.isAdjustButtonHidden) {
                                        Surface(
                                            color = SurveyNavy,
                                            shape = RoundedCornerShape(50),
                                            shadowElevation = 5.dp,
                                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.65f)),
                                            modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable(onClick = vm::toggleAdjustPanel).testTag("map_overlay_adjust_pill"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(Icons.Filled.OpenWith, contentDescription = "নকশা এডজাস্ট করুন", tint = PureWhite, modifier = Modifier.size(18.dp))
                                                Text("এডজাস্ট", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp), color = PureWhite, maxLines = 1)
                                            }
                                        }
                                        Surface(
                                            color = SurveyNavy.copy(alpha = 0.88f),
                                            shape = CircleShape,
                                            shadowElevation = 4.dp,
                                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.6f)),
                                            modifier = Modifier.minimumInteractiveComponentSize().clip(CircleShape).clickable(onClick = vm::toggleAdjustButtonHidden).testTag("map_hide_adjust_button"),
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                                Icon(Icons.Filled.VisibilityOff, contentDescription = "এডজাস্ট বাটন লুকান", tint = PureWhite, modifier = Modifier.size(17.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.isLoading || state.isExportingPdf) {
                    if (state.isExportingPdf) {
                        BackHandler(enabled = true) { /* Block back while generating PDF */ }
                    }
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), shadowElevation = 6.dp) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(color = SurveyNavy, strokeWidth = 2.6.dp, modifier = Modifier.size(22.dp))
                                Text(
                                    if (state.isExportingPdf) "উচ্চ রেজুলেশন PDF তৈরি হচ্ছে..." else "নকশা প্রস্তুত হচ্ছে...",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = SurveyNavy,
                                )
                            }
                        }
                    }
                }
            }

            MapOverlayBottomControls(
                state = state,
                visible = !isMeasureMode && !state.isFullScreenControls,
                isKeyboardOpen = isKeyboardOpen,
                vm = vm,
            )
        }
    }

    if (state.showLayerSheet) {
        MapLayerBottomSheet(
            selectedLayer = state.mapLayerType,
            onSelectLayer = vm::setMapLayerType,
            onDismiss = { vm.setShowLayerSheet(false) },
        )
    }
    if (state.showSourceDialog) {
        PickSheetSourceDialog(
            selectedScale = state.pendingSheetScale,
            onSelectScale = vm::setPendingSheetScale,
            onPickPdf = {
                vm.setShowSourceDialog(show = false, cancelAdding = false)
                pdfPickerLauncher.launch(arrayOf("application/pdf"))
            },
            onPickImage = {
                vm.setShowSourceDialog(show = false, cancelAdding = false)
                imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onDismiss = { vm.setShowSourceDialog(show = false, cancelAdding = true) },
        )
    }
    if (state.showScaleDialog) {
        SingleMapScaleDialog(
            currentScale = state.activeSheetScale,
            onSave = vm::setActiveSheetScale,
            onDismiss = { vm.setShowScaleDialog(false) },
        )
    }
    if (state.showHelpSheet) {
        MapNokshaHelpSheet(onDismiss = { vm.setShowHelpSheet(false) })
    }
    if (state.showHistorySheet) {
        MapNokshaHistorySheet(
            entries = state.historyEntries,
            onRestore = vm::restoreFromHistory,
            onDelete = vm::deleteHistoryEntry,
            onDismiss = { vm.setShowHistorySheet(false) },
        )
    }
    if (state.showExportSheet) {
        MapNokshaExportSheet(
            pdfExportScope = state.pdfExportScope,
            onSelectPdfScope = vm::setPdfExportScope,
            onExportKml = {
                vm.setShowExportSheet(false)
                val hasContent = state.effectiveMapPoints.isNotEmpty() ||
                    state.plots.any { it.points.size >= 3 } ||
                    state.tapePoints.size >= 2
                if (!hasContent) {
                    vm.showStatusMessage("KML এক্সপোর্ট করার আগে অন্তত একটি পয়েন্ট বসান বা দাগ পরিমাপ করুন")
                } else {
                    runCatching {
                        KmlKmzExporter.exportAndShareKml(
                            context = context,
                            title = state.sheetFileName.ifBlank { "mouza_map" },
                            mapPoints = state.effectiveMapPoints,
                            plots = state.plots,
                            tapePoints = state.tapePoints,
                            distanceUnit = state.distanceUnit,
                        )
                    }.onFailure { err ->
                        vm.showStatusMessage("KML এক্সপোর্ট করা যায়নি: ${err.message ?: ""}")
                    }
                }
            },
            onExportKmz = vm::exportKmzInBackground,
            onExportPdf = { vm.exportPdfInBackground(state.pdfExportScope) },
            onShareText = {
                vm.setShowExportSheet(false)
                val hasContent = state.effectiveMapPoints.isNotEmpty() ||
                    state.plots.any { it.points.size >= 3 } ||
                    state.tapePoints.size >= 2
                if (!hasContent) {
                    vm.showStatusMessage("শেয়ার করার আগে অন্তত একটি পয়েন্ট বসান বা দাগ পরিমাপ করুন")
                } else {
                    runCatching {
                        KmlKmzExporter.shareSummaryText(
                            context = context,
                            title = state.sheetFileName.ifBlank { "মৌজা নকশা" },
                            mapPoints = state.effectiveMapPoints,
                            plots = state.plots,
                            tapePoints = state.tapePoints,
                            distanceUnit = state.distanceUnit,
                        )
                    }.onFailure { err ->
                        vm.showStatusMessage("রিপোর্ট শেয়ার করা যায়নি: ${err.message ?: ""}")
                    }
                }
            },
            onDismiss = { vm.setShowExportSheet(false) },
        )
    }
    state.lastPdfExport?.let { pdfExport ->
        ExportPdfSuccessDialog(
            result = pdfExport,
            onDismiss = vm::dismissPdfExportDialog,
            onShareWhatsApp = {
                runCatching { HybridPdfExporter.sharePdfToWhatsApp(context, pdfExport.shareUri) }
                    .onFailure { err -> vm.showStatusMessage("WhatsApp-এ শেয়ার করা যায়নি: ${err.message ?: ""}") }
            },
            onShareOther = {
                runCatching { HybridPdfExporter.sharePdfGeneric(context, pdfExport.shareUri) }
                    .onFailure { err -> vm.showStatusMessage("PDF শেয়ার করা যায়নি: ${err.message ?: ""}") }
            },
        )
    }
    if (state.showExtraSheetsSheet) {
        ExtraSheetsBottomSheet(
            activeSheetName = state.sheetFileName,
            activeLayerTag = state.activeLayerTag,
            activeInkStyle = state.sheetInkStyle,
            activeOpacity = state.sheetOpacity,
            activeVisible = state.isOverlayVisible,
            activeLocked = state.isActiveLayerLocked,
            activeSheetScale = state.activeSheetScale,
            extraSheets = state.extraSheets,
            onActiveOpacityChange = { vm.updateMapBlendRatio(1f - it) },
            onOpacityChangeFinished = vm::persistHistoryNow,
            onActiveToggleVisible = vm::toggleOverlayVisibility,
            onActiveToggleLock = vm::toggleActiveLayerLock,
            onActiveSetTag = vm::setActiveLayerTag,
            onToggleVisibility = vm::toggleExtraSheetVisibility,
            onUpdateOpacity = vm::updateExtraSheetOpacity,
            onToggleLock = vm::toggleExtraSheetLock,
            onSetTag = vm::setExtraSheetTag,
            onMoveOrder = vm::moveExtraSheet,
            onActivate = vm::activateExtraSheet,
            onRemove = vm::removeExtraSheet,
            onAddAnother = vm::requestAddExtraSheet,
            onDismiss = { vm.setShowExtraSheetsSheet(false) },
        )
    }
    state.renamePlotIndex?.let { plotIdx ->
        val currentLabel = state.plots.getOrNull(plotIdx)?.label.orEmpty()
        TextRenameDialog(
            title = "দাগের নাম / নম্বর দিন",
            hint = "যেমন: দাগ ২৪৫",
            initialValue = currentLabel,
            onConfirm = { newLabel -> vm.confirmRenamePlot(plotIdx, newLabel) },
            onDismiss = vm::dismissRenamePlot,
        )
    }
    if (state.showPlotDetailSheet && state.activePlot.points.size >= 3) {
        PlotDetailBottomSheet(
            plot = state.activePlot,
            distanceUnit = state.distanceUnit,
            onOpenPlanning = {
                vm.setShowPlotDetailSheet(false)
                onOpenPlanning(state.activePlot)
            },
            onDismiss = { vm.setShowPlotDetailSheet(false) },
        )
    }
}
