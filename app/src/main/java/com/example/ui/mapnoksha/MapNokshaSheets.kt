package com.example.ui.mapnoksha

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.example.ui.components.AppUserGuideSheet
import com.example.ui.components.GuideTool
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import com.example.model.COMMON_MOUZA_SCALES
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.formatMouzaScaleValue
import com.example.model.toBengaliDigits
import com.example.ui.theme.MapRed
import com.example.ui.theme.MapRedSoftBg
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapLayerBottomSheet(
    selectedLayer: NokshaMapLayerType,
    onSelectLayer: (NokshaMapLayerType) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.map_noksha_layer_sheet_title),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = SurveyNavy,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            NokshaMapLayerType.entries.forEach { layer ->
                val isSelected = layer == selectedLayer
                val icon = when (layer) {
                    NokshaMapLayerType.HYBRID -> Icons.Filled.SatelliteAlt
                    NokshaMapLayerType.SATELLITE -> Icons.Filled.Public
                    NokshaMapLayerType.OPEN_STREET_MAP -> Icons.Filled.Map
                    NokshaMapLayerType.TERRAIN -> Icons.Filled.Terrain
                }
                Surface(
                    color = if (isSelected) InfoBannerBg else SoftCanvasTint.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) SurveyNavy.copy(alpha = 0.65f) else SubtleBorder,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectLayer(layer) }
                        .testTag("layer_option_${layer.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) PureWhite else PureWhite.copy(alpha = 0.7f)),
                        ) {
                            Icon(imageVector = icon, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(21.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = layer.labelBn,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                                color = if (isSelected) SurveyNavy else BodyInk,
                            )
                            Text(
                                text = layer.subtitleBn,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = MutedText,
                            )
                        }
                        if (isSelected) {
                            Icon(imageVector = Icons.Filled.CheckCircle, contentDescription = "নির্বাচিত", tint = SurveyNavy, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MapNokshaHelpSheet(onDismiss: () -> Unit) {
    AppUserGuideSheet(
        initialTool = GuideTool.MAP_NOKSHA,
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapNokshaHistorySheet(
    entries: List<MapNokshaHistoryEntry>,
    onRestore: (MapNokshaHistoryEntry) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dateFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())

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
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.History, contentDescription = null, tint = SurveyNavy)
                Text(
                    text = "সংরক্ষিত নকশা হিস্ট্রি (${toBengaliDigits(entries.size)})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                    color = SurveyNavy,
                )
            }

            if (entries.isEmpty()) {
                Surface(
                    color = SoftCanvasTint,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "এখনো কোনো নকশা হিস্ট্রিতে সেভ হয়নি। ম্যাপে ২ বা ৪ পয়েন্ট মেলালেই স্বয়ংক্রিয়ভাবে এখানে সংরক্ষিত হবে।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedText,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    entries.forEach { entry ->
                        val layerCount = entry.extraLayers.size + 1
                        Surface(
                            color = SoftCanvasTint.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onRestore(entry) }
                                .testTag("history_entry_${entry.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = SurveyNavy,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (layerCount > 1) {
                                            Surface(
                                                color = MapGreenSoftBg,
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, MapGreen.copy(alpha = 0.4f)),
                                            ) {
                                                Text(
                                                    text = "${toBengaliDigits(layerCount)} লেয়ার",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                    color = MapGreen,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                )
                                            }
                                        }
                                    }
                                    val modeText = when (entry.modeName) {
                                        MapNokshaMode.ONE_POINT.name -> "১ পয়েন্ট"
                                        MapNokshaMode.FOUR_POINT.name -> "৪ পয়েন্ট"
                                        else -> "২ পয়েন্ট"
                                    }
                                    Text(
                                        text = "$modeText • ${toBengaliDigits(entry.mapPoints.size)} পিন • ${dateFmt.format(Date(entry.timestampMillis))}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MutedText,
                                    )
                                }
                                IconButton(onClick = { onDelete(entry.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapNokshaExportSheet(
    pdfExportScope: NokshaPdfExportScope = NokshaPdfExportScope.AUTO,
    onSelectPdfScope: (NokshaPdfExportScope) -> Unit = {},
    onExportKml: () -> Unit,
    onExportKmz: () -> Unit,
    onExportPdf: () -> Unit = {},
    onShareText: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "গুগল ম্যাপ / KML / KMZ ও PDF এক্সপোর্ট",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                color = SurveyNavy,
            )
            SourceOptionRow(
                icon = Icons.Filled.Public,
                title = "KMZ ফাইল এক্সপোর্ট (সঠিক প্রি-ওয়ার্প)",
                subtitle = "রোটেট ও ৪-পয়েন্ট ওয়ার্পসহ সব দৃশ্যমান লেয়ার নিখুঁত বসবে",
                containerColor = InfoBannerBg,
                iconTint = SurveyNavy,
                onClick = onExportKmz,
                testTag = "export_kmz_button",
            )
            SourceOptionRow(
                icon = Icons.Filled.Map,
                title = "KML ফাইল এক্সপোর্ট (দাগ ও পয়েন্ট)",
                subtitle = "শুধু পিন, দাগ বাউন্ডারি ও ফিতা মাপ",
                containerColor = MapGreenSoftBg,
                iconTint = MapGreen,
                onClick = onExportKml,
                testTag = "export_kml_button",
            )
            // High-resolution PDF export button with AUTO / FULL_OVERLAY / CURRENT_VIEW selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SourceOptionRow(
                    icon = Icons.Filled.PictureAsPdf,
                    title = "উচ্চ রেজুলেশন PDF তৈরি ও শেয়ার",
                    subtitle = "স্যাটেলাইট ম্যাপ, সব দৃশ্যমান নকশা ও মাপ • ${pdfExportScope.labelBn}",
                    containerColor = MapRedSoftBg,
                    iconTint = MapRed,
                    onClick = onExportPdf,
                    testTag = "export_pdf_button",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NokshaPdfExportScope.entries.forEach { option ->
                        val selected = pdfExportScope == option
                        Surface(
                            color = if (selected) SurveyNavy else SoftCanvasTint,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) SurveyNavy else SubtleBorder,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectPdfScope(option) }
                                .testTag("pdf_scope_${option.name.lowercase()}"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    text = option.labelBn,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp,
                                    ),
                                    color = if (selected) PureWhite else BodyInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            SourceOptionRow(
                icon = Icons.Filled.Share,
                title = "পরিমাপের সারসংক্ষেপ টেক্সট শেয়ার",
                subtitle = "শতাংশ, কাঠা, বর্গফুট ও Google Maps লিংক",
                containerColor = SoftCanvasTint,
                iconTint = BodyInk,
                onClick = onShareText,
                testTag = "export_text_button",
            )
        }
    }
}

@Composable
fun PickSheetSourceDialog(
    selectedScale: Float = DEFAULT_MOUZA_SCALE_INCHES,
    onSelectScale: (Float) -> Unit = {},
    onPickPdf: () -> Unit,
    onPickImage: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Text(
                text = "মৌজা নকশা নির্বাচন করুন",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "স্কেল (ডিফল্ট ১৬\" = ১ মাইল): ${formatMouzaScaleValue(selectedScale)}\"",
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
                                    .testTag("source_scale_${preset.toInt()}"),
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
                SourceOptionRow(
                    icon = Icons.Filled.PictureAsPdf,
                    title = "PDF নকশা ফাইল",
                    subtitle = "উচ্চ রেজোলিউশনের মৌজা PDF নিন",
                    containerColor = InfoBannerBg,
                    iconTint = SurveyNavy,
                    onClick = onPickPdf,
                    testTag = "source_pick_pdf",
                )
                SourceOptionRow(
                    icon = Icons.Filled.Image,
                    title = "গ্যালারি থেকে ছবি",
                    subtitle = "JPG বা PNG মৌজা নকশার ছবি নিন",
                    containerColor = MapGreenSoftBg,
                    iconTint = MapGreen,
                    onClick = onPickImage,
                    testTag = "source_pick_image",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("বন্ধ করুন", color = SurveyNavy, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
private fun SourceOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    containerColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        color = containerColor,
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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
            Column {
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
