package com.mouza.vectorizer.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.ocr.BanglaDigits

/**
 * "মডেল ও ডেটা" স্ক্রিনের নতুন অংশ:
 * পুকুর, পুকুর পাড়, বাড়ি/ভিটা, রাস্তা/খাল ও সাধারণ জমি আলাদা করার
 * অফলাইন OpenCV + TFLite শ্রেণিবিন্যাস ও ট্রেনিং ডেটা (64×64 প্যাচ ZIP) ব্যবস্থাপনা।
 */
@Composable
internal fun PlotTrainingCard(
    vm: MainViewModel,
    enabled: Boolean,
    launch: (Intent) -> Unit,
) {
    val plots by vm.plots.collectAsState()
    val plotCounts by vm.plotStoreCounts.collectAsState()
    val total = remember(plotCounts) { plotCounts.values.sum() }
    val mapBreakdown = remember(plots) {
        PlotKind.entries.associateWith { k -> plots.count { it.kind == k } }
    }
    var includeAuto by remember { mutableStateOf(true) }
    var confirmClear by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "পুকুর, বাড়ি ও প্লট শনাক্ত (অফলাইন TFLite)",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                if (vm.hasPlotKindModel) {
                    "ইঞ্জিন: plot_kind_cnn.tflite + OpenCV চালু"
                } else {
                    "ইঞ্জিন: OpenCV চালু (plot_kind_cnn.tflite এখনো যোগ হয়নি—Colab-এ ট্রেন করে assets-এ দিলে স্বয়ংক্রিয়ভাবে চালু হবে)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )

            if (plots.isNotEmpty()) {
                Text(
                    "বর্তমান নকশা: " + PlotKind.entries.joinToString(" · ") { k ->
                        "${k.shortBn} ${bnCount(mapBreakdown[k] ?: 0)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
                OutlinedButton(
                    onClick = { vm.reclassifyAllPlots() },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth().testTag("reclassify_plots_button"),
                ) {
                    Text("পুনরায় পুকুর, বাড়ি ও রাস্তা শনাক্ত করুন")
                }
            }

            HorizontalDivider()

            Text("জমা প্লট ট্রেনিং প্যাচ (64×64): মোট ${bnCount(total)}টি", fontWeight = FontWeight.Bold)
            Text(
                PlotKind.entries.joinToString("  ") { k ->
                    "${k.shortBn}: ${bnCount(plotCounts[k.id] ?: 0)}"
                },
                style = MaterialTheme.typography.bodySmall,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = includeAuto, onCheckedChange = { includeAuto = it })
                Text(
                    "স্বয়ংক্রিয় শনাক্ত করা প্লটও নিন (যাচাইকৃত লেবেল সাথে থাকবে)",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Button(
                onClick = { vm.savePlotTrainingFromMap(includeAuto) },
                enabled = enabled && plots.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().testTag("save_plot_training_button"),
            ) {
                Text("এই নকশা থেকে প্লট ট্রেনিং ডেটা সংরক্ষণ")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.sharePlotTrainingData(launch) },
                    enabled = enabled && total > 0,
                    modifier = Modifier.weight(1f).testTag("share_plot_training_zip"),
                ) {
                    Text("প্লট ডেটা ZIP শেয়ার")
                }
                OutlinedButton(
                    onClick = { confirmClear = true },
                    enabled = enabled && total > 0,
                ) {
                    Text("স্বয়ংক্রিয় মুছুন")
                }
            }

            Text(
                "প্লটের তথ্য শিটে গিয়ে ধরন (পুকুর/বাড়ি/পাড়/রাস্তা) বদলালে সেটি সরাসরি ট্রেনিং ডেটায় যোগ হয়। ZIP টি Google Colab বা PC-তে নিয়ে training/train_plot_kind.py চালান, তারপর plot_kind_cnn.tflite ও plot_kind_meta.json ফাইল app/src/main/assets/ ফোল্ডারে রেখে অ্যাপ বিল্ড করুন।",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            confirmButton = {
                TextButton(onClick = { vm.clearPlotTraining("auto"); confirmClear = false }) {
                    Text("মুছুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("না") }
            },
            text = { Text("শুধু স্বয়ংক্রিয় (auto_) প্লট প্যাচ মুছবে। আপনার যাচাইকৃত (user_) লেবেল থাকবে।") },
        )
    }
}

private fun bnCount(v: Int): String = BanglaDigits.toBn(v.toString())
