package com.example.ui.surveytools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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

private data class TriRowInput(val a: LengthValue = LengthValue(), val b: LengthValue = LengthValue(), val c: LengthValue = LengthValue())

/**
 * Unified calculator host for all 5 Shape & Area tools:
 * - চতুর্ভুজ (average + optional diagonal Heron check)
 * - ত্রিভুজ (Heron 3-side OR Base × Height)
 * - একাধিক ত্রিভুজ (dynamic N-triangle sum)
 * - সঠিক চতুর্ভুজ (4 sides + diagonal angle & closure accuracy check)
 * - অটো কর্ণ (automatic diagonals for rectangular/parallel plots)
 */
@Composable
fun ShapeToolsScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var unit by remember { mutableStateOf(SurveyLengthUnit.FEET_INCH) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var historyEntries by remember(tool) { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    // Shared side states for Quad / Exact Quad / Auto Diagonal
    var north by remember { mutableStateOf(LengthValue("60")) }
    var south by remember { mutableStateOf(LengthValue("60")) }
    var east by remember { mutableStateOf(LengthValue("40")) }
    var west by remember { mutableStateOf(LengthValue("40")) }
    var diag by remember { mutableStateOf(LengthValue("72")) }

    // Triangle states
    var triMode by remember { mutableIntStateOf(0) } // 0=3 sides, 1=base*height
    var triA by remember { mutableStateOf(LengthValue("40")) }
    var triB by remember { mutableStateOf(LengthValue("50")) }
    var triC by remember { mutableStateOf(LengthValue("60")) }
    var triBase by remember { mutableStateOf(LengthValue("60")) }
    var triHeight by remember { mutableStateOf(LengthValue("35")) }

    // Multi-triangle dynamic rows
    val multiRows = remember {
        mutableStateListOf(
            TriRowInput(LengthValue("40"), LengthValue("50"), LengthValue("60")),
            TriRowInput(LengthValue("35"), LengthValue("45"), LengthValue("55")),
        )
    }

    val nFt = north.toFeet(unit); val sFt = south.toFeet(unit)
    val eFt = east.toFeet(unit); val wFt = west.toFeet(unit); val dFt = diag.toFeet(unit)

    val computedSqFt: Double
    val summaryLines: List<Pair<String, String>>
    val tableHeaders: List<String>
    val tableRows: List<List<String>>
    val previewPoints: List<Pair<Float, Float>>
    val previewEdges: List<String>
    var diagA: Pair<Int, Int>? = null
    var diagALabel: String? = null
    var diagB: Pair<Int, Int>? = null
    var diagBLabel: String? = null
    var warningText: String? = null
    var badgeText: String? = null

    when (tool) {
        SurveyToolId.QUAD -> {
            val avg = SurveyMathEngine.quadAverageArea(nFt, sFt, eFt, wFt)
            computedSqFt = avg
            summaryLines = listOf(
                "উত্তর বাহু" to SurveyMathEngine.formatLength(nFt, unit),
                "দক্ষিণ বাহু" to SurveyMathEngine.formatLength(sFt, unit),
                "পূর্ব বাহু" to SurveyMathEngine.formatLength(eFt, unit),
                "পশ্চিম বাহু" to SurveyMathEngine.formatLength(wFt, unit),
            )
            tableHeaders = emptyList(); tableRows = emptyList()
            previewPoints = listOf(0f to 0f, 1.4f to 0f, 1.35f to 0.95f, 0.05f to 0.95f)
            previewEdges = listOf(
                SurveyMathEngine.formatLength(nFt, unit),
                SurveyMathEngine.formatLength(eFt, unit),
                SurveyMathEngine.formatLength(sFt, unit),
                SurveyMathEngine.formatLength(wFt, unit),
            )
            badgeText = "গড় পদ্ধতি"
        }
        SurveyToolId.TRIANGLE -> {
            val res = if (triMode == 0) {
                SurveyMathEngine.heronTriangle(triA.toFeet(unit), triB.toFeet(unit), triC.toFeet(unit))
            } else {
                SurveyMathEngine.baseHeightTriangle(triBase.toFeet(unit), triHeight.toFeet(unit))
            }
            computedSqFt = res.sqFeet
            warningText = res.errorBn
            summaryLines = if (triMode == 0) {
                listOf(
                    "১ম বাহু (ক–খ)" to SurveyMathEngine.formatLength(triA.toFeet(unit), unit),
                    "২য় বাহু (খ–গ)" to SurveyMathEngine.formatLength(triB.toFeet(unit), unit),
                    "৩য় বাহু (গ–ক)" to SurveyMathEngine.formatLength(triC.toFeet(unit), unit),
                )
            } else {
                listOf(
                    "ভূমি" to SurveyMathEngine.formatLength(triBase.toFeet(unit), unit),
                    "উচ্চতা (লম্ব)" to SurveyMathEngine.formatLength(triHeight.toFeet(unit), unit),
                )
            }
            tableHeaders = emptyList(); tableRows = emptyList()
            previewPoints = listOf(0.55f to 0f, 1.2f to 0.95f, 0f to 0.95f)
            previewEdges = if (triMode == 0) {
                listOf(
                    SurveyMathEngine.formatLength(triA.toFeet(unit), unit),
                    SurveyMathEngine.formatLength(triB.toFeet(unit), unit),
                    SurveyMathEngine.formatLength(triC.toFeet(unit), unit),
                )
            } else {
                listOf("", SurveyMathEngine.formatLength(triBase.toFeet(unit), unit), "")
            }
            badgeText = if (triMode == 0) "হেরন সূত্র" else "ভূমি × উচ্চতা"
        }
        SurveyToolId.MULTI_TRIANGLE -> {
            val results = multiRows.map { r ->
                SurveyMathEngine.heronTriangle(r.a.toFeet(unit), r.b.toFeet(unit), r.c.toFeet(unit))
            }
            computedSqFt = results.sumOf { if (it.valid) it.sqFeet else 0.0 }
            if (results.any { it.errorBn != null }) {
                warningText = "একটি বা একাধিক ত্রিভুজের বাহুগুলো অবৈধ — অনুগ্রহ করে যাচাই করুন"
            }
            summaryLines = listOf("মোট ত্রিভুজ সংখ্যা" to "${SurveyMathEngine.bnNum(multiRows.size)}টি")
            tableHeaders = listOf("ত্রিভুজ", "বাহুসমূহ", "শতক", "বর্গফুট")
            tableRows = multiRows.mapIndexed { idx, r ->
                val res = results[idx]
                listOf(
                    "ত্রিভুজ ${SurveyMathEngine.bnNum(idx + 1)}",
                    "${SurveyMathEngine.formatNum(r.a.toFeet(unit), 1)} / ${SurveyMathEngine.formatNum(r.b.toFeet(unit), 1)} / ${SurveyMathEngine.formatNum(r.c.toFeet(unit), 1)}",
                    SurveyMathEngine.formatNum(res.sqFeet / 435.6, 2),
                    SurveyMathEngine.formatNum(res.sqFeet, 1),
                )
            }
            previewPoints = listOf(0f to 0.2f, 0.9f to 0f, 1.5f to 0.45f, 1.15f to 1f, 0.15f to 0.9f)
            previewEdges = listOf("ক-খ", "খ-গ", "গ-ঘ", "ঘ-ঙ", "ঙ-ক")
            diagA = 0 to 2; diagALabel = "কর্ণ ১"; diagB = 0 to 3; diagBLabel = "কর্ণ ২"
            badgeText = "${SurveyMathEngine.bnNum(multiRows.size)}টি ত্রিভুজ"
        }
        SurveyToolId.EXACT_QUAD -> {
            val res = SurveyMathEngine.quadWithDiagonal(nFt, eFt, sFt, wFt, dFt)
            computedSqFt = if (res.valid) res.diagSqFeet else 0.0
            warningText = res.errorBn
            summaryLines = listOf(
                "উত্তর / দক্ষিণ" to "${SurveyMathEngine.formatLength(nFt, unit)} / ${SurveyMathEngine.formatLength(sFt, unit)}",
                "পূর্ব / পশ্চিম" to "${SurveyMathEngine.formatLength(eFt, unit)} / ${SurveyMathEngine.formatLength(wFt, unit)}",
                "কর্ণ (উত্তর-পশ্চিম ↔ দক্ষিণ-পূর্ব)" to SurveyMathEngine.formatLength(dFt, unit),
                "গড় পদ্ধতির পার্থক্য" to "${SurveyMathEngine.formatNum(res.diffSqFeet, 1)} বর্গফুট (${SurveyMathEngine.formatNum(res.diffPercent, 2)}%)",
                "কোণ যাচাই (উত্তর-পূর্ব / দক্ষিণ-পশ্চিম)" to "${SurveyMathEngine.formatNum(res.angleDegA, 1)}° / ${SurveyMathEngine.formatNum(res.angleDegC, 1)}°",
            )
            tableHeaders = emptyList(); tableRows = emptyList()
            previewPoints = listOf(0f to 0f, 1.4f to 0f, 1.32f to 0.95f, 0.08f to 0.95f)
            previewEdges = listOf(
                SurveyMathEngine.formatLength(nFt, unit),
                SurveyMathEngine.formatLength(eFt, unit),
                SurveyMathEngine.formatLength(sFt, unit),
                SurveyMathEngine.formatLength(wFt, unit),
            )
            diagA = 0 to 2; diagALabel = "কর্ণ ${SurveyMathEngine.formatLength(dFt, unit)}"
            badgeText = if (res.valid && res.isRightAngled) "সমকোণ সঠিক ✓" else if (res.valid) "কোণ: ${SurveyMathEngine.formatNum(res.angleDegA, 1)}°" else null
        }
        else -> { // AUTO_DIAGONAL
            val res = SurveyMathEngine.autoDiagonal(nFt, sFt, eFt, wFt)
            computedSqFt = res.sqFeet
            summaryLines = listOf(
                "গড় দৈর্ঘ্য" to SurveyMathEngine.formatLength(res.avgLength, unit),
                "গড় প্রস্থ" to SurveyMathEngine.formatLength(res.avgWidth, unit),
                "অটো কর্ণ ১ (AC)" to SurveyMathEngine.formatLength(res.diagAC, unit),
                "অটো কর্ণ ২ (BD)" to SurveyMathEngine.formatLength(res.diagBD, unit),
                "কর্ণের পার্থক্য" to SurveyMathEngine.formatLength(res.diagDiffFt, unit),
            )
            tableHeaders = emptyList(); tableRows = emptyList()
            previewPoints = listOf(0f to 0f, 1.45f to 0f, 1.45f to 0.95f, 0f to 0.95f)
            previewEdges = listOf(
                SurveyMathEngine.formatLength(nFt, unit),
                SurveyMathEngine.formatLength(eFt, unit),
                SurveyMathEngine.formatLength(sFt, unit),
                SurveyMathEngine.formatLength(wFt, unit),
            )
            diagA = 0 to 2; diagALabel = SurveyMathEngine.formatLength(res.diagAC, unit)
            diagB = 1 to 3; diagBLabel = SurveyMathEngine.formatLength(res.diagBD, unit)
            badgeText = if (res.isSquareCorner) "নিখুঁত আয়তাকার" else "অটো ডায়াগোনাল"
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
                enabled = computedSqFt > 0.0,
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
                                    title = "${tool.titleBn} পরিমাপ রিপোর্ট",
                                    totalSqFeet = computedSqFt,
                                    inputSummaryLines = summaryLines,
                                    tableHeaders = tableHeaders,
                                    tableRows = tableRows,
                                    drawDiagram = { c, rect ->
                                        SurveyPdfExporter.drawPolygonOnPdf(
                                            c, rect, previewPoints, previewEdges, diagALabel, diagA
                                        )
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
            SurveyUnitSelectorBar(selectedUnit = unit, onSelect = { unit = it })

            ShapePreviewCard(
                pointsNorm = previewPoints,
                edgeLabels = previewEdges,
                diagA = diagA,
                diagALabel = diagALabel,
                diagB = diagB,
                diagBLabel = diagBLabel,
                cornerLabels = if (previewPoints.size == 3) listOf("ক", "খ", "গ")
                else if (previewPoints.size == 5) listOf("ক", "খ", "গ", "ঘ", "ঙ")
                else listOf("ক", "খ", "গ", "ঘ"),
            )

            warningText?.let { warn ->
                Surface(color = Color(0xFFFFEBEE), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MapRed.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MapRed, modifier = Modifier.size(18.dp))
                        Text(warn, color = MapRed, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Inputs per tool
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (tool) {
                        SurveyToolId.QUAD, SurveyToolId.AUTO_DIAGONAL -> {
                            Text("৪টি বাহুর দৈর্ঘ্য দিন", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                            SurveyLengthField("উত্তর বাহু", north, unit, { north = it }, Modifier.fillMaxWidth())
                            SurveyLengthField("দক্ষিণ বাহু", south, unit, { south = it }, Modifier.fillMaxWidth())
                            SurveyLengthField("পূর্ব বাহু", east, unit, { east = it }, Modifier.fillMaxWidth())
                            SurveyLengthField("পশ্চিম বাহু", west, unit, { west = it }, Modifier.fillMaxWidth())
                        }
                        SurveyToolId.EXACT_QUAD -> {
                            Text("৪টি বাহু ও ১টি কর্ণের দৈর্ঘ্য দিন", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                            SurveyLengthField("উত্তর বাহু", north, unit, { north = it }, Modifier.fillMaxWidth())
                            SurveyLengthField("পূর্ব বাহু", east, unit, { east = it }, Modifier.fillMaxWidth())
                            SurveyLengthField("দক্ষিণ বাহু", south, unit, { south = it }, Modifier.fillMaxWidth())
                            SurveyLengthField("পশ্চিম বাহু", west, unit, { west = it }, Modifier.fillMaxWidth())
                            SurveyLengthField("কর্ণ (ক–গ)", diag, unit, { diag = it }, Modifier.fillMaxWidth())
                        }
                        SurveyToolId.TRIANGLE -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("৩-বাহু (হেরন)", "ভূমি ও উচ্চতা").forEachIndexed { idx, lbl ->
                                    val active = triMode == idx
                                    Surface(
                                        color = if (active) MapBlueSoftBg else SoftCanvasTint,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (active) MapBlue else SubtleBorder),
                                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable { triMode = idx },
                                    ) {
                                        Text(lbl, color = if (active) MapBlue else BodyInk, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp))
                                    }
                                }
                            }
                            if (triMode == 0) {
                                SurveyLengthField("১ম বাহু (ক–খ)", triA, unit, { triA = it }, Modifier.fillMaxWidth())
                                SurveyLengthField("২য় বাহু (খ–গ)", triB, unit, { triB = it }, Modifier.fillMaxWidth())
                                SurveyLengthField("৩য় বাহু (গ–ক)", triC, unit, { triC = it }, Modifier.fillMaxWidth())
                            } else {
                                SurveyLengthField("ভূমি", triBase, unit, { triBase = it }, Modifier.fillMaxWidth())
                                SurveyLengthField("উচ্চতা (লম্ব)", triHeight, unit, { triHeight = it }, Modifier.fillMaxWidth())
                            }
                        }
                        SurveyToolId.MULTI_TRIANGLE -> {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("ত্রিভুজসমূহ (${SurveyMathEngine.bnNum(multiRows.size)}টি)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                                Surface(
                                    color = MapGreenSoftBg,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MapGreen.copy(alpha = 0.4f)),
                                    modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp))
                                        .clickable { multiRows.add(TriRowInput()) },
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Add, contentDescription = null, tint = MapGreen, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("যোগ করুন", color = MapGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                            multiRows.forEachIndexed { idx, row ->
                                val rArea = SurveyMathEngine.heronTriangle(row.a.toFeet(unit), row.b.toFeet(unit), row.c.toFeet(unit))
                                Surface(color = SoftCanvasTint, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "ত্রিভুজ ${SurveyMathEngine.bnNum(idx + 1)} — ${SurveyMathEngine.formatArea(rArea.sqFeet, SurveyAreaUnit.DECIMAL)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                color = if (rArea.valid) SurveyNavy else MapRed,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (multiRows.size > 1) {
                                                IconButton(onClick = { multiRows.removeAt(idx) }) {
                                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                        SurveyLengthField("বাহু ১", row.a, unit, { multiRows[idx] = row.copy(a = it) }, Modifier.fillMaxWidth())
                                        SurveyLengthField("বাহু ২", row.b, unit, { multiRows[idx] = row.copy(b = it) }, Modifier.fillMaxWidth())
                                        SurveyLengthField("বাহু ৩", row.c, unit, { multiRows[idx] = row.copy(c = it) }, Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }

            SurveyAreaResultCard(sqFeet = computedSqFt, subtitleBn = badgeText)

            // Extra insight card for Exact Quad & Auto Diagonal
            if (tool == SurveyToolId.EXACT_QUAD || tool == SurveyToolId.AUTO_DIAGONAL) {
                Surface(color = MapOrangeSoftBg, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MapOrange.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        summaryLines.forEach { (k, v) ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(k, fontSize = 12.sp, color = BodyInk)
                                Text(v, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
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
                        dagOrKhatian = dag,
                        totalSqFeet = computedSqFt,
                        summaryText = SurveyMathEngine.formatArea(computedSqFt, SurveyAreaUnit.DECIMAL),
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
