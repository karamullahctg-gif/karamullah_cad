package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.mouza.vectorizer.core.PipelineConfig
import com.mouza.vectorizer.data.SavedProjectSummary
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val OPEN_SCALE_PRESETS = listOf(
    "১৬\"" to 330.0,
    "৩২\"" to 165.0,
    "৬৪\"" to 82.5,
    "৮০\"" to 66.0,
    "৮\"" to 660.0,
)

/**
 * প্যান্টাগ্রাফের AddMapDialog-এর আদলে মৌজা নকশা খোলার ক্লিন পপ-আপ:
 * একসাথে স্কেল প্রিসেট, লেআউট প্রিসেট এবং PDF / গ্যালারি ছবি নির্বাচন।
 */
@Composable
fun MouzaOpenDialog(
    selectedScaleFpi: Double,
    selectedPreset: PipelineConfig,
    onSelectScaleFpi: (Double) -> Unit,
    onSelectPreset: (PipelineConfig) -> Unit,
    onDismiss: () -> Unit,
    onPickPdf: () -> Unit,
    onPickImage: () -> Unit,
) {
    val activeScaleLabel = OPEN_SCALE_PRESETS.firstOrNull { abs(it.second - selectedScaleFpi) < 1.0 }?.first
        ?: "১″=${BanglaDigits.toBn(selectedScaleFpi.toInt().toString())}′"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CadColors.PureWhite,
        title = {
            Text(
                text = "মৌজা নকশা নির্বাচন করুন",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = CadColors.Navy,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "নকশার স্কেল ও ধরন বেছে নিয়ে PDF বা পরিষ্কার স্ক্যান ছবি খুলুন।",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = CadColors.TextSecondary,
                )

                // স্কেল প্রিসেট চিপস
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "স্কেল (ইঞ্চি = ১ মাইল): $activeScaleLabel",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = CadColors.Navy,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OPEN_SCALE_PRESETS.forEach { (label, fpi) ->
                            val selected = abs(selectedScaleFpi - fpi) < 1.0
                            Surface(
                                color = if (selected) CadColors.Navy else CadColors.InfoBannerBg,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (selected) CadColors.Navy else CadColors.InfoBannerBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onSelectScaleFpi(fpi) }
                                    .testTag("open_scale_${fpi.toInt()}"),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) CadColors.PureWhite else CadColors.Navy,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }

                // লেআউট প্রিসেট চিপস
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "স্ক্যান লেআউট",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = CadColors.Navy,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            Triple("CS/RS সিট", PipelineConfig.HASIMPUR, "open_preset_cs_rs"),
                            Triple("হাশিমপুর-৭", PipelineConfig.HASIMPUR_SHEET_7, "open_preset_hasimpur_7"),
                            Triple("সাধারণ পাতা", PipelineConfig.GENERAL, "open_preset_general"),
                        ).forEach { (label, cfg, tag) ->
                            val selected = selectedPreset === cfg
                            Surface(
                                color = if (selected) CadColors.Emerald else CadColors.SegmentedTrackBg,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (selected) CadColors.Emerald else CadColors.Border),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onSelectPreset(cfg) }
                                    .testTag(tag),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) CadColors.PureWhite else CadColors.TextPrimary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }

                // PDF ও গ্যালারি অপশন কার্ড
                OpenPickerOptionCard(
                    icon = Icons.Filled.PictureAsPdf,
                    iconTint = CadColors.MapRed,
                    title = "PDF নকশা খুলুন",
                    subtitle = "ডিভাইসের যেকোনো মৌজা PDF ফাইল",
                    onClick = {
                        onDismiss()
                        onPickPdf()
                    },
                    testTag = "open_pick_pdf_option",
                )
                OpenPickerOptionCard(
                    icon = Icons.Filled.Image,
                    iconTint = CadColors.Navy,
                    title = "গ্যালারি থেকে ছবি নিন",
                    subtitle = "JPG বা PNG স্ক্যান করা নকশা",
                    onClick = {
                        onDismiss()
                        onPickImage()
                    },
                    testTag = "open_pick_image_option",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("বন্ধ করুন", color = CadColors.Navy, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
private fun OpenPickerOptionCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        color = CadColors.InfoBannerBg.copy(alpha = 0.6f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CadColors.Border),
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
                color = CadColors.PureWhite,
                shape = CircleShape,
                shadowElevation = 1.dp,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = CadColors.TextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = CadColors.TextSecondary,
                )
            }
        }
    }
}

/** সংরক্ষিত প্রজেক্ট খোলার বটম শিট (হেডার ইতিহাস আইকন বা শুরুর কার্ড থেকে)। */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedProjectsSheet(
    projects: List<SavedProjectSummary>,
    onOpenProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var deleteCandidateId by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CadColors.PureWhite,
        contentColor = CadColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.History, contentDescription = null, tint = CadColors.Navy)
                Text(
                    text = "আগের ডিজিটাল নকশা",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = CadColors.Navy,
                )
            }
            if (projects.isEmpty()) {
                Surface(
                    color = CadColors.SegmentedTrackBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "এখনো কোনো সংরক্ষিত নকশা নেই। নতুন নকশা খুললে তা এখানে অটো-সেভ থাকবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = CadColors.TextSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                projects.forEach { proj ->
                    val dateTxt = remember(proj.savedAtMs) {
                        val fmt = SimpleDateFormat("dd/MM/yyyy · hh:mm a", Locale.getDefault())
                        BanglaDigits.toBn(fmt.format(Date(proj.savedAtMs)))
                    }
                    Surface(
                        color = CadColors.SoftCanvasTint,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CadColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onDismiss()
                                onOpenProject(proj.id)
                            }
                            .testTag("history_project_${proj.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                color = CadColors.InfoBannerBg,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.Map, contentDescription = proj.name, tint = CadColors.Navy, modifier = Modifier.size(20.dp))
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    proj.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = CadColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${BanglaDigits.toBn(proj.plotCount.toString())}টি প্লট · ${BanglaDigits.toBn(String.format(Locale.US, "%,.1f", proj.totalDecimal))} শতক",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = CadColors.Emerald,
                                )
                                Text(dateTxt, style = MaterialTheme.typography.labelSmall, color = CadColors.TextMuted)
                            }
                            IconButton(
                                onClick = { deleteCandidateId = proj.id },
                                modifier = Modifier.testTag("history_delete_${proj.id}"),
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "মুছে ফেলুন", tint = CadColors.TextMuted)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    deleteCandidateId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteCandidateId = null },
            containerColor = CadColors.PureWhite,
            title = { Text("সংরক্ষিত নকশা মুছবেন?", color = CadColors.Navy, fontWeight = FontWeight.Bold) },
            text = { Text("এই ডিজিটাল নকশার সংরক্ষিত কপি ফোন থেকে মুছে যাবে।", color = CadColors.TextSecondary) },
            confirmButton = {
                TextButton(onClick = { onDeleteProject(id); deleteCandidateId = null }) {
                    Text("মুছুন", color = CadColors.Coral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidateId = null }) {
                    Text("বাতিল", color = CadColors.Navy)
                }
            },
        )
    }
}
