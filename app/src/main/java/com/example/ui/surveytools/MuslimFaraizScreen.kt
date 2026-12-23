package com.example.ui.surveytools

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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

    // Pre-distribution deductions
    var showDeductions by remember { mutableStateOf(false) }
    var funeralInput by remember { mutableStateOf("0") }
    var debtInput by remember { mutableStateOf("0") }
    var bequestInput by remember { mutableStateOf("0") }

    // Core heirs
    var spouseCount by remember { mutableIntStateOf(1) }
    var fatherAlive by remember { mutableStateOf(true) }
    var motherAlive by remember { mutableStateOf(true) }
    var grandfatherAlive by remember { mutableStateOf(false) }
    var paternalGmAlive by remember { mutableStateOf(false) }
    var maternalGmAlive by remember { mutableStateOf(false) }
    var sons by remember { mutableIntStateOf(2) }
    var daughters by remember { mutableIntStateOf(1) }

    // Grandchildren & 1961 Section 4
    var showExtended by remember { mutableStateOf(false) }
    var sonsSons by remember { mutableIntStateOf(0) }
    var sonsDaughters by remember { mutableIntStateOf(0) }
    var predeceasedSons by remember { mutableIntStateOf(0) }
    var preSonGs by remember { mutableIntStateOf(0) }
    var preSonGd by remember { mutableIntStateOf(0) }
    var predeceasedDaughters by remember { mutableIntStateOf(0) }
    var preDaughterGs by remember { mutableIntStateOf(0) }
    var preDaughterGd by remember { mutableIntStateOf(0) }

    // Siblings & Extended Asabah
    var fullBrothers by remember { mutableIntStateOf(0) }
    var fullSisters by remember { mutableIntStateOf(0) }
    var consangBrothers by remember { mutableIntStateOf(0) }
    var consangSisters by remember { mutableIntStateOf(0) }
    var maternalSiblings by remember { mutableIntStateOf(0) }
    var fullBrothersSons by remember { mutableIntStateOf(0) }
    var fullUncles by remember { mutableIntStateOf(0) }
    var consangUncles by remember { mutableIntStateOf(0) }
    var fullUncleSons by remember { mutableIntStateOf(0) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val totalSqFt = ((areaInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)) * areaUnit.sqFtDivisor
    val totalCash = (cashInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val funeralCash = (funeralInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val debtCash = (debtInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val bequestCash = (bequestInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)

    val faraizResult = remember(
        deceasedMale, applySec4, totalSqFt, totalCash, funeralCash, debtCash, bequestCash,
        spouseCount, fatherAlive, motherAlive, grandfatherAlive, paternalGmAlive, maternalGmAlive,
        sons, daughters, sonsSons, sonsDaughters, predeceasedSons, preSonGs, preSonGd,
        predeceasedDaughters, preDaughterGs, preDaughterGd,
        fullBrothers, fullSisters, consangBrothers, consangSisters, maternalSiblings,
        fullBrothersSons, fullUncles, consangUncles, fullUncleSons,
    ) {
        MuslimFaraizEngine.calculate(
            MuslimFaraizInput(
                deceasedIsMale = deceasedMale,
                totalSqFeet = totalSqFt,
                totalCash = totalCash,
                funeralExpenseCash = funeralCash,
                debtCash = debtCash,
                bequestCash = bequestCash,
                applySec4OrphanRule = applySec4,
                spouseCount = if (deceasedMale) spouseCount.coerceIn(0, 4) else spouseCount.coerceIn(0, 1),
                fatherAlive = fatherAlive,
                motherAlive = motherAlive,
                grandfatherAlive = grandfatherAlive,
                paternalGrandmotherAlive = paternalGmAlive,
                maternalGrandmotherAlive = maternalGmAlive,
                sons = sons,
                daughters = daughters,
                sonsSons = sonsSons,
                sonsDaughters = sonsDaughters,
                predeceasedSons = predeceasedSons,
                predeceasedSonGrandsons = preSonGs,
                predeceasedSonGranddaughters = preSonGd,
                predeceasedDaughters = predeceasedDaughters,
                predeceasedDaughterGrandsons = preDaughterGs,
                predeceasedDaughterGranddaughters = preDaughterGd,
                fullBrothers = fullBrothers,
                fullSisters = fullSisters,
                consanguineBrothers = consangBrothers,
                consanguineSisters = consangSisters,
                maternalSiblings = maternalSiblings,
                fullBrothersSons = fullBrothersSons,
                fullUncles = fullUncles,
                consanguineUncles = consangUncles,
                fullUncleSons = fullUncleSons,
            ),
        )
    }

    val result = faraizResult.base
    val netCash = faraizResult.netCashAfterDeductions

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
                        val hasCash = netCash > 0.5
                        val headers = if (hasCash) {
                            listOf("ওয়ারিশ (সংখ্যা)", "ভগ্নাংশ", "আনা-গণ্ডা", "জমি (শতক)", "টাকা (৳)")
                        } else {
                            listOf("ওয়ারিশ (সংখ্যা)", "ভগ্নাংশ", "আনা-গণ্ডা", "জমি (শতক)")
                        }
                        val pdfRows = result.rows.map { r ->
                            val base = listOf(
                                "${r.heirLabelBn} (${SurveyMathEngine.bnNum(r.count)})",
                                r.fractionTextBn,
                                r.anaGonda.toFormattedBn(),
                                SurveyMathEngine.formatNum(r.totalSqFeet / 435.6, 2),
                            )
                            if (hasCash) base + SurveyMathEngine.formatNum(r.totalCash, 0) else base
                        }
                        val excludedSummary = if (faraizResult.excludedHeirs.isNotEmpty()) {
                            " • বঞ্চিত: " + faraizResult.excludedHeirs.joinToString(", ") { "${it.heirLabelBn} (${it.reasonBn})" }
                        } else ""
                        pdfResult = runCatching {
                            SurveyPdfExporter.exportReport(
                                context,
                                SurveyPdfReportPayload(
                                    tool = tool,
                                    title = "মুসলিম উত্তরাধিকার (ফারায়েজ) রিপোর্ট",
                                    totalSqFeet = totalSqFt,
                                    inputSummaryLines = buildList {
                                        add("মৃত ব্যক্তি" to if (deceasedMale) "পুরুষ" else "নারী")
                                        add("মাসআলা / সমাধান" to "${faraizResult.baseMasala} → ${faraizResult.finalMasala} (মোট ১৬ আনা / ৭৬,৮০০ তিল)")
                                        add("১৯৬১ ধারা ৪" to if (applySec4) "প্রযোজ্য (চালু)" else "বন্ধ (সনাতন হানাফি)")
                                        if (totalCash > 0.0) {
                                            add("মোট নগদ সম্পত্তি" to "${SurveyMathEngine.formatNum(totalCash, 0)} টাকা")
                                            if (funeralCash + debtCash + faraizResult.appliedBequestCash > 0.0) {
                                                add("বাদ (দাফন/ঋণ/ওসিয়ত)" to "${SurveyMathEngine.formatNum(funeralCash + debtCash + faraizResult.appliedBequestCash, 0)} টাকা")
                                            }
                                            add("নিট বণ্টনযোগ্য অর্থ" to "${SurveyMathEngine.formatNum(netCash, 0)} টাকা")
                                        }
                                    },
                                    tableHeaders = headers,
                                    tableRows = pdfRows,
                                    note = (result.summaryNoteBn.ifBlank { "হানাফি ফারায়েজ ও মুসলিম পারিবারিক আইন অধ্যাদেশ ১৯৬১ অনুযায়ী প্রস্তুতকৃত।" }) + excludedSummary,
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

            // Pre-distribution deductions (দাফন, ঋণ ও ওসিয়ত ১/৩ সীমা)
            if (totalCash > 0.0) {
                Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { showDeductions = !showDeductions }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("দাফন, ঋণ ও ওসিয়ত বাদ (ঐচ্ছিক)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                                Text("নিট বণ্টনযোগ্য অর্থ: ${SurveyMathEngine.formatNum(netCash, 0)} টাকা", fontSize = 11.5.sp, color = MapGreen, fontWeight = FontWeight.SemiBold)
                            }
                            Icon(if (showDeductions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = SurveyNavy)
                        }
                        AnimatedVisibility(visible = showDeductions) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(funeralInput, { funeralInput = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("দাফন-কাফনের খরচ (৳)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(debtInput, { debtInput = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("ঋণ / দেনমোহর পরিশোধ (৳)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(bequestInput, { bequestInput = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("ওসিয়ত (সর্বোচ্চ ১/৩ অংশ প্রযোজ্য, ৳)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                                if (faraizResult.bequestWasCapped) {
                                    Surface(color = MapOrangeSoftBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            "ইসলামি আইন অনুযায়ী ওসিয়ত ১/৩ অংশে সীমাবদ্ধ করা হয়েছে (${SurveyMathEngine.formatNum(faraizResult.appliedBequestCash, 0)} ৳)।",
                                            fontSize = 11.5.sp, color = MapOrange, modifier = Modifier.padding(8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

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

            // Primary Heirs Card
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("প্রধান ওয়ারিশগণ", fontWeight = FontWeight.Bold, fontSize = 14.5.sp, color = SurveyNavy)
                    HeirStepperRow(if (deceasedMale) "স্ত্রী সংখ্যা (সর্বোচ্চ ৪)" else "স্বামী সংখ্যা", spouseCount, 0, if (deceasedMale) 4 else 1) { spouseCount = it }
                    HeirToggleRow("বাবা জীবিত", fatherAlive) { fatherAlive = it }
                    HeirToggleRow("মা জীবিত", motherAlive) { motherAlive = it }
                    HeirToggleRow("দাদা জীবিত (বাবার অবর্তমানে)", grandfatherAlive) { grandfatherAlive = it }
                    HeirToggleRow("দাদি জীবিত (পিতার মাতা)", paternalGmAlive) { paternalGmAlive = it }
                    HeirToggleRow("নানি জীবিত (মাতার মাতা)", maternalGmAlive) { maternalGmAlive = it }
                    HeirStepperRow("জীবিত পুত্র", sons, 0, 15) { sons = it }
                    HeirStepperRow("জীবিত কন্যা", daughters, 0, 15) { daughters = it }
                }
            }

            // Orphaned / Predeceased Child Branches (visible even when Sec 4 is OFF so excluded warning shows!)
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("মৃত পুত্র/কন্যার সন্তান (পৌত্র-পৌত্রী / ধারা ৪)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SurveyNavy)
                    HeirStepperRow("মৃত পুত্র শাখা (সন্তান আছে)", predeceasedSons, 0, 8) { predeceasedSons = it }
                    if (applySec4 && predeceasedSons > 0) {
                        HeirStepperRow("  ↳ ঐ শাখার ছেলে (নাতি)", preSonGs, 0, 15) { preSonGs = it }
                        HeirStepperRow("  ↳ ঐ শাখার মেয়ে (নাতনি)", preSonGd, 0, 15) { preSonGd = it }
                    }
                    HeirStepperRow("মৃত কন্যা শাখা (সন্তান আছে)", predeceasedDaughters, 0, 8) { predeceasedDaughters = it }
                    if (applySec4 && predeceasedDaughters > 0) {
                        HeirStepperRow("  ↳ ঐ শাখার ছেলে (নাতি)", preDaughterGs, 0, 15) { preDaughterGs = it }
                        HeirStepperRow("  ↳ ঐ শাখার মেয়ে (নাতনি)", preDaughterGd, 0, 15) { preDaughterGd = it }
                    }
                    HeirStepperRow("সরাসরি পৌত্র (জীবিত পুত্র না থাকলে)", sonsSons, 0, 12) { sonsSons = it }
                    HeirStepperRow("সরাসরি পৌত্রী (জীবিত পুত্র না থাকলে)", sonsDaughters, 0, 12) { sonsDaughters = it }
                }
            }

            // Siblings & Extended Asabah Card
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ভাই ও বোন (সহোদর / বৈমাত্রেয় / বৈপিত্রেয়)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SurveyNavy)
                    HeirStepperRow("সহোদর ভাই", fullBrothers, 0, 12) { fullBrothers = it }
                    HeirStepperRow("সহোদর বোন", fullSisters, 0, 12) { fullSisters = it }
                    HeirStepperRow("বৈমাত্রেয় ভাই (একই বাবা)", consangBrothers, 0, 10) { consangBrothers = it }
                    HeirStepperRow("বৈমাত্রেয় বোন (একই বাবা)", consangSisters, 0, 10) { consangSisters = it }
                    HeirStepperRow("বৈপিত্রেয় ভাই/বোন (একই মা)", maternalSiblings, 0, 10) { maternalSiblings = it }

                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { showExtended = !showExtended }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("অন্যান্য আসাবা (ভাতিজা / চাচা / চাচাতো ভাই)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MapBlue, modifier = Modifier.weight(1f))
                        Icon(if (showExtended) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = MapBlue)
                    }
                    AnimatedVisibility(visible = showExtended) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HeirStepperRow("আপন ভাতিজা (সহোদর ভাইয়ের পুত্র)", fullBrothersSons, 0, 12) { fullBrothersSons = it }
                            HeirStepperRow("আপন চাচা", fullUncles, 0, 10) { fullUncles = it }
                            HeirStepperRow("বৈমাত্রেয় চাচা", consangUncles, 0, 10) { consangUncles = it }
                            HeirStepperRow("চাচাতো ভাই (আপন চাচার পুত্র)", fullUncleSons, 0, 12) { fullUncleSons = it }
                        }
                    }
                }
            }

            // Masala & 76,800-til Verification Banner
            if (result.rows.isNotEmpty()) {
                Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MapGreenBorder), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MapGreen, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "মাসআলা: ${faraizResult.baseMasala}" + if (faraizResult.finalMasala != faraizResult.baseMasala) " → চূড়ান্ত: ${faraizResult.finalMasala}" else "",
                                fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SurveyNavy,
                            )
                            Text(
                                "হিসাব যাচাই: মোট ${SurveyMathEngine.bnNum(faraizResult.totalTilSum.toInt())} তিল = সঠিক ১৬ আনা (১০০%)",
                                fontSize = 11.5.sp, color = MapGreen, fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            InheritanceResultSection(result, netCash)

            // Excluded (Mahjub) Heirs Card
            if (faraizResult.excludedHeirs.isNotEmpty()) {
                Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MapRed.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Block, contentDescription = null, tint = MapRed, modifier = Modifier.size(16.dp))
                            Text("বঞ্চিত (মাহজুব) ওয়ারিশদের তালিকা ও কারণ", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = MapRed)
                        }
                        faraizResult.excludedHeirs.forEach { ex ->
                            Text(
                                "• ${ex.heirLabelBn} (${SurveyMathEngine.bnNum(ex.count)}) — ${ex.reasonBn}",
                                fontSize = 12.sp,
                                color = BodyInk,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.size(4.dp))
        }
    }

    if (showSaveDialog) {
        SurveySaveDialog(
            defaultTitle = "মুসলিম ফারায়েজ বণ্টন",
            onSave = { t, m, d ->
                history = repo.saveEntry(SavedSurveyCalc(toolId = tool.id, title = t, mouza = m, dagOrKhatian = d, totalSqFeet = totalSqFt, summaryText = "মাসআলা ${faraizResult.finalMasala} • ${result.rows.size}টি ওয়ারিশ শ্রেণি • ${SurveyMathEngine.formatArea(totalSqFt, SurveyAreaUnit.DECIMAL)}"))
                showSaveDialog = false
                scope.launch { snack.showSnackbar("সংরক্ষিত হয়েছে") }
            },
            onDismiss = { showSaveDialog = false },
        )
    }
    if (showHistory) SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
    pdfResult?.let { res -> ExportPdfSuccessDialog(res, { pdfResult = null }, { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") }, { AutoDagExportHelper.sharePdf(context, res.shareUri, null) }) }
}
