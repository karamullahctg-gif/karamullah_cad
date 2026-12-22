package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.HybridExportKind
import com.example.data.HybridPdfExportResult
import com.example.model.COMMON_MOUZA_SCALES
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.MapColorOption
import com.example.model.MapLayer
import com.example.model.SavedSession
import com.example.model.formatMouzaScaleValue
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AddMapDialog(
    targetSlot: Int,
    selectedScale: Float = DEFAULT_MOUZA_SCALE_INCHES,
    onSelectScale: (Float) -> Unit = {},
    onDismiss: () -> Unit,
    onPickPdf: () -> Unit,
    onPickImage: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Text(
                text = "নকশা ${toBengaliDigits(targetSlot)} নির্বাচন করুন",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "নকশার স্কেল বেছে নিয়ে PDF বা ছবি খুলুন (ডিফল্ট ১৬\")।",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedText,
                )
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "স্কেল (ইঞ্চি = ১ মাইল): ${formatMouzaScaleValue(selectedScale)}\"",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = SurveyNavy,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        COMMON_MOUZA_SCALES.forEach { preset ->
                            val isSelected = kotlin.math.abs(selectedScale - preset) < 0.05f
                            Surface(
                                color = if (isSelected) SurveyNavy else InfoBannerBg,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (isSelected) SurveyNavy else InfoBannerBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onSelectScale(preset) }
                                    .testTag("add_map_scale_${preset.toInt()}"),
                            ) {
                                Text(
                                    text = "${formatMouzaScaleValue(preset)}\"",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) PureWhite else SurveyNavy,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
                PickerOptionCard(
                    icon = Icons.Filled.PictureAsPdf,
                    iconTint = MapRed,
                    title = "PDF নকশা খুলুন",
                    subtitle = "ডিভাইসের যেকোনো মৌজা PDF ফাইল",
                    onClick = {
                        onDismiss()
                        onPickPdf()
                    },
                    testTag = "pick_pdf_option",
                )
                PickerOptionCard(
                    icon = Icons.Filled.Image,
                    iconTint = SurveyNavy,
                    title = "গ্যালারি থেকে ছবি নিন",
                    subtitle = "JPG বা PNG স্ক্যান করা নকশা",
                    onClick = {
                        onDismiss()
                        onPickImage()
                    },
                    testTag = "pick_image_option",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("বন্ধ করুন", color = SurveyNavy)
            }
        },
    )
}

@Composable
private fun PickerOptionCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        color = InfoBannerBg.copy(alpha = 0.55f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = PureWhite,
                shape = CircleShape,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = BodyInk,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerOptionsBottomSheet(
    layer: MapLayer,
    onDismiss: () -> Unit,
    onColorSelect: (MapColorOption) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onVisibilityChange: () -> Unit,
    onLensCorrectionChange: (Float, Float) -> Unit = { _, _ -> },
    onEditPlacement: (() -> Unit)? = null,
    onEditPoints: (() -> Unit)? = null,
    onResetPoints: (() -> Unit)? = null,
    onRemoveLayer: (() -> Unit)? = null,
    onReplaceMap: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "নকশা ${toBengaliDigits(layer.slotNumber)} সেটিংস",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "রেখার রঙ নির্বাচন করুন",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = BodyInk,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MapColorOption.entries.forEach { option ->
                        val selected = layer.colorOption == option
                        Surface(
                            color = option.composeColor,
                            shape = CircleShape,
                            border = if (selected) BorderStroke(3.dp, SurveyNavy) else BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(42.dp)
                                .clip(CircleShape)
                                .clickable { onColorSelect(option) }
                                .testTag("color_option_${option.id}"),
                        ) {
                            if (selected) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = option.labelBn,
                                        tint = PureWhite,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "স্বচ্ছতা (Opacity)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = BodyInk,
                    )
                    Text(
                        text = "${toBengaliDigits((layer.opacity * 100).roundToInt())}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SurveyNavy,
                    )
                }
                Slider(
                    value = layer.opacity,
                    onValueChange = onOpacityChange,
                    valueRange = 0.15f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = layer.colorOption.composeColor,
                        activeTrackColor = layer.colorOption.composeColor,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "প্যান্টাগ্রাফে দেখান",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = BodyInk,
                )
                Switch(
                    checked = layer.isVisible,
                    onCheckedChange = { onVisibilityChange() },
                )
            }

            // Camera Lens Distortion Correction (Barrel / Pincushion fix for phone photos)
            if (layer.isLoaded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "ক্যামেরা লেন্স কারেকশন (ছবি সোজা)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = SurveyNavy,
                        )
                        if (layer.hasLensCorrection) {
                            TextButton(
                                onClick = { onLensCorrectionChange(0f, 0f) },
                                modifier = Modifier.testTag("lens_reset_button"),
                            ) {
                                Text("রিসেট", color = MapRed)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val presets = listOf(
                            Triple("বন্ধ", 0f, 0f),
                            Triple("মোবাইল ওয়াইড", -0.12f, 0.02f),
                            Triple("বেশি বাঁকা", -0.22f, 0.04f),
                            Triple("পিনকুশন", 0.12f, 0f),
                        )
                        presets.forEachIndexed { idx, (label, pk1, pk2) ->
                            val selected = kotlin.math.abs(layer.lensK1 - pk1) < 0.01f &&
                                kotlin.math.abs(layer.lensK2 - pk2) < 0.01f
                            Surface(
                                color = if (selected) SurveyNavy else InfoBannerBg,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (selected) SurveyNavy else InfoBannerBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onLensCorrectionChange(pk1, pk2) }
                                    .testTag("lens_preset_$idx"),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) PureWhite else SurveyNavy,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "বক্রতা (K1 — বাঁকা ধার)",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = BodyInk,
                            )
                            Text(
                                text = toBengaliDigits("%.2f".format(layer.lensK1)),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = SurveyNavy,
                            )
                        }
                        Slider(
                            value = layer.lensK1,
                            onValueChange = { onLensCorrectionChange(it, layer.lensK2) },
                            valueRange = -0.40f..0.40f,
                            colors = SliderDefaults.colors(
                                thumbColor = SurveyNavy,
                                activeTrackColor = SurveyNavy,
                            ),
                            modifier = Modifier.testTag("lens_k1_slider"),
                        )
                    }
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "সূক্ষ্ম ধার ঠিক (K2)",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = BodyInk,
                            )
                            Text(
                                text = toBengaliDigits("%.2f".format(layer.lensK2)),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = SurveyNavy,
                            )
                        }
                        Slider(
                            value = layer.lensK2,
                            onValueChange = { onLensCorrectionChange(layer.lensK1, it) },
                            valueRange = -0.20f..0.20f,
                            colors = SliderDefaults.colors(
                                thumbColor = SurveyNavy,
                                activeTrackColor = SurveyNavy,
                            ),
                            modifier = Modifier.testTag("lens_k2_slider"),
                        )
                    }
                }
            }

            if (layer.isLoaded && (onEditPlacement != null || onEditPoints != null || onResetPoints != null || onRemoveLayer != null)) {
                HorizontalDivider(color = SubtleBorder)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "অবস্থান ও পয়েন্ট ব্যবস্থাপনা",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = SurveyNavy,
                    )
                    if (onEditPlacement != null) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onEditPlacement()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("layer_edit_placement_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Filled.OpenWith, contentDescription = null, modifier = Modifier.size(18.dp), tint = SurveyNavy)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("স্কেল ও অবস্থান পরিবর্তন", color = SurveyNavy)
                        }
                    }
                    if (onEditPoints != null) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onEditPoints()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("layer_edit_points_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Filled.EditLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp), tint = MapGreen)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("ম্যানুয়াল পয়েন্ট ঠিক করুন", color = MapGreen)
                        }
                    }
                    if (onResetPoints != null && layer.points.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onResetPoints()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("layer_reset_points_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp), tint = SurveyNavy)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("এই নকশার পয়েন্ট রিসেট করুন", color = SurveyNavy)
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onReplaceMap()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("layer_replace_map_button"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("এই নকশা পরিবর্তন করুন (PDF / ছবি)")
            }

            if (onRemoveLayer != null && layer.isLoaded) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onRemoveLayer()
                    },
                    border = BorderStroke(1.dp, MapRed.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("layer_remove_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp), tint = MapRed)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("এই নকশা মুছে ফেলুন", color = MapRed, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun HistoryDialog(
    history: List<SavedSession>,
    onDismiss: () -> Unit,
    onSaveCurrent: () -> Unit,
    onDelete: (String) -> Unit,
) {
    val formatter = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "সংরক্ষিত ইতিহাস",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                )
                IconButton(onClick = onSaveCurrent) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = "বর্তমান কাজ সেভ করুন", tint = MapGreen)
                }
            }
        },
        text = {
            if (history.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Layers, contentDescription = null, tint = MutedText, modifier = Modifier.size(36.dp))
                    Text(
                        text = "কোনো সংরক্ষিত সেশন নেই",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedText,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(history, key = { it.id }) { session ->
                        Surface(
                            color = InfoBannerBg.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${session.map1Name} বনাম ${session.map2Name}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = BodyInk,
                                    )
                                    Text(
                                        text = "${session.mode.labelBn} • ${formatter.format(Date(session.timestampMillis))}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MutedText,
                                    )
                                }
                                IconButton(onClick = { onDelete(session.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছে ফেলুন", tint = MapRed)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("বন্ধ করুন", color = SurveyNavy)
            }
        },
    )
}

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    AppUserGuideSheet(
        initialTool = GuideTool.PANTOGRAPH,
        onDismiss = onDismiss,
    )
}

@Composable
fun ExportPdfSuccessDialog(
    result: HybridPdfExportResult,
    onDismiss: () -> Unit,
    onShareWhatsApp: () -> Unit,
    onShareOther: () -> Unit,
) {
    val sizeMb = result.fileSizeBytes / (1024f * 1024f)
    val sizeText = if (sizeMb >= 1f) {
        "${toBengaliDigits("%.1f".format(sizeMb))} MB"
    } else {
        "${toBengaliDigits((result.fileSizeBytes / 1024L).coerceAtLeast(1L).toInt())} KB"
    }
    val resText = if (result.exportKind == HybridExportKind.VECTOR_MERGE) {
        "অসীম জুম (আসল ভেক্টর)"
    } else {
        "${toBengaliDigits(result.effectiveDpi)} DPI (${toBengaliDigits(result.outputWidthPx)}×${toBengaliDigits(result.outputHeightPx)} px)"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PictureAsPdf,
                    contentDescription = null,
                    tint = MapRed,
                )
                Text(
                    text = "PDF প্রস্তুত হয়েছে",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = InfoBannerBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = result.exportKind.labelBn,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = SurveyNavy,
                        )
                        Text(
                            text = "রেজোলিউশন: $resText",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                            color = BodyInk,
                        )
                        Text(
                            text = "ফাইল সাইজ: $sizeText",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                            color = BodyInk,
                        )
                        Text(
                            text = "অবস্থান: ${result.savedLocationLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = "ডকুমেন্ট হিসেবে WhatsApp-এ পাঠালে কোয়ালিটি একটুও কমবে না।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                )
                Button(
                    onClick = {
                        onDismiss()
                        onShareWhatsApp()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("share_whatsapp_pdf_button"),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("WhatsApp-এ পাঠান", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onShareOther()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("share_other_pdf_button"),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("অন্য অ্যাপে শেয়ার করুন", color = SurveyNavy)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("বন্ধ করুন", color = SurveyNavy)
            }
        },
    )
}

