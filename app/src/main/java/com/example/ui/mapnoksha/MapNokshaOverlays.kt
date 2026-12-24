package com.example.ui.mapnoksha

import com.example.ui.common.MeasuredPlot
import android.Manifest
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.CrosshairCoreRed
import com.example.ui.theme.CrosshairGold
import com.example.ui.theme.CrosshairOutline
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlin.math.roundToInt

@Composable
internal fun MapTopSearchOverlay(
    state: MapNokshaUiState,
    focusManager: FocusManager,
    vm: MapNokshaViewModel,
    onCenterOnCurrentLocation: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(state.isSearchBarExpanded) {
        if (!state.isSearchBarExpanded) focusManager.clearFocus()
    }
    if (!state.isSearchBarExpanded) {
        Row(
            modifier = modifier.padding(start = 12.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = PureWhite.copy(alpha = 0.95f),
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
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "জায়গা, লিংক বা স্থানাঙ্ক খুঁজুন",
                        tint = SurveyNavy,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "খুঁজুন • Lat, Lng",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                        ),
                        color = SurveyNavy,
                        maxLines = 1,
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
        val clipboardManager = LocalClipboardManager.current
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            runCatching { focusRequester.requestFocus() }
        }

        Column(
            modifier = modifier
                .padding(start = 12.dp, top = 12.dp, end = 68.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                color = PureWhite.copy(alpha = 0.98f),
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 6.dp,
                border = BorderStroke(1.2.dp, SurveyNavy.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { focusManager.clearFocus(); vm.toggleSearchBarExpanded(false) },
                        modifier = Modifier.testTag("map_search_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "সার্চ বন্ধ করুন",
                            tint = SurveyNavy,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "জায়গার নাম, Lat-Lng বা Maps লিংক",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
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
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { vm.runSearch() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("map_search_input"),
                        )
                    }
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = vm::clearSearchQuery,
                            modifier = Modifier.testTag("map_search_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "লেখা মুছুন",
                                tint = MutedText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val pasted = clipboardManager.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotEmpty()) {
                                    vm.updateSearchQuery(pasted)
                                    vm.runSearch()
                                } else {
                                    vm.showStatusMessage("ক্লিপবোর্ডে কোনো লেখা বা লিংক পাওয়া যায়নি")
                                }
                            },
                            modifier = Modifier.testTag("map_search_paste_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = "ক্লিপবোর্ড থেকে পেস্ট করুন",
                                tint = SurveyNavy.copy(alpha = 0.82f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Box(modifier = Modifier.width(1.dp).height(24.dp).background(SubtleBorder))
                    IconButton(
                        onClick = {
                            if (state.searchQuery.isNotBlank()) vm.runSearch()
                        },
                        enabled = !state.isSearching,
                        modifier = Modifier.testTag("map_search_go_button"),
                    ) {
                        if (state.isSearching) {
                            CircularProgressIndicator(
                                color = SurveyNavy,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "খুঁজুন",
                                tint = SurveyNavy,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            if (state.searchSuggestions.isNotEmpty()) {
                Surface(
                    color = PureWhite.copy(alpha = 0.99f),
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 7.dp,
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.fillMaxWidth().testTag("map_search_suggestions_card"),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        state.searchSuggestions.forEachIndexed { idx, result ->
                            if (idx > 0) HorizontalDivider(color = SubtleBorder.copy(alpha = 0.7f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clickable {
                                        focusManager.clearFocus()
                                        vm.selectSearchResult(result)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("map_search_suggestion_$idx"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = MapGreen,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = result.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                        ),
                                        color = SurveyNavy,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (result.subtitle.isNotBlank()) {
                                        Text(
                                            text = result.subtitle,
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = MutedText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Surface(
                                    color = Color(0xFFEAF3FF),
                                    shape = RoundedCornerShape(50),
                                ) {
                                    Text(
                                        text = result.sourceLabelBn,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = SurveyNavy,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MapRightFloatingControls(
    state: MapNokshaUiState,
    isMeasureMode: Boolean,
    mapHandle: NokshaMapHandle?,
    sheetBridge: SheetViewportBridge,
    vm: MapNokshaViewModel,
    onCenterOnCurrentLocation: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenPlanning: (MeasuredPlot?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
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
                    if (state.hasLocationPermission) onCenterOnCurrentLocation()
                    else onRequestLocationPermission()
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
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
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
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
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
                            .clickable(onClick = onOpenLocationSettings),
                    ) {
                        Text(
                            text = "GPS চালু করুন",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontWeight = FontWeight.Bold),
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
                shadowElevation = 6.dp,
                border = BorderStroke(1.2.dp, PureWhite.copy(alpha = 0.78f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenPlanning(state.activePlot.takeIf { it.points.size >= 3 }) }
                    .testTag("map_right_planning_button"),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Architecture,
                        contentDescription = "প্লট প্ল্যানিং স্টুডিও",
                        tint = PureWhite,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "প্ল্যানিং",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            letterSpacing = 0.1.sp,
                        ),
                        color = PureWhite,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SquareFloatingControl(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    containerColor: Color = PureWhite.copy(alpha = 0.96f),
    iconTint: Color = SurveyNavy,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 5.dp,
        border = BorderStroke(1.dp, if (containerColor == SurveyNavy) PureWhite.copy(alpha = 0.35f) else SubtleBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(46.dp)) {
            Icon(imageVector = icon, contentDescription = contentDescription, tint = iconTint, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
internal fun SurveyCrosshairReticle(modifier: Modifier = Modifier) {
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
internal fun FloatingPinCta(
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
        shadowElevation = 8.dp,
        border = BorderStroke(1.2.dp, PureWhite.copy(alpha = 0.55f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = PureWhite, modifier = Modifier.size(20.dp))
            Text(
                label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.5.sp),
                color = PureWhite,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun EmptySheetPlaceholder(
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
