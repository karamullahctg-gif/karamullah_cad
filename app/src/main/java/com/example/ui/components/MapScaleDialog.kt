package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.COMMON_MOUZA_SCALES
import com.example.model.MapLayer
import com.example.model.formatMouzaScaleValue
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.InfoBannerBg
import com.example.ui.theme.InfoBannerBorder
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
fun MapScaleDialog(
    map1: MapLayer,
    map2: MapLayer,
    onDismiss: () -> Unit,
    onSaveScales: (scale1: Float?, scale2: Float?) -> Unit,
) {
    var scale1Text by remember(map1.scaleInchesPerMile) {
        mutableStateOf(map1.scaleInchesPerMile?.let { formatAsciiScale(it) }.orEmpty())
    }
    var scale2Text by remember(map2.scaleInchesPerMile) {
        mutableStateOf(map2.scaleInchesPerMile?.let { formatAsciiScale(it) }.orEmpty())
    }

    val parsed1 = parseScaleInput(scale1Text)
    val parsed2 = parseScaleInput(scale2Text)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Straighten,
                    contentDescription = null,
                    tint = SurveyNavy,
                )
                Text(
                    text = "নকশার স্কেল (ইঞ্চি = ১ মাইল)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = SurveyNavy,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "বাই ডিফল্ট ১৬\" = ১ মাইল থাকে। আপনার নকশা ভিন্ন স্কেলের হলে এখান থেকে বেছে নিন বা নিজে লিখুন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                )

                ScaleEditorSection(
                    title = "নকশা ১ (লাল / বেস)",
                    valueText = scale1Text,
                    parsedValue = parsed1,
                    onValueChange = { scale1Text = it },
                    tagPrefix = "scale1",
                )

                HorizontalDivider(color = SubtleBorder)

                ScaleEditorSection(
                    title = "নকশা ২ (${map2.colorOption.labelBn})",
                    valueText = scale2Text,
                    parsedValue = parsed2,
                    onValueChange = { scale2Text = it },
                    tagPrefix = "scale2",
                )

                if (parsed1 != null && parsed2 != null) {
                    val ratio = parsed2 / parsed1
                    val ratioMsg = when {
                        kotlin.math.abs(ratio - 1f) < 0.01f -> "দুটি নকশার স্কেল সমান (১:১)"
                        ratio > 1f -> "নকশা ২, নকশা ১-এর ${toBengaliDigits("%.2f".format(ratio))}× বড়"
                        else -> "নকশা ১, নকশা ২-এর ${toBengaliDigits("%.2f".format(1f / ratio))}× বড়"
                    }
                    Surface(
                        color = MapGreenSoftBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MapGreenBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "অনুপাত: $ratioMsg",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MapGreen,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("বাতিল", color = MutedText)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveScales(parsed1, parsed2)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_scale_button"),
            ) {
                Text("সংরক্ষণ")
            }
        },
    )
}

@Composable
private fun ScaleEditorSection(
    title: String,
    valueText: String,
    parsedValue: Float?,
    onValueChange: (String) -> Unit,
    tagPrefix: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = BodyInk,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            COMMON_MOUZA_SCALES.forEach { preset ->
                val selected = parsedValue != null && kotlin.math.abs(parsedValue - preset) < 0.05f
                Surface(
                    color = if (selected) SurveyNavy else InfoBannerBg,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, if (selected) SurveyNavy else InfoBannerBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable { onValueChange(formatAsciiScale(preset)) }
                        .testTag("${tagPrefix}_preset_${preset.toInt()}"),
                ) {
                    Text(
                        text = "${formatMouzaScaleValue(preset)}\"",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) PureWhite else SurveyNavy,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            val isCleared = parsedValue == null
            Surface(
                color = if (isCleared) SurveyNavy else PureWhite,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, if (isCleared) SurveyNavy else SubtleBorder),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable { onValueChange("") }
                    .testTag("${tagPrefix}_clear"),
            ) {
                Text(
                    text = "অজানা",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCleared) PureWhite else MutedText,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                )
            }
        }

        OutlinedTextField(
            value = valueText,
            onValueChange = { raw ->
                val filtered = raw.filter { it.isDigit() || it == '.' || it in '০'..'৯' }
                onValueChange(filtered.take(6))
            },
            label = { Text("কাস্টম স্কেল (ইঞ্চি)") },
            placeholder = { Text("যেমন: 16 বা 32") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${tagPrefix}_input"),
        )
    }
}

private fun formatAsciiScale(value: Float): String {
    return if (value % 1f == 0f) value.toInt().toString() else "%.1f".format(value)
}

private fun parseScaleInput(raw: String): Float? {
    if (raw.isBlank()) return null
    val ascii = buildString(raw.length) {
        for (ch in raw) {
            if (ch in '০'..'৯') append(('0'.code + (ch.code - '০'.code)).toChar())
            else append(ch)
        }
    }
    return ascii.toFloatOrNull()?.takeIf { it in 1f..500f }
}
