package com.example.ui.pantograph

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ReportViewScope
import com.example.model.AppStep
import com.example.model.MapLayer
import com.example.model.TransformMode
import com.example.model.formatMouzaScaleShort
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

@Composable
internal fun EmptyMapSlotCard(
    emptySlot: Int,
    onPickClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, InfoBannerBorder),
        modifier = modifier.padding(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = InfoBannerBg,
                shape = CircleShape,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.UploadFile,
                        contentDescription = null,
                        tint = SurveyNavy,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Text(
                text = "নকশা ${toBengaliDigits(emptySlot)} নির্বাচন করুন",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
            Text(
                text = when (emptySlot) {
                    1 -> "শুরু করতে আপনার ১ম মৌজা নকশা (PDF বা পরিষ্কার ছবি) আপলোড করুন।"
                    2 -> "তুলনা করার জন্য ২য় মৌজা নকশা (PDF বা পরিষ্কার ছবি) আপলোড করুন।"
                    else -> "তুলনা করার জন্য ${toBengaliDigits(emptySlot)}নং মৌজা নকশা (PDF বা পরিষ্কার ছবি) আপলোড করুন।"
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = MutedText,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPickClick,
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("empty_map${emptySlot}_pick_button"),
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PDF / ছবি নিন")
                }
            }
        }
    }
}

@Composable
internal fun CropInstructionBar(
    onBringHere: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color(0xF00A2447),
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.2.dp, Color(0xFFF5A623)),
        modifier = modifier
            .padding(start = 12.dp, top = 12.dp, end = 70.dp)
            .testTag("crop_instruction_bar"),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Crop,
                contentDescription = null,
                tint = Color(0xFFF5A623),
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "হলুদ বক্সটি টেনে নির্দিষ্ট দাগের ওপর রাখুন ও সাইজ ঠিক করুন",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = PureWhite,
                modifier = Modifier.weight(1f),
            )
            Surface(
                color = Color(0xFFF5A623),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBringHere)
                    .testTag("crop_bring_here_button"),
            ) {
                Text(
                    text = "এখানে আনুন",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                    ),
                    color = Color(0xFF0A2447),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    maxLines = 1,
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("crop_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "এলাকা নির্বাচন বন্ধ করুন",
                    tint = PureWhite,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun ActiveMapBadgePill(
    state: PantographUiState,
    badgeLayer: MapLayer,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite.copy(alpha = 0.94f),
        shape = RoundedCornerShape(50),
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier
            .padding(start = 14.dp, top = 12.dp)
            .padding(end = 74.dp)
            .clickable(onClick = onClick)
            .testTag("active_map_pill"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (state.step == AppStep.PANTOGRAPH) {
                val metrics = state.alignmentMetrics
                val qReport = state.qualityReport
                if (state.autoMatchSummary == null && state.map2.isLoaded) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(state.map1.colorOption.composeColor)
                    )
                    Text(
                        text = "+",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MutedText,
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(state.map2.colorOption.composeColor)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = null,
                        tint = SurveyNavy,
                        modifier = Modifier.size(15.dp),
                    )
                }
                val label = when {
                    state.autoMatchSummary != null -> state.autoMatchSummary
                    metrics != null -> "স্কেল: ${toBengaliDigits("%.2f".format(metrics.scaleRatio))}x"
                    else -> "প্যান্টাগ্রাফ ওভারলে"
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (qReport != null) {
                    val isFineTuned = !state.fineTune.isIdentity
                    val hasOutliers = qReport.outlierIndices.isNotEmpty()
                    val rmseBg = when {
                        isFineTuned -> InfoBannerBg
                        hasOutliers || qReport.rmsePx > 6f -> Color(0xFFFFEFEF)
                        qReport.rmsePx <= 2f -> Color(0xFFE9F7EF)
                        else -> Color(0xFFFFF6E5)
                    }
                    val rmseTint = when {
                        isFineTuned -> SurveyNavy
                        hasOutliers || qReport.rmsePx > 6f -> MapRed
                        qReport.rmsePx <= 2f -> MapGreen
                        else -> Color(0xFF9A5B00)
                    }
                    Surface(
                        color = rmseBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, rmseTint.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = when {
                                isFineTuned -> "সমন্বিত • ${toBengaliDigits("%.1f".format(qReport.rmsePx))}px"
                                hasOutliers -> "${toBengaliDigits(qReport.outlierIndices.size)} ভুল • ${toBengaliDigits("%.1f".format(qReport.rmsePx))}px"
                                qReport.isTpsActive -> "TPS • ${toBengaliDigits("%.1f".format(qReport.rmsePx))}px"
                                else -> "RMSE ${toBengaliDigits("%.1f".format(qReport.rmsePx))}px"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = rmseTint,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                val hdDpi = maxOf(
                    state.highResTile?.effectiveDpi ?: 0,
                    state.secondaryHighResTile?.effectiveDpi ?: 0,
                )
                if (hdDpi > 0) {
                    Surface(
                        color = SurveyNavy,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = "${toBengaliDigits(hdDpi)} DPI",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = PureWhite,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(badgeLayer.colorOption.composeColor)
                )
                Text(
                    text = "নকশা ${toBengaliDigits(badgeLayer.slotNumber)} (${badgeLayer.colorOption.labelBn})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = badgeLayer.colorOption.composeColor,
                    maxLines = 1,
                )
                val badgeScale = badgeLayer.scaleInchesPerMile
                if (badgeScale != null && badgeScale > 0f) {
                    Surface(
                        color = InfoBannerBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, InfoBannerBorder),
                    ) {
                        Text(
                            text = formatMouzaScaleShort(badgeScale),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = SurveyNavy,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                val tile = state.highResTile
                if (tile != null && tile.slotNumber == badgeLayer.slotNumber) {
                    Surface(
                        color = SurveyNavy,
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = "${toBengaliDigits(tile.effectiveDpi)} DPI",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = PureWhite,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                } else {
                    Text(
                        text = badgeLayer.fileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PantographPrimaryCta(
    state: PantographUiState,
    activeLayer: MapLayer,
    onCreateCroppedReport: (ReportViewScope) -> Unit,
    onExportPng: () -> Unit,
    onOpenExportSheet: () -> Unit,
    onPinCrosshairPoint: () -> Unit,
    onSelectStep: (AppStep) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    if (state.step == AppStep.PANTOGRAPH && state.cropModeEnabled) {
        Surface(
            color = SurveyNavy,
            shape = RoundedCornerShape(50),
            shadowElevation = 7.dp,
            border = BorderStroke(1.5.dp, Color(0xFFF5A623)),
            modifier = modifier
                .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .clickable { onCreateCroppedReport(ReportViewScope.CROPPED) }
                .testTag("crop_create_report_cta"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PictureAsPdf,
                    contentDescription = "চিহ্নিত অংশের A4 রিপোর্ট",
                    tint = Color(0xFFF5A623),
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = "এই চিহ্নিত অংশের রিপোর্ট তৈরি করুন",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                    ),
                    color = PureWhite,
                    maxLines = 1,
                )
            }
        }
    } else if (state.step == AppStep.PANTOGRAPH) {
        Row(
            modifier = modifier.padding(bottom = 18.dp, start = 14.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = SurveyNavy,
                shape = RoundedCornerShape(50),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onExportPng)
                    .testTag("export_png_cta"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = "PNG ছবি সেভ",
                        tint = PureWhite,
                        modifier = Modifier.size(19.dp),
                    )
                    Text(
                        text = "PNG সেভ",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                        ),
                        color = PureWhite,
                        maxLines = 1,
                    )
                }
            }
            Surface(
                color = MapGreen,
                shape = RoundedCornerShape(50),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenExportSheet)
                    .testTag("export_pdf_share_cta"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PictureAsPdf,
                        contentDescription = "হাইব্রিড PDF শেয়ার",
                        tint = PureWhite,
                        modifier = Modifier.size(19.dp),
                    )
                    Text(
                        text = "PDF শেয়ার",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                        ),
                        color = PureWhite,
                        maxLines = 1,
                    )
                }
            }
        }
    } else {
        val editMode = state.activeEditMode
        val minPts = editMode.pointCount
        val maxPts = editMode.maxPoints
        val currentCount = if (state.step == AppStep.MAP_1) {
            state.activeAnchorDisplayPoints.size
        } else {
            activeLayer.points.size
        }
        val isMultiOptionalNext =
            editMode == TransformMode.MULTI_POINT &&
                currentCount >= minPts &&
                currentCount < maxPts
        val (ctaLabel, ctaColor, ctaIcon) = if (currentCount < maxPts) {
            Triple(
                "ক্রসে পয়েন্ট ${toBengaliDigits(currentCount + 1)} বসান",
                activeLayer.colorOption.composeColor,
                Icons.Filled.AddCircleOutline,
            )
        } else {
            val nextLabel = if (state.step == AppStep.MAP_1) {
                val targetSlot = state.activeTargetLayer.slotNumber
                "নকশা ${toBengaliDigits(targetSlot)}-এ যান"
            } else "প্যান্টাগ্রাফ দেখুন"
            Triple(nextLabel, MapGreen, Icons.Filled.CheckCircle)
        }

        if (isMultiOptionalNext) {
            Row(
                modifier = modifier.padding(bottom = 18.dp, start = 12.dp, end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = ctaColor,
                    shape = RoundedCornerShape(50),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPinCrosshairPoint()
                        }
                        .testTag("pin_point_cta"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = ctaIcon,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = "পয়েন্ট ${toBengaliDigits(currentCount + 1)} বসান",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                            ),
                            color = PureWhite,
                            maxLines = 1,
                        )
                    }
                }
                Surface(
                    color = MapGreen,
                    shape = RoundedCornerShape(50),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            val nextStep = if (state.step == AppStep.MAP_1) AppStep.MAP_2 else AppStep.PANTOGRAPH
                            onSelectStep(nextStep)
                        }
                        .testTag("multi_point_next_cta"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = PureWhite,
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = "পরবর্তী →",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                            ),
                            color = PureWhite,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else {
            Surface(
                color = ctaColor,
                shape = RoundedCornerShape(50),
                shadowElevation = 6.dp,
                modifier = modifier
                    .padding(bottom = 18.dp)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPinCrosshairPoint()
                    }
                    .testTag("pin_point_cta"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = ctaIcon,
                        contentDescription = null,
                        tint = PureWhite,
                        modifier = Modifier.size(21.dp),
                    )
                    Text(
                        text = ctaLabel,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                        ),
                        color = PureWhite,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun MapControlSquareButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = BodyInk,
    containerColor: Color = PureWhite,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 3.dp,
        border = if (containerColor == PureWhite) BorderStroke(1.dp, SubtleBorder) else null,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
