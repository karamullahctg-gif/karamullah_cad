package com.example.ui.digitize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.toBengaliDigits
import com.example.ui.theme.SurveyNavy

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DigitizeScaleSheet(
    state: MapDigitizeUiState,
    onDismiss: () -> Unit,
    onApplyPreset: (DigitizeScalePreset, Int?, Int) -> Unit,
    onStartScaleLine: () -> Unit,
) {
    var customRfText by remember(state.rfDenominator) { mutableStateOf(state.rfDenominator.toString()) }
    var dpiText by remember(state.scanDpi) { mutableStateOf(if (state.scanDpi > 0) state.scanDpi.toString() else "") }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("নকশার স্কেল নির্বাচন করুন", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = SurveyNavy)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DigitizeScalePreset.entries.filter { it != DigitizeScalePreset.CUSTOM }.forEach { preset ->
                    FilterChip(
                        selected = state.scalePreset == preset,
                        onClick = { onApplyPreset(preset, null, dpiText.toIntOrNull() ?: 0) },
                        label = { Text(preset.labelBn, fontSize = 12.5.sp) },
                    )
                }
            }
            OutlinedTextField(
                value = customRfText,
                onValueChange = { customRfText = it.filter { ch -> ch.isDigit() }.take(6) },
                label = { Text("নিজের স্কেল ফ্যাক্টর (১ : ____)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("স্ক্যান DPI (JPG/PNG ছবির জন্য ঐচ্ছিক)", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = Color(0xFF334155))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(200, 300, 400, 600).forEach { dpi ->
                    FilterChip(
                        selected = dpiText.toIntOrNull() == dpi,
                        onClick = { dpiText = if (dpiText.toIntOrNull() == dpi) "" else dpi.toString() },
                        label = { Text(toBengaliDigits(dpi), fontSize = 11.5.sp) },
                    )
                }
            }
            OutlinedTextField(
                value = dpiText,
                onValueChange = { dpiText = it.filter { ch -> ch.isDigit() }.take(4) },
                label = { Text("কাস্টম DPI (যেমন: 300)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            val previewRf = customRfText.toIntOrNull()?.takeIf { it > 0 } ?: state.rfDenominator
            val previewDpi = dpiText.toIntOrNull() ?: 0
            val previewPxPerFt = DigitizeScalePreset.computePxPerFoot(
                rfDenominator = previewRf,
                pdfPageWidthPt = state.pdfPageWidthPt,
                renderedWidthPx = state.sourceBitmap?.width ?: 0,
                scanDpi = previewDpi,
            )
            val previewPxStr = toBengaliDigits(String.format(java.util.Locale.US, "%.2f", previewPxPerFt))
            Surface(
                color = Color(0xFFF0F9FF),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFBAE6FD)),
                modifier = Modifier.fillMaxWidth().testTag("digitize_scale_preview_box"),
            ) {
                Text(
                    text = "আনুমানিক প্রিভিউ: ১ ফুট ≈ $previewPxStr px (স্কেল ১ : ${toBengaliDigits(previewRf)})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SurveyNavy,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            if (!state.isPdfFile && previewDpi < 30) {
                Surface(
                    color = Color(0xFFFFFBEB),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                    modifier = Modifier.fillMaxWidth().testTag("digitize_scale_dpi_warning"),
                ) {
                    Text(
                        text = "সতর্কতা: ছবিতে DPI তথ্য নেই। সঠিক মাপ পেতে DPI লিখুন অথবা \"স্কেল-দাগ মাপুন\" দিয়ে ২-পয়েন্ট ক্যালিব্রেট করুন।",
                        fontSize = 11.5.sp,
                        color = Color(0xFF92400E),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onStartScaleLine,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Straighten, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("স্কেল-দাগ মাপুন", fontSize = 12.5.sp)
                }
                Button(
                    onClick = {
                        val parsedRf = customRfText.toIntOrNull()
                        val parsedDpi = dpiText.toIntOrNull() ?: 0
                        onApplyPreset(DigitizeScalePreset.CUSTOM, parsedRf ?: state.rfDenominator, parsedDpi)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("সেট করুন", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DigitizeDisplaySheet(
    settings: DigitizeDisplaySettings,
    hasActiveCrop: Boolean = false,
    onDismiss: () -> Unit,
    onChange: (DigitizeDisplaySettings) -> Unit,
    onRescanWithSettings: () -> Unit,
    onRescanFullSheet: () -> Unit = onRescanWithSettings,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("রঙ, লেয়ার ও স্ক্যান সেটিং", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = SurveyNavy)
            Text("ক্যানভাস থিম", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DigitizeThemePalette.entries.forEach { pal ->
                    FilterChip(
                        selected = settings.theme == pal,
                        onClick = { onChange(settings.copy(theme = pal)) },
                        label = { Text(pal.labelBn, fontSize = 12.sp) },
                    )
                }
            }

            ToggleRow("মূল স্ক্যান নকশা দেখান", settings.showRawScan) {
                onChange(settings.copy(showRawScan = it))
            }
            if (settings.showRawScan) {
                Text("মূল নকশার স্বচ্ছতা: ${toBengaliDigits((settings.rawScanOpacity * 100).toInt())}%", fontSize = 12.5.sp)
                Slider(
                    value = settings.rawScanOpacity,
                    onValueChange = { onChange(settings.copy(rawScanOpacity = it)) },
                    valueRange = 0.15f..1f,
                )
            }
            ToggleRow("দাগ নম্বর দেখান", settings.showPlotNumbers) { onChange(settings.copy(showPlotNumbers = it)) }
            ToggleRow("শতক ক্ষেত্রফল দেখান", settings.showAreaDecimal) { onChange(settings.copy(showAreaDecimal = it)) }
            ToggleRow("বাহুর মাপ (ফুট) দেখান", settings.showEdgeLengths) { onChange(settings.copy(showEdgeLengths = it)) }

            Text("লাইন পুরুত্ব: ${toBengaliDigits(settings.lineWidthPercent.toInt())}%", fontSize = 12.5.sp)
            Slider(
                value = settings.lineWidthPercent,
                onValueChange = { onChange(settings.copy(lineWidthPercent = it)) },
                valueRange = 60f..220f,
            )
            Text("লেখার সাইজ: ${toBengaliDigits(settings.textSizePercent.toInt())}%", fontSize = 12.5.sp)
            Slider(
                value = settings.textSizePercent,
                onValueChange = { onChange(settings.copy(textSizePercent = it)) },
                valueRange = 70f..170f,
            )

            HorizontalDivider()
            Text("পুনরায় স্ক্যান থ্রেশহোল্ড: ${toBengaliDigits(settings.borderThreshold)}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Slider(
                value = settings.borderThreshold.toFloat(),
                onValueChange = { onChange(settings.copy(borderThreshold = it.toInt())) },
                valueRange = 60f..210f,
            )
            Text("ভাঙা আইল জোড়া দেওয়ার শক্তি", fontSize = 12.5.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "হালকা", 1 to "মাঝারি", 2 to "শক্ত").forEach { (pass, label) ->
                    FilterChip(
                        selected = settings.sealGapsStrength == pass,
                        onClick = { onChange(settings.copy(sealGapsStrength = pass)) },
                        label = { Text(label) },
                    )
                }
            }
            Text("অতিরিক্ত সোজা রেখা (স্মুথনেস)", fontSize = 12.5.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "কম", 1 to "হালকা", 2 to "মাঝারি").forEach { (level, label) ->
                    FilterChip(
                        selected = settings.simplifyStrength == level,
                        onClick = { onChange(settings.copy(simplifyStrength = level)) },
                        label = { Text(label) },
                    )
                }
            }
            if (hasActiveCrop) {
                Surface(
                    color = Color(0xFFECFDF5),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "এখন শুধু ক্রপ করা অংশে স্ক্যান হচ্ছে",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF065F46),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                onDismiss()
                                onRescanFullSheet()
                            },
                        ) {
                            Text("পুরো পাতা", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
                        }
                    }
                }
            }
            Button(
                onClick = {
                    onDismiss()
                    onRescanWithSettings()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (hasActiveCrop) "ক্রপ অংশ পুনরায় স্ক্যান করুন" else "এই সেটিং দিয়ে পুনরায় স্ক্যান করুন",
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DigitizePlotDetailSheet(
    plot: DigitizePlot,
    state: MapDigitizeUiState,
    onDismiss: () -> Unit,
    onSaveNumber: (String) -> Unit,
    onExportSinglePdf: () -> Unit,
    onExportSingleDxf: () -> Unit,
    onSendToPlanning: () -> Unit,
    onDeletePlot: () -> Unit,
) {
    val fpp = state.feetPerPx
    var numberInput by remember(plot.id, plot.plotNumber) { mutableStateOf(plot.plotNumber) }
    val edges = remember(plot, fpp) { plot.edgeLengthsFeet(fpp) }
    val thumb = state.activeThumbnailBitmap?.takeIf { !it.isRecycled }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "দাগ ${plot.displayNumber}",
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = SurveyNavy,
            )

            if (thumb != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF1F5F9)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = "মূল নকশায় এই দাগের অংশ",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                    )
                }
            }

            MetricRow("ক্ষেত্রফল (শতক)", "${MapDigitizeFormatter.formatDecimal(plot.areaDecimal(fpp))} শতক")
            MetricRow("কাঠা", "${MapDigitizeFormatter.formatKatha(plot.areaKatha(fpp))} কাঠা")
            MetricRow("বিঘা", "${MapDigitizeFormatter.formatBigha(plot.areaBigha(fpp))} বিঘা")
            MetricRow("একর", MapDigitizeFormatter.formatAcre(plot.areaAcre(fpp)))
            MetricRow("বর্গফুট", MapDigitizeFormatter.formatSqFt(plot.areaSqFeet(fpp)))
            MetricRow("পরিসীমা", "${MapDigitizeFormatter.formatFeet(plot.perimeterFeet(fpp))} ফুট")

            if (edges.size <= 16) {
                HorizontalDivider()
                edges.forEachIndexed { idx, ft ->
                    MetricRow("বাহু ${toBengaliDigits(idx + 1)}", "${MapDigitizeFormatter.formatFeet(ft)} ফুট")
                }
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = numberInput,
                    onValueChange = { numberInput = it.take(18) },
                    label = { Text("দাগ নম্বর লিখুন") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("digitize_plot_number_input"),
                )
                Button(
                    onClick = { onSaveNumber(numberInput) },
                    colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                    modifier = Modifier.height(52.dp),
                ) {
                    Text("সেভ", fontWeight = FontWeight.Bold)
                }
            }
            val dupOwners = remember(numberInput, state.plots, plot.id) {
                MapDigitizeStandardsHelper.findDuplicatePlotNumberOwners(state.plots, plot.id, numberInput)
            }
            if (dupOwners.isNotEmpty()) {
                Surface(
                    color = Color(0xFFFFFBEB),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                    modifier = Modifier.fillMaxWidth().testTag("digitize_duplicate_plot_warning"),
                ) {
                    Text(
                        text = "সতর্কতা: '${numberInput.trim()}' দাগ নম্বরটি আগেই অন্য ${toBengaliDigits(dupOwners.size)}টি প্লটে ব্যবহার হয়েছে।",
                        fontSize = 11.5.sp,
                        color = Color(0xFF92400E),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onExportSinglePdf, modifier = Modifier.weight(1f)) {
                    Text("PDF প্রিন্ট", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onExportSingleDxf, modifier = Modifier.weight(1f)) {
                    Text("DXF সেভ", fontSize = 12.sp)
                }
            }
            Button(
                onClick = onSendToPlanning,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF008F63)),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.CallSplit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("এই প্লট ভাগবণ্টন / প্ল্যানিংয়ে নিন", fontWeight = FontWeight.Bold)
            }
            TextButton(
                onClick = onDeletePlot,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("এই প্লট মুছে ফেলুন", color = Color(0xFFDC2626))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DigitizeReviewDialog(
    queue: List<DigitizePlot>,
    allPlots: List<DigitizePlot> = queue,
    thumbnail: android.graphics.Bitmap?,
    onSelectPlot: (DigitizePlot) -> Unit,
    onSaveAndNext: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    if (queue.isEmpty()) { onDismiss(); return }
    var currentId by remember { mutableStateOf(queue.first().id) }
    val safeIdx = queue.indexOfFirst { it.id == currentId }.let { if (it >= 0) it else 0 }
    val current = queue[safeIdx]
    var input by remember(current.id) { mutableStateOf(current.plotNumber) }
    val suggestions = remember(current.id, allPlots, input) {
        MapDigitizeGeometryHelper.suggestPlotNumbers(current, allPlots, input)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = Color.White, shape = RoundedCornerShape(20.dp)) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "দেখে নিন (${toBengaliDigits(safeIdx + 1)}/${toBengaliDigits(queue.size)})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = SurveyNavy,
                    )
                    TextButton(onClick = onDismiss) { Text("বন্ধ") }
                }
                if (current.reviewReasonBn.isNotBlank()) {
                    Text(current.reviewReasonBn, color = Color(0xFFB91C1C), fontSize = 12.sp)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF1F5F9)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumbnail != null && !thumbnail.isRecycled) {
                        Image(
                            bitmap = thumbnail.asImageBitmap(),
                            contentDescription = "মূল দাগ নম্বর ছবি",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                        )
                    } else {
                        Text("ছবি লোড হচ্ছে...", fontSize = 12.sp, color = Color.Gray)
                    }
                }
                if (suggestions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = suggestions.first().reasonBn,
                            fontSize = 11.5.sp,
                            color = Color(0xFF0369A1),
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            suggestions.forEach { sug ->
                                FilterChip(
                                    selected = input.trim() == sug.numberText,
                                    onClick = { input = sug.numberText },
                                    label = { Text("সম্ভাব্য: ${sug.numberText}", fontSize = 11.5.sp) },
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(18) },
                    label = { Text("সঠিক দাগ নম্বর বসান") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val reviewDupOwners = remember(input, allPlots, current.id) {
                    MapDigitizeStandardsHelper.findDuplicatePlotNumberOwners(allPlots, current.id, input)
                }
                if (reviewDupOwners.isNotEmpty()) {
                    Surface(
                        color = Color(0xFFFFFBEB),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                        modifier = Modifier.fillMaxWidth().testTag("digitize_review_duplicate_warning"),
                    ) {
                        Text(
                            text = "সতর্কতা: '${input.trim()}' দাগ নম্বরটি আগেই অন্য ${toBengaliDigits(reviewDupOwners.size)}টি প্লটে আছে।",
                            fontSize = 11.5.sp,
                            color = Color(0xFF92400E),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        enabled = safeIdx > 0,
                        onClick = {
                            val prev = queue[(safeIdx - 1).coerceAtLeast(0)]
                            currentId = prev.id
                            onSelectPlot(prev)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("আগের", fontSize = 12.sp)
                    }
                    TextButton(
                        enabled = queue.size > 1,
                        onClick = {
                            val nextIdx = (safeIdx + 1) % queue.size
                            val nextPlot = queue[nextIdx]
                            currentId = nextPlot.id
                            onSelectPlot(nextPlot)
                        },
                    ) {
                        Text("পরে", fontSize = 12.sp, color = SurveyNavy, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        enabled = input.trim().isNotEmpty(),
                        onClick = {
                            val trimmed = input.trim()
                            if (trimmed.isEmpty()) return@Button
                            val remaining = queue.filter { it.id != current.id }
                            onSaveAndNext(current.id, trimmed)
                            val nextPlot = remaining.getOrNull(safeIdx.coerceAtMost(remaining.lastIndex))
                            if (nextPlot != null) {
                                currentId = nextPlot.id
                                onSelectPlot(nextPlot)
                            } else {
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                        modifier = Modifier.weight(1.1f),
                    ) {
                        Text("বসান", fontSize = 12.sp)
                        Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DigitizeExportSheet(
    state: MapDigitizeUiState,
    onDismiss: () -> Unit,
    onScopeChange: (DigitizeExportScope) -> Unit,
    onPaperChange: (DigitizePagePaper) -> Unit,
    onIncludeAreaChange: (Boolean) -> Unit,
    onOpenPrintStudio: () -> Unit,
    onExport: (String) -> Unit,
) {
    val hasSelection = state.multiSelectedIds.isNotEmpty() || state.selectedPlot != null
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("প্রিন্ট ও এক্সপোর্ট স্টুডিও", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = SurveyNavy)
            Text("কতটুকু নেবেন", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.exportScope == DigitizeExportScope.ALL_PLOTS,
                    onClick = { onScopeChange(DigitizeExportScope.ALL_PLOTS) },
                    label = { Text("সম্পূর্ণ নকশা (${toBengaliDigits(state.plots.size)})") },
                )
                FilterChip(
                    selected = state.exportScope == DigitizeExportScope.SELECTED_PLOTS,
                    enabled = hasSelection,
                    onClick = { onScopeChange(DigitizeExportScope.SELECTED_PLOTS) },
                    label = { Text("নির্বাচিত দাগ") },
                )
            }
            Text("PDF কাগজের মাপ", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DigitizePagePaper.entries.forEach { paper ->
                    FilterChip(
                        selected = state.exportPaper == paper,
                        onClick = { onPaperChange(paper) },
                        label = { Text(paper.labelBn, fontSize = 12.sp) },
                    )
                }
            }
            ToggleRow("দাগের ভেতর শতক লিখুন", state.exportIncludeArea, onIncludeAreaChange)
            Button(
                onClick = onOpenPrintStudio,
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("digitize_open_print_studio_from_export"),
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("প্রিন্ট স্টুডিওতে সাজান (হেডার/স্বাক্ষর/প্রিভিউ)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
            HorizontalDivider()

            ExportOptionRow(Icons.Filled.Architecture, "DXF এক্সপোর্ট (AutoCAD)", "প্লট লাইন ও দাগ নম্বর সহ CAD ফাইল") { onExport("dxf") }
            ExportOptionRow(Icons.Filled.Architecture, "Point-only DXF (পয়েন্ট ফাইল)", "শুধু কোণার বিন্দু ও দাগ নম্বরসহ DXF") { onExport("dxf_points") }
            ExportOptionRow(Icons.Filled.PictureAsPdf, "${state.exportPaper.labelBn} PDF রিপোর্ট", "প্রিন্ট উপযোগী ভেক্টর মৌজা নকশা") { onExport("pdf") }
            ExportOptionRow(Icons.Filled.Image, "PNG ছবি এক্সপোর্ট", "উচ্চ-রেজোলিউশন ডিজিটাল নকশা ছবি") { onExport("png") }
            ExportOptionRow(Icons.Filled.Image, "Transparent PNG (স্বচ্ছ)", "ব্যাকগ্রাউন্ড ছাড়া ভেক্টর ওভারলে ছবি") { onExport("png_transparent") }
            ExportOptionRow(Icons.Filled.Image, "JPG ছবি এক্সপোর্ট", "ছোট সাইজ ও সহজে শেয়ারযোগ্য ছবি") { onExport("jpg") }
            ExportOptionRow(Icons.Filled.Architecture, "KMZ ফাইল (Google Earth)", "Google Earth-এ দেখার জন্য প্যাকেজড নকশা") { onExport("kmz") }
            ExportOptionRow(Icons.Filled.Architecture, "SVG ভেক্টর ফাইল", "যেকোনো জুম-এ শার্প ভেক্টর আউটপুট") { onExport("svg") }
            ExportOptionRow(Icons.Filled.TableChart, "কো-অর্ডিনেট ও জমির CSV", "দাগ নম্বর, শতক ও স্থানাঙ্ক তালিকা") { onExport("csv") }
        }
    }
}

@Composable
private fun ExportOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        color = Color(0xFFF8FAFC),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = Color(0xFF0F172A))
                Text(subtitle, fontSize = 11.5.sp, color = Color(0xFF64748B))
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.5.sp, color = Color(0xFF0F172A))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color(0xFF64748B), fontSize = 13.sp)
        Text(value, color = Color(0xFF0F172A), fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
    }
}
