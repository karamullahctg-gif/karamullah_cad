package com.example.ui.mapnoksha

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.ui.planning.PlotDetailBottomSheet
import com.example.ui.theme.BodyInk
import com.example.ui.theme.CrosshairCoreRed
import com.example.ui.theme.CrosshairGold
import com.example.ui.theme.CrosshairOutline
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.InfoBannerText
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import kotlin.math.roundToInt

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
        if (state.userLocation == null) {
            vm.setGpsStatus(GpsStatus.SEARCHING)
        }
        // Instant jump to cached live dot if already present
        state.userLocation?.let { cached ->
            vm.moveMapTo(cached, zoom = 18.0)
        }
        // Fire native GPS + Network + optional Fused probe immediately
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
        if (granted) {
            centerOnCurrentLocation()
        } else {
            vm.showStatusMessage("লাইভ লোকেশন দেখতে Location অনুমতি দিন।")
        }
    }

    LaunchedEffect(Unit) {
        if (gpsTracker.hasLocationPermission()) {
            vm.setLocationPermissionGranted(true)
            vm.setLiveLocationActive(true)
            if (gpsTracker.isLocationEnabled()) {
                if (!state.isGeoReferenced && state.userLocation == null) {
                    shouldRecenterOnNextFix = true
                }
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
            if (result == SnackbarResult.ActionPerformed) {
                openLocationSettings()
            }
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

    Scaffold(
        containerColor = PureWhite,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            // 1. Survey Navy Top Header Bar (with History Badge, ⋮ Menu, and মাপুন/ওভারলে Pill)
            Surface(
                color = PureWhite,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurveyNavy)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                if (isMeasureMode) vm.setWorkspaceMode(MapWorkspaceMode.OVERLAY)
                                else onBackToHub()
                            },
                            modifier = Modifier.testTag("map_noksha_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_to_hub),
                                tint = PureWhite,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.map_noksha_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                ),
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    isMeasureMode -> "দাগ পরিমাপ • আঙুল দিয়ে কোণায় ট্যাপ করুন"
                                    state.hasSheet -> state.sheetFileName
                                    else -> stringResource(R.string.map_noksha_subtitle)
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                color = PureWhite.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // History icon with green count badge
                        Box(contentAlignment = Alignment.Center) {
                            IconButton(
                                onClick = { vm.setShowHistorySheet(true) },
                                modifier = Modifier.testTag("map_noksha_history_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = "হিস্ট্রি",
                                    tint = PureWhite,
                                )
                            }
                            if (state.historyEntries.isNotEmpty()) {
                                Surface(
                                    color = MapGreen,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = (-6).dp, y = 7.dp),
                                ) {
                                    Text(
                                        text = toBengaliDigits(state.historyEntries.size),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = PureWhite,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }

                        // Overflow ⋮ menu
                        Box {
                            IconButton(
                                onClick = { vm.setShowOverflowMenu(true) },
                                modifier = Modifier.testTag("map_noksha_overflow_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "আরও অপশন",
                                    tint = PureWhite,
                                )
                            }
                            DropdownMenu(
                                expanded = state.showOverflowMenu,
                                onDismissRequest = { vm.setShowOverflowMenu(false) },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("প্লট প্ল্যানিং স্টুডিও (সরাসরি)", color = Color(0xFFD96400), fontWeight = FontWeight.Bold) },
                                    leadingIcon = { Icon(Icons.Filled.Architecture, contentDescription = null, tint = Color(0xFFFF7A00)) },
                                    onClick = {
                                        vm.setShowOverflowMenu(false)
                                        onOpenPlanning(state.activePlot.takeIf { it.points.size >= 3 })
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("গুগল ম্যাপ / KML / KMZ এক্সপোর্ট", color = SurveyNavy, fontWeight = FontWeight.SemiBold) },
                                    leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null, tint = SurveyNavy) },
                                    onClick = { vm.setShowExportSheet(true) },
                                )
                                DropdownMenuItem(
                                    text = { Text("নতুন নকশা নিন / বদলান") },
                                    leadingIcon = { Icon(Icons.Filled.UploadFile, contentDescription = null, tint = MapGreen) },
                                    onClick = { vm.setShowSourceDialog(true) },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.isFullScreenControls) "মেনু ও এডিট চালু করুন" else "ফুল-স্ক্রিন (মেনু লুকান)") },
                                    leadingIcon = { Icon(Icons.Filled.Fullscreen, contentDescription = null) },
                                    onClick = vm::toggleFullScreenControls,
                                )
                                if (!isMeasureMode && state.isGeoReferenced) {
                                    DropdownMenuItem(
                                        text = { Text(if (state.isAdjustButtonHidden) "এডজাস্ট বাটন দেখান" else "এডজাস্ট বাটন লুকান") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (state.isAdjustButtonHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                                contentDescription = null,
                                                tint = SurveyNavy,
                                            )
                                        },
                                        onClick = vm::toggleAdjustButtonHidden,
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("ব্যবহার সহায়িকা") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null) },
                                    onClick = { vm.setShowHelpSheet(true) },
                                )
                                DropdownMenuItem(
                                    text = { Text("পয়েন্ট রিসেট") },
                                    leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                    onClick = vm::resetPins,
                                )
                            }
                        }

                        // Primary Mode Switch Pill: "মাপুন" <-> "ওভারলে"
                        Surface(
                            color = if (isMeasureMode) PureWhite else Color(0xFF106F53),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, if (isMeasureMode) SubtleBorder else Color(0xFF4BE0A8)),
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = vm::toggleWorkspaceMode)
                                .testTag("map_workspace_mode_pill"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (isMeasureMode) Icons.Filled.Layers else Icons.Filled.Straighten,
                                    contentDescription = null,
                                    tint = if (isMeasureMode) SurveyNavy else PureWhite,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (isMeasureMode) "ওভারলে" else "মাপুন",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                    ),
                                    color = if (isMeasureMode) SurveyNavy else PureWhite,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    // Overlay Mode Collapsible Header Controls
                    AnimatedVisibility(
                        visible = !isMeasureMode && !state.isFullScreenControls,
                        enter = expandVertically(),
                        exit = shrinkVertically(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Row 1: 2-Point / 4-Point Toggle + "নকশা নিন"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    color = SegmentedTrackBg,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        MapNokshaMode.entries.forEach { mode ->
                                            val selected = state.mode == mode
                                            val bg by animateColorAsState(
                                                targetValue = if (selected) PureWhite else Color.Transparent,
                                                animationSpec = tween(150),
                                                label = "map_mode_bg",
                                            )
                                            Surface(
                                                color = bg,
                                                shape = RoundedCornerShape(11.dp),
                                                shadowElevation = if (selected) 1.5.dp else 0.dp,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .clickable { vm.selectMode(mode) }
                                                    .testTag("map_mode_${mode.name.lowercase()}"),
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp, vertical = 8.dp)) {
                                                    Text(
                                                        text = mode.labelBn,
                                                        style = MaterialTheme.typography.labelLarge.copy(
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                            fontSize = 11.5.sp,
                                                        ),
                                                        color = if (selected) SurveyNavy else MutedText,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Surface(
                                    color = PureWhite,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, SubtleBorder),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { vm.setShowSourceDialog(true) }
                                        .testTag("map_noksha_pick_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = if (state.hasSheet) "বদলান" else "নকশা নিন",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                                            color = SurveyNavy,
                                        )
                                    }
                                }
                            }

                            // Row 2: Guidance Banner with right-side ০/৪ counter pill
                            Surface(
                                color = InfoBannerBg,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, InfoBannerBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Filled.UploadFile, contentDescription = null, tint = InfoBannerText, modifier = Modifier.size(17.dp))
                                    Text(
                                        text = buildMapGuidanceText(state),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 16.5.sp, fontWeight = FontWeight.Medium),
                                        color = InfoBannerText,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val activeCount = if (state.step == MapNokshaStep.SHEET) state.sheetPoints.size else state.mapPoints.size
                                    Surface(
                                        color = PureWhite,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, InfoBannerBorder),
                                    ) {
                                        Text(
                                            text = "${toBengaliDigits(activeCount)}/${toBengaliDigits(state.requiredPoints)}",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.5.sp,
                                            ),
                                            color = if (activeCount >= state.requiredPoints) MapGreen else InfoBannerText,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }

                            // Row 3: ① নকশা শিট | ② স্যাটেলাইট ম্যাপ
                            Surface(color = SegmentedTrackBg, shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val sheetBadge = "${toBengaliDigits(state.sheetPoints.size)}/${toBengaliDigits(state.requiredPoints)}"
                                    val mapBadge = "${toBengaliDigits(state.mapPoints.size)}/${toBengaliDigits(state.requiredPoints)}"
                                    MapStepTab(
                                        selected = state.step == MapNokshaStep.SHEET,
                                        icon = Icons.Filled.Architecture,
                                        label = "① নকশা শিট ($sheetBadge)",
                                        onClick = { vm.selectStep(MapNokshaStep.SHEET) },
                                        testTag = "map_tab_sheet",
                                        modifier = Modifier.weight(1f),
                                    )
                                    MapStepTab(
                                        selected = state.step == MapNokshaStep.MAP,
                                        icon = Icons.Filled.SatelliteAlt,
                                        label = "② স্যাটেলাইট ম্যাপ ($mapBadge)",
                                        onClick = { vm.selectStep(MapNokshaStep.MAP) },
                                        testTag = "map_tab_map",
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(SubtleBorder))
                }
            }

            // 2. Main Interactive Viewport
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
                        // Subtle HD vector DPI pill (bottom-left of sheet viewport)
                        state.sheetHdTile?.let { tile ->
                            Surface(
                                color = Color(0xD90A2447),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 12.dp, bottom = 14.dp),
                            ) {
                                Text(
                                    text = "HD • ${toBengaliDigits(tile.effectiveDpi)} DPI",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                    ),
                                    color = Color(0xFF8CCBFF),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }
                        // Top-left PDF / Image filename badge matching screenshot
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
                                    Icon(
                                        imageVector = Icons.Filled.PictureAsPdf,
                                        contentDescription = null,
                                        tint = SurveyNavy,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = state.sheetFileName,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp,
                                        ),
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
                    // Live Free Keyless Satellite / Hybrid / OSM Map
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
                        // Sleek dark Measure Mode Floating Top Bars (screenshots 1, 2, 3)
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

                        // Sleek dark Measure Mode Bottom Summary Card
                        MeasureBottomSummaryCard(
                            state = state,
                            onSelectPlot = vm::selectPlot,
                            onAddPlot = vm::addNewPlot,
                            onClearActive = vm::clearActivePlot,
                            onCycleAreaUnit = vm::cycleAreaUnit,
                            onUndo = vm::undoMeasure,
                            onToggleTriangulation = vm::toggleTriangulation,
                            onOpenDetails = { vm.setShowPlotDetailSheet(true) },
                            onOpenPlanning = {
                                onOpenPlanning(state.activePlot.takeIf { it.points.size >= 3 })
                            },
                            onRenameActivePlot = vm::requestRenamePlot,
                            onSwitchToPlotArea = { vm.setMeasureTool(MeasureTool.PLOT_AREA) },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    } else if (!state.isFullScreenControls) {
                        // Compact expandable offline Lat, Lng search (tap 🔍 to open — keeps satellite map clear!)
                        if (!state.isSearchBarExpanded) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 12.dp, top = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    color = PureWhite.copy(alpha = 0.94f),
                                    shape = RoundedCornerShape(50),
                                    shadowElevation = 4.dp,
                                    border = BorderStroke(1.dp, SubtleBorder),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable { vm.toggleSearchBarExpanded(true) }
                                        .testTag("map_search_expand_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Search,
                                            contentDescription = "অফলাইন Lat, Lng খুঁজুন",
                                            tint = SurveyNavy,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = "Lat, Lng",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.5.sp,
                                            ),
                                            color = SurveyNavy,
                                        )
                                    }
                                }
                                if (state.isActiveLayerLocked && state.isGeoReferenced) {
                                    Surface(
                                        color = Color(0xE8D97706),
                                        shape = RoundedCornerShape(50),
                                        shadowElevation = 3.dp,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Icon(Icons.Filled.Lock, contentDescription = "লক করা", tint = PureWhite, modifier = Modifier.size(12.dp))
                                            Text("লকড", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = PureWhite)
                                        }
                                    }
                                }
                            }
                        } else {
                            Surface(
                                color = PureWhite.copy(alpha = 0.97f),
                                shape = RoundedCornerShape(16.dp),
                                shadowElevation = 6.dp,
                                border = BorderStroke(1.dp, SurveyNavy.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 12.dp, top = 12.dp, end = 68.dp)
                                    .fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(
                                        onClick = { focusManager.clearFocus(); vm.toggleSearchBarExpanded(false) },
                                        modifier = Modifier.testTag("map_search_close_button"),
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText, modifier = Modifier.size(19.dp))
                                    }
                                    Box(
                                        modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        if (state.searchQuery.isEmpty()) {
                                            Text(
                                                text = "22.3569, 91.7832 বা Maps লিংক...",
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                                color = MutedText.copy(alpha = 0.85f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        BasicTextField(
                                            value = state.searchQuery,
                                            onValueChange = vm::updateSearchQuery,
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = BodyInk, fontSize = 13.5.sp),
                                            cursorBrush = SolidColor(SurveyNavy),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                            keyboardActions = KeyboardActions(onGo = { focusManager.clearFocus(); vm.runSearch() }),
                                            modifier = Modifier.fillMaxWidth().testTag("map_search_input"),
                                        )
                                    }
                                    IconButton(
                                        onClick = { focusManager.clearFocus(); vm.runSearch() },
                                        modifier = Modifier.testTag("map_search_go_button"),
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "স্থানাঙ্কে যান", tint = SurveyNavy, modifier = Modifier.size(20.dp))
                                    }
                                    Box(modifier = Modifier.width(1.dp).height(24.dp).background(SubtleBorder))
                                    IconButton(
                                        onClick = {
                                            focusManager.clearFocus()
                                            vm.toggleSearchBarExpanded(false)
                                            if (state.hasLocationPermission) centerOnCurrentLocation()
                                            else locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                        },
                                        modifier = Modifier.testTag("map_gps_button"),
                                    ) {
                                        if (state.gpsStatus == GpsStatus.SEARCHING && state.userLocation == null) {
                                            CircularProgressIndicator(
                                                color = MapBlue,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.MyLocation,
                                                contentDescription = stringResource(R.string.cd_my_location),
                                                tint = when (state.gpsStatus) {
                                                    GpsStatus.LOCKED -> MapBlue
                                                    GpsStatus.DISABLED -> MapRed
                                                    else -> MapGreen
                                                },
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Live ground scale bar + tappable crosshair Lat/Lng badge (hidden while adjust panel is open)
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
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 12.dp, bottom = 68.dp),
                            )
                        }
                    }
                }

                // Right-side floating controls (Compass, +, -, GPS, Fit) matching screenshot!
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .verticalScroll(rememberScrollState())
                        .padding(end = 12.dp, top = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (isMeasureMode || state.step == MapNokshaStep.MAP) {
                        SquareFloatingControl(
                            icon = Icons.Filled.Navigation,
                            contentDescription = "উত্তর দিক ঠিক করুন",
                            iconTint = MapRed,
                            onClick = vm::resetMapOrientation,
                            testTag = "map_compass_button",
                        )
                    }
                    SquareFloatingControl(
                        icon = Icons.Filled.Add,
                        contentDescription = "জুম ইন",
                        onClick = {
                            if (isMeasureMode || state.step == MapNokshaStep.MAP) {
                                mapHandle?.zoomInFast()
                            } else vm.updateSheetCamera(sheetBridge.zoomAtCenter(1.35f))
                        },
                        testTag = "map_zoom_in_button",
                    )
                    SquareFloatingControl(
                        icon = Icons.Filled.Remove,
                        contentDescription = "জুম আউট",
                        onClick = {
                            if (isMeasureMode || state.step == MapNokshaStep.MAP) {
                                mapHandle?.zoomOutFast()
                            } else vm.updateSheetCamera(sheetBridge.zoomAtCenter(0.74f))
                        },
                        testTag = "map_zoom_out_button",
                    )
                    if (isMeasureMode || state.step == MapNokshaStep.MAP) {
                        val gpsActiveLocked = state.gpsStatus == GpsStatus.LOCKED && state.userLocation != null
                        val gpsDisabled = state.gpsStatus == GpsStatus.DISABLED
                        SquareFloatingControl(
                            icon = Icons.Filled.MyLocation,
                            contentDescription = stringResource(R.string.cd_my_location),
                            containerColor = when {
                                gpsActiveLocked -> Color(0xFFE8F1FE)
                                gpsDisabled -> Color(0xFFFFF1F2)
                                else -> PureWhite.copy(alpha = 0.94f)
                            },
                            iconTint = when {
                                gpsActiveLocked -> MapBlue
                                gpsDisabled -> MapRed
                                else -> MapGreen
                            },
                            onClick = {
                                if (state.hasLocationPermission) centerOnCurrentLocation()
                                else locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            },
                            testTag = "map_right_gps_button",
                        )
                        when (state.gpsStatus) {
                            GpsStatus.LOCKED -> if (state.userLocation != null) {
                                Surface(
                                    color = Color(0xE81A73E8),
                                    shape = RoundedCornerShape(50),
                                    shadowElevation = 3.dp,
                                    border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.8f)),
                                ) {
                                    Text(
                                        text = "${state.userLocationProviderLabel} ±${toBengaliDigits(state.userLocationAccuracyMeters.roundToInt().coerceAtLeast(1))}মি.",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = PureWhite,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            GpsStatus.SEARCHING -> {
                                Surface(
                                    color = Color(0xE8132A4A),
                                    shape = RoundedCornerShape(50),
                                    shadowElevation = 3.dp,
                                    border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.7f)),
                                ) {
                                    Text(
                                        text = "GPS খুঁজছে...",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = PureWhite,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            GpsStatus.DISABLED -> {
                                Surface(
                                    color = Color(0xE8D32F2F),
                                    shape = RoundedCornerShape(50),
                                    shadowElevation = 3.dp,
                                    border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.8f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable(onClick = { openLocationSettings() }),
                                ) {
                                    Text(
                                        text = "GPS চালু করুন",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = PureWhite,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            GpsStatus.IDLE -> Unit
                        }
                        if (state.mapPoints.isNotEmpty() && !state.showAdjustPanel) {
                            SquareFloatingControl(
                                icon = Icons.Filled.FitScreen,
                                contentDescription = "পুরো নকশা দেখুন",
                                onClick = vm::fitToOverlayBounds,
                                testTag = "map_fit_overlay_button",
                            )
                        }
                    } else if (state.hasSheet) {
                        SquareFloatingControl(
                            icon = Icons.Filled.FitScreen,
                            contentDescription = "পুরো নকশা দেখুন",
                            onClick = { state.displayBitmap?.let { vm.updateSheetCamera(sheetBridge.fitToBitmap(it)) } },
                            testTag = "sheet_fit_button",
                        )
                    }
                    if (!isMeasureMode && !state.showAdjustPanel) {
                        val canUndo = if (state.step == MapNokshaStep.SHEET) state.sheetPoints.isNotEmpty() else state.mapPoints.isNotEmpty()
                        if (canUndo) {
                            SquareFloatingControl(
                                icon = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "শেষ পয়েন্ট বাতিল",
                                containerColor = SurveyNavy,
                                iconTint = PureWhite,
                                onClick = vm::undoLastPin,
                                testTag = "map_undo_point_button",
                            )
                        }
                    }
                    if (isMeasureMode || !state.showAdjustPanel) {
                        Surface(
                            color = Color(0xFFFF7A00),
                            shape = RoundedCornerShape(14.dp),
                            shadowElevation = 5.dp,
                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onOpenPlanning(state.activePlot.takeIf { it.points.size >= 3 })
                                }
                                .testTag("map_right_planning_button"),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Architecture,
                                    contentDescription = "প্লট প্ল্যানিং স্টুডিও",
                                    tint = PureWhite,
                                    modifier = Modifier.size(19.dp),
                                )
                                Text(
                                    text = "প্ল্যানিং",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.5.sp,
                                    ),
                                    color = PureWhite,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Crosshair reticle (Overlay mode only so Measure mode taps stay crystal clear)
                if (!isMeasureMode && state.showCrosshair && (state.step == MapNokshaStep.MAP || state.hasSheet)) {
                    SurveyCrosshairReticle(modifier = Modifier.fillMaxSize())
                }

                // Bottom-center floating pin CTA & Adjust controls (Overlay mode only, hidden while keyboard is open)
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
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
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
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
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
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(50))
                                                .clickable(onClick = vm::toggleOverlayVisibility)
                                                .testTag("map_overlay_status_pill"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (state.isOverlayVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                                    contentDescription = "ওভারলে দেখান/লুকান",
                                                    tint = PureWhite,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Text(
                                                    text = if (state.isOverlayVisible) "নকশা চালু ✓" else "নকশা দেখান",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                                                    color = PureWhite,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }

                                    if (!state.isAdjustButtonHidden) {
                                        Surface(
                                            color = SurveyNavy,
                                            shape = RoundedCornerShape(50),
                                            shadowElevation = 5.dp,
                                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.65f)),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(50))
                                                .clickable(onClick = vm::toggleAdjustPanel)
                                                .testTag("map_overlay_adjust_pill"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.OpenWith,
                                                    contentDescription = "নকশা এডজাস্ট করুন",
                                                    tint = PureWhite,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Text(
                                                    text = "এডজাস্ট",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                                                    color = PureWhite,
                                                    maxLines = 1,
                                                )
                                            }
                                        }

                                        Surface(
                                            color = SurveyNavy.copy(alpha = 0.88f),
                                            shape = CircleShape,
                                            shadowElevation = 4.dp,
                                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.6f)),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .clickable(onClick = vm::toggleAdjustButtonHidden)
                                                .testTag("map_hide_adjust_button"),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(10.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.VisibilityOff,
                                                    contentDescription = "এডজাস্ট বাটন লুকান",
                                                    tint = PureWhite,
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Loading scrim
                if (state.isLoading) {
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
                                Text("নকশা প্রস্তুত হচ্ছে...", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = SurveyNavy)
                            }
                        }
                    }
                }
            }

            // 3. Bottom Crossfade Slider & Tool Chips (Overlay Mode only)
            AnimatedVisibility(visible = !isMeasureMode && !state.isFullScreenControls) {
                Surface(
                    color = PureWhite,
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth().let {
                        if (isKeyboardOpen) it else it.navigationBarsPadding()
                    },
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("স্বচ্ছতা", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp), color = BodyInk)
                            Slider(
                                value = state.sheetOpacity,
                                onValueChange = { vm.updateMapBlendRatio(1f - it) },
                                onValueChangeFinished = vm::persistHistoryNow,
                                valueRange = 0f..1f,
                                colors = SliderDefaults.colors(thumbColor = SurveyNavy, activeTrackColor = SurveyNavy, inactiveTrackColor = SegmentedTrackBg),
                                modifier = Modifier.weight(1f).testTag("map_crossfade_slider"),
                            )
                            Text("নকশা", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp), color = BodyInk)
                            Surface(color = InfoBannerBg, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, InfoBannerBorder)) {
                                Text(
                                    text = "${toBengaliDigits((state.sheetOpacity * 100f).roundToInt())}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                                    color = SurveyNavy,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Manual scale chip (defaults to 16" = 1 mile, zero auto-detect)
                            if (state.hasSheet) {
                                Surface(
                                    color = InfoBannerBg,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, InfoBannerBorder),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable { vm.setShowScaleDialog(true) }
                                        .testTag("map_sheet_scale_chip"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Straighten,
                                            contentDescription = "নকশার স্কেল পরিবর্তন",
                                            tint = SurveyNavy,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "স্কেল: ${formatMouzaScaleShort(state.activeSheetScale)}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                                            color = SurveyNavy,
                                        )
                                    }
                                }
                            }
                            // "+ লেয়ার" multi-layer GIS manager chip
                            if (state.hasSheet) {
                                Surface(
                                    color = MapGreenSoftBg,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, MapGreen.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            if (state.isGeoReferenced || state.extraSheets.isNotEmpty()) {
                                                vm.setShowExtraSheetsSheet(true)
                                            } else {
                                                vm.requestAddExtraSheet()
                                            }
                                        }
                                        .testTag("map_add_extra_sheet_chip"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (state.extraSheets.isNotEmpty()) Icons.Filled.Layers else Icons.Filled.NoteAdd,
                                            contentDescription = null,
                                            tint = MapGreen,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "লেয়ার (${toBengaliDigits(state.totalLayerCount)})",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                                            color = MapGreen,
                                        )
                                    }
                                }
                            }

                            // Rich 5-option Ink Style Dropdown Menu matching screenshot
                            Box {
                                Surface(
                                    color = state.sheetInkStyle.softBg,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, state.sheetInkStyle.borderColor),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable { vm.setShowInkStyleMenu(true) }
                                        .testTag("map_ink_color_chip"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (state.sheetInkStyle == NokshaInkStyle.ORIGINAL) Color.Transparent
                                                    else state.sheetInkStyle.composeColor
                                                )
                                                .let { mod ->
                                                    if (state.sheetInkStyle == NokshaInkStyle.ORIGINAL) {
                                                        mod.padding(0.dp)
                                                    } else mod
                                                },
                                        ) {
                                            if (state.sheetInkStyle == NokshaInkStyle.ORIGINAL) {
                                                Canvas(modifier = Modifier.fillMaxSize()) {
                                                    drawCircle(color = MutedText, style = Stroke(width = 1.6.dp.toPx()))
                                                }
                                            }
                                        }
                                        Text(
                                            text = "দাগ: ${state.sheetInkStyle.labelBn}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                                            color = state.sheetInkStyle.chipTextColor,
                                        )
                                        Icon(
                                            imageVector = Icons.Filled.ArrowDropDown,
                                            contentDescription = null,
                                            tint = state.sheetInkStyle.chipTextColor,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = state.showInkStyleMenu,
                                    onDismissRequest = { vm.setShowInkStyleMenu(false) },
                                    containerColor = PureWhite,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.widthIn(min = 250.dp),
                                ) {
                                    NokshaInkStyle.entries.forEach { style ->
                                        val isSelected = style == state.sheetInkStyle
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 2.dp),
                                                ) {
                                                    if (style == NokshaInkStyle.ORIGINAL) {
                                                        Canvas(modifier = Modifier.size(13.dp)) {
                                                            drawCircle(color = MutedText, style = Stroke(width = 1.8.dp.toPx()))
                                                        }
                                                    } else {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(13.dp)
                                                                .clip(CircleShape)
                                                                .background(style.composeColor),
                                                        )
                                                    }
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = style.labelBn,
                                                            style = MaterialTheme.typography.titleSmall.copy(
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 14.sp,
                                                            ),
                                                            color = if (isSelected) style.chipTextColor else BodyInk,
                                                        )
                                                        Text(
                                                            text = style.subtitleBn,
                                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                                            color = MutedText,
                                                        )
                                                    }
                                                    if (isSelected) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Check,
                                                            contentDescription = "নির্বাচিত",
                                                            tint = style.chipTextColor,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = { vm.selectInkStyle(style) },
                                            modifier = Modifier
                                                .background(if (isSelected) style.softBg.copy(alpha = 0.65f) else Color.Transparent)
                                                .testTag("ink_style_option_${style.id}"),
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = if (state.cleanOuterBorder) MapGreenSoftBg else SoftCanvasTint,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (state.cleanOuterBorder) MapGreen else SubtleBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable(onClick = vm::toggleCleanOuterBorder)
                                    .testTag("map_border_clean_toggle_chip"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    if (state.cleanOuterBorder) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MapGreen, modifier = Modifier.size(16.dp))
                                    }
                                    Text(
                                        text = "বর্ডার ক্লিন",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                                        color = if (state.cleanOuterBorder) MapGreen else MutedText,
                                    )
                                }
                            }
                            if (state.isGeoReferenced) {
                                Surface(
                                    color = if (state.showAdjustPanel) SurveyNavy else InfoBannerBg,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, if (state.showAdjustPanel) SurveyNavy else InfoBannerBorder),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable(onClick = vm::toggleAdjustPanel)
                                        .testTag("map_adjust_toolbar_chip"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.OpenWith,
                                            contentDescription = "নকশা এডজাস্ট",
                                            tint = if (state.showAdjustPanel) PureWhite else SurveyNavy,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "এডজাস্ট",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                                            color = if (state.showAdjustPanel) PureWhite else SurveyNavy,
                                        )
                                    }
                                }
                            }
                            Surface(
                                color = if (state.showCrosshair) InfoBannerBg else SoftCanvasTint,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (state.showCrosshair) SurveyNavy else SubtleBorder),
                                modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable(onClick = vm::toggleCrosshair).testTag("map_crosshair_toggle_chip"),
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    if (state.showCrosshair) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(16.dp))
                                    Text("ক্রসহেয়ার", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp), color = if (state.showCrosshair) SurveyNavy else MutedText)
                                }
                            }
                            Surface(
                                color = PureWhite,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable { vm.setShowLayerSheet(true) }.testTag("map_layer_picker_chip"),
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.Layers, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(16.dp))
                                    Text(state.mapLayerType.labelBn, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp), color = SurveyNavy)
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheets & Dialogs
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
            onExportKml = {
                vm.setShowExportSheet(false)
                KmlKmzExporter.exportAndShareKml(
                    context = context,
                    title = state.sheetFileName.ifBlank { "mouza_map" },
                    mapPoints = state.effectiveMapPoints,
                    plots = state.plots,
                    tapePoints = state.tapePoints,
                    distanceUnit = state.distanceUnit,
                )
            },
            onExportKmz = vm::exportKmzInBackground,
            onShareText = {
                vm.setShowExportSheet(false)
                KmlKmzExporter.shareSummaryText(
                    context = context,
                    title = state.sheetFileName.ifBlank { "মৌজা নকশা" },
                    mapPoints = state.effectiveMapPoints,
                    plots = state.plots,
                    tapePoints = state.tapePoints,
                    distanceUnit = state.distanceUnit,
                )
            },
            onDismiss = { vm.setShowExportSheet(false) },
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

@Composable
private fun MapStepTab(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(if (selected) PureWhite else Color.Transparent, tween(150), label = "step_bg")
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) SurveyNavy else MutedText, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                color = if (selected) SurveyNavy else MutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SquareFloatingControl(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    containerColor: Color = PureWhite.copy(alpha = 0.94f),
    iconTint: Color = SurveyNavy,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(12.dp)) {
            Icon(imageVector = icon, contentDescription = contentDescription, tint = iconTint, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun SurveyCrosshairReticle(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val gap = 14.dp.toPx()
        drawLine(CrosshairOutline, Offset(0f, cy), Offset(cx - gap, cy), strokeWidth = 3.dp.toPx())
        drawLine(CrosshairOutline, Offset(cx + gap, cy), Offset(size.width, cy), strokeWidth = 3.dp.toPx())
        drawLine(CrosshairOutline, Offset(cx, 0f), Offset(cx, cy - gap), strokeWidth = 3.dp.toPx())
        drawLine(CrosshairOutline, Offset(cx, cy + gap), Offset(cx, size.height), strokeWidth = 3.dp.toPx())
        drawLine(CrosshairGold, Offset(0f, cy), Offset(cx - gap, cy), strokeWidth = 1.6.dp.toPx())
        drawLine(CrosshairGold, Offset(cx + gap, cy), Offset(size.width, cy), strokeWidth = 1.6.dp.toPx())
        drawLine(CrosshairGold, Offset(cx, 0f), Offset(cx, cy - gap), strokeWidth = 1.6.dp.toPx())
        drawLine(CrosshairGold, Offset(cx, cy + gap), Offset(cx, size.height), strokeWidth = 1.6.dp.toPx())
        drawCircle(CrosshairOutline, radius = 14.dp.toPx(), center = Offset(cx, cy), style = Stroke(3.dp.toPx()))
        drawCircle(CrosshairGold, radius = 14.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.8.dp.toPx()))
        drawLine(CrosshairCoreRed, Offset(cx - 8.dp.toPx(), cy), Offset(cx + 8.dp.toPx(), cy), strokeWidth = 1.6.dp.toPx())
        drawLine(CrosshairCoreRed, Offset(cx, cy - 8.dp.toPx()), Offset(cx, cy + 8.dp.toPx()), strokeWidth = 1.6.dp.toPx())
        drawCircle(CrosshairCoreRed, radius = 2.6.dp.toPx(), center = Offset(cx, cy))
    }
}

@Composable
private fun FloatingPinCta(
    label: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = color,
        shape = RoundedCornerShape(50),
        shadowElevation = 6.dp,
        modifier = modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable(onClick = onClick).testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = PureWhite, modifier = Modifier.size(19.dp))
            Text(label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp), color = PureWhite, maxLines = 1)
        }
    }
}

@Composable
private fun EmptySheetPlaceholder(
    onPickClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(color = PureWhite, shape = RoundedCornerShape(20.dp), shadowElevation = 3.dp, border = BorderStroke(1.dp, InfoBannerBorder), modifier = modifier) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.UploadFile, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(40.dp))
            Text("প্রথমে মৌজা নকশা নির্বাচন করুন", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
            Text("PDF বা ছবি আপলোড করে স্যাটেলাইট ম্যাপের সাথে মেলানোর জন্য ১, ২ বা ৪টি পয়েন্ট বসান।", style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = MutedText)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onPickClick, colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy), shape = RoundedCornerShape(12.dp), modifier = Modifier.minimumInteractiveComponentSize()) {
                    Text("নকশা নিন")
                }
            }
        }
    }
}

private fun buildMapGuidanceText(state: MapNokshaUiState): String {
    val req = state.requiredPoints
    return when {
        !state.hasSheet -> "প্রথমে আপনার মৌজা নকশার ছবি বা PDF ফাইল নির্বাচন করুন"
        state.step == MapNokshaStep.SHEET && state.sheetPoints.size < req ->
            if (req == 1) "নকশা শিটে ১টি চেনা জায়গায় পয়েন্ট বসান"
            else "নকশা শিটে ${toBengaliDigits(state.sheetPoints.size + 1)}নং পয়েন্ট বসান (মোট ${toBengaliDigits(req)}টি)"
        state.step == MapNokshaStep.SHEET ->
            "নকশা শিটের সব পয়েন্ট প্রস্তুত! এবার ② স্যাটেলাইট ম্যাপ ট্যাবে যান"
        state.mapPoints.size < req ->
            if (req == 1) "ম্যাপে ঠিক ওই একই জায়গায় ১টি পয়েন্ট বসান"
            else "স্যাটেলাইট ম্যাপে একই জায়গার ${toBengaliDigits(state.mapPoints.size + 1)}নং পয়েন্ট বসান"
        req == 1 ->
            "১ পয়েন্টে বসেছে — ‘এডজাস্ট’ দিয়ে ঘুরিয়ে/ছোট-বড় করে মিলিয়ে নিন"
        else ->
            "নকশা ম্যাপে বসে গেছে — ‘মাপুন’ বাটনে চাপ দিয়ে দাগ পরিমাপ করুন"
    }
}
