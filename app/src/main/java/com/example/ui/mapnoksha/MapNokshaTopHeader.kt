package com.example.ui.mapnoksha

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.toBengaliDigits
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.InfoBannerText
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
internal fun MapNokshaTopHeader(
    state: MapNokshaUiState,
    isMeasureMode: Boolean,
    vm: MapNokshaViewModel,
    onBackToHub: () -> Unit,
    onOpenPlanning: (MeasuredPlot?) -> Unit,
) {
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
}

@Composable
internal fun MapStepTab(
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

internal fun buildMapGuidanceText(state: MapNokshaUiState): String {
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
