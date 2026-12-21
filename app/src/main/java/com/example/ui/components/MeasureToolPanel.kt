package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.SquareFoot
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.processing.MeasureMode
import com.example.processing.MeasurementResult
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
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
fun MeasureToolPanel(
    measureMode: MeasureMode,
    result: MeasurementResult,
    scaleLabel: String,
    livePreviewLengthText: String?,
    onModeSelect: (MeasureMode) -> Unit,
    onAddVertex: () -> Unit,
    onUndoVertex: () -> Unit,
    onClearVertices: () -> Unit,
    onOpenScaleDialog: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite.copy(alpha = 0.96f),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("measure_tool_panel"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header row: Mode toggle + Scale chip + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    color = SegmentedTrackBg,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        MeasureMode.entries.forEach { item ->
                            val selected = measureMode == item
                            Surface(
                                color = if (selected) PureWhite else PureWhite.copy(alpha = 0f),
                                shape = RoundedCornerShape(9.dp),
                                shadowElevation = if (selected) 1.dp else 0.dp,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable { onModeSelect(item) }
                                    .testTag(
                                        if (item == MeasureMode.DISTANCE) "measure_mode_distance"
                                        else "measure_mode_area"
                                    ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (item == MeasureMode.DISTANCE) {
                                            Icons.Filled.Straighten
                                        } else {
                                            Icons.Filled.SquareFoot
                                        },
                                        contentDescription = null,
                                        tint = if (selected) SurveyNavy else MutedText,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = item.labelBn,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) SurveyNavy else MutedText,
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        color = if (result.hasRealScale) InfoBannerBg else MapRed.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            1.dp,
                            if (result.hasRealScale) InfoBannerBorder else MapRed.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenScaleDialog)
                            .testTag("measure_scale_chip"),
                    ) {
                        Text(
                            text = scaleLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (result.hasRealScale) SurveyNavy else MapRed,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("close_measure_panel_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "মাপ বন্ধ করুন",
                            tint = MutedText,
                        )
                    }
                }
            }

            // Live readout strip
            if (!result.hasRealScale) {
                Surface(
                    color = MapRed.copy(alpha = 0.07f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MapRed.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenScaleDialog),
                ) {
                    Text(
                        text = "আসল ফুট/শতক মাপ পেতে স্কেল (${scaleLabel}) ট্যাপ করে ১৬\"/৩২\"/৬৪\" সেট করুন (এখন শুধু px দেখাচ্ছে)",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MapRed,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            if (measureMode == MeasureMode.DISTANCE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (result.totalLengthFeet != null) {
                        ReadoutBadge("ফুট", "${toBengaliDigits("%.1f".format(result.totalLengthFeet))} ফু.", highlight = true)
                        ReadoutBadge("লিংক", "${toBengaliDigits("%.1f".format(result.totalLengthLinks ?: 0f))} লি.")
                        ReadoutBadge("মিটার", "${toBengaliDigits("%.2f".format(result.totalLengthMeters ?: 0f))} মি.")
                        ReadoutBadge("হাত", "${toBengaliDigits("%.1f".format(result.totalLengthHat ?: 0f))} হা.")
                    } else {
                        ReadoutBadge("মোট দূরত্ব", "${toBengaliDigits("%.0f".format(result.totalLengthPx))} px", highlight = true)
                    }
                    if (livePreviewLengthText != null) {
                        ReadoutBadge("ক্রস পর্যন্ত", livePreviewLengthText, softBlue = true)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (result.vertices.size < 3) {
                        val needed = 3 - result.vertices.size
                        ReadoutBadge(
                            "পয়েন্ট দরকার",
                            "আরও ${toBengaliDigits(needed)}টি কোণা বসান",
                            softBlue = true,
                        )
                    } else if (result.areaDecimals != null) {
                        ReadoutBadge("শতক", "${toBengaliDigits("%.2f".format(result.areaDecimals))} শতক", highlight = true)
                        ReadoutBadge("বর্গফুট", "${toBengaliDigits("%.0f".format(result.areaSqFeet ?: 0f))} ব.ফু.")
                        ReadoutBadge("কাঠা", "${toBengaliDigits("%.2f".format(result.areaKatha ?: 0f))} কাঠা")
                        ReadoutBadge("বিঘা", "${toBengaliDigits("%.3f".format(result.areaBigha ?: 0f))} বিঘা")
                        ReadoutBadge("ব.মিটার", "${toBengaliDigits("%.1f".format(result.areaSqMeters ?: 0f))} ব.মি.")
                        ReadoutBadge("পরিসীমা", "${toBengaliDigits("%.1f".format(result.totalLengthFeet ?: 0f))} ফু.")
                    } else {
                        ReadoutBadge("ক্ষেত্রফল", "${toBengaliDigits("%.0f".format(result.areaSqPx))} px²", highlight = true)
                        ReadoutBadge("পরিসীমা", "${toBengaliDigits("%.0f".format(result.totalLengthPx))} px")
                    }
                }
            }

            // Bottom action row: Undo, Clear, Primary Add Vertex CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = SegmentedTrackBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = result.vertices.isNotEmpty(), onClick = onUndoVertex)
                        .testTag("measure_undo_button"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "শেষ মাপ বাতিল",
                            tint = if (result.vertices.isNotEmpty()) SurveyNavy else MutedText.copy(alpha = 0.4f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Surface(
                    color = SegmentedTrackBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = result.vertices.isNotEmpty(), onClick = onClearVertices)
                        .testTag("measure_clear_button"),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "মাপ মুছুন",
                            tint = if (result.vertices.isNotEmpty()) MapRed else MutedText.copy(alpha = 0.4f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Surface(
                    color = MapGreen,
                    shape = RoundedCornerShape(12.dp),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onAddVertex)
                        .testTag("measure_add_point_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddLocationAlt,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = " মাপ পয়েন্ট ${toBengaliDigits(result.vertices.size + 1)} বসান",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = PureWhite,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadoutBadge(
    label: String,
    value: String,
    highlight: Boolean = false,
    softBlue: Boolean = false,
) {
    val bg = when {
        highlight -> MapGreenSoftBg
        softBlue -> InfoBannerBg
        else -> SegmentedTrackBg
    }
    val border = when {
        highlight -> MapGreenBorder
        softBlue -> InfoBannerBorder
        else -> SubtleBorder
    }
    val textColor = when {
        highlight -> MapGreen
        softBlue -> SurveyNavy
        else -> BodyInk
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MutedText,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                ),
                color = textColor,
                maxLines = 1,
            )
        }
    }
}
