package com.example.ui.mapnoksha

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapOverlayBottomControls(
    state: MapNokshaUiState,
    visible: Boolean,
    isKeyboardOpen: Boolean,
    vm: MapNokshaViewModel,
) {
    AnimatedVisibility(visible = visible) {
        Surface(
            color = PureWhite,
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth().let {
                if (isKeyboardOpen) it else it.navigationBarsPadding()
            },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "স্বচ্ছতা",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp),
                        color = BodyInk,
                    )
                    Slider(
                        value = state.sheetOpacity,
                        onValueChange = { vm.updateMapBlendRatio(1f - it) },
                        onValueChangeFinished = vm::persistHistoryNow,
                        valueRange = 0f..1f,
                        thumb = {
                            Surface(
                                color = SurveyNavy,
                                shape = CircleShape,
                                border = BorderStroke(2.5.dp, PureWhite),
                                modifier = Modifier
                                    .size(20.dp)
                                    .shadow(4.dp, CircleShape),
                            ) {}
                        },
                        track = { sliderState ->
                            val frac = ((sliderState.value - sliderState.valueRange.start) /
                                (sliderState.valueRange.endInclusive - sliderState.valueRange.start).coerceAtLeast(1e-5f))
                                .coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(SegmentedTrackBg),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(SurveyNavy),
                                )
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = SurveyNavy,
                            activeTrackColor = SurveyNavy,
                            inactiveTrackColor = SegmentedTrackBg,
                        ),
                        modifier = Modifier.weight(1f).testTag("map_crossfade_slider"),
                    )
                    Text(
                        "নকশা",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp),
                        color = BodyInk,
                    )
                    Surface(
                        color = InfoBannerBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, InfoBannerBorder),
                    ) {
                        Text(
                            text = "${toBengaliDigits((state.sheetOpacity * 100f).roundToInt())}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                            color = SurveyNavy,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }

                val chipScroll = rememberScrollState()
                Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(chipScroll),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
                                        ),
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
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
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
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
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
                if (chipScroll.canScrollBackward) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(20.dp)
                            .height(44.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(PureWhite.copy(alpha = 0.94f), Color.Transparent),
                                ),
                            ),
                    )
                }
                if (chipScroll.canScrollForward) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(20.dp)
                            .height(44.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, PureWhite.copy(alpha = 0.94f)),
                                ),
                            ),
                    )
                }
                }
            }
        }
    }
}
