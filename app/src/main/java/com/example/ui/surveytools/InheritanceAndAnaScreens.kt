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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Remove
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
import com.example.ui.theme.MapGreenBorder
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

private val SharePalette = listOf(
    Color(0xFF008F63),
    Color(0xFF0077E6),
    Color(0xFFEF6C00),
    Color(0xFF7C3AED),
    Color(0xFFE11D48),
    Color(0xFF0891B2),
)

private data class AnaOwnerRow(
    val id: Long,
    val name: String,
    val ana: String = "0",
    val gonda: String = "0",
    val kora: String = "0",
    val kranti: String = "0",
    val til: String = "0",
) {
    fun toShare(): AnaGondaShare = AnaGondaShare(
        ana = (ana.toIntOrNull() ?: 0).coerceIn(0, 16),
        gonda = (gonda.toIntOrNull() ?: 0).coerceIn(0, 19),
        kora = (kora.toIntOrNull() ?: 0).coerceIn(0, 3),
        kranti = (kranti.toIntOrNull() ?: 0).coerceIn(0, 2),
        til = (til.toIntOrNull() ?: 0).coerceIn(0, 19),
    )
}

@Composable
internal fun AnaGondaCalculatorScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var modeConverter by remember { mutableStateOf(false) }
    var areaInput by remember { mutableStateOf("100") }
    var areaUnit by remember { mutableStateOf(SurveyAreaUnit.DECIMAL) }

    // Bidirectional quick converter state
    var pctText by remember { mutableStateOf("25") }
    var convAna by remember { mutableStateOf("4") }
    var convGonda by remember { mutableStateOf("0") }
    var convKora by remember { mutableStateOf("0") }
    var convKranti by remember { mutableStateOf("0") }
    var convTil by remember { mutableStateOf("0") }

    val owners = remember {
        mutableStateListOf(
            AnaOwnerRow(1L, "মালিক ১", ana = "8"),
            AnaOwnerRow(2L, "মালিক ২", ana = "5", gonda = "6", kora = "2", kranti = "2"),
            AnaOwnerRow(3L, "মালিক ৩", ana = "2", gonda = "13", kora = "1", kranti = "1"),
        )
    }
    var nextId by remember { mutableStateOf(4L) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val totalSqFt = ((areaInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)) * areaUnit.sqFtDivisor
    val totalTil = owners.sumOf { it.toShare().totalTil() }
    val isBalanced = totalTil == 76800L
    val remTil = 76800L - totalTil

    Scaffold(
        containerColor = SoftCanvasTint,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            SurveyToolTopBar(
                tool = tool,
                onBack = onBack,
                onOpenHistory = { showHistory = true },
                onSave = { showSaveDialog = true },
            )
        },
        bottomBar = {
            SurveyActionBottomBar(
                enabled = totalSqFt > 0.0 || modeConverter,
                isExporting = isExporting,
                onSave = { showSaveDialog = true },
                onExportPdf = {
                    scope.launch {
                        isExporting = true
                        val rows = owners.map { o ->
                            val s = o.toShare()
                            val f = s.toFraction()
                            listOf(
                                o.name,
                                s.toFormattedBn(),
                                "${SurveyMathEngine.formatNum(f * 100.0, 2)}%",
                                SurveyMathEngine.formatArea(totalSqFt * f, SurveyAreaUnit.DECIMAL),
                            )
                        }
                        pdfResult = runCatching {
                            SurveyPdfExporter.exportReport(
                                context,
                                SurveyPdfReportPayload(
                                    tool = tool,
                                    title = "আনা-গণ্ডা জমি বণ্টন হিসাব",
                                    totalSqFeet = totalSqFt,
                                    inputSummaryLines = listOf(
                                        "মোট জমি" to SurveyMathEngine.formatArea(totalSqFt, areaUnit),
                                        "মোট হিস্যা" to "${SurveyMathEngine.formatNum(totalTil / 4800.0, 3)} আনা (${if (isBalanced) "সঠিক ১৬ আনা" else "অসম্পূর্ণ/অতিরিক্ত"})",
                                    ),
                                    tableHeaders = listOf("মালিক", "আনা-গণ্ডা", "শতাংশ", "প্রাপ্য জমি"),
                                    tableRows = rows,
                                    note = "১ আনা = ২০ গণ্ডা = ৮০ কড়া = ২৪০ ক্রান্তি = ৪৮০০ তিল (মোট ১৬ আনা = ৭৬,৮০০ তিল)।",
                                ),
                            )
                        }.onFailure { snack.showSnackbar("PDF তৈরিতে সমস্যা হয়েছে") }.getOrNull()
                        isExporting = false
                    }
                },
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Mode Switcher
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SegmentChip("জমি বণ্টন (১৬ আনা)", !modeConverter, Modifier.weight(1f)) { modeConverter = false }
                SegmentChip("রূপান্তর কনভার্টার", modeConverter, Modifier.weight(1f)) { modeConverter = true }
            }

            if (modeConverter) {
                Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("শতাংশ / দশমিক → আনা-গণ্ডা", fontWeight = FontWeight.Bold, color = SurveyNavy, fontSize = 14.5.sp)
                        OutlinedTextField(
                            value = pctText,
                            onValueChange = { s ->
                                val clean = s.filter { it.isDigit() || it == '.' }
                                pctText = clean
                                val frac = ((clean.toDoubleOrNull() ?: 0.0) / 100.0).coerceIn(0.0, 1.0)
                                val ag = SurveyMathEngine.fractionToAnaGonda(frac)
                                convAna = ag.ana.toString()
                                convGonda = ag.gonda.toString()
                                convKora = ag.kora.toString()
                                convKranti = ag.kranti.toString()
                                convTil = ag.til.toString()
                            },
                            label = { Text("শতাংশ (%) লিখুন (০ – ১০০)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("আনা-গণ্ডা-কড়া-ক্রান্তি-তিল → শতাংশ", fontWeight = FontWeight.Bold, color = SurveyNavy, fontSize = 14.5.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            TinyNumField("আনা", convAna, Modifier.weight(1f)) {
                                convAna = it
                                val sh = AnaGondaShare(it.toIntOrNull() ?: 0, convGonda.toIntOrNull() ?: 0, convKora.toIntOrNull() ?: 0, convKranti.toIntOrNull() ?: 0, convTil.toIntOrNull() ?: 0)
                                pctText = String.format(java.util.Locale.US, "%.3f", sh.toFraction() * 100.0)
                            }
                            TinyNumField("গণ্ডা", convGonda, Modifier.weight(1f)) {
                                convGonda = it
                                val sh = AnaGondaShare(convAna.toIntOrNull() ?: 0, it.toIntOrNull() ?: 0, convKora.toIntOrNull() ?: 0, convKranti.toIntOrNull() ?: 0, convTil.toIntOrNull() ?: 0)
                                pctText = String.format(java.util.Locale.US, "%.3f", sh.toFraction() * 100.0)
                            }
                            TinyNumField("কড়া", convKora, Modifier.weight(1f)) {
                                convKora = it
                                val sh = AnaGondaShare(convAna.toIntOrNull() ?: 0, convGonda.toIntOrNull() ?: 0, it.toIntOrNull() ?: 0, convKranti.toIntOrNull() ?: 0, convTil.toIntOrNull() ?: 0)
                                pctText = String.format(java.util.Locale.US, "%.3f", sh.toFraction() * 100.0)
                            }
                            TinyNumField("ক্রা.", convKranti, Modifier.weight(1f)) {
                                convKranti = it
                                val sh = AnaGondaShare(convAna.toIntOrNull() ?: 0, convGonda.toIntOrNull() ?: 0, convKora.toIntOrNull() ?: 0, it.toIntOrNull() ?: 0, convTil.toIntOrNull() ?: 0)
                                pctText = String.format(java.util.Locale.US, "%.3f", sh.toFraction() * 100.0)
                            }
                            TinyNumField("তিল", convTil, Modifier.weight(1f)) {
                                convTil = it
                                val sh = AnaGondaShare(convAna.toIntOrNull() ?: 0, convGonda.toIntOrNull() ?: 0, convKora.toIntOrNull() ?: 0, convKranti.toIntOrNull() ?: 0, it.toIntOrNull() ?: 0)
                                pctText = String.format(java.util.Locale.US, "%.3f", sh.toFraction() * 100.0)
                            }
                        }
                        val cur = AnaGondaShare(convAna.toIntOrNull() ?: 0, convGonda.toIntOrNull() ?: 0, convKora.toIntOrNull() ?: 0, convKranti.toIntOrNull() ?: 0, convTil.toIntOrNull() ?: 0)
                        Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MapGreenBorder), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("ফলাফল: ${cur.toFormattedBn()}", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MapGreen)
                                Text("দশমিক: ${SurveyMathEngine.formatNum(cur.toFraction(), 5)}  •  শতাংশ: ${SurveyMathEngine.formatNum(cur.toFraction() * 100.0, 3)}%  •  তিল: ${SurveyMathEngine.bnNum(cur.totalTil().toInt())}", fontSize = 12.sp, color = SurveyNavy)
                            }
                        }
                    }
                }
            } else {
                TotalLandCard(areaInput, areaUnit, { areaInput = it }, { areaUnit = it })

                // 16-Ana Progress Balance Card
                Surface(
                    color = if (isBalanced) MapGreenSoftBg else MapOrangeSoftBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isBalanced) MapGreenBorder else MapOrange.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val fracSum = totalTil / 76800.0
                        val statusText = when {
                            isBalanced -> "সঠিক ১৬ আনা পূর্ণ হয়েছে (১০০%)"
                            remTil > 0L -> "বাকি আছে: ${SurveyMathEngine.fractionToAnaGonda(remTil / 76800.0).toFormattedBn()}"
                            else -> "অতিরিক্ত: ${SurveyMathEngine.fractionToAnaGonda((-remTil) / 76800.0).toFormattedBn()}"
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("মোট বণ্টন: ${SurveyMathEngine.formatNum(fracSum * 100.0, 2)}%", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SurveyNavy)
                            Text(statusText, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = if (isBalanced) MapGreen else MapOrange)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(50))
                                .background(PureWhite),
                        ) {
                            owners.forEachIndexed { idx, row ->
                                val w = (row.toShare().totalTil().toFloat() / maxOf(76800L, totalTil).toFloat()).coerceAtLeast(0f)
                                if (w > 0f) {
                                    Box(modifier = Modifier.weight(w).fillMaxHeight().background(SharePalette[idx % SharePalette.size]))
                                }
                            }
                        }
                    }
                }

                // Owner rows
                owners.forEachIndexed { idx, row ->
                    val sh = row.toShare()
                    val sq = totalSqFt * sh.toFraction()
                    Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(SharePalette[idx % SharePalette.size]))
                                OutlinedTextField(
                                    value = row.name,
                                    onValueChange = { v -> owners[idx] = row.copy(name = v) },
                                    label = { Text("মালিকের নাম") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                if (owners.size > 1) {
                                    IconButton(onClick = { owners.removeAt(idx) }) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                                TinyNumField("আ.", row.ana, Modifier.weight(1f)) { owners[idx] = row.copy(ana = it) }
                                TinyNumField("গ.", row.gonda, Modifier.weight(1f)) { owners[idx] = row.copy(gonda = it) }
                                TinyNumField("ক.", row.kora, Modifier.weight(1f)) { owners[idx] = row.copy(kora = it) }
                                TinyNumField("ক্রা.", row.kranti, Modifier.weight(1f)) { owners[idx] = row.copy(kranti = it) }
                                TinyNumField("তি.", row.til, Modifier.weight(1f)) { owners[idx] = row.copy(til = it) }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${sh.toFormattedBn()}  (${SurveyMathEngine.formatNum(sh.toFraction() * 100.0, 2)}%)", fontSize = 12.sp, color = MutedText)
                                Text(
                                    "${SurveyMathEngine.formatArea(sq, SurveyAreaUnit.DECIMAL)} • ${SurveyMathEngine.formatNum(sq / 720.0, 2)} কাঠা",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = MapGreen,
                                )
                            }
                        }
                    }
                }

                AddRowOutlineButton("নতুন মালিক যোগ করুন") {
                    owners.add(AnaOwnerRow(nextId++, "মালিক ${SurveyMathEngine.bnNum(owners.size + 1)}"))
                }
            }
        }
    }

    if (showSaveDialog) {
        SurveySaveDialog(
            defaultTitle = "আনা-গণ্ডা হিসাব",
            onSave = { title, mouza, dag ->
                history = repo.saveEntry(
                    SavedSurveyCalc(
                        toolId = tool.id,
                        title = title,
                        mouza = mouza,
                        dagOrKhatian = dag,
                        totalSqFeet = totalSqFt,
                        summaryText = "${owners.size} জন মালিক • ${SurveyMathEngine.formatArea(totalSqFt, SurveyAreaUnit.DECIMAL)}",
                    ),
                )
                showSaveDialog = false
                scope.launch { snack.showSnackbar("সংরক্ষিত হয়েছে") }
            },
            onDismiss = { showSaveDialog = false },
        )
    }
    if (showHistory) {
        SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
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
internal fun MuslimFaraizScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var deceasedMale by remember { mutableStateOf(true) }
    var applySec4 by remember { mutableStateOf(true) }
    var areaInput by remember { mutableStateOf("100") }
    var areaUnit by remember { mutableStateOf(SurveyAreaUnit.DECIMAL) }
    var cashInput by remember { mutableStateOf("0") }

    var spouseCount by remember { mutableIntStateOf(1) }
    var fatherAlive by remember { mutableStateOf(true) }
    var motherAlive by remember { mutableStateOf(true) }
    var grandfatherAlive by remember { mutableStateOf(false) }
    var grandmotherAlive by remember { mutableStateOf(false) }
    var sons by remember { mutableIntStateOf(2) }
    var daughters by remember { mutableIntStateOf(1) }
    var predeceasedSons by remember { mutableIntStateOf(0) }
    var predeceasedDaughters by remember { mutableIntStateOf(0) }
    var fullBrothers by remember { mutableIntStateOf(0) }
    var fullSisters by remember { mutableIntStateOf(0) }
    var maternalSiblings by remember { mutableIntStateOf(0) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val totalSqFt = ((areaInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)) * areaUnit.sqFtDivisor
    val totalCash = (cashInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val result = remember(
        deceasedMale, applySec4, totalSqFt, totalCash, spouseCount, fatherAlive, motherAlive,
        grandfatherAlive, grandmotherAlive, sons, daughters, predeceasedSons, predeceasedDaughters,
        fullBrothers, fullSisters, maternalSiblings,
    ) {
        MuslimFaraizEngine.calculate(
            MuslimFaraizInput(
                deceasedIsMale = deceasedMale,
                totalSqFeet = totalSqFt,
                totalCash = totalCash,
                applySec4OrphanRule = applySec4,
                spouseCount = if (deceasedMale) spouseCount.coerceIn(0, 4) else spouseCount.coerceIn(0, 1),
                fatherAlive = fatherAlive,
                motherAlive = motherAlive,
                grandfatherAlive = grandfatherAlive,
                grandmotherAlive = grandmotherAlive,
                sons = sons,
                daughters = daughters,
                predeceasedSons = predeceasedSons,
                predeceasedDaughters = predeceasedDaughters,
                fullBrothers = fullBrothers,
                fullSisters = fullSisters,
                maternalSiblings = maternalSiblings,
            ),
        )
    }

    Scaffold(
        containerColor = SoftCanvasTint,
        snackbarHost = { SnackbarHost(snack) },
        topBar = { SurveyToolTopBar(tool, onBack, { showHistory = true }, { showSaveDialog = true }) },
        bottomBar = {
            SurveyActionBottomBar(
                enabled = result.rows.isNotEmpty(),
                isExporting = isExporting,
                onSave = { showSaveDialog = true },
                onExportPdf = {
                    scope.launch {
                        isExporting = true
                        pdfResult = runCatching {
                            SurveyPdfExporter.exportReport(
                                context,
                                SurveyPdfReportPayload(
                                    tool = tool,
                                    title = "মুসলিম উত্তরাধিকার (ফারায়েজ) রিপোর্ট",
                                    totalSqFeet = totalSqFt,
                                    inputSummaryLines = listOf(
                                        "মৃত ব্যক্তি" to if (deceasedMale) "পুরুষ" else "নারী",
                                        "১৯৬১ ধারা ৪ (এতিম নাতি-নাতনি)" to if (applySec4) "প্রযোজ্য (চালু)" else "বন্ধ",
                                        "মোট নগদ সম্পত্তি" to "${SurveyMathEngine.formatNum(totalCash, 0)} টাকা",
                                    ),
                                    tableHeaders = listOf("ওয়ারিশ (সংখ্যা)", "ভগ্নাংশ", "আনা-গণ্ডা", "জমি (শতক)"),
                                    tableRows = result.rows.map { r ->
                                        listOf(
                                            "${r.heirLabelBn} (${SurveyMathEngine.bnNum(r.count)})",
                                            r.fractionTextBn,
                                            r.anaGonda.toFormattedBn(),
                                            SurveyMathEngine.formatNum(r.totalSqFeet / 435.6, 2),
                                        )
                                    },
                                    note = result.summaryNoteBn.ifBlank { "হানাফি ফারায়েজ ও মুসলিম পারিবারিক আইন অধ্যাদেশ ১৯৬১ অনুযায়ী প্রস্তুতকৃত।" },
                                ),
                            )
                        }.onFailure { snack.showSnackbar("PDF তৈরিতে সমস্যা হয়েছে") }.getOrNull()
                        isExporting = false
                    }
                },
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SegmentChip("মৃত ব্যক্তি: পুরুষ", deceasedMale, Modifier.weight(1f)) { deceasedMale = true; spouseCount = spouseCount.coerceAtMost(4) }
                SegmentChip("মৃত ব্যক্তি: নারী", !deceasedMale, Modifier.weight(1f)) { deceasedMale = false; spouseCount = spouseCount.coerceAtMost(1) }
            }

            TotalLandCard(areaInput, areaUnit, { areaInput = it }, { areaUnit = it }, cashInput = cashInput, onCashChange = { cashInput = it })

            // 1961 Section 4 toggle
            Surface(color = MapBlueSoftBg, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("১৯৬১ ধারা ৪ (এতিম নাতি-নাতনি)", fontWeight = FontWeight.Bold, color = SurveyNavy, fontSize = 13.5.sp)
                        Text("মৃত পুত্র/কন্যার সন্তানরা তাদের পিতা/মাতার অংশ পাবে", fontSize = 11.5.sp, color = MutedText)
                    }
                    Switch(checked = applySec4, onCheckedChange = { applySec4 = it }, colors = SwitchDefaults.colors(checkedTrackColor = MapGreen))
                }
            }

            // Heirs input panel
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ওয়ারিশদের তালিকা নির্বাচন করুন", fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = SurveyNavy)
                    HeirStepperRow(if (deceasedMale) "স্ত্রী সংখ্যা (সর্বোচ্চ ৪)" else "স্বামী সংখ্যা", spouseCount, 0, if (deceasedMale) 4 else 1) { spouseCount = it }
                    HeirToggleRow("বাবা জীবিত", fatherAlive) { fatherAlive = it }
                    HeirToggleRow("মা জীবিত", motherAlive) { motherAlive = it }
                    if (!fatherAlive) HeirToggleRow("দাদা জীবিত", grandfatherAlive) { grandfatherAlive = it }
                    if (!motherAlive) HeirToggleRow("দাদি / নানি জীবিত", grandmotherAlive) { grandmotherAlive = it }
                    HeirStepperRow("জীবিত পুত্র", sons, 0, 15) { sons = it }
                    HeirStepperRow("জীবিত কন্যা", daughters, 0, 15) { daughters = it }
                    if (applySec4) {
                        HeirStepperRow("মৃত পুত্র (যার সন্তান আছে)", predeceasedSons, 0, 10) { predeceasedSons = it }
                        HeirStepperRow("মৃত কন্যা (যার সন্তান আছে)", predeceasedDaughters, 0, 10) { predeceasedDaughters = it }
                    }
                    HeirStepperRow("সহোদর ভাই", fullBrothers, 0, 12) { fullBrothers = it }
                    HeirStepperRow("সহোদর বোন", fullSisters, 0, 12) { fullSisters = it }
                    HeirStepperRow("বৈপিত্রেয় ভাই/বোন", maternalSiblings, 0, 10) { maternalSiblings = it }
                }
            }

            InheritanceResultSection(result, totalCash)
        }
    }

    if (showSaveDialog) {
        SurveySaveDialog(
            defaultTitle = "মুসলিম ফারায়েজ বণ্টন",
            onSave = { t, m, d ->
                history = repo.saveEntry(SavedSurveyCalc(toolId = tool.id, title = t, mouza = m, dagOrKhatian = d, totalSqFeet = totalSqFt, summaryText = "${result.rows.size}টি ওয়ারিশ শ্রেণি • ${SurveyMathEngine.formatArea(totalSqFt, SurveyAreaUnit.DECIMAL)}"))
                showSaveDialog = false
                scope.launch { snack.showSnackbar("সংরক্ষিত হয়েছে") }
            },
            onDismiss = { showSaveDialog = false },
        )
    }
    if (showHistory) SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
    pdfResult?.let { res -> ExportPdfSuccessDialog(res, { pdfResult = null }, { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") }, { AutoDagExportHelper.sharePdf(context, res.shareUri, null) }) }
}

@Composable
internal fun HinduDayabhagScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var mode by remember { mutableStateOf(HinduEstateMode.ACT_1937_WIDOW) }
    var areaInput by remember { mutableStateOf("100") }
    var areaUnit by remember { mutableStateOf(SurveyAreaUnit.DECIMAL) }
    var cashInput by remember { mutableStateOf("0") }
    var widowAlive by remember { mutableStateOf(true) }
    var sons by remember { mutableIntStateOf(2) }
    var predeceasedSons by remember { mutableIntStateOf(0) }
    var unmarriedDaughters by remember { mutableIntStateOf(1) }
    var marriedDaughters by remember { mutableIntStateOf(0) }
    var fatherAlive by remember { mutableStateOf(false) }
    var motherAlive by remember { mutableStateOf(false) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val totalSqFt = ((areaInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)) * areaUnit.sqFtDivisor
    val totalCash = (cashInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val result = remember(mode, totalSqFt, totalCash, widowAlive, sons, predeceasedSons, unmarriedDaughters, marriedDaughters, fatherAlive, motherAlive) {
        HinduDayabhagEngine.calculate(
            HinduDayabhagInput(mode, totalSqFt, totalCash, widowAlive, sons, predeceasedSons, unmarriedDaughters, marriedDaughters, fatherAlive, motherAlive),
        )
    }

    Scaffold(
        containerColor = SoftCanvasTint,
        snackbarHost = { SnackbarHost(snack) },
        topBar = { SurveyToolTopBar(tool, onBack, { showHistory = true }, { showSaveDialog = true }) },
        bottomBar = {
            SurveyActionBottomBar(
                enabled = result.rows.isNotEmpty(),
                isExporting = isExporting,
                onSave = { showSaveDialog = true },
                onExportPdf = {
                    scope.launch {
                        isExporting = true
                        pdfResult = runCatching {
                            SurveyPdfExporter.exportReport(
                                context,
                                SurveyPdfReportPayload(
                                    tool = tool,
                                    title = "হিন্দু উত্তরাধিকার (${mode.labelBn}) রিপোর্ট",
                                    totalSqFeet = totalSqFt,
                                    inputSummaryLines = listOf(
                                        "আইনি বিধি" to mode.labelBn,
                                        "মোট নগদ সম্পত্তি" to "${SurveyMathEngine.formatNum(totalCash, 0)} টাকা",
                                    ),
                                    tableHeaders = listOf("ওয়ারিশ (সংখ্যা)", "ভগ্নাংশ", "আনা-গণ্ডা", "জমি (শতক)"),
                                    tableRows = result.rows.map { r ->
                                        listOf("${r.heirLabelBn} (${SurveyMathEngine.bnNum(r.count)})", r.fractionTextBn, r.anaGonda.toFormattedBn(), SurveyMathEngine.formatNum(r.totalSqFeet / 435.6, 2))
                                    },
                                    note = result.summaryNoteBn,
                                ),
                            )
                        }.onFailure { snack.showSnackbar("PDF তৈরিতে সমস্যা হয়েছে") }.getOrNull()
                        isExporting = false
                    }
                },
            )
        },
    ) { pad ->
        Column(
            modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                HinduEstateMode.entries.forEach { m ->
                    SegmentChip(m.labelBn, mode == m, Modifier.weight(1f)) { mode = m }
                }
            }
            Text(mode.descBn, fontSize = 12.sp, color = MutedText, modifier = Modifier.padding(horizontal = 4.dp))

            TotalLandCard(areaInput, areaUnit, { areaInput = it }, { areaUnit = it }, cashInput = cashInput, onCashChange = { cashInput = it })

            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ওয়ারিশদের তালিকা নির্বাচন করুন", fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = SurveyNavy)
                    HeirToggleRow(if (mode == HinduEstateMode.STRIDHAN) "স্বামী জীবিত" else "বিধবা স্ত্রী জীবিত", widowAlive) { widowAlive = it }
                    HeirStepperRow("জীবিত পুত্র", sons, 0, 15) { sons = it }
                    if (mode != HinduEstateMode.STRIDHAN) {
                        HeirStepperRow("মৃত পুত্রের শাখা", predeceasedSons, 0, 10) { predeceasedSons = it }
                    }
                    HeirStepperRow("অবিবাহিতা কন্যা", unmarriedDaughters, 0, 12) { unmarriedDaughters = it }
                    HeirStepperRow("বিবাহিতা কন্যা", marriedDaughters, 0, 12) { marriedDaughters = it }
                    HeirToggleRow("বাবা জীবিত", fatherAlive) { fatherAlive = it }
                    HeirToggleRow("মা জীবিত", motherAlive) { motherAlive = it }
                }
            }

            InheritanceResultSection(result, totalCash)
        }
    }

    if (showSaveDialog) {
        SurveySaveDialog(
            defaultTitle = "হিন্দু দায়ভাগ (${mode.labelBn})",
            onSave = { t, m, d ->
                history = repo.saveEntry(SavedSurveyCalc(toolId = tool.id, title = t, mouza = m, dagOrKhatian = d, totalSqFeet = totalSqFt, summaryText = "${mode.labelBn} • ${SurveyMathEngine.formatArea(totalSqFt, SurveyAreaUnit.DECIMAL)}"))
                showSaveDialog = false
                scope.launch { snack.showSnackbar("সংরক্ষিত হয়েছে") }
            },
            onDismiss = { showSaveDialog = false },
        )
    }
    if (showHistory) SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
    pdfResult?.let { res -> ExportPdfSuccessDialog(res, { pdfResult = null }, { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") }, { AutoDagExportHelper.sharePdf(context, res.shareUri, null) }) }
}

@Composable
private fun TotalLandCard(
    areaInput: String,
    areaUnit: SurveyAreaUnit,
    onAreaChange: (String) -> Unit,
    onUnitChange: (SurveyAreaUnit) -> Unit,
    cashInput: String? = null,
    onCashChange: ((String) -> Unit)? = null,
) {
    Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("মোট জমির পরিমাণ", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SurveyNavy)
            OutlinedTextField(
                value = areaInput,
                onValueChange = { s -> onAreaChange(s.filter { it.isDigit() || it == '.' }) },
                label = { Text("জমি (${areaUnit.labelBn})") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(SurveyAreaUnit.DECIMAL, SurveyAreaUnit.KATHA, SurveyAreaUnit.BIGHA, SurveyAreaUnit.SQ_FEET).forEach { u ->
                    SegmentChip(u.labelBn, areaUnit == u, Modifier.weight(1f)) { onUnitChange(u) }
                }
            }
            if (cashInput != null && onCashChange != null) {
                OutlinedTextField(
                    value = cashInput,
                    onValueChange = { s -> onCashChange(s.filter { it.isDigit() || it == '.' }) },
                    label = { Text("নগদ অর্থ / অস্থাবর সম্পত্তি (টাকা, ঐচ্ছিক)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun InheritanceResultSection(result: InheritanceResult, totalCash: Double) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("বণ্টন ফলাফল", fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = SurveyNavy)
            result.adjustmentBadgeBn?.let { b ->
                Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(50), border = BorderStroke(1.dp, MapGreenBorder)) {
                    Text(b, color = MapGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
        if (result.summaryNoteBn.isNotBlank()) {
            Surface(color = MapOrangeSoftBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MapOrange.copy(alpha = 0.4f)), modifier = Modifier.fillMaxWidth()) {
                Text(result.summaryNoteBn, fontSize = 12.sp, color = BodyInk, modifier = Modifier.padding(11.dp), lineHeight = 17.sp)
            }
        }
        result.rows.forEachIndexed { idx, row ->
            val accent = SharePalette[idx % SharePalette.size]
            Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(accent))
                            Text("${row.heirLabelBn} (${SurveyMathEngine.bnNum(row.count)})", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SurveyNavy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Surface(color = accent.copy(alpha = 0.12f), shape = RoundedCornerShape(8.dp)) {
                            Text("${row.fractionTextBn}  •  ${SurveyMathEngine.formatNum(row.totalFraction * 100.0, 2)}%", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("আনা-গণ্ডা: ${row.anaGonda.toFormattedBn()}", fontSize = 12.sp, color = MutedText)
                        Text(SurveyMathEngine.formatArea(row.totalSqFeet, SurveyAreaUnit.DECIMAL), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MapGreen)
                    }
                    if (row.count > 1) {
                        Text(
                            "প্রতি জন: ${SurveyMathEngine.formatArea(row.eachSqFeet, SurveyAreaUnit.DECIMAL)} (${SurveyMathEngine.formatNum(row.eachSqFeet / 720.0, 2)} কাঠা)" +
                                if (totalCash > 0.0) " • ${SurveyMathEngine.formatNum(row.eachCash, 0)} ৳" else "",
                            fontSize = 11.5.sp, color = MapBlue, fontWeight = FontWeight.SemiBold,
                        )
                    } else if (totalCash > 0.0) {
                        Text("নগদ প্রাপ্য: ${SurveyMathEngine.formatNum(row.totalCash, 0)} টাকা", fontSize = 11.5.sp, color = MapBlue, fontWeight = FontWeight.SemiBold)
                    }
                    if (row.noteBn.isNotBlank()) Text(row.noteBn, fontSize = 11.sp, color = MutedText)
                }
            }
        }
    }
}

@Composable
internal fun SegmentChip(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        color = if (active) SurveyNavy else PureWhite,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (active) SurveyNavy else SubtleBorder),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Text(label, color = if (active) PureWhite else BodyInk, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TinyNumField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { s -> onChange(s.filter { it.isDigit() }.take(3)) },
        label = { Text(label, fontSize = 10.5.sp, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
internal fun HeirStepperRow(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = BodyInk, modifier = Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { if (value > min) onChange(value - 1) }, enabled = value > min) {
                Icon(Icons.Filled.Remove, contentDescription = "কমান", tint = if (value > min) SurveyNavy else MutedText)
            }
            Text(SurveyMathEngine.bnNum(value), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = SurveyNavy, modifier = Modifier.width(28.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            IconButton(onClick = { if (value < max) onChange(value + 1) }, enabled = value < max) {
                Icon(Icons.Filled.Add, contentDescription = "বাড়ান", tint = if (value < max) MapGreen else MutedText)
            }
        }
    }
}

@Composable
private fun HeirToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = BodyInk)
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = MapGreen))
    }
}

@Composable
internal fun AddRowOutlineButton(label: String, onClick: () -> Unit) {
    Surface(
        color = MapBlueSoftBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(modifier = Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = MapBlue, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = MapBlue, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
        }
    }
}
