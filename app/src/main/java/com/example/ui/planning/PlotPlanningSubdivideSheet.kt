package com.example.ui.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import java.util.Locale

private fun parseSurveyDecimal(raw: String): Double? {
    val normalized = buildString(raw.length) {
        raw.trim().forEach { ch ->
            when (ch) {
                in '০'..'৯' -> append('0' + (ch - '০'))
                else -> append(ch)
            }
        }
    }
    return normalized.toDoubleOrNull()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartSubdivideSheet(
    plot: PlanningPlot,
    initialRoadWidthFt: Double,
    onApply: (refEdgeIndex: Int?, weights: List<Double>, names: List<String>, roadOption: RoadOption, roadWidthFt: Double, keepSerial: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val totalSqFt = remember(plot) { PlotGeometryEngine.areaSqFeet(plot.points) }
    val edges = remember(plot) { PlotGeometryEngine.edgeLengths(plot.points) }

    var areaUnit by remember { mutableStateOf(PlanningAreaUnit.DECIMAL) }
    var showUnitMenu by remember { mutableStateOf(false) }
    var selectedRefEdge by remember { mutableStateOf<Int?>(null) }
    var partCount by remember { mutableIntStateOf(2) }
    var divisionMode by remember { mutableStateOf(DivisionMode.EQUAL) }
    var roadOption by remember { mutableStateOf(RoadOption.NONE) }
    var roadWidthFt by remember { mutableStateOf(initialRoadWidthFt) }
    var customRoadText by remember { mutableStateOf(String.format(Locale.US, "%.0f", initialRoadWidthFt)) }
    var keepSerial by remember { mutableStateOf(true) }

    val partNames = remember { mutableStateListOf("প্লট ১", "প্লট ২", "প্লট ৩", "প্লট ৪", "প্লট ৫", "প্লট ৬", "প্লট ৭", "প্লট ৮") }
    val partValues = remember { mutableStateListOf("50.0", "50.0", "33.3", "25.0", "20.0", "16.7", "14.3", "12.5") }

    val parsedPartWeights = (0 until partCount).map { idx ->
        when (divisionMode) {
            DivisionMode.EQUAL -> 1.0
            DivisionMode.BY_AREA, DivisionMode.BY_PERCENT -> parseSurveyDecimal(partValues[idx])
        }
    }
    val hasInvalidPartInput = divisionMode != DivisionMode.EQUAL && parsedPartWeights.any { it == null || it <= 0.0 }
    val safePreviewWeights = if (divisionMode == DivisionMode.EQUAL || hasInvalidPartInput) {
        List(partCount) { 1.0 }
    } else {
        parsedPartWeights.map { it ?: 1.0 }
    }
    val previewEstimate = remember(plot, selectedRefEdge, safePreviewWeights, roadOption, roadWidthFt) {
        PlotGeometryEngine.estimateSubdivisionAreas(
            plot = plot,
            refEdgeIndex = selectedRefEdge,
            weights = safePreviewWeights,
            roadOption = roadOption,
            roadWidthFt = roadWidthFt,
        )
    }
    val netTotalInUnit = previewEstimate.netPlotAreaSqFt / areaUnit.sqFeetDivisor
    val roadAreaInUnit = previewEstimate.roadAreaSqFt / areaUnit.sqFeetDivisor

    fun refillEqualValues(mode: DivisionMode, count: Int, netUnitArea: Double) {
        if (mode == DivisionMode.BY_PERCENT) {
            val eq = String.format(Locale.US, "%.1f", 100.0 / count)
            for (i in 0 until count) partValues[i] = eq
        } else if (mode == DivisionMode.BY_AREA) {
            val eq = String.format(Locale.US, "%.2f", netUnitArea / count)
            for (i in 0 until count) partValues[i] = eq
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PureWhite,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = SurveyNavy, shape = RoundedCornerShape(14.dp), modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.GridView, contentDescription = null, tint = PureWhite, modifier = Modifier.size(22.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("স্মার্ট অটো ভাগবণ্টন স্টুডিও", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.5.sp), color = SurveyNavy)
                    Text("একাধিক প্লটে ভাগ করে ক্যানভাসে সরাসরি দেখুন", style = MaterialTheme.typography.bodySmall, color = MutedText)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "বন্ধ করুন") }
            }

            Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MapGreen.copy(alpha = 0.25f)), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("মোট জমি • ${plot.label}", style = MaterialTheme.typography.labelMedium, color = MapGreen)
                        Text(areaUnit.format(totalSqFt), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 21.sp), color = SurveyNavy)
                        if (roadOption != RoadOption.NONE && previewEstimate.roadAreaSqFt > 0.1) {
                            Text(
                                text = "রাস্তা: ${toBengaliDigits("%.2f".format(roadAreaInUnit))} ${areaUnit.labelBn} • নিট প্লট: ${toBengaliDigits("%.2f".format(netTotalInUnit))} ${areaUnit.labelBn}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xFF006D5B),
                            )
                        }
                    }
                    Box {
                        Surface(
                            color = PureWhite,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, SubtleBorder),
                            modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(50)).clickable { showUnitMenu = true },
                        ) {
                            Text("${areaUnit.labelBn} ▾", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = SurveyNavy, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                        }
                        DropdownMenu(expanded = showUnitMenu, onDismissRequest = { showUnitMenu = false }) {
                            PlanningAreaUnit.entries.forEach { u ->
                                DropdownMenuItem(
                                    text = { Text(u.labelBn) },
                                    onClick = {
                                        areaUnit = u
                                        showUnitMenu = false
                                        if (divisionMode == DivisionMode.BY_AREA) {
                                            val nextNet = previewEstimate.netPlotAreaSqFt / u.sqFeetDivisor
                                            refillEqualValues(divisionMode, partCount, nextNet)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Text("১. বণ্টনের রেফারেন্স বাহু (ঐচ্ছিক)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectablePill(selected = selectedRefEdge == null, label = "স্বয়ংক্রিয় সেরা দিক", onClick = { selectedRefEdge = null })
                edges.forEachIndexed { idx, len ->
                    SelectablePill(
                        selected = selectedRefEdge == idx,
                        label = "বাহু ${toBengaliDigits(idx + 1)} (${toBengaliDigits("%.1f".format(len))}')",
                        onClick = { selectedRefEdge = idx },
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("২. কত ভাগে বণ্টন হবে?", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
                Surface(color = SoftCanvasTint, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SubtleBorder)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            if (partCount > 2) {
                                partCount--
                                refillEqualValues(divisionMode, partCount, netTotalInUnit)
                            }
                        }) { Icon(Icons.Filled.Remove, contentDescription = "কমান") }
                        Text(toBengaliDigits(partCount), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = SurveyNavy, modifier = Modifier.padding(horizontal = 6.dp))
                        IconButton(onClick = {
                            if (partCount < 8) {
                                partCount++
                                refillEqualValues(divisionMode, partCount, netTotalInUnit)
                            }
                        }) { Icon(Icons.Filled.Add, contentDescription = "বাড়ান") }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DivisionMode.entries.forEach { m ->
                    SelectablePill(
                        selected = divisionMode == m,
                        label = m.labelBn,
                        onClick = {
                            divisionMode = m
                            refillEqualValues(m, partCount, netTotalInUnit)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Surface(color = SoftCanvasTint.copy(alpha = 0.55f), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in 0 until partCount) {
                        val equalDisplay = "%.3f".format(netTotalInUnit / partCount)
                        val rowInvalid = divisionMode != DivisionMode.EQUAL && ((parsedPartWeights[i] ?: 0.0) <= 0.0)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(PLANNING_FILL_PALETTE[i % PLANNING_FILL_PALETTE.size].first)),
                            ) {
                                Text(toBengaliDigits(i + 1), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
                            }
                            OutlinedTextField(
                                value = partNames[i],
                                onValueChange = { partNames[i] = it },
                                singleLine = true,
                                modifier = Modifier.weight(1.2f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            OutlinedTextField(
                                value = when (divisionMode) {
                                    DivisionMode.EQUAL -> "$equalDisplay ${areaUnit.labelBn}"
                                    DivisionMode.BY_AREA, DivisionMode.BY_PERCENT -> partValues[i]
                                },
                                onValueChange = { if (divisionMode != DivisionMode.EQUAL) partValues[i] = it },
                                readOnly = divisionMode == DivisionMode.EQUAL,
                                isError = rowInvalid,
                                singleLine = true,
                                suffix = if (divisionMode == DivisionMode.BY_PERCENT) ({ Text("%", fontSize = 11.sp) }) else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                            )
                        }
                    }

                    if (divisionMode != DivisionMode.EQUAL) {
                        val enteredSum = parsedPartWeights.sumOf { (it ?: 0.0).coerceAtLeast(0.0) }
                        val target = if (divisionMode == DivisionMode.BY_PERCENT) 100.0 else netTotalInUnit
                        val diff = enteredSum - target
                        val ok = !hasInvalidPartInput && kotlin.math.abs(diff) <= (if (divisionMode == DivisionMode.BY_PERCENT) 0.5 else (target * 0.02).coerceAtLeast(0.01))
                        val msg = when {
                            hasInvalidPartInput -> "প্রতিটি ভাগের ঘরে ০-এর বড় সঠিক সংখ্যা লিখুন"
                            divisionMode == DivisionMode.BY_PERCENT -> {
                                if (ok) "মোট: ${toBengaliDigits("%.1f".format(enteredSum))}% — নিখুঁতভাবে মিলেছে ✓"
                                else "মোট: ${toBengaliDigits("%.1f".format(enteredSum))}% (আনুপাতিক হারে ভাগ হবে)"
                            }
                            roadOption != RoadOption.NONE && previewEstimate.roadAreaSqFt > 0.1 ->
                                "ইনপুট: ${toBengaliDigits("%.2f".format(enteredSum))} / নিট জমি: ${toBengaliDigits("%.2f".format(target))} ${areaUnit.labelBn}" +
                                    if (ok) " ✓" else " (আনুপাতিক হারে ভাগ হবে)"
                            else ->
                                "ইনপুট: ${toBengaliDigits("%.2f".format(enteredSum))} / জমি: ${toBengaliDigits("%.2f".format(target))} ${areaUnit.labelBn}" +
                                    if (ok) " ✓" else " (আনুপাতিক হারে ভাগ হবে)"
                        }
                        Surface(
                            color = when {
                                hasInvalidPartInput -> Color(0xFFFFEBEE)
                                ok -> MapGreenSoftBg
                                else -> Color(0xFFFFF8E1)
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = when {
                                    hasInvalidPartInput -> Color(0xFFC62828)
                                    ok -> MapGreen
                                    else -> Color(0xFF9A5B00)
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            Text("৩. রাস্তার ব্যবস্থা (ঐচ্ছিক)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoadOption.entries.forEach { ro ->
                    SelectablePill(
                        selected = roadOption == ro,
                        label = ro.labelBn,
                        selectedBg = Color(0xFF006D5B),
                        onClick = { roadOption = ro },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (roadOption != RoadOption.NONE) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("রাস্তার প্রস্থ (ফুট):", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color(0xFF006D5B))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ROAD_WIDTH_PRESETS_FT.forEach { w ->
                            SelectablePill(
                                selected = kotlin.math.abs(roadWidthFt - w) < 0.1,
                                label = "${toBengaliDigits("%.0f".format(w))}'",
                                selectedBg = Color(0xFF006D5B),
                                onClick = {
                                    roadWidthFt = w
                                    customRoadText = String.format(Locale.US, "%.0f", w)
                                },
                            )
                        }
                        OutlinedTextField(
                            value = customRoadText,
                            onValueChange = { txt ->
                                customRoadText = txt
                                parseSurveyDecimal(txt)?.takeIf { it in 1.0..60.0 }?.let { roadWidthFt = it }
                            },
                            label = { Text("কাস্টম", fontSize = 10.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.width(86.dp),
                        )
                    }
                    previewEstimate.warningBn?.let { warn ->
                        Text(
                            text = "⚠ $warn",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color(0xFF9A5B00),
                        )
                    }
                    if (roadOption == RoadOption.MIDDLE) {
                        Text(
                            text = "মাঝের রাস্তাটি প্লটগুলোর অনুপাত ও আসল ক্ষেত্রফল হিসাব করে নিখুঁতভাবে বসবে।",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedText,
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("প্লটের নামের সিরিয়াল ঠিক রাখুন", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = BodyInk)
                Switch(checked = keepSerial, onCheckedChange = { keepSerial = it }, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF006D5B)))
            }

            Button(
                onClick = { onApply(selectedRefEdge, safePreviewWeights, partNames.take(partCount), roadOption, roadWidthFt, keepSerial) },
                enabled = !hasInvalidPartInput,
                colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("smart_subdivide_apply_button"),
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("স্মার্ট প্যাটার্ন তৈরি করুন", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp))
            }
        }
    }
}

@Composable
internal fun SelectablePill(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedBg: Color = SurveyNavy,
) {
    Surface(
        color = if (selected) selectedBg else SoftCanvasTint,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) selectedBg else SubtleBorder),
        modifier = modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                color = if (selected) PureWhite else BodyInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
