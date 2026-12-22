package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.model.AppStep
import com.example.model.MapLayer
import com.example.model.TransformMode
import com.example.model.formatMouzaScaleChip
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
fun TopControlsHeader(
    mode: TransformMode,
    step: AppStep,
    map1: MapLayer,
    map2: MapLayer,
    isFullScreen: Boolean = false,
    onToggleFullScreen: () -> Unit = {},
    onBackClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onHelpClick: () -> Unit,
    onResetClick: () -> Unit,
    onModeSelect: (TransformMode) -> Unit,
    onSwapClick: () -> Unit,
    onAutoPantographClick: () -> Unit,
    onScaleClick: () -> Unit,
    onStepSelect: (AppStep) -> Unit,
    anchorTabLabel: String? = null,
    targetTabLabel: String? = null,
    anchorPointsCount: Int? = null,
    targetPointsCount: Int? = null,
    layers: List<MapLayer> = listOf(map1, map2),
    activeLayerSlot: Int? = null,
    onLayerTabSelect: ((Int) -> Unit)? = null,
) {
    // Opaque surface with high zIndex guarantees map canvas NEVER bleeds into header chrome
    Surface(
        color = PureWhite,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(4f),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Deep survey navy top bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurveyNavy)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("header_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "পিছনে যান",
                            tint = PureWhite,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                    ) {
                        Text(
                            text = "প্যান্টাগ্রাফ: নকশা সুপারইম্পোজ",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.5.sp,
                            ),
                            color = PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = buildString {
                            append(map1.fileName.ifBlank { "নকশা ১ নির্বাচন করুন" })
                            append(" বনাম ")
                            append(map2.fileName.ifBlank { "নকশা ২" })
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onHistoryClick,
                        modifier = Modifier.testTag("history_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "ইতিহাস",
                            tint = PureWhite,
                        )
                    }
                    if (!isFullScreen) {
                        IconButton(
                            onClick = onHelpClick,
                            modifier = Modifier.testTag("help_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                                contentDescription = "সাহায্য",
                                tint = PureWhite,
                            )
                        }
                        IconButton(
                            onClick = onResetClick,
                            modifier = Modifier.testTag("reset_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "রিসেট",
                                tint = PureWhite,
                            )
                        }
                        Surface(
                            color = PureWhite.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.42f)),
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onToggleFullScreen)
                                .testTag("fullscreen_toggle_button"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fullscreen,
                                    contentDescription = "মেনু লুকান",
                                    tint = PureWhite,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            color = PureWhite,
                            shape = RoundedCornerShape(50),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onToggleFullScreen)
                                .testTag("fullscreen_toggle_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = "মেনু ও এডিট চালু করুন",
                                    tint = SurveyNavy,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "মেনু ও এডিট",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                    ),
                                    color = SurveyNavy,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible controls area below app bar (hidden cleanly in Full-Screen canvas mode)
            AnimatedVisibility(
                visible = !isFullScreen,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PureWhite)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                // Row 1: Scrollable bar with Scale button on far left + 2/4 Mode + Auto + Swap
                val topRowScroll = rememberScrollState()
                val scaleLabel = when (step) {
                    AppStep.MAP_1 -> formatMouzaScaleChip(map1.scaleInchesPerMile)
                    AppStep.MAP_2 -> formatMouzaScaleChip(map2.scaleInchesPerMile)
                    AppStep.PANTOGRAPH -> {
                        val s1 = map1.scaleInchesPerMile
                        val s2 = map2.scaleInchesPerMile
                        when {
                            s1 != null && s2 != null -> "স্কেল: ${formatMouzaScaleShort(s1)}/${formatMouzaScaleShort(s2)}"
                            s1 != null -> formatMouzaScaleChip(s1)
                            s2 != null -> formatMouzaScaleChip(s2)
                            else -> "স্কেল: ?"
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(topRowScroll),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Scale selector button on far left (16", 32", 64", 80", etc.)
                        val hasScaleSet = when (step) {
                            AppStep.MAP_1 -> map1.scaleInchesPerMile != null
                            AppStep.MAP_2 -> map2.scaleInchesPerMile != null
                            AppStep.PANTOGRAPH -> map1.scaleInchesPerMile != null || map2.scaleInchesPerMile != null
                        }
                        val scaleBg by animateColorAsState(
                            targetValue = if (hasScaleSet) InfoBannerBg else SegmentedTrackBg,
                            animationSpec = tween(160),
                            label = "scale_bg",
                        )
                        Surface(
                            color = scaleBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = if (hasScaleSet) 1.5.dp else 1.dp,
                                color = if (hasScaleSet) SurveyNavy else SubtleBorder,
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onScaleClick)
                                .testTag("scale_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Straighten,
                                    contentDescription = "নকশার স্কেল পরিবর্তন",
                                    tint = SurveyNavy,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = scaleLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp,
                                    ),
                                    color = SurveyNavy,
                                    maxLines = 1,
                                )
                            }
                        }

                        // 2-Point / 4-Point segmented control (fixed comfortable width inside scroll row)
                        Surface(
                            color = SegmentedTrackBg,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf(TransformMode.TWO_POINT, TransformMode.FOUR_POINT).forEach { item ->
                                    val selected = mode == item
                                    val modeBg by animateColorAsState(
                                        targetValue = if (selected) SurveyNavy else Color.Transparent,
                                        animationSpec = tween(160),
                                        label = "mode_bg_${item.name}",
                                    )
                                    val modeFg by animateColorAsState(
                                        targetValue = if (selected) PureWhite else MutedText,
                                        animationSpec = tween(160),
                                        label = "mode_fg_${item.name}",
                                    )
                                    Surface(
                                        color = modeBg,
                                        shape = RoundedCornerShape(11.dp),
                                        shadowElevation = if (selected) 2.5.dp else 0.dp,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(11.dp))
                                            .clickable { onModeSelect(item) }
                                            .testTag(
                                                when (item) {
                                                    TransformMode.TWO_POINT -> "mode_two_point"
                                                    TransformMode.FOUR_POINT -> "mode_four_point"
                                                    TransformMode.MULTI_POINT -> "mode_multi_point"
                                                }
                                            ),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        ) {
                                            Text(
                                                text = item.labelBn,
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                ),
                                                color = modeFg,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            color = MapGreenSoftBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MapGreenBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onAutoPantographClick)
                                .testTag("placement_setup_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OpenWith,
                                    contentDescription = "অবস্থান ও স্কেল সেটআপ",
                                    tint = MapGreen,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "অবস্থান",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MapGreen,
                                    maxLines = 1,
                                )
                            }
                        }

                        Surface(
                            color = SegmentedTrackBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onSwapClick)
                                .testTag("swap_maps_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
                                    contentDescription = "অদলবদল",
                                    tint = SurveyNavy,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = "অদল",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = SurveyNavy,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    // Subtle right-edge fade hinting that Auto/Swap can be scrolled horizontally
                    if (topRowScroll.canScrollForward) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(22.dp)
                                .height(46.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color.Transparent, PureWhite.copy(alpha = 0.92f))
                                    )
                                )
                        )
                    }
                }

                // Row 2: Dynamic Serial Step Tab Bar (নকশা ১, নকশা ২, নকশা ৩, ... + প্যান্টাগ্রাফ)
                val sortedLayers = layers.sortedBy { it.slotNumber }
                val hasExtraLayers = sortedLayers.size > 2
                val selectedLayerSlot = when (step) {
                    AppStep.PANTOGRAPH -> null
                    AppStep.MAP_1 -> activeLayerSlot ?: map1.slotNumber
                    AppStep.MAP_2 -> activeLayerSlot ?: map2.slotNumber
                }
                val tabScroll = rememberScrollState()
                Surface(
                    color = SegmentedTrackBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { base ->
                                    if (hasExtraLayers) base.horizontalScroll(tabScroll) else base
                                }
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            sortedLayers.forEachIndexed { idx, layer ->
                                val serialPrefix = stepCirclePrefix(idx + 1)
                                val displayName = when {
                                    layer.slotNumber == map1.slotNumber && anchorTabLabel != null && !hasExtraLayers -> anchorTabLabel
                                    layer.slotNumber == map2.slotNumber && targetTabLabel != null && !hasExtraLayers -> targetTabLabel
                                    else -> "নকশা ${toBengaliDigits(layer.slotNumber)}"
                                }
                                val layerMode = if (layer.slotNumber >= 3) layer.alignMode else mode
                                val layerPts = when {
                                    step != AppStep.PANTOGRAPH && layer.slotNumber == selectedLayerSlot && step == AppStep.MAP_1 ->
                                        anchorPointsCount ?: layer.points.size
                                    step != AppStep.PANTOGRAPH && layer.slotNumber == selectedLayerSlot && step == AppStep.MAP_2 ->
                                        targetPointsCount ?: layer.points.size
                                    else -> layer.points.size
                                }
                                val badgeMax = if (layerMode == TransformMode.MULTI_POINT) {
                                    layerMode.maxPoints
                                } else {
                                    layerMode.pointCount
                                }
                                val badge = "${toBengaliDigits(layerPts)}/${toBengaliDigits(badgeMax)}"
                                val tabIcon = if (idx == 0) Icons.Filled.Architecture else Icons.Filled.Compare
                                val tabAccent = if (layer.slotNumber == 1) MapRed else layer.colorOption.composeColor
                                val tabModifier = if (hasExtraLayers) Modifier else Modifier.weight(1f)
                                StepTab(
                                    selected = selectedLayerSlot == layer.slotNumber,
                                    icon = tabIcon,
                                    label = "$serialPrefix $displayName ($badge)",
                                    accentColor = tabAccent,
                                    onClick = {
                                        if (onLayerTabSelect != null) {
                                            onLayerTabSelect(layer.slotNumber)
                                        } else {
                                            onStepSelect(if (layer.slotNumber == 1) AppStep.MAP_1 else AppStep.MAP_2)
                                        }
                                    },
                                    testTag = "tab_map_${layer.slotNumber}",
                                    horizontalPaddingDp = if (hasExtraLayers) 12 else 6,
                                    modifier = tabModifier,
                                )
                            }
                            StepTab(
                                selected = step == AppStep.PANTOGRAPH,
                                icon = Icons.Filled.Layers,
                                label = "${stepCirclePrefix(sortedLayers.size + 1)} প্যান্টাগ্রাফ",
                                accentColor = SurveyNavy,
                                onClick = { onStepSelect(AppStep.PANTOGRAPH) },
                                testTag = "tab_pantograph",
                                horizontalPaddingDp = if (hasExtraLayers) 12 else 6,
                                modifier = if (hasExtraLayers) Modifier else Modifier.weight(0.95f),
                            )
                        }
                        if (hasExtraLayers && tabScroll.canScrollForward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(20.dp)
                                    .height(44.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, SegmentedTrackBg.copy(alpha = 0.94f))
                                        )
                                    )
                            )
                        }
                    }
                }
            }
            }
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(SubtleBorder)
            )
        }
    }
}

@Composable
private fun StepTab(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    horizontalPaddingDp: Int = 6,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) accentColor else Color.Transparent,
        animationSpec = tween(160),
        label = "step_tab_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) PureWhite else MutedText,
        animationSpec = tween(160),
        label = "step_tab_fg",
    )
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(11.dp),
        shadowElevation = if (selected) 2.5.dp else 0.dp,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPaddingDp.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun stepCirclePrefix(index1Based: Int): String = when (index1Based) {
    1 -> "①"
    2 -> "②"
    3 -> "③"
    4 -> "④"
    5 -> "⑤"
    6 -> "⑥"
    7 -> "⑦"
    8 -> "⑧"
    9 -> "⑨"
    10 -> "⑩"
    else -> "${toBengaliDigits(index1Based)}."
}
