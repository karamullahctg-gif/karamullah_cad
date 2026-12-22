package com.example.ui.surveytools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.HybridPdfExportResult
import com.example.ui.autodag.AutoDagExportHelper
import com.example.ui.components.ExportPdfSuccessDialog
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapOrange
import com.example.ui.theme.MapOrangeSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlinx.coroutines.launch
import kotlin.math.abs

private data class PartnerShareInput(
    val name: String,
    val ratioOrShareText: String = "1",
    val anaText: String = "0",
    val gondaText: String = "0",
    val koraText: String = "0",
    val krantiText: String = "0",
    val tilText: String = "0",
    val decimalFracText: String = "0.50",
) {
    fun toAnaGonda(): AnaGondaShare = AnaGondaShare(
        ana = (anaText.toIntOrNull() ?: 0).coerceIn(0, 16),
        gonda = (gondaText.toIntOrNull() ?: 0).coerceIn(0, 19),
        kora = (koraText.toIntOrNull() ?: 0).coerceIn(0, 3),
        kranti = (krantiText.toIntOrNull() ?: 0).coerceIn(0, 2),
        til = (tilText.toIntOrNull() ?: 0).coerceIn(0, 19),
    )
}

private val DIVISION_PALETTE = listOf(
    Color(0xFF008F63), Color(0xFF0077E6), Color(0xFFD97706), Color(0xFF7B1FA2), Color(0xFFDC2626), Color(0xFF0891B2),
)

/**
 * Unified screen for all 4 Land Division tools:
 * - জমি বন্টন রেশিও (proportional ratios)
 * - বন্টন (equal or custom percentage/fraction share division)
 * - রাস্তা ভিত্তিক বন্টন (road deduction + frontage per plot)
 * - খতিয়ান ও জমি বন্টন (dual Bangladeshi Ana-Gonda-Kora-Kranti-Til AND Decimal/Percent shares)
 */
@Composable
fun DivisionToolsScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var historyEntries by remember(tool) { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    // Total area inputs (for Ratio / Share / Khata)
    var totalAreaText by remember { mutableStateOf("20") }
    var totalAreaUnit by remember { mutableStateOf(SurveyAreaUnit.DECIMAL) }

    // Road division inputs
    var plotLenFtText by remember { mutableStateOf("100") }
    var plotWidFtText by remember { mutableStateOf("60") }
    var roadLenFtText by remember { mutableStateOf("100") }
    var roadWidFtText by remember { mutableStateOf("12") }
    var deductRoad by remember { mutableStateOf(true) }

    // Equal vs custom share mode for SHARE_DIV
    var shareMode by remember { mutableIntStateOf(0) } // 0 = Equal, 1 = Custom Percent

    // Khata dual share input mode (Ana-Gonda vs Decimal/Percent)
    var khataMode by remember { mutableStateOf(KhataShareInputMode.ANA_GONDA) }
    var khataNoText by remember { mutableStateOf("") }
    var dagNoText by remember { mutableStateOf("") }

    val partners = remember(tool) {
        mutableStateListOf(
            PartnerShareInput("শরিক ১", ratioOrShareText = "2", anaText = "8", decimalFracText = "0.50"),
            PartnerShareInput("শরিক ২", ratioOrShareText = "1", anaText = "5", gondaText = "6", koraText = "2", krantiText = "2", decimalFracText = "0.3333"),
            PartnerShareInput("শরিক ৩", ratioOrShareText = "1", anaText = "2", gondaText = "13", koraText = "1", krantiText = "1", decimalFracText = "0.1667"),
        )
    }

    val totalSqFt = if (tool == SurveyToolId.ROAD_DIV) {
        val l = plotLenFtText.toDoubleOrNull() ?: 0.0
        val w = plotWidFtText.toDoubleOrNull() ?: 0.0
        (l * w).coerceAtLeast(0.0)
    } else {
        (totalAreaText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) * totalAreaUnit.sqFtDivisor
    }

    val roadSqFt: Double
    val rows: List<SurveyMathEngine.DivisionRowResult>
    var shareWarning: String? = null
    var shareMatchOk = false
    var netSqFt = totalSqFt

    when (tool) {
        SurveyToolId.RATIO_DIV -> {
            roadSqFt = 0.0
            rows = SurveyMathEngine.divideByRatios(
                totalSqFt,
                partners.map { it.name to (it.ratioOrShareText.toDoubleOrNull() ?: 0.0) },
            )
        }
        SurveyToolId.SHARE_DIV -> {
            roadSqFt = 0.0
            rows = if (shareMode == 0) {
                SurveyMathEngine.divideByRatios(totalSqFt, partners.map { it.name to 1.0 })
            } else {
                val pctSum = partners.sumOf { (it.ratioOrShareText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0) }
                if (abs(pctSum - 100.0) > 0.05) {
                    shareWarning = "মোট শতাংশ: ${SurveyMathEngine.formatNum(pctSum, 2)}% (১০০% হওয়া উচিত)"
                } else shareMatchOk = true
                partners.map { p ->
                    val pct = (p.ratioOrShareText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                    val frac = pct / 100.0
                    val sq = totalSqFt * frac
                    SurveyMathEngine.DivisionRowResult(p.name, "${SurveyMathEngine.formatNum(pct, 2)}%", frac, sq, sq / 435.6, sq / 720.0)
                }
            }
        }
        SurveyToolId.ROAD_DIV -> {
            val l = plotLenFtText.toDoubleOrNull() ?: 0.0
            val w = plotWidFtText.toDoubleOrNull() ?: 0.0
            val rl = roadLenFtText.toDoubleOrNull() ?: 0.0
            val rw = roadWidFtText.toDoubleOrNull() ?: 0.0
            val res = SurveyMathEngine.divideWithRoad(
                totalLengthFt = l, totalWidthFt = w, roadLengthFt = rl, roadWidthFt = rw,
                weights = partners.map { it.name to (it.ratioOrShareText.toDoubleOrNull() ?: 1.0) },
                deductRoad = deductRoad,
            )
            roadSqFt = res.first
            netSqFt = (totalSqFt - roadSqFt).coerceAtLeast(0.0)
            rows = res.second
        }
        else -> { // KHATA_DIV
            roadSqFt = 0.0
            val fracs = partners.map { p ->
                if (khataMode == KhataShareInputMode.ANA_GONDA) p.toAnaGonda().toFraction()
                else (p.decimalFracText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
            }
            val sumFrac = fracs.sum()
            val anaSum = SurveyMathEngine.fractionToAnaGonda(sumFrac.coerceAtMost(1.0))
            if (abs(sumFrac - 1.0) > 0.0005) {
                shareWarning = "মোট হিস্যা: ${SurveyMathEngine.formatNum(sumFrac, 4)} (${anaSum.toFormattedBn()}) — ১.০০০০ (১৬ আনা) থেকে ভিন্ন"
            } else shareMatchOk = true
            rows = partners.mapIndexed { idx, p ->
                val f = fracs[idx]
                val sq = totalSqFt * f
                val lbl = if (khataMode == KhataShareInputMode.ANA_GONDA) {
                    "${p.toAnaGonda().toFormattedBn()} (${SurveyMathEngine.formatNum(f, 4)})"
                } else {
                    "${SurveyMathEngine.formatNum(f, 4)} (${SurveyMathEngine.fractionToAnaGonda(f).toFormattedBn()})"
                }
                SurveyMathEngine.DivisionRowResult(p.name, lbl, f, sq, sq / 435.6, sq / 720.0)
            }
        }
    }

    Scaffold(
        containerColor = SoftCanvasTint,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            SurveyToolTopBar(
                tool = tool,
                onBack = onBack,
                onOpenHistory = { showHistorySheet = true },
                onSave = { showSaveDialog = true },
            )
        },
        bottomBar = {
            SurveyActionBottomBar(
                enabled = totalSqFt > 0.0 && rows.isNotEmpty(),
                isExporting = isExporting,
                onSave = { showSaveDialog = true },
                onExportPdf = {
                    scope.launch {
                        isExporting = true
                        runCatching {
                            SurveyPdfExporter.exportReport(
                                context = context,
                                payload = SurveyPdfReportPayload(
                                    tool = tool,
                                    title = "${tool.titleBn} রিপোর্ট",
                                    dagOrKhatian = listOfNotNull(
                                        khataNoText.takeIf { it.isNotBlank() }?.let { "খতিয়ান: $it" },
                                        dagNoText.takeIf { it.isNotBlank() }?.let { "দাগ: $it" },
                                    ).joinToString(", "),
                                    totalSqFeet = netSqFt,
                                    inputSummaryLines = buildList {
                                        add("মোট জমি" to SurveyMathEngine.formatArea(totalSqFt, SurveyAreaUnit.DECIMAL))
                                        if (tool == SurveyToolId.ROAD_DIV && roadSqFt > 0.0) {
                                            add("রাস্তার জমি বাদ" to SurveyMathEngine.formatArea(roadSqFt, SurveyAreaUnit.DECIMAL))
                                            add("বন্টনযোগ্য জমি" to SurveyMathEngine.formatArea(netSqFt, SurveyAreaUnit.DECIMAL))
                                        }
                                        add("শরিক সংখ্যা" to "${SurveyMathEngine.bnNum(partners.size)} জন")
                                    },
                                    tableHeaders = if (tool == SurveyToolId.ROAD_DIV) {
                                        listOf("শরিক/প্লট", "অংশ", "মুখ (ফুট)", "শতক", "কাঠা")
                                    } else {
                                        listOf("শরিক", "হিস্যা / অনুপাত", "শতক", "কাঠা", "বর্গফুট")
                                    },
                                    tableRows = rows.map { r ->
                                        if (tool == SurveyToolId.ROAD_DIV) {
                                            listOf(r.name, r.shareLabel, SurveyMathEngine.formatNum(r.frontageFt, 1), SurveyMathEngine.formatNum(r.decimal, 2), SurveyMathEngine.formatNum(r.katha, 2))
                                        } else {
                                            listOf(r.name, r.shareLabel, SurveyMathEngine.formatNum(r.decimal, 2), SurveyMathEngine.formatNum(r.katha, 2), SurveyMathEngine.formatNum(r.sqFeet, 1))
                                        }
                                    },
                                ),
                            )
                        }.onSuccess { res ->
                            isExporting = false
                            pdfResult = res
                        }.onFailure { err ->
                            isExporting = false
                            snack.showSnackbar("PDF তৈরি হয়নি: ${err.message ?: ""}")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Total land input card
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tool == SurveyToolId.ROAD_DIV) {
                        Text("প্লট ও রাস্তার মাপ (ফুট)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(plotLenFtText, { plotLenFtText = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("রাস্তামুখী দৈর্ঘ্য") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            OutlinedTextField(plotWidFtText, { plotWidFtText = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("গভীরতা / প্রস্থ") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("রাস্তার জমি মোট জমি থেকে বাদ দিন", fontSize = 12.5.sp, color = BodyInk, modifier = Modifier.weight(1f))
                            Switch(checked = deductRoad, onCheckedChange = { deductRoad = it }, colors = SwitchDefaults.colors(checkedTrackColor = MapGreen, checkedThumbColor = PureWhite))
                        }
                        if (deductRoad) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(roadLenFtText, { roadLenFtText = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("রাস্তার দৈর্ঘ্য") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                OutlinedTextField(roadWidFtText, { roadWidFtText = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("রাস্তার প্রস্থ") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            }
                        }
                    } else {
                        Text("মোট জমির পরিমাণ", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = totalAreaText,
                                onValueChange = { totalAreaText = it.filter { c -> c.isDigit() || c == '.' } },
                                label = { Text("পরিমাণ (${totalAreaUnit.labelBn})") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(SurveyAreaUnit.DECIMAL, SurveyAreaUnit.KATHA, SurveyAreaUnit.BIGHA, SurveyAreaUnit.SQ_FEET).forEach { u ->
                                val active = totalAreaUnit == u
                                Surface(
                                    color = if (active) SurveyNavy else SoftCanvasTint,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (active) SurveyNavy else SubtleBorder),
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable { totalAreaUnit = u },
                                ) {
                                    Text(u.labelBn, color = if (active) PureWhite else BodyInk, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp), maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                        if (tool == SurveyToolId.KHATA_DIV) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(khataNoText, { khataNoText = it }, label = { Text("খতিয়ান নং") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(dagNoText, { dagNoText = it }, label = { Text("দাগ নং") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KhataShareInputMode.entries.forEach { m ->
                                    val active = khataMode == m
                                    Surface(
                                        color = if (active) MapBlueSoftBg else SoftCanvasTint,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) MapBlue else SubtleBorder),
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable { khataMode = m },
                                    ) {
                                        Text(m.labelBn, color = if (active) MapBlue else BodyInk, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(vertical = 9.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    }
                                }
                            }
                        }
                        if (tool == SurveyToolId.SHARE_DIV) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("সমান বন্টন", "শতাংশ (%)").forEachIndexed { idx, lbl ->
                                    val active = shareMode == idx
                                    Surface(
                                        color = if (active) MapBlueSoftBg else SoftCanvasTint,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (active) MapBlue else SubtleBorder),
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable { shareMode = idx },
                                    ) {
                                        Text(lbl, color = if (active) MapBlue else BodyInk, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(vertical = 9.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live proportional strip bar
            if (rows.isNotEmpty() && netSqFt > 0.0) {
                Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (tool == SurveyToolId.ROAD_DIV && roadSqFt > 0.0)
                                "বন্টনযোগ্য জমি: ${SurveyMathEngine.formatArea(netSqFt, SurveyAreaUnit.DECIMAL)} (রাস্তা বাদ: ${SurveyMathEngine.formatArea(roadSqFt, SurveyAreaUnit.DECIMAL)})"
                            else "মোট জমি: ${SurveyMathEngine.formatArea(netSqFt, SurveyAreaUnit.DECIMAL)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = SurveyNavy,
                        )
                        Row(modifier = Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(8.dp))) {
                            rows.forEachIndexed { idx, r ->
                                val w = r.fraction.toFloat().coerceAtLeast(0.02f)
                                Box(modifier = Modifier.weight(w).fillMaxHeight().background(DIVISION_PALETTE[idx % DIVISION_PALETTE.size]))
                            }
                        }
                    }
                }
            }

            // Warning or verified badge for shares
            shareWarning?.let { w ->
                Surface(color = MapOrangeSoftBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MapOrange.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MapOrange, modifier = Modifier.size(18.dp))
                        Text(w, color = MapOrange, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (shareMatchOk) {
                Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MapGreen.copy(alpha = 0.4f)), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MapGreen, modifier = Modifier.size(18.dp))
                        Text("মোট হিস্যা সঠিকভাবে মিলেছে (১৬ আনা / ১.০০০০)", color = MapGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Partner list editor
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("শরিক / অংশীদার (${SurveyMathEngine.bnNum(partners.size)} জন)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                        Surface(
                            color = MapGreenSoftBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MapGreen.copy(alpha = 0.4f)),
                            modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp))
                                .clickable { partners.add(PartnerShareInput("শরিক ${SurveyMathEngine.bnNum(partners.size + 1)}", ratioOrShareText = "1", decimalFracText = "0")) },
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Add, contentDescription = null, tint = MapGreen, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("শরিক যোগ", color = MapGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    partners.forEachIndexed { idx, p ->
                        val rowResult = rows.getOrNull(idx)
                        val color = DIVISION_PALETTE[idx % DIVISION_PALETTE.size]
                        Surface(color = SoftCanvasTint, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
                                    OutlinedTextField(
                                        value = p.name,
                                        onValueChange = { partners[idx] = p.copy(name = it) },
                                        label = { Text("নাম", fontSize = 11.sp) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (tool == SurveyToolId.RATIO_DIV || (tool == SurveyToolId.SHARE_DIV && shareMode == 1) || tool == SurveyToolId.ROAD_DIV) {
                                        OutlinedTextField(
                                            value = p.ratioOrShareText,
                                            onValueChange = { v -> partners[idx] = p.copy(ratioOrShareText = v.filter { c -> c.isDigit() || c == '.' }) },
                                            label = { Text(if (tool == SurveyToolId.SHARE_DIV) "%" else "অনুপাত", fontSize = 11.sp) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.width(86.dp),
                                        )
                                    }
                                    if (partners.size > 1) {
                                        IconButton(onClick = { partners.removeAt(idx) }) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }

                                if (tool == SurveyToolId.KHATA_DIV) {
                                    if (khataMode == KhataShareInputMode.ANA_GONDA) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            TinyIntField("আনা", p.anaText, { partners[idx] = p.copy(anaText = it) }, Modifier.weight(1f))
                                            TinyIntField("গণ্ডা", p.gondaText, { partners[idx] = p.copy(gondaText = it) }, Modifier.weight(1f))
                                            TinyIntField("কড়া", p.koraText, { partners[idx] = p.copy(koraText = it) }, Modifier.weight(1f))
                                            TinyIntField("ক্রান্তি", p.krantiText, { partners[idx] = p.copy(krantiText = it) }, Modifier.weight(1f))
                                            TinyIntField("তিল", p.tilText, { partners[idx] = p.copy(tilText = it) }, Modifier.weight(1f))
                                        }
                                    } else {
                                        OutlinedTextField(
                                            value = p.decimalFracText,
                                            onValueChange = { v -> partners[idx] = p.copy(decimalFracText = v.filter { c -> c.isDigit() || c == '.' }) },
                                            label = { Text("দশমিক হিস্যা (মোট ১.০০০০)") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }

                                if (rowResult != null) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(rowResult.shareLabel, fontSize = 11.sp, color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Text(
                                            buildString {
                                                append("${SurveyMathEngine.formatNum(rowResult.decimal, 2)} শতক")
                                                append(" • ${SurveyMathEngine.formatNum(rowResult.katha, 2)} কাঠা")
                                                if (tool == SurveyToolId.ROAD_DIV && rowResult.frontageFt > 0.0) {
                                                    append(" • মুখ ${SurveyMathEngine.formatNum(rowResult.frontageFt, 1)}'")
                                                }
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = color,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        SurveySaveDialog(
            defaultTitle = "${tool.titleBn} হিসাব",
            onSave = { title, mouza, dag ->
                historyEntries = repo.saveEntry(
                    SavedSurveyCalc(
                        toolId = tool.id,
                        title = title,
                        mouza = mouza,
                        dagOrKhatian = dag.ifBlank { listOf(khataNoText, dagNoText).filter { it.isNotBlank() }.joinToString("/") },
                        totalSqFeet = netSqFt,
                        summaryText = "${SurveyMathEngine.bnNum(partners.size)} জন • ${SurveyMathEngine.formatArea(netSqFt, SurveyAreaUnit.DECIMAL)}",
                    )
                )
                showSaveDialog = false
                scope.launch { snack.showSnackbar("হিস্ট্রিতে সংরক্ষিত হয়েছে!") }
            },
            onDismiss = { showSaveDialog = false },
        )
    }

    if (showHistorySheet) {
        SurveyHistorySheet(
            tool = tool,
            entries = historyEntries,
            onDelete = { id -> historyEntries = repo.deleteEntry(id, tool.id) },
            onDismiss = { showHistorySheet = false },
        )
    }

    pdfResult?.let { res ->
        ExportPdfSuccessDialog(
            result = res,
            onDismiss = { pdfResult = null },
            onShareWhatsApp = { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") },
            onShareOther = { AutoDagExportHelper.sharePdf(context, res.shareUri, null) },
        )
    }
}

@Composable
private fun TinyIntField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { s -> onValueChange(s.filter { it.isDigit() }.take(2)) },
        label = { Text(label, fontSize = 9.5.sp, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}
