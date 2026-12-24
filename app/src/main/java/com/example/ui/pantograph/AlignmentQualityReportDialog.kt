package com.example.ui.pantograph

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.processing.PantographTransform
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

private val AmberText = Color(0xFF9A5B00)
private val AmberBg = Color(0xFFFFF6E5)
private val AmberBorder = Color(0xFFF3D196)
private val RedSoftBg = Color(0xFFFFEFEF)
private val RedSoftBorder = Color(0xFFF5C2C2)

@Composable
fun AlignmentQualityReportDialog(
    report: PantographTransform.AlignmentQualityReport,
    ransacProtectionEnabled: Boolean = true,
    onToggleRansacProtection: () -> Unit = {},
    onRemoveOutliers: (Set<Int>) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val solverLabel = when {
        report.isTpsActive -> "রাবার-শিটিং (TPS বেন্ডিং, ${toBengaliDigits(report.pointCount)} পয়েন্ট)"
        report.isLeastSquares -> "লিস্ট-স্কয়ারস (২D Affine, ${toBengaliDigits(report.pointCount)} পয়েন্ট)"
        report.isHomography -> "হোমোগ্রাফি (৪ পয়েন্ট)"
        else -> "সিমিলারিটি (২ পয়েন্ট)"
    }
    val isGreat = report.rmsePx <= 2.0f
    val isWarning = report.rmsePx > 6.0f

    val qualityBg = when {
        isWarning -> RedSoftBg
        isGreat -> MapGreenSoftBg
        else -> AmberBg
    }
    val qualityBorder = when {
        isWarning -> RedSoftBorder
        isGreat -> MapGreenBorder
        else -> AmberBorder
    }
    val qualityTint = when {
        isWarning -> MapRed
        isGreat -> MapGreen
        else -> AmberText
    }
    val qualityText = when {
        isWarning -> "সতর্কতা: কিছু পয়েন্টে বেশি গরমিল আছে"
        isGreat -> "অত্যন্ত নিখুঁত মিল (সাব-২px)"
        else -> "ভালো মিল (প্রয়োজনে সূক্ষ্ম মেলানো করুন)"
    }
    val qualityIcon = when {
        isWarning -> Icons.Filled.ErrorOutline
        isGreat -> Icons.Filled.CheckCircle
        else -> Icons.Filled.WarningAmber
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
                    imageVector = Icons.Filled.Analytics,
                    contentDescription = null,
                    tint = SurveyNavy,
                )
                Text(
                    text = "মেলানোর মান ও ত্রুটি রিপোর্ট",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Solver badge
                Surface(
                    color = InfoBannerBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, InfoBannerBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "পদ্ধতি: $solverLabel",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = SurveyNavy,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }

                // RANSAC Outlier alert & auto-protection controls
                if (report.outlierIndices.isNotEmpty()) {
                    val badList = report.outlierIndices.sorted().joinToString(", ") { toBengaliDigits(it + 1) }
                    Surface(
                        color = RedSoftBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, RedSoftBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ransac_outlier_banner"),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = MapRed,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "RANSAC: পয়েন্ট $badList ভুল হতে পারে",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MapRed,
                                )
                            }
                            Text(
                                text = if (report.ransacProtectionActive) {
                                    "অটো-সুরক্ষা চালু আছে — এই পয়েন্ট বাদ দিয়েই বাকি পয়েন্টে নিখুঁত মেলানো হয়েছে।"
                                } else {
                                    "অটো-সুরক্ষা বন্ধ — ভুল পয়েন্টটি পুরো মেলানো নষ্ট করতে পারে।"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = BodyInk,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = if (ransacProtectionEnabled) MapGreenSoftBg else PureWhite,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (ransacProtectionEnabled) MapGreenBorder else SubtleBorder),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable(onClick = onToggleRansacProtection)
                                        .testTag("toggle_ransac_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Shield,
                                            contentDescription = null,
                                            tint = if (ransacProtectionEnabled) MapGreen else MutedText,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = if (ransacProtectionEnabled) "সুরক্ষা চালু" else "সুরক্ষা বন্ধ",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (ransacProtectionEnabled) MapGreen else MutedText,
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onRemoveOutliers(report.outlierIndices) },
                                    border = BorderStroke(1.dp, MapRed),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("remove_outliers_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteSweep,
                                        contentDescription = null,
                                        tint = MapRed,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = " ভুল বাদ দিন",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MapRed,
                                    )
                                }
                            }
                        }
                    }
                }

                // Overall accuracy banner
                Surface(
                    color = qualityBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, qualityBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = qualityIcon,
                            contentDescription = null,
                            tint = qualityTint,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = qualityText,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = qualityTint,
                        )
                    }
                }

                // Key metrics 2x2 grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val rmseValue = buildString {
                        append("${toBengaliDigits("%.2f".format(report.rmsePx))} px")
                        if (report.rmseFeet != null) {
                            append("\n≈ ${toBengaliDigits("%.1f".format(report.rmseFeet))} ফুট")
                        }
                    }
                    MetricTile(
                        label = "গড় ত্রুটি (RMSE)",
                        value = rmseValue,
                        valueColor = qualityTint,
                        modifier = Modifier.weight(1f),
                    )
                    val maxValue = buildString {
                        append("${toBengaliDigits("%.2f".format(report.maxErrorPx))} px")
                        if (report.maxErrorFeet != null) {
                            append(" (≈${toBengaliDigits("%.1f".format(report.maxErrorFeet))} ফু.)")
                        }
                        append("\nপয়েন্ট ${toBengaliDigits(report.worstPointIndex + 1)}")
                    }
                    MetricTile(
                        label = "সর্বোচ্চ ত্রুটি",
                        value = maxValue,
                        valueColor = if (report.maxErrorPx > 6f) MapRed else BodyInk,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricTile(
                        label = "ঘোরানো কোণ",
                        value = "${toBengaliDigits("%.2f".format(report.rotationDeg))}°",
                        valueColor = SurveyNavy,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "কাগজের বিকৃতি / স্কিউ",
                        value = "${toBengaliDigits("%.2f".format(report.distortionPercent))}% • ${toBengaliDigits("%.2f".format(report.shearDeg))}°",
                        valueColor = if (report.distortionPercent > 2.5f) AmberText else BodyInk,
                        modifier = Modifier.weight(1f),
                    )
                }

                MetricTile(
                    label = "X / Y স্কেল অনুপাত",
                    value = "X: ${toBengaliDigits("%.3f".format(report.scaleX))}×  |  Y: ${toBengaliDigits("%.3f".format(report.scaleY))}×  (গড় ${toBengaliDigits("%.3f".format(report.meanScale))}×)",
                    valueColor = BodyInk,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (report.isTpsActive) {
                    MetricTile(
                        label = "TPS কাগজের ভাঁজ সংশোধন (সর্বোচ্চ বেন্ড)",
                        value = "${toBengaliDigits("%.2f".format(report.tpsMaxBendPx))} px স্থানীয় বিকৃতি সোজা করা হয়েছে",
                        valueColor = MapGreen,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                HorizontalDivider(color = SubtleBorder)

                Text(
                    text = "প্রতিটি পয়েন্টের ত্রুটি (Residual)",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    report.perPointErrorsPx.forEachIndexed { idx, errPx ->
                        val isOutlier = idx in report.outlierIndices
                        val rowBg = when {
                            isOutlier || errPx > 6.0f -> RedSoftBg
                            errPx <= 2.0f -> MapGreenSoftBg
                            else -> AmberBg
                        }
                        val rowBorder = when {
                            isOutlier || errPx > 6.0f -> RedSoftBorder
                            errPx <= 2.0f -> MapGreenBorder
                            else -> AmberBorder
                        }
                        val rowColor = when {
                            isOutlier || errPx > 6.0f -> MapRed
                            errPx <= 2.0f -> MapGreen
                            else -> AmberText
                        }
                        val statusTag = when {
                            isOutlier && report.ransacProtectionActive -> "বাদ দেওয়া"
                            isOutlier -> "ভুল হতে পারে"
                            errPx > 6.0f -> "বেশি গরমিল"
                            errPx <= 2.0f -> "নিখুঁত"
                            else -> "গ্রহণযোগ্য"
                        }
                        Surface(
                            color = rowBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, rowBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("residual_row_${idx + 1}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "পয়েন্ট ${toBengaliDigits(idx + 1)}" +
                                        if (idx == report.worstPointIndex && report.maxErrorPx > 0.01f) " (সর্বোচ্চ)" else "",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = BodyInk,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "${toBengaliDigits("%.2f".format(errPx))} px",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = rowColor,
                                    )
                                    Text(
                                        text = statusTag,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = rowColor,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!report.isLeastSquares) {
                    Text(
                        text = "টিপস: ২ বা ৪ পয়েন্টে সমীকরণ সরাসরি মেলে বলে ত্রুটি ০ দেখায়। কাগজের ভাঁজ বা প্রকৃত গরমিল যাচাই করতে '৫+ পয়েন্ট' মোড ব্যবহার করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("close_quality_report_button"),
            ) {
                Text("ঠিক আছে")
            }
        },
    )
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    lineHeight = 17.sp,
                ),
                color = valueColor,
            )
        }
    }
}
