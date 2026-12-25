package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.SquareFoot
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun CadModeStrip(
    mode: CadMapMode,
    canUndo: Boolean,
    canRedo: Boolean,
    onSelectMode: (CadMapMode) -> Unit,
    onWeldBorders: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CadColors.Surface)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CadMapMode.entries.forEach { m ->
                val selected = mode == m
                FilterChip(
                    selected = selected,
                    onClick = { onSelectMode(m) },
                    label = {
                        Text(
                            m.bn,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CadColors.GoldSoft,
                        selectedLabelColor = CadColors.Gold,
                        containerColor = CadColors.SurfaceHigh,
                        labelColor = CadColors.TextSecondary,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = CadColors.Border,
                        selectedBorderColor = CadColors.Gold,
                    ),
                    modifier = Modifier.testTag("mode_${m.name.lowercase()}"),
                )
            }
            FilterChip(
                selected = false,
                onClick = onWeldBorders,
                label = {
                    Text("সীমানা মেলান", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = CadColors.SurfaceHigh,
                    labelColor = CadColors.Emerald,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = false,
                    borderColor = CadColors.Emerald.copy(alpha = 0.55f),
                    selectedBorderColor = CadColors.Emerald,
                ),
                modifier = Modifier.testTag("weld_shared_borders_chip"),
            )
        }
        IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.testTag("canvas_undo_button")) {
            Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "আনডু", tint = if (canUndo) CadColors.Gold else CadColors.TextMuted)
        }
        IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.testTag("canvas_redo_button")) {
            Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "রিডু", tint = if (canRedo) CadColors.Gold else CadColors.TextMuted)
        }
    }
}

@Composable
internal fun BoxScope.CadBeforeAfterOverlay(
    viewSize: IntSize,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
) {
    val density = LocalDensity.current
    val handleX = with(density) { (viewSize.width * splitFraction).toDp() }
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .offset(x = handleX - 24.dp)
            .width(48.dp)
            .pointerInput(viewSize.width) {
                detectHorizontalDragGestures { _, dragAmount ->
                    val w = viewSize.width.toFloat().coerceAtLeast(1f)
                    onSplitChange((splitFraction + dragAmount / w).coerceIn(0.05f, 0.95f))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.fillMaxHeight().width(2.5.dp).background(CadColors.Gold))
        Surface(modifier = Modifier.size(44.dp), shape = CircleShape, color = CadColors.Gold, shadowElevation = 6.dp) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.CompareArrows, contentDescription = "আগে-পরে স্লাইডার", tint = CadColors.OnGold, modifier = Modifier.size(24.dp))
            }
        }
    }
    Row(
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Surface(shape = RoundedCornerShape(8.dp), color = Color(0xCC1E1A14)) {
            Text("মূল স্ক্যান", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = Color(0xFFF3E6CA), style = MaterialTheme.typography.labelSmall)
        }
        Surface(shape = RoundedCornerShape(8.dp), color = Color(0xCC0D1117), border = BorderStroke(0.6.dp, CadColors.Gold.copy(alpha = 0.6f))) {
            Text("ডিজিটাল নকশা", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = CadColors.Gold, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun BoxScope.CadDrawChainChip(
    mode: CadMapMode,
    drawChainCount: Int,
    onStop: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CadColors.Surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, CadColors.Cyan.copy(alpha = 0.7f)),
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val unitLabel = if (mode == CadMapMode.FREE_LINE) "রেখা" else "বাহু"
            Text(
                if (drawChainCount > 0) "${BanglaDigits.toBn(drawChainCount.toString())}টি $unitLabel যুক্ত · থামাতে ডাবল-ট্যাপ"
                else "১ম বিন্দু বসেছে · পরের বিন্দু (থামাতে ডাবল-ট্যাপ)",
                style = MaterialTheme.typography.labelMedium,
                color = CadColors.Cyan,
            )
            TextButton(onClick = onStop, modifier = Modifier.testTag("cancel_draw_edge_point")) {
                Text(if (drawChainCount > 0) "শেষ" else "বাতিল", color = CadColors.Coral)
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
        color = CadColors.Surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, CadColors.Gold.copy(alpha = 0.7f)),
        shadowElevation = 8.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${BanglaDigits.toBn(selectedCount.toString())}টি প্লট বাছা · ${BanglaDigits.toBn(String.format(Locale.US, "%.2f", selDecimal))} শতক",
                    color = CadColors.Gold,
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
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.GoldSoft, contentColor = CadColors.Gold),
                    modifier = Modifier.weight(1f).testTag("batch_merge_button"),
                ) {
                    Icon(Icons.Outlined.MergeType, contentDescription = "জোড়া", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("জোড়া", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = onStraighten,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.SurfaceHighest, contentColor = CadColors.Cyan),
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
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.SurfaceHighest, contentColor = CadColors.TextPrimary),
                        modifier = Modifier.testTag("batch_kind_button"),
                    ) {
                        Icon(Icons.Outlined.Category, contentDescription = "ধরন", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = showKindMenu, onDismissRequest = { onShowKindMenuChange(false) }) {
                        DropdownMenuItem(text = { Text("সাধারণ প্লট হিসেবে") }, onClick = { onShowKindMenuChange(false); onSetKind(PlotKind.PLOT) })
                        DropdownMenuItem(text = { Text("রাস্তা/খাল হিসেবে") }, onClick = { onShowKindMenuChange(false); onSetKind(PlotKind.STRIP) })
                    }
                }
                FilledTonalButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = CadColors.Coral.copy(alpha = 0.16f), contentColor = CadColors.Coral),
                    modifier = Modifier.testTag("batch_delete_button"),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "বাদ দিন", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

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
) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Color(0xFF0E1219)).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (uncertainCount > 0) {
            CadToolbarAction(
                icon = Icons.Outlined.FactCheck,
                label = "দেখে নিন (${BanglaDigits.toBn(uncertainCount.toString())})",
                active = true, activeColor = CadColors.Gold, isHighlighted = true,
                testTag = "toolbar_review_dags", onClick = onOpenReview,
            )
        }
        CadToolbarAction(Icons.Outlined.Image, "মূল স্ক্যান", settings.showScan, enabled = hasScan, testTag = "toolbar_toggle_scan", onClick = onToggleScan)
        CadToolbarAction(Icons.Outlined.Compare, "আগে-পরে", settings.beforeAfter, enabled = hasScan, testTag = "toolbar_before_after", onClick = onToggleBeforeAfter)
        CadToolbarAction(Icons.Outlined.ColorLens, "রঙিন", settings.colorizePlots, testTag = "toolbar_toggle_colorize", onClick = onToggleColorize)
        CadToolbarAction(Icons.Outlined.Tag, "নম্বর", settings.showDags, testTag = "toolbar_toggle_dags", onClick = onToggleDags)
        CadToolbarAction(Icons.Outlined.SquareFoot, "শতক", settings.showArea, testTag = "toolbar_toggle_area", onClick = onToggleArea)
        CadToolbarAction(Icons.Outlined.Straighten, "বাহুর মাপ", settings.showSides, testTag = "toolbar_toggle_sides", onClick = onToggleSides)
        CadToolbarAction(Icons.Outlined.Tune, "সেটিংস", showSettingsSheet, testTag = "toolbar_settings", onClick = onOpenSettings)
    }
}

@Composable
private fun CadToolbarAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    activeColor: Color = CadColors.Gold,
    isHighlighted: Boolean = false,
    testTag: String,
    onClick: () -> Unit,
) {
    val bg = when {
        isHighlighted -> activeColor
        active -> activeColor.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val tint = when {
        !enabled -> CadColors.TextMuted.copy(alpha = 0.5f)
        isHighlighted -> CadColors.OnGold
        active -> activeColor
        else -> CadColors.TextSecondary
    }
    Surface(
        modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag).clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = if (active && !isHighlighted) BorderStroke(0.8.dp, activeColor.copy(alpha = 0.45f)) else null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
            Text(label, color = tint, fontSize = 11.sp, fontWeight = if (active || isHighlighted) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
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
            containerColor = CadColors.Surface,
            titleContentColor = CadColors.TextPrimary,
            textContentColor = CadColors.TextSecondary,
            title = { Text("${countBn}টি প্লট বাদ দেবেন?") },
            text = { Text("ভুল করে বাদ পড়লে উপরের আনডু বাটনে চাপলেই সাথে সাথে ফিরে আসবে।") },
            confirmButton = {
                Button(
                    onClick = onConfirmDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = CadColors.Coral, contentColor = CadColors.OnGold),
                    modifier = Modifier.testTag("confirm_batch_delete"),
                ) { Text("বাদ দিন") }
            },
            dismissButton = { TextButton(onClick = onDismissDelete) { Text("না") } },
        )
    }
    if (showStraighten) {
        AlertDialog(
            onDismissRequest = onDismissStraighten,
            containerColor = CadColors.Surface,
            titleContentColor = CadColors.TextPrimary,
            textContentColor = CadColors.TextSecondary,
            title = { Text("${countBn}টি প্লট সোজা করবেন?") },
            text = { Text("সোজা রেখার ওপর থাকা বাড়তি কোণাগুলো একসাথে বাদ যাবে। প্রয়োজনে আনডু করতে পারবেন।") },
            confirmButton = {
                Button(onClick = onConfirmStraighten, modifier = Modifier.testTag("confirm_batch_straighten")) { Text("হ্যাঁ, সোজা করুন") }
            },
            dismissButton = { TextButton(onClick = onDismissStraighten) { Text("না") } },
        )
    }
}

@Composable
internal fun CanvasSettingsSheetContent(
    settings: CadCanvasSettings,
    hasScan: Boolean,
    onChange: (CadCanvasSettings) -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("ক্যানভাস সেটিংস", style = MaterialTheme.typography.titleLarge, color = CadColors.TextPrimary)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("পেছনের রঙ", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CadCanvasSettings.BG_SWATCHES.forEach { (name, color) ->
                    val selected = settings.backgroundColor == color
                    Surface(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable {
                            val nextLine = if (name == "কাগজ" && settings.lineColor == CadColors.Gold) Color(0xFF111827)
                            else if (name != "কাগজ" && settings.lineColor == Color(0xFF111827)) CadColors.Gold else settings.lineColor
                            val nextDag = if (name == "কাগজ") Color(0xFF1E293B) else Color(0xFFFFE58F)
                            val nextArea = if (name == "কাগজ") Color(0xFF047857) else Color(0xFF94A3B8)
                            onChange(settings.copy(backgroundColor = color, lineColor = nextLine, dagColor = nextDag, areaColor = nextArea))
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = color,
                        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) CadColors.Gold else CadColors.Border),
                    ) {
                        Box(modifier = Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(name, color = if (name == "কাগজ") Color(0xFF111827) else CadColors.TextPrimary, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
        if (hasScan) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("পেছনের মূল নকশা কতটা স্পষ্ট", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
                    Text("${BanglaDigits.toBn((settings.scanOpacity * 100).roundToInt().toString())}%", color = CadColors.Gold, style = MaterialTheme.typography.labelLarge)
                }
                Slider(value = settings.scanOpacity, onValueChange = { onChange(settings.copy(scanOpacity = it, showScan = it > 0.02f)) }, valueRange = 0f..1f)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("লাইনের রঙ", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CadCanvasSettings.LINE_SWATCHES.forEach { c -> ColorDot(c, settings.lineColor == c) { onChange(settings.copy(lineColor = c)) } }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("নম্বরের রঙ", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CadCanvasSettings.TEXT_SWATCHES.forEach { c -> ColorDot(c, settings.dagColor == c) { onChange(settings.copy(dagColor = c)) } }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("রেখার পুরুত্ব", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
                Text(BanglaDigits.toBn(String.format(Locale.US, "%.1f", settings.strokeWidth)), color = CadColors.Gold, style = MaterialTheme.typography.labelLarge)
            }
            Slider(value = settings.strokeWidth, onValueChange = { onChange(settings.copy(strokeWidth = it)) }, valueRange = 0.8f..3.0f)
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("প্রতিটি প্লটে আলাদা রঙ", style = MaterialTheme.typography.bodyMedium, color = CadColors.TextPrimary)
            Switch(checked = settings.colorizePlots, onCheckedChange = { onChange(settings.copy(colorizePlots = it)) }, modifier = Modifier.testTag("settings_toggle_colorize"))
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("অমিলিত অতিরিক্ত রেখা দেখান", style = MaterialTheme.typography.bodyMedium, color = CadColors.TextPrimary)
            Switch(checked = settings.showRawLines, onCheckedChange = { onChange(settings.copy(showRawLines = it)) })
        }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
            Text("ঠিক আছে", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(34.dp)
            .clip(CircleShape)
            .background(color)
            .border(width = if (selected) 3.dp else 1.dp, color = if (selected) CadColors.Gold else CadColors.Border, shape = CircleShape)
            .clickable(onClick = onClick),
    )
}
