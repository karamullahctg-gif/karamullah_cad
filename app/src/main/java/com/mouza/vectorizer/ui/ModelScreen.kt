package com.mouza.vectorizer.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.training.DatasetImporter
import com.mouza.vectorizer.training.TrainingStore
import java.util.Locale

/**
 * "মডেল ও ডেটা" ট্যাব:
 *  ১. মডেলের মান (এই নকশার যাচাই করা নম্বর দিয়ে) ও থ্রেশহোল্ড ক্যালিব্রেশন
 *  ২. দাগ নম্বরের নিয়ম যাচাই (সর্বোচ্চ দাগ, পুনরাবৃত্তি, প্রতিবেশী)
 *  ৩. প্রশিক্ষণ ডেটা: এই নকশা থেকে সংরক্ষণ, কৃত্রিম ডেটা, পাবলিক ডেটাসেট আমদানি, ZIP শেয়ার
 */
@Composable
fun ModelScreen(vm: MainViewModel, launch: (android.content.Intent) -> Unit) {
    val busy by vm.busy.collectAsState()
    val msg by vm.lastMsg.collectAsState()
    val counts by vm.storeCounts.collectAsState()
    val report by vm.report.collectAsState()
    val validation by vm.validation.collectAsState()
    val threshold by vm.threshold.collectAsState()
    val maxDag by vm.maxDag.collectAsState()
    val deleted by vm.deleted.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        busy?.let { Column { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(it, style = MaterialTheme.typography.labelMedium) } }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        // ---------- মডেল ----------
        Section("মডেল") {
            Text("শ্রেণি: ${vm.meta.classes.joinToString(", ") { TrainingStore.CLASS_BN[it] ?: it }}")
            Text(if (vm.meta.gateModel != null) "দুই ধাপের মডেল: অঙ্ক কি না যাচাই চালু" else "এক ধাপের মডেল (gate মডেল নেই)")
            Text("নিশ্চিত হওয়ার থ্রেশহোল্ড: ${f(threshold, 3)}")
            var t by remember(threshold) { mutableFloatStateOf(threshold) }
            Slider(value = t, onValueChange = { t = it }, valueRange = 0.5f..0.999f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.applyThreshold(t) }) { Text("${f(t, 3)} প্রয়োগ") }
                OutlinedButton(onClick = { vm.resetThreshold() }) { Text("মডেলের মান") }
            }
        }

        // ---------- মূল্যায়ন ----------
        Section("মডেলের মান (এই নকশায়)") {
            Text("দাগ তালিকায় নম্বরগুলো \"ঠিক\" বা সংশোধন করুন, ভুল বক্স \"বাদ\" দিন। তারপর মাপুন। প্রশিক্ষণে ব্যবহার হয়নি এমন নকশায় এটিই আসল নির্ভুলতা।",
                style = MaterialTheme.typography.bodySmall)
            Button(onClick = { vm.evaluate() }) { Text("মান মাপুন") }
            report?.let { r ->
                Text("যাচাই করা নম্বর: ${bn(r.verified)} · মুছে ফেলা: ${bn(r.deleted)}")
                Text("পুরো নম্বর সঠিক: ${pct(r.numberAcc)} · অঙ্ক সঠিক: ${pct(r.digitAcc)}", fontWeight = FontWeight.Bold)
                Text("বর্তমান থ্রেশহোল্ডে নিশ্চিত নম্বরের নির্ভুলতা: ${pct(r.precisionAtCurrent)}")
                Text("ভুল করে নিশ্চিত হওয়া junk: ${bn(r.junkFalseAccept)}")
                if (r.weakDigits.isNotEmpty())
                    Text("দুর্বল অঙ্ক (এগুলোর ডেটা আগে বাড়ান): " + r.weakDigits.joinToString { "${BanglaDigits.toBn(it.first.toString())} (${pct(it.second)})" })
                val st = r.suggestedThreshold
                if (st != null) {
                    Text("প্রস্তাবিত থ্রেশহোল্ড: ${f(st, 3)} → নির্ভুলতা ${pct(r.precisionAtSuggested)}, সঠিকের ${pct(r.coverageAtSuggested)} নিশ্চিত হবে")
                    Button(onClick = { vm.applyThreshold(st) }) { Text("প্রস্তাবিত থ্রেশহোল্ড প্রয়োগ") }
                } else Text("থ্রেশহোল্ড প্রস্তাবের জন্য অন্তত ২০টি যাচাই করা নম্বর দরকার।", style = MaterialTheme.typography.bodySmall)
            }
        }

        // ---------- নিয়ম যাচাই ----------
        Section("দাগ নম্বরের নিয়ম যাচাই") {
            var mx by remember(maxDag) { mutableStateOf(if (maxDag > 0) BanglaDigits.toBn(maxDag.toString()) else "") }
            OutlinedTextField(mx, { mx = it }, label = { Text("সর্বোচ্চ দাগ নম্বর (খালি = অনুমান)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Button(onClick = { vm.setMaxDag(BanglaDigits.toEn(mx).toIntOrNull() ?: 0); vm.runValidation() }) { Text("নিয়ম যাচাই চালান") }
            validation?.let { v ->
                Text("ব্যবহৃত সর্বোচ্চ দাগ: ${bn(v.maxDag)} · অনিশ্চিত করা হয়েছে: ${bn(v.downgraded)}")
                v.counts.forEach { (k, c) -> Text("• ${k.bn}: ${bn(c)}") }
            }
        }

        // ---------- প্রশিক্ষণ ডেটা ----------
        Section("প্রশিক্ষণ ডেটা (ফোনে জমা)") {
            val total = counts.values.sum()
            Text("মোট ${bn(total)}টি ছবি")
            Text(TrainingStore.CLASSES.joinToString("  ") { c -> "${TrainingStore.CLASS_BN[c] ?: BanglaDigits.toBn(c)}: ${bn(counts[c] ?: 0)}" },
                style = MaterialTheme.typography.bodySmall)
            val low = TrainingStore.DIGITS.filter { (counts[it] ?: 0) < 1000 }
            if (low.isNotEmpty()) Text("লক্ষ্য প্রতি অঙ্কে ১,০০০+। কম আছে: ${low.joinToString(" ") { BanglaDigits.toBn(it) }}",
                style = MaterialTheme.typography.bodySmall)

            var auto by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(auto, { auto = it }); Text("খুব উঁচু আত্মবিশ্বাসের (≥০.৯৯) নিশ্চিত নম্বরও নিন", style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = { vm.saveTrainingFromMap(auto) }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                Text("এই নকশার যাচাই করা নম্বর + কঠিন নেগেটিভ সংরক্ষণ (মুছে ফেলা ${bn(deleted.size)})")
            }

            var nSyn by remember { mutableStateOf("2000") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nSyn, { nSyn = it }, label = { Text("কৃত্রিম নম্বর") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(140.dp))
                Button(onClick = { vm.generateSynthetic(BanglaDigits.toEn(nSyn).toIntOrNull() ?: 2000) }, enabled = busy == null) { Text("কৃত্রিম ডেটা তৈরি") }
            }

            ImportBox(vm, busy == null)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.shareTrainingData(launch) }, enabled = busy == null && total > 0) { Text("ডেটা ZIP শেয়ার") }
                var confirm by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { confirm = true }, enabled = busy == null) { Text("কৃত্রিম ডেটা মুছুন") }
                if (confirm) AlertDialog(
                    onDismissRequest = { confirm = false },
                    confirmButton = { TextButton({ vm.clearTraining("synth"); confirm = false }) { Text("মুছুন") } },
                    dismissButton = { TextButton({ confirm = false }) { Text("না") } },
                    text = { Text("শুধু কৃত্রিম (synth_) ছবি মুছবে। যাচাই করা ডেটা থাকবে।") },
                )
            }
            Text("ZIP কম্পিউটারে নিয়ে training/train_bn_digits.py চালান। নতুন bn_digit_cnn.tflite, bn_digit_gate.tflite ও bn_digit_meta.json app/src/main/assets-এ রেখে অ্যাপ আবার বিল্ড করুন।",
                style = MaterialTheme.typography.bodySmall)
        }

        PlotTrainingCard(vm = vm, enabled = busy == null, launch = launch)
    }
}

@Composable
private fun ImportBox(vm: MainViewModel, enabled: Boolean) {
    var mode by remember { mutableStateOf(DatasetImporter.Mode.FOLDER) }
    var offset by remember { mutableStateOf("0") }
    var maxPer by remember { mutableStateOf("3000") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importDataset(uri, mode, BanglaDigits.toEn(offset).toIntOrNull() ?: 0, BanglaDigits.toEn(maxPer).toIntOrNull() ?: 3000)
    }
    Card { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("পাবলিক ডেটাসেট ZIP আমদানি (NumtaDB, CMATERdb, BanglaLekha-Isolated, Ekush)", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DatasetImporter.Mode.entries.forEach { m -> FilterChip(mode == m, { mode = m }, label = { Text(m.bn) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (mode == DatasetImporter.Mode.FOLDER)
                OutlinedTextField(offset, { offset = it }, label = { Text("ফোল্ডার offset") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            OutlinedTextField(maxPer, { maxPer = it }, label = { Text("প্রতি অঙ্কে সর্বোচ্চ") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
        }
        Text("ফোল্ডারের নাম ০–৯ হলে offset ০ রাখুন। ফোল্ডার সংখ্যায় হলে (যেমন অঙ্ক 51…60) প্রথমটি offset দিন। ডেটাসেটের লাইসেন্স দেখে নিন।",
            style = MaterialTheme.typography.bodySmall)
        Button(onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }, enabled = enabled) {
            Text("ZIP বেছে নিন")
        }
    } }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium); content()
        }
    }
}

private fun f(v: Float, d: Int) = BanglaDigits.toBn(String.format(Locale.US, "%.${d}f", v))
private fun pct(v: Double) = BanglaDigits.toBn(String.format(Locale.US, "%.1f", v * 100)) + "%"
private fun bn(v: Int) = BanglaDigits.toBn(v.toString())
