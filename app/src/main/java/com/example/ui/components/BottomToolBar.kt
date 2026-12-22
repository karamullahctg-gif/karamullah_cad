package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.model.AlignRelationHint
import com.example.model.AppStep
import com.example.model.MapLayer
import com.example.model.TransformMode
import com.example.model.toBengaliDigits
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
fun BottomToolBar(
    step: AppStep,
    mode: TransformMode,
    layers: List<MapLayer>,
    activeLayerSlot: Int? = null,
    showCrosshair: Boolean,
    cornerSnapEnabled: Boolean,
    rubberSheetEnabled: Boolean,
    measureModeEnabled: Boolean,
    cropModeEnabled: Boolean = false,
    cropHideOutside: Boolean = false,
    inkFilterActive: Boolean = false,
    fineTuneActive: Boolean = false,
    alignHint: AlignRelationHint,
    onAddMapClick: () -> Unit,
    onLayerChipClick: (Int) -> Unit,
    onInkFilterClick: () -> Unit,
    onFineTuneClick: () -> Unit,
    onToggleAlignHint: () -> Unit,
    onToggleCornerSnap: () -> Unit,
    onToggleRubberSheet: () -> Unit,
    onToggleMeasureMode: () -> Unit,
    onToggleCropMode: () -> Unit = {},
    onToggleCropHideOutside: () -> Unit = {},
    onOpenReportClick: () -> Unit = {},
    onToggleCrosshair: () -> Unit,
) {
    val activeSlot = activeLayerSlot ?: when (step) {
        AppStep.MAP_1 -> 1
        AppStep.MAP_2 -> 2
        AppStep.PANTOGRAPH -> null
    }

    Surface(
        color = PureWhite,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(4f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(SubtleBorder)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Emerald "+ আরও নকশা" primary pill
                Surface(
                    color = MapGreen,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onAddMapClick)
                        .testTag("add_map_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "আরও নকশা যোগ করুন",
                            tint = PureWhite,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "আরও নকশা",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            ),
                            color = PureWhite,
                            maxLines = 1,
                        )
                    }
                }

                // Dynamic layer pills ("নকশা ১: লাল", "নকশা ২: নীল", "নকশা ৩: ...") — currently active layer gets solid highlight
                layers.forEach { layer ->
                    val colorOpt = layer.colorOption
                    val isActiveLayer = layer.slotNumber == activeSlot
                    val chipBg by animateColorAsState(
                        targetValue = if (isActiveLayer) colorOpt.composeColor else colorOpt.softBg,
                        animationSpec = tween(160),
                        label = "layer_bg_${layer.slotNumber}",
                    )
                    val chipFg by animateColorAsState(
                        targetValue = if (isActiveLayer) PureWhite else colorOpt.composeColor,
                        animationSpec = tween(160),
                        label = "layer_fg_${layer.slotNumber}",
                    )
                    Surface(
                        color = chipBg,
                        shape = RoundedCornerShape(50),
                        shadowElevation = if (isActiveLayer) 3.dp else 0.dp,
                        border = BorderStroke(
                            width = if (isActiveLayer) 1.5.dp else 1.2.dp,
                            color = if (isActiveLayer) colorOpt.composeColor else colorOpt.borderColor,
                        ),
                        modifier = Modifier
                            .alpha(if (layer.isVisible) 1f else 0.48f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { onLayerChipClick(layer.slotNumber) }
                            .testTag("layer_chip_${layer.slotNumber}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(chipFg)
                            )
                            Text(
                                text = "নকশা ${toBengaliDigits(layer.slotNumber)}: ${colorOpt.labelBn}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                ),
                                color = chipFg,
                                maxLines = 1,
                            )
                            if (layer.hasLensCorrection) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isActiveLayer) Color(0xFFFFD54F) else MapGreen)
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = "রঙ বা লেয়ার পরিবর্তন",
                                tint = chipFg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                // Clean / Bold Ink filter button (highlighted when open or customized)
                ToolToggleChip(
                    active = inkFilterActive,
                    activeBg = SurveyNavy,
                    icon = Icons.Outlined.Tune,
                    label = "রেখা ফিল্টার",
                    contentDescription = "দাগ পরিষ্কার ও গাঢ় করুন",
                    inactiveContentColor = SurveyNavy,
                    testTag = "ink_settings_button",
                    onClick = onInkFilterClick,
                )

                // Real-world Measure (ফুট/লিংক/মিটার/শতক) toggle button
                ToolToggleChip(
                    active = measureModeEnabled,
                    activeBg = MapGreen,
                    icon = Icons.Filled.Straighten,
                    label = "মাপ",
                    contentDescription = "দূরত্ব ও ক্ষেত্রফল মাপুন",
                    inactiveContentColor = SurveyNavy,
                    testTag = "measure_toggle_button",
                    onClick = onToggleMeasureMode,
                )

                if (step == AppStep.PANTOGRAPH) {
                    ToolToggleChip(
                        active = cropModeEnabled,
                        activeBg = Color(0xFFD98200),
                        icon = Icons.Filled.Crop,
                        label = "এলাকা নির্বাচন",
                        contentDescription = "নির্দিষ্ট এলাকা নির্বাচন ও ক্রপ বক্স",
                        inactiveContentColor = SurveyNavy,
                        testTag = "crop_mode_toggle",
                        onClick = onToggleCropMode,
                    )
                    if (cropModeEnabled) {
                        ToolToggleChip(
                            active = cropHideOutside,
                            activeBg = SurveyNavy,
                            icon = Icons.Filled.VisibilityOff,
                            label = "বাকিটা লুকান",
                            contentDescription = "বক্সের বাইরের অংশ লুকান",
                            inactiveContentColor = SurveyNavy,
                            testTag = "crop_hide_outside_toggle",
                            onClick = onToggleCropHideOutside,
                        )
                    }
                    Surface(
                        color = SurveyNavy,
                        shape = RoundedCornerShape(50),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenReportClick)
                            .testTag("open_report_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureAsPdf,
                                contentDescription = "A4 সার্ভে প্রতিবেদন তৈরি করুন",
                                tint = PureWhite,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "রিপোর্ট",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = PureWhite,
                                maxLines = 1,
                            )
                        }
                    }
                    if (mode == TransformMode.MULTI_POINT) {
                        ToolToggleChip(
                            active = rubberSheetEnabled,
                            activeBg = SurveyNavy,
                            icon = Icons.Filled.GridOn,
                            label = "রাবার-শিট",
                            contentDescription = "রাবার-শিটিং চালু/বন্ধ",
                            inactiveContentColor = MutedText,
                            testTag = "rubber_sheet_toggle",
                            onClick = onToggleRubberSheet,
                        )
                    }

                    ToolToggleChip(
                        active = fineTuneActive,
                        activeBg = MapGreen,
                        icon = Icons.Outlined.Tune,
                        label = "সূক্ষ্ম মেলানো",
                        contentDescription = "সূক্ষ্ম সমন্বয়",
                        inactiveContentColor = MapGreen,
                        inactiveBorderColor = MapGreen.copy(alpha = 0.45f),
                        testTag = "fine_tune_button",
                        onClick = onFineTuneClick,
                    )
                } else {
                    ToolToggleChip(
                        active = alignHint == AlignRelationHint.ADJACENT,
                        activeBg = SurveyNavy,
                        icon = if (alignHint == AlignRelationHint.OVERLAP) {
                            Icons.Filled.Layers
                        } else {
                            Icons.AutoMirrored.Outlined.CompareArrows
                        },
                        label = alignHint.labelBn,
                        contentDescription = "ওভারল্যাপ বা পাশের সিট পরিবর্তন",
                        inactiveContentColor = SurveyNavy,
                        inactiveBorderColor = InfoBannerBorder,
                        testTag = "align_hint_toggle",
                        onClick = onToggleAlignHint,
                    )

                    ToolToggleChip(
                        active = cornerSnapEnabled,
                        activeBg = SurveyNavy,
                        icon = Icons.Filled.GpsFixed,
                        label = "স্ন্যাপ",
                        contentDescription = "সেন্টার ও কর্নার স্ন্যাপ চালু/বন্ধ",
                        inactiveContentColor = MutedText,
                        testTag = "corner_snap_toggle",
                        onClick = onToggleCornerSnap,
                    )

                    ToolToggleChip(
                        active = showCrosshair,
                        activeBg = MapGreen,
                        icon = Icons.Filled.CheckCircle,
                        label = "ক্রসহেয়ার",
                        contentDescription = "ক্রসহেয়ার চালু/বন্ধ",
                        inactiveContentColor = MutedText,
                        testTag = "crosshair_toggle_button",
                        onClick = onToggleCrosshair,
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolToggleChip(
    active: Boolean,
    activeBg: Color,
    icon: ImageVector,
    label: String,
    contentDescription: String,
    inactiveContentColor: Color,
    inactiveBorderColor: Color = SubtleBorder,
    testTag: String,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (active) activeBg else PureWhite,
        animationSpec = tween(160),
        label = "${testTag}_bg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) PureWhite else inactiveContentColor,
        animationSpec = tween(160),
        label = "${testTag}_fg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) activeBg else inactiveBorderColor,
        animationSpec = tween(160),
        label = "${testTag}_border",
    )

    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        shadowElevation = if (active) 2.5.dp else 0.dp,
        border = BorderStroke(if (active) 1.2.dp else 1.dp, borderColor),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                ),
                color = fg,
                maxLines = 1,
            )
        }
    }
}
