package com.example.ui.autodag

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

/**
 * Interactive popup shown immediately after tapping two endpoints on the printed scale bar
 * or a known boundary line. Lets the surveyor type real distance (e.g. 660 ft) and unit.
 */
@Composable
internal fun AutoDagScaleCalibrationDialog(
    measuredPx: Float,
    initialDistance: Float,
    initialUnit: AutoDagCalibrationUnit,
    onConfirm: (distance: Float, unit: AutoDagCalibrationUnit) -> Unit,
    onDismiss: () -> Unit,
) {
    val amber = Color(0xFFD97706)
    val amberSoft = Color(0xFFFFF8E1)
    var distanceText by remember(initialDistance) {
        mutableStateOf(
            if (initialDistance % 1f == 0f) initialDistance.toInt().toString()
            else initialDistance.toString()
        )
    }
    var selectedUnit by remember(initialUnit) { mutableStateOf(initialUnit) }
    val normalizedDistText = normalizeDigitsToAscii(distanceText.trim())
    val parsedDist = normalizedDistText.toFloatOrNull()?.takeIf { it > 0f }
    val previewFeetPerPx = if (parsedDist != null && measuredPx > 1f) {
        (parsedDist * selectedUnit.feetFactor) / measuredPx
    } else null

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = PureWhite,
            shape = RoundedCornerShape(22.dp),
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, SubtleBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = amberSoft,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Tune, contentDescription = null, tint = amber, modifier = Modifier.size(21.dp))
                        }
                    }
                    Column {
                        Text("স্কেল ক্যালিব্রেশন", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, color = SurveyNavy)
                        Text(
                            "রেফারেন্স রেখার দৈর্ঘ্য: ${AutoDagFormatter.formatPx(measuredPx, 1)} পিক্সেল",
                            fontSize = 12.sp,
                            color = amber,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Text(
                    "নকশার প্রিন্টেড মাপকাঠি বা জানা রেখাটির বাস্তব দৈর্ঘ্য নিচে লিখুন:",
                    fontSize = 12.5.sp,
                    color = MutedText,
                )

                OutlinedTextField(
                    value = distanceText,
                    onValueChange = { s ->
                        val normalized = normalizeDigitsToAscii(s)
                        if (normalized.isEmpty() || normalized.matches(Regex("^\\d*\\.?\\d*$"))) {
                            distanceText = s
                        }
                    },
                    label = { Text("বাস্তব দৈর্ঘ্য") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Quick preset chips matching common Bangladesh Mouza scale bars
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "66" to "৬৬ (১ চেইন)",
                        "100" to "১০০ লি.",
                        "330" to "৩৩০ ফুট",
                        "660" to "৬৬০ (৫ জরীপ)",
                    ).forEach { (valStr, label) ->
                        val active = normalizedDistText == valStr
                        Surface(
                            color = if (active) amberSoft else SoftCanvasTint,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) amber else SubtleBorder),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    distanceText = valStr
                                    selectedUnit = if (valStr == "100") AutoDagCalibrationUnit.LINK else AutoDagCalibrationUnit.FEET
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp, vertical = 7.dp)) {
                                Text(
                                    label,
                                    color = if (active) Color(0xFF92400E) else BodyInk,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 9.8.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Unit Selector Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AutoDagCalibrationUnit.entries.forEach { unit ->
                        val active = unit == selectedUnit
                        Surface(
                            color = if (active) MapGreenSoftBg else SoftCanvasTint,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.2.dp, if (active) MapGreen else SubtleBorder),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedUnit = unit },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(
                                    unit.labelBn,
                                    color = if (active) MapGreen else MutedText,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                )
                            }
                        }
                    }
                }

                if (previewFeetPerPx != null) {
                    Surface(
                        color = SoftCanvasTint,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SubtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "ফলাফল: ১ পিক্সেল = ${AutoDagFormatter.formatPx(previewFeetPerPx, 3)} ফুট  •  ১ চেইন = ${AutoDagFormatter.formatPx((66f / previewFeetPerPx), 1)} px",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SurveyNavy,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("বাতিল", color = MutedText)
                    }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { if (parsedDist != null) onConfirm(parsedDist, selectedUnit) },
                        enabled = parsedDist != null,
                        colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(46.dp),
                    ) {
                        Icon(Icons.Filled.Straighten, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ক্যালিব্রেট করুন", fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

private fun normalizeDigitsToAscii(raw: String): String = buildString(raw.length) {
    for (ch in raw) {
        append(
            when (ch) {
                in '০'..'৯' -> ('0' + (ch - '০'))
                else -> ch
            }
        )
    }
}
