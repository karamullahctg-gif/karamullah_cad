package com.mouza.vectorizer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * প্যান্টাগ্রাফের TopControlsHeader চিপ রো-এর মতো পরিষ্কার এডিট মোড স্ট্রিপ।
 */
@Composable
internal fun CadModeStrip(
    mode: CadMapMode,
    onSelectMode: (CadMapMode) -> Unit,
) {
    val extraActive = mode in CadMapMode.EXTRA_DRAW_MODES
    var showMoreDrawMenu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    Surface(
        color = CadColors.PureWhite,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CadMapMode.PRIMARY_MODES.forEach { m ->
                    val selected = mode == m
                    val bg by animateColorAsState(
                        targetValue = if (selected) CadColors.Navy else CadColors.SegmentedTrackBg,
                        animationSpec = tween(160),
                        label = "mode_bg_${m.name}",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) CadColors.PureWhite else CadColors.TextPrimary,
                        animationSpec = tween(160),
                        label = "mode_fg_${m.name}",
                    )
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(50),
                        shadowElevation = if (selected) 2.dp else 0.dp,
                        border = BorderStroke(1.dp, if (selected) CadColors.Navy else CadColors.Border),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { onSelectMode(m) }
                            .testTag("mode_${m.name.lowercase()}"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        ) {
                            Text(
                                m.bn,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = fg,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Box {
                    val moreBg by animateColorAsState(
                        targetValue = if (extraActive) CadColors.Navy else CadColors.SegmentedTrackBg,
                        animationSpec = tween(160),
                        label = "more_draw_bg",
                    )
                    val moreFg by animateColorAsState(
                        targetValue = if (extraActive) CadColors.PureWhite else CadColors.TextPrimary,
                        animationSpec = tween(160),
                        label = "more_draw_fg",
                    )
                    Surface(
                        color = moreBg,
                        shape = RoundedCornerShape(50),
                        shadowElevation = if (extraActive) 2.dp else 0.dp,
                        border = BorderStroke(1.dp, if (extraActive) CadColors.Navy else CadColors.Border),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { showMoreDrawMenu = true }
                            .testTag("mode_more_draw_chip"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        ) {
                            Text(
                                if (extraActive) mode.bn else "আরও আঁকা",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (extraActive) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = moreFg,
                                maxLines = 1,
                            )
                            Icon(
                                Icons.Outlined.ArrowDropDown,
                                contentDescription = "আরও আঁকার ধরন",
                                tint = moreFg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showMoreDrawMenu,
                        onDismissRequest = { showMoreDrawMenu = false },
                    ) {
                        CadMapMode.EXTRA_DRAW_MODES.forEach { em ->
                            DropdownMenuItem(
                                text = { Text(em.bn, fontWeight = if (mode == em) FontWeight.Bold else FontWeight.Normal) },
                                onClick = {
                                    showMoreDrawMenu = false
                                    onSelectMode(em)
                                },
                                modifier = Modifier.testTag("mode_${em.name.lowercase()}"),
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = CadColors.Border, thickness = 0.8.dp)
        }
    }
}

/**
 * বাগ-মুক্ত ও ৬০ fps স্মুথ আগে-পরে স্লাইডার।
 * splitState সরাসরি layout-phase offset-এ পড়া হয়, তাই টানার সময় কোনো recomposition হয় না।
 */
@Composable
internal fun BoxScope.CadBeforeAfterOverlay(
    viewSize: IntSize,
    splitState: MutableFloatState,
) {
    val halfWidthPx = with(LocalDensity.current) { 28.dp.roundToPx() }
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .offset {
                val x = (viewSize.width * splitState.floatValue).roundToInt() - halfWidthPx
                IntOffset(x, 0)
            }
            .width(56.dp)
            .pointerInput(viewSize.width) {
                detectHorizontalDragGestures { _, dragAmount ->
                    val w = viewSize.width.toFloat().coerceAtLeast(1f)
                    splitState.floatValue = (splitState.floatValue + dragAmount / w).coerceIn(0.05f, 0.95f)
                }
            }
            .testTag("before_after_slider_handle"),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.fillMaxHeight().width(3.dp).background(CadColors.Navy))
        Surface(
            modifier = Modifier.size(46.dp),
            shape = CircleShape,
            color = CadColors.Navy,
            border = BorderStroke(2.dp, CadColors.PureWhite),
            shadowElevation = 6.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.CompareArrows,
                    contentDescription = "আগে-পরে স্লাইডার",
                    tint = CadColors.PureWhite,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = CadColors.Navy.copy(alpha = 0.88f),
        ) {
            Text(
                "মূল স্ক্যান",
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                color = CadColors.PureWhite,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            )
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = CadColors.PureWhite.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, CadColors.Navy.copy(alpha = 0.35f)),
            shadowElevation = 2.dp,
        ) {
            Text(
                "ডিজিটাল নকশা",
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                color = CadColors.Navy,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            )
        }
    }
}

/**
 * প্যান্টাগ্রাফের CrossfadeOpacityBar-এর মতো লাইভ স্ক্যান-বনাম-ভেক্টর অপ্যাসিটি স্লাইডার।
 * ট্যাপ করে দ্রুত ০% (ভেক্টর) / ৫০% (দুটো) / ১০০% (স্ক্যান) করা যায়।
 */
@Composable
internal fun MouzaCrossfadeBar(
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pct = (opacity.coerceIn(0f, 1f) * 100f).roundToInt()
    Surface(
        color = CadColors.PureWhite,
        modifier = modifier.fillMaxWidth().zIndex(4f),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = CadColors.Border, thickness = 0.8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpacityChange(0f) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("crossfade_vector_button"),
                ) {
                    Text(
                        text = "ভেক্টর",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                        color = CadColors.Navy,
                        maxLines = 1,
                    )
                }
                Slider(
                    value = opacity.coerceIn(0f, 1f),
                    onValueChange = onOpacityChange,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = CadColors.Navy,
                        activeTrackColor = CadColors.Emerald,
                        inactiveTrackColor = CadColors.Navy.copy(alpha = 0.25f),
                    ),
                    modifier = Modifier.weight(1f).testTag("crossfade_opacity_slider"),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpacityChange(1f) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("crossfade_scan_button"),
                ) {
                    Text(
                        text = "স্ক্যান",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                        color = CadColors.Emerald,
                        maxLines = 1,
                    )
                }
                Surface(
                    color = if (pct == 50) CadColors.Navy else CadColors.InfoBannerBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (pct == 50) CadColors.Navy else CadColors.InfoBannerBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpacityChange(0.5f) }
                        .testTag("crossfade_reset_pill"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.widthIn(min = 44.dp).padding(horizontal = 7.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "${BanglaDigits.toBn(pct.toString())}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.5.sp),
                            color = if (pct == 50) CadColors.PureWhite else CadColors.Navy,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.CadDrawChainChip(
    mode: CadMapMode,
    drawChainCount: Int,
    curveHasCtrl: Boolean = false,
    onStop: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = CadColors.PureWhite.copy(alpha = 0.96f),
        border = BorderStroke(1.2.dp, CadColors.Cyan),
        shadowElevation = 4.dp,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val label = when {
                mode == CadMapMode.CURVE_LINE && curveHasCtrl -> "বাঁক বসেছে · শেষ বিন্দুতে ট্যাপ করুন"
                mode == CadMapMode.CURVE_LINE -> "১ম বিন্দু বসেছে · মাঝের বাঁকে ট্যাপ করুন"
                drawChainCount > 0 -> {
                    val unitLabel = if (mode == CadMapMode.FREE_LINE) "রেখা" else "বাহু"
                    "${BanglaDigits.toBn(drawChainCount.toString())}টি $unitLabel যুক্ত · থামাতে ডাবল-ট্যাপ"
                }
                else -> "১ম বিন্দু বসেছে · পরের বিন্দু (থামাতে ডাবল-ট্যাপ)"
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = CadColors.Cyan,
            )
            TextButton(onClick = onStop, modifier = Modifier.testTag("cancel_draw_edge_point")) {
                Text(if (drawChainCount > 0) "শেষ" else "বাতিল", color = CadColors.Coral, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun BoxScope.CadMultiSelectBar(
    selectedCount: Int,
    selDecimal: Double,
    showKindMenu: Boolean,
    onShowKindMenuChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    onMerge: () -> Unit,
    onStraighten: () -> Unit,
    onSetKind: (PlotKind) -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        shape = RoundedCornerShape(16.dp),
        color = CadColors.PureWhite.copy(alpha = 0.97f),
        border = BorderStroke(1.2.dp, CadColors.Navy.copy(alpha = 0.35f)),
        shadowElevation = 8.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${BanglaDigits.toBn(selectedCount.toString())}টি প্লট বাছা · ${BanglaDigits.toBn(String.format(Locale.US, "%.2f", selDecimal))} শতক",
                    color = CadColors.Navy,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.testTag("batch_clear_selection")) {
                    Text("বাদ দিন", color = CadColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = onMerge,
                    enabled = selectedCount >= 2,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.InfoBannerBg, contentColor = CadColors.Navy),
                    modifier = Modifier.weight(1f).testTag("batch_merge_button"),
                ) {
                    Icon(Icons.Outlined.MergeType, contentDescription = "জোড়া", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("জোড়া", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = onStraighten,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.EmeraldSoft, contentColor = CadColors.Emerald),
                    modifier = Modifier.weight(1f).testTag("batch_straighten_button"),
                ) {
                    Icon(Icons.Outlined.AutoFixHigh, contentDescription = "সোজা করো", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("সোজা", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
                Box {
                    FilledTonalButton(
                        onClick = { onShowKindMenuChange(true) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.SegmentedTrackBg, contentColor = CadColors.TextPrimary),
                        modifier = Modifier.testTag("batch_kind_button"),
                    ) {
                        Icon(Icons.Outlined.Category, contentDescription = "ধরন", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = showKindMenu, onDismissRequest = { onShowKindMenuChange(false) }) {
                        PlotKind.entries.forEach { k ->
                            DropdownMenuItem(text = { Text("${k.bn} হিসেবে") }, onClick = { onShowKindMenuChange(false); onSetKind(k) })
                        }
                    }
                }
                FilledTonalButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.CoralSoft, contentColor = CadColors.Coral),
                    modifier = Modifier.testTag("batch_delete_button"),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "বাদ দিন", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/**
 * প্যান্টাগ্রাফের BottomToolBar-এর আদলে গোলাকার পিল চিপ বার।
 */
@Composable
internal fun CadCanvasBottomToolbar(
    uncertainCount: Int,
    hasScan: Boolean,
    settings: CadCanvasSettings,
    showSettingsSheet: Boolean,
    onOpenReview: () -> Unit,
    onToggleScan: () -> Unit,
    onToggleBeforeAfter: () -> Unit,
    onToggleColorize: () -> Unit,
    onToggleDags: () -> Unit,
    onToggleArea: () -> Unit,
    onToggleSides: () -> Unit,
    onOpenSettings: () -> Unit,
    onExportClick: () -> Unit,
) {
    Surface(
        color = CadColors.PureWhite,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth().zIndex(4f),
    ) {
        Column(modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)) {
            HorizontalDivider(color = CadColors.Border, thickness = 0.8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (uncertainCount > 0) {
                    Surface(
                        color = CadColors.Amber,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenReview)
                            .testTag("toolbar_review_dags"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Outlined.FactCheck, contentDescription = "দেখে নিন", tint = CadColors.PureWhite, modifier = Modifier.size(16.dp))
                            Text(
                                "দেখে নিন (${BanglaDigits.toBn(uncertainCount.toString())})",
                                color = CadColors.PureWhite,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                            )
                        }
                    }
                }
                CadToolPill(Icons.Outlined.Image, "মূল স্ক্যান", settings.showScan, enabled = hasScan, activeBg = CadColors.Emerald, testTag = "toolbar_toggle_scan", onClick = onToggleScan)
                CadToolPill(Icons.Outlined.Compare, "আগে-পরে", settings.beforeAfter, enabled = hasScan, activeBg = CadColors.Navy, testTag = "toolbar_before_after", onClick = onToggleBeforeAfter)
                CadToolPill(Icons.Outlined.ColorLens, "রঙিন", settings.colorizePlots, activeBg = CadColors.Navy, testTag = "toolbar_toggle_colorize", onClick = onToggleColorize)
                CadToolPill(Icons.Outlined.Tag, "নম্বর", settings.showDags, activeBg = CadColors.Navy, testTag = "toolbar_toggle_dags", onClick = onToggleDags)
                CadToolPill(Icons.Outlined.SquareFoot, "শতক", settings.showArea, activeBg = CadColors.Emerald, testTag = "toolbar_toggle_area", onClick = onToggleArea)
                CadToolPill(Icons.Outlined.Straighten, "বাহুর মাপ", settings.showSides, activeBg = CadColors.Cyan, testTag = "toolbar_toggle_sides", onClick = onToggleSides)
                CadToolPill(Icons.Outlined.Tune, "সেটিংস", showSettingsSheet, activeBg = CadColors.Navy, testTag = "toolbar_settings", onClick = onOpenSettings)
                Surface(
                    color = CadColors.Navy,
                    shape = RoundedCornerShape(50),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onExportClick)
                        .testTag("toolbar_export_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = "এক্সপোর্ট", tint = CadColors.PureWhite, modifier = Modifier.size(16.dp))
                        Text("এক্সপোর্ট", color = CadColors.PureWhite, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CadToolPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    activeBg: Color = CadColors.Navy,
    testTag: String,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (active) activeBg else CadColors.PureWhite, animationSpec = tween(160), label = "${testTag}_bg")
    val fg by animateColorAsState(
        when {
            !enabled -> CadColors.TextMuted.copy(alpha = 0.5f)
            active -> CadColors.PureWhite
            else -> CadColors.Navy
        },
        animationSpec = tween(160),
        label = "${testTag}_fg",
    )
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        shadowElevation = if (active) 2.dp else 0.dp,
        border = BorderStroke(if (active) 1.2.dp else 1.dp, if (active) activeBg else CadColors.Border),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(16.dp))
            Text(label, color = fg, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
        }
    }
}

@Composable
internal fun CadBatchConfirmDialogs(
    selectedCount: Int,
    showDelete: Boolean,
    showStraighten: Boolean,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissStraighten: () -> Unit,
    onConfirmStraighten: () -> Unit,
) {
    val countBn = BanglaDigits.toBn(selectedCount.toString())
    if (showDelete) {
        AlertDialog(
            onDismissRequest = onDismissDelete,
            containerColor = CadColors.PureWhite,
            titleContentColor = CadColors.Navy,
            textContentColor = CadColors.TextSecondary,
            title = { Text("${countBn}টি প্লট বাদ দেবেন?", fontWeight = FontWeight.Bold) },
            text = { Text("ভুল করে বাদ পড়লে ডান-উপরের আনডু বাটনে চাপলেই সাথে সাথে ফিরে আসবে।") },
            confirmButton = {
                Button(
                    onClick = onConfirmDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = CadColors.Coral, contentColor = CadColors.PureWhite),
                    modifier = Modifier.testTag("confirm_batch_delete"),
                ) { Text("বাদ দিন") }
            },
            dismissButton = { TextButton(onClick = onDismissDelete) { Text("না", color = CadColors.Navy) } },
        )
    }
    if (showStraighten) {
        AlertDialog(
            onDismissRequest = onDismissStraighten,
            containerColor = CadColors.PureWhite,
            titleContentColor = CadColors.Navy,
            textContentColor = CadColors.TextSecondary,
            title = { Text("${countBn}টি প্লট সোজা করবেন?", fontWeight = FontWeight.Bold) },
            text = { Text("সোজা রেখার ওপর থাকা বাড়তি কোণাগুলো একসাথে বাদ যাবে। প্রয়োজনে আনডু করতে পারবেন।") },
            confirmButton = {
                Button(
                    onClick = onConfirmStraighten,
                    colors = ButtonDefaults.buttonColors(containerColor = CadColors.Navy, contentColor = CadColors.PureWhite),
                    modifier = Modifier.testTag("confirm_batch_straighten"),
                ) { Text("হ্যাঁ, সোজা করুন") }
            },
            dismissButton = { TextButton(onClick = onDismissStraighten) { Text("না", color = CadColors.Navy) } },
        )
    }
}

@Composable
internal fun CanvasSettingsSheetContent(
    settings: CadCanvasSettings,
    hasScan: Boolean,
    onChange: (CadCanvasSettings) -> Unit,
    onWeldBorders: () -> Unit = {},
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("ক্যানভাস সেটিংস", style = MaterialTheme.typography.titleLarge, color = CadColors.Navy)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("পেছনের রঙ", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CadCanvasSettings.BG_SWATCHES.forEach { (name, color) ->
                    val selected = settings.backgroundColor == color
                    val isDarkSwatch = name == "কালো"
                    Surface(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable {
                            val nextLine = if (isDarkSwatch) CadColors.CadGoldLine else CadColors.Navy
                            val nextDag = if (isDarkSwatch) Color(0xFFFFE58F) else CadColors.TextPrimary
                            val nextArea = if (isDarkSwatch) Color(0xFF94A3B8) else CadColors.Emerald
                            onChange(settings.copy(backgroundColor = color, lineColor = nextLine, dagColor = nextDag, areaColor = nextArea))
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = color,
                        border = BorderStroke(if (selected) 2.2.dp else 1.dp, if (selected) CadColors.Navy else CadColors.Border),
                    ) {
                        Box(modifier = Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(
                                name,
                                color = if (isDarkSwatch) Color(0xFFFFFFFF) else CadColors.TextPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
        if (hasScan) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("পেছনের মূল নকশা কতটা স্পষ্ট", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
                    Text("${BanglaDigits.toBn((settings.scanOpacity * 100).roundToInt().toString())}%", color = CadColors.Navy, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                Slider(value = settings.scanOpacity, onValueChange = { onChange(settings.copy(scanOpacity = it, showScan = it > 0.02f)) }, valueRange = 0f..1f)
            }
        }
        StyleSliderColorSection(
            "রেখার পুরুত্ব", BanglaDigits.toBn(String.format(Locale.US, "%.1f", settings.strokeWidth)),
            settings.strokeWidth, 0.8f..3.0f, { onChange(settings.copy(strokeWidth = it)) },
            "লাইনের রঙ", CadCanvasSettings.LINE_SWATCHES, settings.lineColor,
            { onChange(settings.copy(lineColor = it)) }, "settings_stroke_slider",
        )
        StyleSliderColorSection(
            "দাগ নম্বরের আকার", "${BanglaDigits.toBn(String.format(Locale.US, "%.1f", settings.dagFontScale))}×",
            settings.dagFontScale, 0.5f..2.2f, { onChange(settings.copy(dagFontScale = it)) },
            "দাগ নম্বরের রঙ", CadCanvasSettings.TEXT_SWATCHES, settings.dagColor,
            { onChange(settings.copy(dagColor = it)) }, "settings_dag_font_slider",
        )
        StyleSliderColorSection(
            "ক্ষেত্রফলের আকার", "${BanglaDigits.toBn(String.format(Locale.US, "%.1f", settings.areaFontScale))}×",
            settings.areaFontScale, 0.5f..2.2f, { onChange(settings.copy(areaFontScale = it)) },
            "ক্ষেত্রফলের রঙ", CadCanvasSettings.TEXT_SWATCHES, settings.areaColor,
            { onChange(settings.copy(areaColor = it)) }, "settings_area_font_slider",
        )
        StyleSliderColorSection(
            "বাহুর মাপের আকার", "${BanglaDigits.toBn(String.format(Locale.US, "%.1f", settings.sideFontScale))}×",
            settings.sideFontScale, 0.5f..2.2f, { onChange(settings.copy(sideFontScale = it)) },
            "বাহুর মাপের রঙ", CadCanvasSettings.TEXT_SWATCHES, settings.sideColor,
            { onChange(settings.copy(sideColor = it)) }, "settings_side_font_slider",
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("প্রতিটি প্লটে আলাদা রঙ", style = MaterialTheme.typography.bodyMedium, color = CadColors.TextPrimary)
            Switch(checked = settings.colorizePlots, onCheckedChange = { onChange(settings.copy(colorizePlots = it)) }, modifier = Modifier.testTag("settings_toggle_colorize"))
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("অমিলিত অতিরিক্ত রেখা দেখান", style = MaterialTheme.typography.bodyMedium, color = CadColors.TextPrimary)
            Switch(checked = settings.showRawLines, onCheckedChange = { onChange(settings.copy(showRawLines = it)) })
        }
        OutlinedButton(
            onClick = { onWeldBorders(); onDone() },
            border = BorderStroke(1.dp, CadColors.EmeraldBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = CadColors.Emerald),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_weld_borders_button"),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(Icons.Outlined.JoinFull, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("পুরো নকশার সীমানা মেলান (ডাবল বাহু ঠিক)", fontWeight = FontWeight.Bold)
        }
        Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(containerColor = CadColors.Navy, contentColor = CadColors.PureWhite),
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
        ) { Text("ঠিক আছে", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun StyleSliderColorSection(
    sliderLabel: String, valueText: String, value: Float, valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit, colorLabel: String, swatches: List<Color>, selectedColor: Color,
    onSelectColor: (Color) -> Unit, sliderTag: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(sliderLabel, style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            Text(valueText, color = CadColors.Navy, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = valueRange, modifier = Modifier.testTag(sliderTag))
        Text(colorLabel, style = MaterialTheme.typography.labelMedium, color = CadColors.TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            swatches.forEach { c -> ColorDot(c, selectedColor == c) { onSelectColor(c) } }
        }
        HorizontalDivider(color = CadColors.Border.copy(alpha = 0.6f), thickness = 0.6.dp)
    }
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.minimumInteractiveComponentSize().size(34.dp).clip(CircleShape).background(color)
            .border(width = if (selected) 3.dp else 1.dp, color = if (selected) CadColors.Navy else CadColors.Border, shape = CircleShape)
            .clickable(onClick = onClick),
    )
}
