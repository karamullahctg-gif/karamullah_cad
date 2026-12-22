package com.example.ui.mapnoksha

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.COMMON_MOUZA_SCALES
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.formatMouzaScaleShort
import com.example.model.formatMouzaScaleValue
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SegmentedTrackBg
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtraSheetsBottomSheet(
    activeSheetName: String,
    activeLayerTag: String,
    activeInkStyle: NokshaInkStyle,
    activeOpacity: Float,
    activeVisible: Boolean,
    activeLocked: Boolean,
    activeSheetScale: Float = DEFAULT_MOUZA_SCALE_INCHES,
    extraSheets: List<GeoReferencedSheet>,
    onActiveOpacityChange: (Float) -> Unit,
    onOpacityChangeFinished: () -> Unit = {},
    onActiveToggleVisible: () -> Unit,
    onActiveToggleLock: () -> Unit,
    onActiveSetTag: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onUpdateOpacity: (String, Float) -> Unit,
    onToggleLock: (String) -> Unit,
    onSetTag: (String, String) -> Unit,
    onMoveOrder: (String, Boolean) -> Unit,
    onActivate: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAddAnother: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var renamingTargetId by remember { mutableStateOf<String?>(null) }
    var renamingInitial by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val count = extraSheets.size + if (activeSheetName.isNotBlank()) 1 else 0
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Layers, contentDescription = null, tint = SurveyNavy)
                Text(
                    text = "নকশা লেয়ার ম্যানেজার (${toBengaliDigits(count)}/${toBengaliDigits(MapNokshaUiState.MAX_EXTRA_LAYERS + 1)})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.5.sp),
                    color = SurveyNavy,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (activeSheetName.isNotBlank()) {
                    LayerCard(
                        title = activeSheetName,
                        tag = activeLayerTag,
                        subtitle = "সক্রিয় লেয়ার (HD জুম ও এডজাস্ট) • স্কেল: ${formatMouzaScaleShort(activeSheetScale)} • ${activeInkStyle.labelBn}",
                        color = activeInkStyle.composeColor,
                        opacity = activeOpacity,
                        isVisible = activeVisible,
                        isLocked = activeLocked,
                        isActive = true,
                        canMoveUp = false,
                        canMoveDown = false,
                        onOpacityChange = onActiveOpacityChange,
                        onOpacityChangeFinished = onOpacityChangeFinished,
                        onToggleVisible = onActiveToggleVisible,
                        onToggleLock = onActiveToggleLock,
                        onQuickTag = onActiveSetTag,
                        onRenameClick = {
                            renamingTargetId = "__ACTIVE__"
                            renamingInitial = activeLayerTag.ifBlank { activeSheetName }
                        },
                        onMoveUp = {},
                        onMoveDown = {},
                        onActivate = {},
                        onDelete = null,
                    )
                }

                // Render stacked layers top-to-bottom (last drawn sits just beneath active)
                extraSheets.asReversed().forEachIndexed { revIdx, sheet ->
                    val actualIdx = extraSheets.lastIndex - revIdx
                    LayerCard(
                        title = sheet.fileName,
                        tag = sheet.labelTag,
                        subtitle = "${sheet.mode.labelBn} • স্কেল: ${formatMouzaScaleShort(sheet.scaleInchesPerMile)} • দাগ: ${sheet.inkStyle.labelBn}",
                        color = sheet.inkStyle.composeColor,
                        opacity = sheet.opacity,
                        isVisible = sheet.isVisible,
                        isLocked = sheet.isLocked,
                        isActive = false,
                        canMoveUp = actualIdx < extraSheets.lastIndex,
                        canMoveDown = actualIdx > 0,
                        onOpacityChange = { onUpdateOpacity(sheet.id, it) },
                        onOpacityChangeFinished = onOpacityChangeFinished,
                        onToggleVisible = { onToggleVisibility(sheet.id) },
                        onToggleLock = { onToggleLock(sheet.id) },
                        onQuickTag = { onSetTag(sheet.id, it) },
                        onRenameClick = {
                            renamingTargetId = sheet.id
                            renamingInitial = sheet.labelTag.ifBlank { sheet.fileName }
                        },
                        onMoveUp = { onMoveOrder(sheet.id, true) },
                        onMoveDown = { onMoveOrder(sheet.id, false) },
                        onActivate = { onActivate(sheet.id) },
                        onDelete = { onRemove(sheet.id) },
                    )
                }
            }

            Surface(
                color = MapGreenSoftBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MapGreen.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = {
                        onDismiss()
                        onAddAnother()
                    })
                    .testTag("extra_sheets_add_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "+ নতুন লেয়ার যোগ করুন (CS / RS / BS / পাশের মৌজা)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                        color = MapGreen,
                    )
                }
            }
        }
    }

    if (renamingTargetId != null) {
        TextRenameDialog(
            title = "লেয়ারের নাম দিন",
            hint = "যেমন: CS সিট-১, RS নকশা, BS",
            initialValue = renamingInitial,
            onConfirm = { newName ->
                if (renamingTargetId == "__ACTIVE__") onActiveSetTag(newName)
                else renamingTargetId?.let { onSetTag(it, newName) }
                renamingTargetId = null
            },
            onDismiss = { renamingTargetId = null },
        )
    }
}

@Composable
private fun LayerCard(
    title: String,
    tag: String,
    subtitle: String,
    color: Color,
    opacity: Float,
    isVisible: Boolean,
    isLocked: Boolean,
    isActive: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpacityChange: (Float) -> Unit,
    onOpacityChangeFinished: () -> Unit = {},
    onToggleVisible: () -> Unit,
    onToggleLock: () -> Unit,
    onQuickTag: (String) -> Unit,
    onRenameClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onActivate: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    Surface(
        color = if (isActive) InfoBannerBg else SoftCanvasTint.copy(alpha = 0.7f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, if (isActive) SurveyNavy.copy(alpha = 0.45f) else SubtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(color))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (tag.isNotBlank()) {
                            Surface(
                                color = SurveyNavy,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                    color = PureWhite,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 13.5.sp),
                            color = if (isVisible) SurveyNavy else MutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MutedText,
                    )
                }
                IconButton(onClick = onRenameClick) {
                    Icon(Icons.Filled.Edit, contentDescription = "নাম বদলান", tint = MutedText, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onToggleLock) {
                    Icon(
                        imageVector = if (isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = if (isLocked) "আনলক" else "লক",
                        tint = if (isLocked) Color(0xFFD97706) else MutedText,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onToggleVisible) {
                    Icon(
                        imageVector = if (isVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (isVisible) "লুকান" else "দেখান",
                        tint = if (isVisible) SurveyNavy else MutedText,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Quick tag chips (CS, SA, RS, BS, মৌজা)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MapNokshaUiState.LAYER_QUICK_TAGS.forEach { preset ->
                    val selected = tag.equals(preset, ignoreCase = true)
                    Surface(
                        color = if (selected) SurveyNavy else PureWhite,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, if (selected) SurveyNavy else SubtleBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable { onQuickTag(preset) },
                    ) {
                        Text(
                            text = preset,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.5.sp),
                            color = if (selected) PureWhite else BodyInk,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // Per-layer Opacity slider (0% -> 100%)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "নকশা",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = MutedText,
                )
                Slider(
                    value = opacity.coerceIn(0f, 1f),
                    onValueChange = onOpacityChange,
                    onValueChangeFinished = onOpacityChangeFinished,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = SurveyNavy,
                        activeTrackColor = SurveyNavy,
                        inactiveTrackColor = SegmentedTrackBg,
                    ),
                    modifier = Modifier.weight(1f).height(26.dp),
                )
                Text(
                    text = "${toBengaliDigits((opacity * 100f).roundToInt())}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                )
            }

            // Secondary actions for non-active layers: Activate, Up/Down Order, Delete
            if (!isActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        color = SurveyNavy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onActivate),
                    ) {
                        Text(
                            text = "সক্রিয় করুন (এডজাস্ট)",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                            color = PureWhite,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                        Icon(
                            Icons.Filled.ArrowUpward,
                            contentDescription = "উপরে তুলুন",
                            tint = if (canMoveUp) SurveyNavy else MutedText.copy(alpha = 0.3f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                        Icon(
                            Icons.Filled.ArrowDownward,
                            contentDescription = "নিচে নামান",
                            tint = if (canMoveDown) SurveyNavy else MutedText.copy(alpha = 0.3f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (onDelete != null) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TextRenameDialog(
    title: String,
    hint: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
        },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.take(28) },
                placeholder = { Text(hint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("rename_input_field"),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }) {
                Text("সংরক্ষণ", color = MapGreen, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("বাতিল", color = MutedText)
            }
        },
    )
}

@Composable
fun SingleMapScaleDialog(
    currentScale: Float,
    onSave: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var scaleText by remember(currentScale) {
        mutableStateOf(
            if (currentScale % 1f == 0f) currentScale.toInt().toString()
            else "%.1f".format(currentScale)
        )
    }
    val parsed = remember(scaleText) {
        val ascii = buildString(scaleText.length) {
            for (ch in scaleText) {
                if (ch in '০'..'৯') append(('0'.code + (ch.code - '০'.code)).toChar())
                else append(ch)
            }
        }
        ascii.toFloatOrNull()?.takeIf { it in 1f..500f }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Straighten, contentDescription = null, tint = SurveyNavy)
                Text(
                    text = "নকশার স্কেল (ইঞ্চি = ১ মাইল)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "বাই ডিফল্ট ১৬\" থাকে। ভিন্ন স্কেল হলে নিচ থেকে বেছে নিন বা নিজে লিখুন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    COMMON_MOUZA_SCALES.forEach { preset ->
                        val selected = parsed != null && kotlin.math.abs(parsed - preset) < 0.05f
                        Surface(
                            color = if (selected) SurveyNavy else InfoBannerBg,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, if (selected) SurveyNavy else InfoBannerBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { scaleText = preset.toInt().toString() }
                                .testTag("map_scale_preset_${preset.toInt()}"),
                        ) {
                            Text(
                                text = "${formatMouzaScaleValue(preset)}\"",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) PureWhite else SurveyNavy,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = scaleText,
                    onValueChange = { raw ->
                        scaleText = raw.filter { it.isDigit() || it == '.' || it in '০'..'৯' }.take(6)
                    },
                    label = { Text("কাস্টম স্কেল (ইঞ্চি)") },
                    placeholder = { Text("যেমন: 16 বা 32") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("map_scale_custom_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null,
                onClick = { parsed?.let(onSave) },
                modifier = Modifier.testTag("map_scale_save_button"),
            ) {
                Text("সংরক্ষণ", color = if (parsed != null) MapGreen else MutedText, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("বাতিল", color = MutedText)
            }
        },
    )
}
