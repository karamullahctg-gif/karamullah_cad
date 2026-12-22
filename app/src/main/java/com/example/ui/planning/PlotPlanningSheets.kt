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
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Pentagon
import androidx.compose.material.icons.filled.Polyline
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.mapnoksha.AreaUnit
import com.example.ui.mapnoksha.DistanceUnit
import com.example.ui.mapnoksha.GeoAreaCalculator
import com.example.ui.mapnoksha.MeasuredPlot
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
            // Header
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

            // Total Area Card (with live road deduction preview when road is enabled)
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

            // 1. Reference Edge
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

            // 2. Count & Division Mode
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

            // Division Mode Switcher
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

            // Per-part editable rows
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

                    // Live Sum Verification Bar for BY_PERCENT and BY_AREA (against NET area after road!)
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

            // 3. Road Option + Custom Width Presets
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

            // Serial toggle
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("প্লটের নামের সিরিয়াল ঠিক রাখুন", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = BodyInk)
                Switch(checked = keepSerial, onCheckedChange = { keepSerial = it }, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF006D5B)))
            }

            // Apply CTA
            Button(
                onClick = {
                    val weights = safePreviewWeights
                    onApply(selectedRefEdge, weights, partNames.take(partCount), roadOption, roadWidthFt, keepSerial)
                },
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
private fun SelectablePill(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPlotTemplateSheet(
    onOpenDesignBySides: () -> Unit,
    onStartCustomDraw: () -> Unit,
    onSelectTemplate: (PlotTemplate) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = SoftCanvasTint, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.GridView, contentDescription = null, tint = SurveyNavy) }
                }
                Column {
                    Text("নতুন প্লট বা আকৃতি যোগ করুন", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp), color = SurveyNavy)
                    Text("প্রস্তুতকৃত টেমপ্লেট বেছে নিন অথবা নিজে ড্র করুন", style = MaterialTheme.typography.bodySmall, color = MutedText)
                }
            }

            // Green hero card: বাহু দিয়ে সহজ ডিজাইন
            Surface(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onOpenDesignBySides).testTag("template_design_by_sides"),
            ) {
                Row(
                    modifier = Modifier
                        .background(Brush.horizontalGradient(listOf(Color(0xFF007A53), Color(0xFF00B377))))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(color = Color.White.copy(alpha = 0.2f), shape = CircleShape, modifier = Modifier.size(44.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = PureWhite) }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("বাহু দিয়ে সহজ ডিজাইন (সবচেয়ে সহজ)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.5.sp), color = PureWhite)
                        Text("শুধু বাহুর মাপ দিন — স্বয়ংক্রিয়ভাবে নিখুঁত ডিজাইন হবে", style = MaterialTheme.typography.bodySmall, color = PureWhite.copy(alpha = 0.9f))
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = PureWhite)
                }
            }

            // Blue hero card: কাস্টম পলি-লাইন ড্রয়িং
            Surface(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onStartCustomDraw).testTag("template_custom_draw"),
            ) {
                Row(
                    modifier = Modifier
                        .background(Brush.horizontalGradient(listOf(Color(0xFF0A4A8A), Color(0xFF0288D1))))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(color = Color.White.copy(alpha = 0.2f), shape = CircleShape, modifier = Modifier.size(44.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Polyline, contentDescription = null, tint = PureWhite) }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("কাস্টম পলি-লাইন ড্রয়িং", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.5.sp), color = PureWhite)
                        Text("ক্যানভাসে বিন্দু বসিয়ে যেকোনো অনিয়মিত আকৃতি আঁকুন", style = MaterialTheme.typography.bodySmall, color = PureWhite.copy(alpha = 0.9f))
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = PureWhite)
                }
            }

            Text("প্রস্তুতকৃত প্লট টেমপ্লেট:", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy, modifier = Modifier.padding(top = 4.dp))

            val templates = PlotTemplate.entries.chunked(2)
            templates.forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { t ->
                        val icon = when (t) {
                            PlotTemplate.RECTANGLE, PlotTemplate.SQUARE -> Icons.Filled.CropSquare
                            PlotTemplate.ROAD -> Icons.Filled.ForkRight
                            PlotTemplate.L_SHAPE -> Icons.Filled.TurnRight
                            PlotTemplate.TRIANGLE -> Icons.Filled.ChangeHistory
                            PlotTemplate.PENTAGON -> Icons.Filled.Pentagon
                        }
                        TemplateTile(icon = icon, title = t.titleBn, subtitle = t.subtitleBn, onClick = { onSelectTemplate(t) }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(color = SoftCanvasTint, shape = RoundedCornerShape(10.dp), modifier = Modifier.size(36.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = SurveyNavy, modifier = Modifier.size(19.dp)) }
            }
            Column {
                Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp), color = BodyInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.8.sp), color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun DesignBySidesDialog(
    hasSelectedPlot: Boolean = false,
    selectedPlotLabel: String? = null,
    onCreate: (label: String, sides: List<Double>, diagonalFt: Double?, replaceSelected: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var replaceSelected by remember { mutableStateOf(false) }
    var plotName by remember { mutableStateOf("নতুন প্লট") }
    var sideCount by remember { mutableIntStateOf(4) }
    val sides = remember { mutableStateListOf("30", "40", "30", "40", "20", "20") }
    var diagonalText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = { Text("বাহু দিয়ে নিখুঁত ডিজাইন", color = SurveyNavy, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (hasSelectedPlot) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            color = if (!replaceSelected) MapGreenSoftBg else SoftCanvasTint,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (!replaceSelected) MapGreen else SubtleBorder),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    replaceSelected = false
                                    if (plotName == selectedPlotLabel) plotName = "নতুন প্লট"
                                }
                                .testTag("sides_mode_new"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
                                Text(
                                    text = "নতুন প্লট যোগ",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (!replaceSelected) Color(0xFF005A3C) else BodyInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Surface(
                            color = if (replaceSelected) Color(0xFFE3F2FD) else SoftCanvasTint,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (replaceSelected) Color(0xFF0277BD) else SubtleBorder),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    replaceSelected = true
                                    if (!selectedPlotLabel.isNullOrBlank() && plotName == "নতুন প্লট") {
                                        plotName = selectedPlotLabel
                                    }
                                }
                                .testTag("sides_mode_replace"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
                                Text(
                                    text = "সিলেক্টেড বদলান",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (replaceSelected) Color(0xFF01579B) else BodyInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (replaceSelected && !selectedPlotLabel.isNullOrBlank()) {
                        Text(
                            text = "‘$selectedPlotLabel’ এর বাহু ও মাপ পরিবর্তন হবে (Undo করা যাবে)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF01579B),
                        )
                    }
                }
                OutlinedTextField(value = plotName, onValueChange = { plotName = it }, label = { Text("প্লটের নাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("বাহুর সংখ্যা:", fontWeight = FontWeight.SemiBold, color = BodyInk)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (sideCount > 3) sideCount-- }) { Icon(Icons.Filled.Remove, contentDescription = "কমান") }
                        Text(toBengaliDigits(sideCount), fontWeight = FontWeight.Bold, color = SurveyNavy)
                        IconButton(onClick = { if (sideCount < 6) sideCount++ }) { Icon(Icons.Filled.Add, contentDescription = "বাড়ান") }
                    }
                }
                for (i in 0 until sideCount) {
                    OutlinedTextField(
                        value = sides[i],
                        onValueChange = { sides[i] = it },
                        label = { Text("বাহু ${toBengaliDigits(i + 1)} (ফুট)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (sideCount == 4) {
                    OutlinedTextField(
                        value = diagonalText,
                        onValueChange = { diagonalText = it },
                        label = { Text("কর্ণ / Diagonal (১→৩, ঐচ্ছিক ফুট)") },
                        placeholder = { Text("যেমন: 50 (আয়তক্ষেত্র ৩০×৪০)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "কর্ণ দিলে ২টি ত্রিভুজে ১০০% নিখুঁত হবে; না দিলে ব্রহ্মগুপ্ত/সাইক্লিক সর্বোচ্চ ক্ষেত্রফল ধরে তৈরি হবে।",
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                            color = Color(0xFF005A3C),
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                } else if (sideCount >= 5) {
                    Surface(color = SoftCanvasTint, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "বৃত্তস্থ নিখুঁত কর্ড সলভারে প্রতিটি বাহুর দৈর্ঘ্য ০.০১ ফুটের ভেতরে হুবহু মিলে যাবে।",
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                            color = SurveyNavy,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = List(sideCount) { i -> sides[i].toDoubleOrNull() ?: 0.0 }
                    val diag = if (sideCount == 4) diagonalText.toDoubleOrNull()?.takeIf { it > 0.0 } else null
                    onCreate(plotName, parsed, diag, replaceSelected && hasSelectedPlot)
                },
                colors = ButtonDefaults.buttonColors(containerColor = if (replaceSelected && hasSelectedPlot) Color(0xFF0277BD) else MapGreen),
            ) { Text(if (replaceSelected && hasSelectedPlot) "প্লট আপডেট করুন" else "ডিজাইন তৈরি করুন") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল", color = MutedText) } },
    )
}

@Composable
fun AddNoteDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = { Text("ক্যানভাসে টেক্সট যোগ করুন", color = SurveyNavy, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("যেমন: পুকুর, রাস্তা, উত্তর সীমানা...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = {
            Button(onClick = { onConfirm(text) }, colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy)) { Text("যোগ করুন") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("বাতিল", color = MutedText) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlotDetailBottomSheet(
    plot: MeasuredPlot,
    distanceUnit: DistanceUnit,
    onOpenPlanning: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val areaSqM = GeoAreaCalculator.polygonAreaSqMeters(plot.points)
    val perimM = GeoAreaCalculator.polygonPerimeterMeters(plot.points)
    val diagonals = GeoAreaCalculator.triangulateDiagonals(plot.points)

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
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("${plot.label} — বিস্তারিত পরিমাপ", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp), color = SurveyNavy)
            Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(AreaUnit.DECIMAL.format(areaSqM), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
                    Text("বর্গফুট: ${AreaUnit.SQ_FEET.format(areaSqM)} • কাঠা: ${AreaUnit.KATHA.format(areaSqM)}", color = BodyInk, style = MaterialTheme.typography.bodySmall)
                    Text("বিঘা: ${AreaUnit.BIGHA.format(areaSqM)} • একর: ${AreaUnit.ACRE.format(areaSqM)}", color = BodyInk, style = MaterialTheme.typography.bodySmall)
                    Text("মোট পরিসীমা: ${distanceUnit.format(perimM)}", color = MapGreen, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }
            }

            Text("বাহুসমূহের দৈর্ঘ্য:", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
            plot.points.indices.forEach { i ->
                val a = plot.points[i]
                val b = plot.points[(i + 1) % plot.points.size]
                val m = GeoAreaCalculator.distanceMeters(a, b)
                Row(modifier = Modifier.fillMaxWidth().background(SoftCanvasTint, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("বাহু ${toBengaliDigits(i + 1)}", fontWeight = FontWeight.SemiBold, color = BodyInk)
                    Text(DistanceUnit.formatMultiUnit(m), fontWeight = FontWeight.Bold, color = SurveyNavy, fontSize = 12.5.sp)
                }
            }

            if (diagonals.isNotEmpty()) {
                Text("ত্রিভুজ কর্ণ (${toBengaliDigits(diagonals.size)}টি):", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = SurveyNavy)
                diagonals.forEachIndexed { idx, (i1, i2) ->
                    val m = GeoAreaCalculator.distanceMeters(plot.points[i1], plot.points[i2])
                    Row(modifier = Modifier.fillMaxWidth().background(Color(0xFFEFF6FF), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("কর্ণ ${toBengaliDigits(idx + 1)}", fontWeight = FontWeight.SemiBold, color = SurveyNavy)
                        Text(distanceUnit.format(m), fontWeight = FontWeight.Bold, color = Color(0xFF0288D1))
                    }
                }
            }

            Button(
                onClick = { onDismiss(); onOpenPlanning() },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF7A00)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text("প্লট প্ল্যানিং স্টুডিওতে খুলুন", fontWeight = FontWeight.Bold)
            }
        }
    }
}
