package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MapLayer
import com.example.model.toBengaliDigits
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OriginalExportCenterSheet(
    layers: List<MapLayer>,
    isBusy: Boolean,
    onExportCombinedDownload: () -> Unit,
    onExportCombinedWhatsApp: () -> Unit,
    onExportBundleDownload: () -> Unit,
    onExportBundleWhatsApp: () -> Unit,
    onExportSingleDownload: (MapLayer) -> Unit,
    onExportSingleWhatsApp: (MapLayer) -> Unit,
    onOpenA4Report: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val loadedLayers = layers.filter { it.isLoaded }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.PictureAsPdf,
                    contentDescription = null,
                    tint = SurveyNavy,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "অরিজিনাল রেজুলেশন এক্সপোর্ট ও শেয়ার",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = SurveyNavy,
                    )
                    Text(
                        text = "হোয়াটসঅ্যাপে ডকুমেন্ট/PDF হিসেবে যাবে — কোয়ালিটি কমবে না",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন", tint = MutedText)
                }
            }

            // 1) Full Combined Superimposed Map
            ExportActionCard(
                icon = Icons.Filled.Layers,
                accentColor = SurveyNavy,
                title = "জোড়া লাগানো সম্পূর্ণ নকশা",
                subtitle = "সব দৃশ্যমান নকশা মেলানো অবস্থায় পূর্ণ রেজুলেশন PDF",
                busy = isBusy,
                downloadTag = "export_combined_download",
                whatsAppTag = "export_combined_whatsapp",
                onDownload = onExportCombinedDownload,
                onWhatsApp = onExportCombinedWhatsApp,
            )

            // 2) All-in-One Multi-Page Original Bundle
            if (loadedLayers.size >= 2) {
                ExportActionCard(
                    icon = Icons.Filled.FolderCopy,
                    accentColor = Color(0xFFD98200),
                    title = "সবগুলো একসাথে (বান্ডেল PDF)",
                    subtitle = "পৃষ্ঠা ১: জোড়া নকশা + বাকি সব পৃষ্ঠা: আলাদা অরিজিনাল নকশা",
                    busy = isBusy,
                    downloadTag = "export_bundle_download",
                    whatsAppTag = "export_bundle_whatsapp",
                    onDownload = onExportBundleDownload,
                    onWhatsApp = onExportBundleWhatsApp,
                )
            }

            // 3) Each Map Separately at True Original Resolution
            Text(
                text = "প্রত্যেকটি ম্যাপ আলাদা আলাদা (হুবহু অরিজিনাল):",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
                modifier = Modifier.padding(top = 4.dp),
            )
            loadedLayers.forEach { layer ->
                val badge = if (layer.isPdf) "হুবহু অরিজিনাল PDF" else "পূর্ণ রেজুলেশন ছবি → PDF"
                Surface(
                    color = Color(0xFFF8FAFC),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(layer.colorOption.composeColor)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "নকশা ${toBengaliDigits(layer.slotNumber)} (${layer.colorOption.labelBn}) — ${layer.fileName.ifBlank { "নকশা" }}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = SurveyNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = MapGreen,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onExportSingleDownload(layer) },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, InfoBannerBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_single_download_${layer.slotNumber}"),
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = SurveyNavy)
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("ডাউনলোড", color = SurveyNavy, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Button(
                                onClick = { onExportSingleWhatsApp(layer) },
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = MapGreen, contentColor = PureWhite),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_single_whatsapp_${layer.slotNumber}"),
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("WhatsApp", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // 4) Shortcut to A4 Cropped/Zoomed Survey Report
            Surface(
                color = MapGreenSoftBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MapGreenBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.Description, contentDescription = null, tint = MapGreen, modifier = Modifier.size(22.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ক্রপ অংশের A4 সার্ভে প্রতিবেদন",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = SurveyNavy,
                        )
                        Text(
                            text = "মৌজা, জে এল, GCP টেবিল, মন্তব্য ও স্বাক্ষরসহ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedText,
                        )
                    }
                    Button(
                        onClick = onOpenA4Report,
                        colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("export_open_a4_report"),
                    ) {
                        Text("রিপোর্ট", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }

            Surface(
                color = InfoBannerBg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, InfoBannerBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "সব ফাইল Downloads/Pantograph ফোল্ডারে সেভ হয়। হোয়াটসঅ্যাপে পাঠালে অরিজিনাল রেজুলেশন অপরিবর্তিত থাকে।",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = SurveyNavy,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
    }
}

@Composable
private fun ExportActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    title: String,
    subtitle: String,
    busy: Boolean,
    downloadTag: String,
    whatsAppTag: String,
    onDownload: () -> Unit,
    onWhatsApp: () -> Unit,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.35f)),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = accentColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(8.dp),
                    ) {
                        Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = SurveyNavy,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                        color = MutedText,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onDownload,
                    enabled = !busy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, InfoBannerBorder),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(downloadTag),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = SurveyNavy)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("ডাউনলোড", color = SurveyNavy, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Button(
                    onClick = onWhatsApp,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MapGreen, contentColor = PureWhite),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(whatsAppTag),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("WhatsApp", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}
