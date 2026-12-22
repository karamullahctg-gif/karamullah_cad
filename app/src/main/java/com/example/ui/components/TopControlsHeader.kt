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
import androidx.compose.material.icons.outlined.Info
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
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.InfoBannerText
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

                // Row 2: Soft blue contextual guidance banner
                val guidanceText = buildGuidanceText(
                    step = step,
                    mode = mode,
                    map1 = map1,
                    map2 = map2,
                    anchorName = anchorTabLabel ?: "নকশা ১",
                    targetName = targetTabLabel ?: "নকশা ২",
                    anchorPts = anchorPointsCount ?: map1.points.size,
                    targetPts = targetPointsCount ?: map2.points.size,
                )
                Surface(
                    color = InfoBannerBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, InfoBannerBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = InfoBannerText,
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = guidanceText,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            ),
                            color = InfoBannerText,
                        )
                    }
                }

                // Row 3: 3-Step Tab Bar
                Surface(
                    color = SegmentedTrackBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        val pts1 = anchorPointsCount ?: map1.points.size
                        val pts2 = targetPointsCount ?: map2.points.size
                        val label1 = anchorTabLabel ?: "নকশা ১"
                        val label2 = targetTabLabel ?: "নকশা ২"
                        val m1Badge = if (mode == TransformMode.MULTI_POINT) {
                            "${toBengaliDigits(pts1)}/${toBengaliDigits(mode.maxPoints)}"
                        } else {
                            "${toBengaliDigits(pts1)}/${toBengaliDigits(mode.pointCount)}"
                        }
                        val m2Badge = if (mode == TransformMode.MULTI_POINT) {
                            "${toBengaliDigits(pts2)}/${toBengaliDigits(mode.maxPoints)}"
                        } else {
                            "${toBengaliDigits(pts2)}/${toBengaliDigits(mode.pointCount)}"
                        }
                        StepTab(
                            selected = step == AppStep.MAP_1,
                            icon = Icons.Filled.Architecture,
                            label = "① $label1 ($m1Badge)",
                            accentColor = MapRed,
                            onClick = { onStepSelect(AppStep.MAP_1) },
                            testTag = "tab_map_1",
                            modifier = Modifier.weight(1f),
                        )
                        StepTab(
                            selected = step == AppStep.MAP_2,
                            icon = Icons.Filled.Compare,
                            label = "② $label2 ($m2Badge)",
                            accentColor = map2.colorOption.composeColor,
                            onClick = { onStepSelect(AppStep.MAP_2) },
                            testTag = "tab_map_2",
                            modifier = Modifier.weight(1f),
                        )
                        StepTab(
                            selected = step == AppStep.PANTOGRAPH,
                            icon = Icons.Filled.Layers,
                            label = "③ প্যান্টাগ্রাফ",
                            accentColor = SurveyNavy,
                            onClick = { onStepSelect(AppStep.PANTOGRAPH) },
                            testTag = "tab_pantograph",
                            modifier = Modifier.weight(0.95f),
                        )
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
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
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

private fun buildGuidanceText(
    step: AppStep,
    mode: TransformMode,
    map1: MapLayer,
    map2: MapLayer,
    anchorName: String = "নকশা ১",
    targetName: String = "নকশা ২",
    anchorPts: Int = map1.points.size,
    targetPts: Int = map2.points.size,
): String {
    val minPts = mode.pointCount
    val maxPts = mode.maxPoints
    val isMulti = mode == TransformMode.MULTI_POINT
    return when (step) {
        AppStep.MAP_1 -> {
            when {
                !map1.isLoaded -> "প্রথমে $anchorName (PDF বা ছবি) নির্বাচন করুন"
                anchorPts < minPts -> {
                    val next = toBengaliDigits(anchorPts + 1)
                    if (isMulti) {
                        "$anchorName-এ ${next}নং পয়েন্ট দিন (ন্যূনতম ${toBengaliDigits(minPts)}টি, সর্বোচ্চ ${toBengaliDigits(maxPts)}টি)"
                    } else {
                        "$anchorName-এ $targetName-এর জন্য ${next}নং পয়েন্ট দিন (রাস্তার বা প্লটের কোণা)"
                    }
                }
                isMulti && anchorPts < maxPts -> {
                    "$anchorName-এ ${toBengaliDigits(anchorPts)}টি পয়েন্ট হয়েছে — আরও দিতে পারেন অথবা ② $targetName ট্যাবে যান"
                }
                !map2.isLoaded -> "$anchorName প্রস্তুত! এবার ② $targetName ট্যাবে গিয়ে পরের নকশা লোড করুন"
                else -> "$anchorName-এর সব পয়েন্ট বসানো শেষ — ② $targetName ট্যাবে গিয়ে পয়েন্ট দিন"
            }
        }
        AppStep.MAP_2 -> {
            when {
                !map2.isLoaded -> "পরের নকশা (RS/BS/CS PDF বা ছবি) যোগ করতে নিচের বাটনে চাপ দিন"
                targetPts < minPts -> {
                    val next = toBengaliDigits(targetPts + 1)
                    "$targetName-এ একই জায়গার ${next}নং পয়েন্ট দিন ($anchorName-এর সাথে মিল রেখে)"
                }
                isMulti && targetPts < maxPts -> {
                    "$targetName-এ ${toBengaliDigits(targetPts)}টি পয়েন্ট হয়েছে — আরও দিতে পারেন অথবা ③ প্যান্টাগ্রাফে যান"
                }
                else -> "সব পয়েন্ট প্রস্তুত! ③ প্যান্টাগ্রাফে গিয়ে সুপারইম্পোজ দেখুন"
            }
        }
        AppStep.PANTOGRAPH -> {
            when {
                !map2.isLoaded -> "সুপারইম্পোজ দেখতে নকশা ২ লোড করে পয়েন্ট দিন"
                anchorPts < minPts || targetPts < minPts ->
                    "নিখুঁতভাবে মেলাতে উভয় নকশায় ন্যূনতম ${toBengaliDigits(minPts)}টি করে পয়েন্ট দিন"
                isMulti -> "লিস্ট-স্কয়ারস মেলানো প্রস্তুত — উপরের ব্যাজে ট্যাপ করে RMSE ত্রুটি রিপোর্ট দেখুন"
                else -> "নকশাগুলো মেলানো হয়েছে — উপরের ব্যাজে ট্যাপ করে মান রিপোর্ট দেখুন"
            }
        }
    }
}
