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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FineTuneAdjust
import com.example.model.FineTunePrecision
import com.example.model.toBengaliDigits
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

@Composable
fun FineTunePanel(
    fineTune: FineTuneAdjust,
    precision: FineTunePrecision,
    splitScale: Boolean,
    map2Visible: Boolean,
    onPrecisionSelect: (FineTunePrecision) -> Unit,
    onToggleSplitScale: () -> Unit,
    onToggleMap2Visibility: () -> Unit,
    onNudge: (dx: Float, dy: Float, dScaleX: Float, dScaleY: Float, dRot: Float) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite.copy(alpha = 0.96f),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, InfoBannerBorder),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag("fine_tune_panel"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header row: title, live Map-2 blink toggle, reset, close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "নকশা ২ সূক্ষ্ম সমন্বয়",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    ),
                    color = SurveyNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CompactHeaderIconBtn(
                        icon = if (map2Visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = "নকশা ২ দেখুন বা লুকান",
                        tint = if (map2Visible) MapGreen else MapRed,
                        onClick = onToggleMap2Visibility,
                        testTag = "fine_tune_blink_map2",
                    )
                    CompactHeaderIconBtn(
                        icon = Icons.Filled.RestartAlt,
                        contentDescription = "রিসেট",
                        tint = MapRed,
                        onClick = onReset,
                        testTag = "fine_tune_reset",
                    )
                    CompactHeaderIconBtn(
                        icon = Icons.Filled.Close,
                        contentDescription = "বন্ধ করুন",
                        tint = SurveyNavy,
                        onClick = onClose,
                        testTag = "fine_tune_close",
                    )
                }
            }

            // Live Bengali readout strip
            val scaleReadout = if (splitScale || fineTune.scaleXMul != fineTune.scaleYMul) {
                "X:${formatBnDecimal(fineTune.scaleXMul * 100f, 1)}% Y:${formatBnDecimal(fineTune.scaleYMul * 100f, 1)}%"
            } else {
                "স্কেল:${formatBnDecimal(fineTune.scaleXMul * 100f, 1)}%"
            }
            Surface(
                color = InfoBannerBg.copy(alpha = 0.85f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "X:${formatBnDecimal(fineTune.shiftX, 1)}  Y:${formatBnDecimal(fineTune.shiftY, 1)}  কোণ:${formatBnDecimal(fineTune.rotationDeg, 2)}°  $scaleReadout",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = SurveyNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }

            // Precision tier selector + X/Y split toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(InfoBannerBg)
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    FineTunePrecision.entries.forEach { tier ->
                        val selected = tier == precision
                        Surface(
                            color = if (selected) SurveyNavy else Color.Transparent,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { onPrecisionSelect(tier) }
                                .testTag("precision_${tier.name.lowercase()}"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                            ) {
                                Text(
                                    text = tier.labelBn,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 11.sp,
                                    ),
                                    color = if (selected) PureWhite else SurveyNavy,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = if (splitScale) MapGreenSoftBg else PureWhite,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (splitScale) MapGreenBorder else SubtleBorder,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onToggleSplitScale)
                        .testTag("split_scale_toggle"),
                ) {
                    Text(
                        text = "X/Y আলাদা",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp,
                        ),
                        color = if (splitScale) MapGreen else MutedText,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp),
                    )
                }
            }

            // Main nudge pad + rotation & scale controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Compact directional pad (full 48dp touch targets)
                val shift = precision.shiftPx
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    PadArrowButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = "বামে",
                        onClick = { onNudge(-shift, 0f, 0f, 0f, 0f) },
                        testTag = "nudge_left",
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        PadArrowButton(
                            icon = Icons.Filled.ArrowUpward,
                            label = "উপরে",
                            onClick = { onNudge(0f, -shift, 0f, 0f, 0f) },
                            testTag = "nudge_up",
                        )
                        PadArrowButton(
                            icon = Icons.Filled.ArrowDownward,
                            label = "নিচে",
                            onClick = { onNudge(0f, shift, 0f, 0f, 0f) },
                            testTag = "nudge_down",
                        )
                    }
                    PadArrowButton(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        label = "ডানে",
                        onClick = { onNudge(shift, 0f, 0f, 0f, 0f) },
                        testTag = "nudge_right",
                    )
                }

                // Right column: rotation (pivot at screen center) & uniform scale
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val rotLabel = formatBnDecimal(precision.rotDeg, if (precision == FineTunePrecision.ULTRA) 2 else 1)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FineActionPill(
                            icon = Icons.AutoMirrored.Filled.RotateLeft,
                            label = "-$rotLabel°",
                            onClick = { onNudge(0f, 0f, 0f, 0f, -precision.rotDeg) },
                            modifier = Modifier.weight(1f),
                            testTag = "nudge_rot_left",
                        )
                        FineActionPill(
                            icon = Icons.AutoMirrored.Filled.RotateRight,
                            label = "+$rotLabel°",
                            onClick = { onNudge(0f, 0f, 0f, 0f, precision.rotDeg) },
                            modifier = Modifier.weight(1f),
                            testTag = "nudge_rot_right",
                        )
                    }

                    val sStep = precision.scaleStep
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FineActionPill(
                            icon = Icons.Filled.Remove,
                            label = "ছোট",
                            onClick = { onNudge(0f, 0f, -sStep, -sStep, 0f) },
                            modifier = Modifier.weight(1f),
                            testTag = "nudge_scale_down",
                        )
                        FineActionPill(
                            icon = Icons.Filled.Add,
                            label = "বড়",
                            onClick = { onNudge(0f, 0f, sStep, sStep, 0f) },
                            modifier = Modifier.weight(1f),
                            testTag = "nudge_scale_up",
                        )
                    }
                }
            }

            if (splitScale) {
                val sStep = precision.scaleStep
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FineActionPill(
                        icon = null,
                        label = "X −",
                        onClick = { onNudge(0f, 0f, -sStep, 0f, 0f) },
                        modifier = Modifier.weight(1f),
                        testTag = "nudge_sx_down",
                    )
                    FineActionPill(
                        icon = null,
                        label = "X +",
                        onClick = { onNudge(0f, 0f, sStep, 0f, 0f) },
                        modifier = Modifier.weight(1f),
                        testTag = "nudge_sx_up",
                    )
                    FineActionPill(
                        icon = null,
                        label = "Y −",
                        onClick = { onNudge(0f, 0f, 0f, -sStep, 0f) },
                        modifier = Modifier.weight(1f),
                        testTag = "nudge_sy_down",
                    )
                    FineActionPill(
                        icon = null,
                        label = "Y +",
                        onClick = { onNudge(0f, 0f, 0f, sStep, 0f) },
                        modifier = Modifier.weight(1f),
                        testTag = "nudge_sy_up",
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactHeaderIconBtn(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PadArrowButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        color = InfoBannerBg,
        shape = CircleShape,
        border = BorderStroke(1.dp, InfoBannerBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = SurveyNavy,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun FineActionPill(
    icon: ImageVector?,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, InfoBannerBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SurveyNavy,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(2.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                ),
                color = SurveyNavy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatBnDecimal(value: Float, decimals: Int): String {
    val raw = "%.${decimals}f".format(value)
    return toBengaliDigits(raw)
}
