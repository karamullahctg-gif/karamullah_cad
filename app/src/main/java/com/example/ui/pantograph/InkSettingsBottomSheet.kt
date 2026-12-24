package com.example.ui.pantograph

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.InkSettings
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlin.math.roundToInt

/**
 * Extracted bottom sheet for ink extraction clarity, automatic border cleanup,
 * manual outer-edge trimming, and bold-pen line strengthening.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InkSettingsBottomSheet(
    settings: InkSettings,
    onDismiss: () -> Unit,
    onChange: (InkSettings, Boolean) -> Unit,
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
                text = "রেখা ফিল্টার ও স্পষ্টতা",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = SurveyNavy,
            )
            Text(
                text = "হলুদ বা মলিন কাগজের দাগ স্বয়ংক্রিয়ভাবে দূর করে শুধু স্পষ্ট দাগ নম্বর ও সীমারেখা রাখা হয়।",
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "দাগ পরিষ্কার (Cleanliness)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = BodyInk,
                    )
                    Text(
                        text = "${toBengaliDigits((settings.cleanliness * 100).roundToInt())}%",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = SurveyNavy,
                    )
                }
                Slider(
                    value = settings.cleanliness,
                    onValueChange = { onChange(settings.copy(cleanliness = it), true) },
                    valueRange = 0.08f..0.75f,
                    colors = SliderDefaults.colors(
                        thumbColor = SurveyNavy,
                        activeTrackColor = SurveyNavy,
                    ),
                    modifier = Modifier.testTag("cleanliness_slider"),
                )
            }

            HorizontalDivider(color = SubtleBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "চারপাশের বর্ডার অটো-ক্লিন",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = BodyInk,
                    )
                    Text(
                        text = "স্ক্যান করা নকশার বাইরের কিনারের কালো ফ্রেম, ছায়া ও ছিটা দাগ স্বয়ংক্রিয়ভাবে মুছে দেয়",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                    )
                }
                Switch(
                    checked = settings.autoCleanBorder,
                    onCheckedChange = { onChange(settings.copy(autoCleanBorder = it), true) },
                    modifier = Modifier.testTag("auto_clean_border_switch"),
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "বর্ডার কাট (Edge Trim)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = BodyInk,
                    )
                    Text(
                        text = "${toBengaliDigits((settings.edgeTrimPercent * 100).roundToInt())}%",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = SurveyNavy,
                    )
                }
                Text(
                    text = "চারপাশে অতিরিক্ত ফ্রেম বা দাগ থাকলে বাড়িয়ে কেটে ফেলুন (০%–১২%)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText,
                )
                Slider(
                    value = settings.edgeTrimPercent.coerceIn(0f, 0.12f),
                    onValueChange = { onChange(settings.copy(edgeTrimPercent = it), true) },
                    valueRange = 0f..0.12f,
                    colors = SliderDefaults.colors(
                        thumbColor = SurveyNavy,
                        activeTrackColor = SurveyNavy,
                    ),
                    modifier = Modifier.testTag("edge_trim_slider"),
                )
            }

            HorizontalDivider(color = SubtleBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "গাঢ় ও স্পষ্ট রেখা (Bold Pen)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = BodyInk,
                    )
                    Text(
                        text = "পাতলা স্ক্যান করা দাগগুলো কলমের দাগের মতো গাঢ় দেখায়",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                    )
                }
                Switch(
                    checked = settings.boldStroke,
                    onCheckedChange = { onChange(settings.copy(boldStroke = it), true) },
                    modifier = Modifier.testTag("bold_stroke_switch"),
                )
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("ink_settings_done_button"),
            ) {
                Text("ঠিক আছে")
            }
        }
    }
}
