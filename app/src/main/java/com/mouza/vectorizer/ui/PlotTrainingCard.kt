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
import com.mouza.vectorizer.training.PlotHatchStore

/**
 * "মডেল ও ডেটা" স্ক্রিনের অংশ:
 * ১. পুকুর, পুকুর পাড়, বাড়ি/ভিটা, রাস্তা/খাল ও সাধারণ জমি আলাদা করার 64×64 প্লট প্যাচ।
 * ২. পুকুর পাড়ের একই মাপের সূক্ষ্ম হ্যাচ (Hatch) চেনার ঘোরানো 64×32 বাহু-স্ট্রিপ ট্রেনিং ডেটা।
 */
@Composable
internal fun PlotTrainingCard(
    vm: MainViewModel,
    enabled: Boolean,
    launch: (Intent) -> Unit,
) {
    val plots by vm.plots.collectAsState()
    val plotCounts by vm.plotStoreCounts.collectAsState()
    val hatchCounts by vm.hatchStoreCounts.collectAsState()
    val total = remember(plotCounts) { plotCounts.values.sum() }
    val hatchTotal = remember(hatchCounts) { hatchCounts.values.sum() }
    val mapBreakdown = remember(plots) {
        PlotKind.entries.associateWith { k -> plots.count { it.kind == k } }
    }
    var includeAuto by remember { mutableStateOf(true) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmHatchClear by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "পুকুর, বাড়ি ও প্লট শনাক্ত (অফলাইন TFLite)",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                if (vm.hasPlotKindModel) {
                    "প্লট ইঞ্জিন: plot_kind_cnn.tflite + OpenCV চালু"
                } else {
                    "প্লট ইঞ্জিন: OpenCV চালু (plot_kind_cnn.tflite এখনো যোগ হয়নি)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            Text(
                if (vm.hasPondHatchModel) {
                    "হ্যাচ ইঞ্জিন: pond_hatch_cnn.tflite (64×32) চালু"
                } else {
                    "হ্যাচ ইঞ্জিন: OpenCV চালু (pond_hatch_cnn.tflite যোগ করলে আরও নিখুঁত হবে)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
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

            Text("জমা প্লট প্যাচ (64×64): মোট ${bnCount(total)}টি", fontWeight = FontWeight.Bold)
            Text(
                PlotKind.entries.joinToString("  ") { k ->
                    "${k.shortBn}: ${bnCount(plotCounts[k.id] ?: 0)}"
                },
                style = MaterialTheme.typography.bodySmall,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = includeAuto, onCheckedChange = { includeAuto = it })
                Text(
                    "স্বয়ংক্রিয় শনাক্ত করা প্লট ও বাহুও নিন (যাচাইকৃত লেবেল সাথে থাকবে)",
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

            HorizontalDivider()

            // নতুন বিভাগ: পুকুর পাড়ের হ্যাচ (64×32 ঘোরানো বাহু-স্ট্রিপ) ট্রেনিং
            Text(
                "পুকুর পাড়ের হ্যাচ প্যাচ (64×32): মোট ${bnCount(hatchTotal)}টি",
                fontWeight = FontWeight.Bold,
            )
            Text(
                "হ্যাচ আছে: ${bnCount(hatchCounts[PlotHatchStore.LABEL_HATCH] ?: 0)}   সাধারণ আইল: ${bnCount(hatchCounts[PlotHatchStore.LABEL_NO_HATCH] ?: 0)}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "বড় পুকুরকে ছোট না করে প্রতিটি পাড় ঘুরিয়ে কেটে নেওয়া হয়—তাই একই মাপের সূক্ষ্ম হ্যাচ দাগ একদম স্পষ্টভাবে শেখা যায়।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = { vm.saveHatchTrainingFromMap(includeAuto) },
                enabled = enabled && plots.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().testTag("save_hatch_training_button"),
            ) {
                Text("পুকুর পাড়ের হ্যাচ স্ট্রিপ সংরক্ষণ করুন")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.shareHatchTrainingData(launch) },
                    enabled = enabled && hatchTotal > 0,
                    modifier = Modifier.weight(1f).testTag("share_hatch_training_zip"),
                ) {
                    Text("হ্যাচ ZIP শেয়ার")
                }
                OutlinedButton(
                    onClick = { confirmHatchClear = true },
                    enabled = enabled && hatchTotal > 0,
                    modifier = Modifier.testTag("clear_hatch_training_button"),
                ) {
                    Text("স্বয়ংক্রিয় মুছুন")
                }
            }

            Text(
                "ZIP টি Colab/PC-তে নিয়ে training/train_plot_kind.py এবং training/train_pond_hatch.py চালিয়ে .tflite ও _meta.json ফাইল app/src/main/assets/ ফোল্ডারে রাখুন।",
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

    if (confirmHatchClear) {
        AlertDialog(
            onDismissRequest = { confirmHatchClear = false },
            confirmButton = {
                TextButton(onClick = { vm.clearHatchTraining("auto"); confirmHatchClear = false }) {
                    Text("মুছুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmHatchClear = false }) { Text("না") }
            },
            text = { Text("শুধু স্বয়ংক্রিয় (auto_) হ্যাচ স্ট্রিপ মুছবে। আপনার যাচাইকৃত (user_) হ্যাচ লেবেল থাকবে।") },
        )
    }
}

private fun bnCount(v: Int): String = BanglaDigits.toBn(v.toString())
