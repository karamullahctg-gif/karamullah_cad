package com.example.ui.surveytools

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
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
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

// 1. SLOPE & ELEVATION
@Composable
internal fun SlopeElevationScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var startElev by remember { mutableStateOf("10") }
    var endElev by remember { mutableStateOf("22") }
    var runDist by remember { mutableStateOf("100") }
    var widthText by remember { mutableStateOf("40") }
    var unitIsMeter by remember { mutableStateOf(false) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val uLbl = if (unitIsMeter) "মি." else "ফুট"
    val z1 = startElev.toDoubleOrNull() ?: 0.0
    val z2 = endElev.toDoubleOrNull() ?: 0.0
    val run = (runDist.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.01)
    val width = (widthText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    val rise = z2 - z1
    val slopeDist = hypot(run, abs(rise))
    val slopePct = (abs(rise) / run) * 100.0
    val angleDeg = Math.toDegrees(atan2(abs(rise), run))
    val factor = if (unitIsMeter) 10.7639104 else 1.0
    val horizAreaSqFt = run * width * factor
    val surfaceAreaSqFt = slopeDist * width * factor
    val gradeLabel = when {
        slopePct < 5.0 -> "সমতল / মৃদু ঢাল"
        slopePct < 15.0 -> "মাঝারি ঢাল (চাষযোগ্য)"
        slopePct < 30.0 -> "খাড়া ঢাল (সতর্কতা)"
        else -> "অত্যন্ত খাড়া ঢাল (পাহাড়ি)"
    }

    Scaffold(
        containerColor = SoftCanvasTint,
        snackbarHost = { SnackbarHost(snack) },
        topBar = { SurveyToolTopBar(tool, onBack, { showHistory = true }, { showSaveDialog = true }) },
        bottomBar = {
            SurveyActionBottomBar(
                enabled = run > 0.01,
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
                                    title = "স্লোপ / উচ্চতা পরিমাপ রিপোর্ট",
                                    totalSqFeet = horizAreaSqFt,
                                    inputSummaryLines = listOf(
                                        "শুরুর উচ্চতা" to "${SurveyMathEngine.formatNum(z1, 2)} $uLbl",
                                        "শেষের উচ্চতা" to "${SurveyMathEngine.formatNum(z2, 2)} $uLbl",
                                        "অনুভূমিক দূরত্ব" to "${SurveyMathEngine.formatNum(run, 2)} $uLbl",
                                        "উচ্চতার পার্থক্য (Rise)" to "${SurveyMathEngine.formatNum(rise, 2)} $uLbl",
                                        "ঢালু দূরত্ব (Slope Length)" to "${SurveyMathEngine.formatNum(slopeDist, 2)} $uLbl",
                                        "ঢালের শতকরা হার" to "${SurveyMathEngine.formatNum(slopePct, 2)}%",
                                        "ঢালের কোণ" to "${SurveyMathEngine.formatNum(angleDeg, 2)}° ($gradeLabel)",
                                        "পৃষ্ঠতলের ক্ষেত্রফল" to SurveyMathEngine.formatArea(surfaceAreaSqFt, SurveyAreaUnit.DECIMAL),
                                    ),
                                    note = "বাংলাদেশ জরিপে দলিলযোগ্য ক্ষেত্রফল অনুভূমিক (Horizontal) তলের উপর হিসাব করা হয়।",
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
                SegmentChip("ফুট একক", !unitIsMeter, Modifier.weight(1f)) { unitIsMeter = false }
                SegmentChip("মিটার একক", unitIsMeter, Modifier.weight(1f)) { unitIsMeter = true }
            }

            // Live cross-section profile Canvas
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("ঢালের প্রোফাইল ডায়াগ্রাম", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                        Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(50)) {
                            Text(gradeLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MapGreen, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }
                    Canvas(modifier = Modifier.fillMaxWidth().height(155.dp).clip(RoundedCornerShape(12.dp)).background(SoftCanvasTint)) {
                        val padX = 44f
                        val padY = 26f
                        val maxR = abs(rise).coerceAtLeast(1.0)
                        val slopeH = ((maxR / run).coerceIn(0.08, 0.72) * (size.height - padY * 2f)).toFloat()
                        val baseY = size.height - padY
                        val pStart = Offset(padX, if (rise >= 0) baseY else baseY - slopeH)
                        val pEnd = Offset(size.width - padX, if (rise >= 0) baseY - slopeH else baseY)
                        val pCorner = Offset(if (rise >= 0) pEnd.x else pStart.x, baseY)

                        val fillPath = Path().apply {
                            moveTo(pStart.x, baseY)
                            lineTo(pStart.x, pStart.y)
                            lineTo(pEnd.x, pEnd.y)
                            lineTo(pEnd.x, baseY)
                            close()
                        }
                        drawPath(fillPath, color = MapGreen.copy(alpha = 0.16f))
                        drawLine(MapBlue, Offset(padX, baseY), Offset(size.width - padX, baseY), strokeWidth = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                        drawLine(MapOrange, pCorner, if (rise >= 0) pEnd else pStart, strokeWidth = 3.5f)
                        drawLine(MapGreen, pStart, pEnd, strokeWidth = 6f)
                        drawCircle(SurveyNavy, 7f, pStart)
                        drawCircle(SurveyNavy, 7f, pEnd)
                        drawRect(color = SubtleBorder, style = Stroke(width = 1.5f))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("অনুভূমিক: ${SurveyMathEngine.formatNum(run, 1)} $uLbl", fontSize = 11.5.sp, color = MapBlue, fontWeight = FontWeight.SemiBold)
                        Text("ঢালু: ${SurveyMathEngine.formatNum(slopeDist, 2)} $uLbl", fontSize = 11.5.sp, color = MapGreen, fontWeight = FontWeight.Bold)
                        Text("উচ্চতা: ${SurveyMathEngine.formatNum(rise, 2)} $uLbl", fontSize = 11.5.sp, color = MapOrange, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("পরিমাপ ইনপুট দিন", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SurveyNavy)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(startElev, { startElev = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, label = { Text("শুরুর উচ্চতা ($uLbl)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        OutlinedTextField(endElev, { endElev = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, label = { Text("শেষের উচ্চতা ($uLbl)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(runDist, { runDist = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("অনুভূমিক দৈর্ঘ্য ($uLbl)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        OutlinedTextField(widthText, { widthText = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("প্রস্থ (ঐচ্ছিক, $uLbl)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    }
                }
            }

            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.5.dp, MapGreenBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        StatTile("ঢাল (%)", "${SurveyMathEngine.formatNum(slopePct, 2)}%", MapGreen, Modifier.weight(1f))
                        StatTile("কোণ (°)", "${SurveyMathEngine.formatNum(angleDeg, 2)}°", MapBlue, Modifier.weight(1f))
                        StatTile("অনুপাত", "১ : ${SurveyMathEngine.formatNum(if (abs(rise) > 0.001) run / abs(rise) else 999.0, 1)}", MapOrange, Modifier.weight(1f))
                    }
                    if (width > 0.0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("অনুভূমিক জমি (দলিলযোগ্য):", fontSize = 12.5.sp, color = MutedText)
                            Text(SurveyMathEngine.formatArea(horizAreaSqFt, SurveyAreaUnit.DECIMAL), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MapGreen)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("পৃষ্ঠতলের প্রকৃত ক্ষেত্রফল:", fontSize = 12.5.sp, color = MutedText)
                            Text(SurveyMathEngine.formatArea(surfaceAreaSqFt, SurveyAreaUnit.DECIMAL), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        SurveySaveDialog("স্লোপ পরিমাপ", { t, m, d ->
            history = repo.saveEntry(SavedSurveyCalc(toolId = tool.id, title = t, mouza = m, dagOrKhatian = d, totalSqFeet = horizAreaSqFt, summaryText = "ঢাল ${SurveyMathEngine.formatNum(slopePct, 1)}% • কোণ ${SurveyMathEngine.formatNum(angleDeg, 1)}°"))
            showSaveDialog = false
            scope.launch { snack.showSnackbar("সংরক্ষিত হয়েছে") }
        }) { showSaveDialog = false }
    }
    if (showHistory) SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
    pdfResult?.let { res -> ExportPdfSuccessDialog(res, { pdfResult = null }, { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") }, { AutoDagExportHelper.sharePdf(context, res.shareUri, null) }) }
}

// 2. LAND SURVEY MANAGER
private data class SurveyPlotEntry(
    val id: String = UUID.randomUUID().toString(),
    val dagNo: String,
    val landType: String,
    val decimalArea: Double,
    val status: String,
    val note: String = "",
)

@Composable
internal fun LandSurveyManagerScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val prefs = remember { context.getSharedPreferences("land_survey_mgr_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var clientName by remember { mutableStateOf(prefs.getString("client", "") ?: "") }
    var mouzaName by remember { mutableStateOf(prefs.getString("mouza", "") ?: "") }
    var khatianNo by remember { mutableStateOf(prefs.getString("khatian", "") ?: "") }
    val plots = remember {
        mutableStateListOf<SurveyPlotEntry>().apply {
            val raw = prefs.getString("plots_json", null)
            if (raw != null) {
                runCatching {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(SurveyPlotEntry(o.optString("id"), o.optString("dagNo"), o.optString("landType"), o.optDouble("decimalArea", 0.0), o.optString("status"), o.optString("note")))
                    }
                }
            } else {
                add(SurveyPlotEntry(dagNo = "১০১", landType = "ভিটা", decimalArea = 14.5, status = "সম্পন্ন"))
                add(SurveyPlotEntry(dagNo = "১০২", landType = "নাল", decimalArea = 28.0, status = "চলমান"))
            }
        }
    }
    fun persist() {
        val arr = JSONArray()
        plots.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id); put("dagNo", p.dagNo); put("landType", p.landType)
                put("decimalArea", p.decimalArea); put("status", p.status); put("note", p.note)
            })
        }
        prefs.edit().putString("client", clientName).putString("mouza", mouzaName).putString("khatian", khatianNo).putString("plots_json", arr.toString()).apply()
    }

    var showAdd by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val totalDec = plots.sumOf { it.decimalArea }
    val totalSqFt = totalDec * 435.6
    val doneCount = plots.count { it.status == "সম্পন্ন" }

    Scaffold(
        containerColor = SoftCanvasTint,
        snackbarHost = { SnackbarHost(snack) },
        topBar = { SurveyToolTopBar(tool, onBack, { showHistory = true }, {
            persist()
            history = repo.saveEntry(SavedSurveyCalc(toolId = tool.id, title = clientName.ifBlank { "জরিপ প্রকল্প" }, mouza = mouzaName, dagOrKhatian = khatianNo, totalSqFeet = totalSqFt, summaryText = "${plots.size} দাগ • ${SurveyMathEngine.formatNum(totalDec, 2)} শতক"))
            scope.launch { snack.showSnackbar("প্রকল্প সংরক্ষিত হয়েছে") }
        }) },
        bottomBar = {
            SurveyActionBottomBar(
                enabled = plots.isNotEmpty(),
                isExporting = isExporting,
                onSave = {
                    persist()
                    scope.launch { snack.showSnackbar("জরিপ তথ্য সংরক্ষিত হয়েছে") }
                },
                onExportPdf = {
                    scope.launch {
                        isExporting = true
                        persist()
                        pdfResult = runCatching {
                            SurveyPdfExporter.exportReport(
                                context,
                                SurveyPdfReportPayload(
                                    tool = tool,
                                    title = clientName.ifBlank { "ল্যান্ড সার্ভে প্রকল্প রিপোর্ট" },
                                    mouza = mouzaName,
                                    dagOrKhatian = khatianNo,
                                    totalSqFeet = totalSqFt,
                                    inputSummaryLines = listOf(
                                        "মোট দাগ" to SurveyMathEngine.bnNum(plots.size),
                                        "সম্পন্ন দাগ" to SurveyMathEngine.bnNum(doneCount),
                                        "মোট জমি" to "${SurveyMathEngine.formatNum(totalDec, 2)} শতক",
                                    ),
                                    tableHeaders = listOf("দাগ নং", "শ্রেণি", "শতক", "অবস্থা"),
                                    tableRows = plots.map { listOf(it.dagNo, it.landType, SurveyMathEngine.formatNum(it.decimalArea, 2), it.status) },
                                ),
                            )
                        }.onFailure { snack.showSnackbar("PDF তৈরিতে সমস্যা হয়েছে") }.getOrNull()
                        isExporting = false
                    }
                },
            )
        },
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = PureWhite, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("প্রকল্পের তথ্য", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SurveyNavy)
                    OutlinedTextField(clientName, { clientName = it; persist() }, label = { Text("মালিক / ক্লায়েন্টের নাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(mouzaName, { mouzaName = it; persist() }, label = { Text("মৌজা") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(khatianNo, { khatianNo = it; persist() }, label = { Text("খতিয়ান নং") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile("মোট দাগ", SurveyMathEngine.bnNum(plots.size), SurveyNavy, Modifier.weight(1f))
                StatTile("সম্পন্ন", SurveyMathEngine.bnNum(doneCount), MapGreen, Modifier.weight(1f))
                StatTile("মোট শতক", SurveyMathEngine.formatNum(totalDec, 2), MapBlue, Modifier.weight(1f))
            }

            plots.forEachIndexed { idx, p ->
                Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("দাগ ${p.dagNo}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = SurveyNavy)
                                Surface(color = if (p.status == "সম্পন্ন") MapGreenSoftBg else MapOrangeSoftBg, shape = RoundedCornerShape(50)) {
                                    Text(p.status, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (p.status == "সম্পন্ন") MapGreen else MapOrange, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                            }
                            Text("${p.landType}  •  ${SurveyMathEngine.formatNum(p.decimalArea, 2)} শতক (${SurveyMathEngine.formatNum(p.decimalArea * 435.6 / 720.0, 2)} কাঠা)", fontSize = 12.sp, color = MutedText)
                            if (p.note.isNotBlank()) Text(p.note, fontSize = 11.5.sp, color = BodyInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { plots.removeAt(idx); persist() }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed)
                        }
                    }
                }
            }

            AddRowOutlineButton("নতুন দাগ যোগ করুন") { showAdd = true }
        }
    }

    if (showAdd) {
        var dag by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("নাল") }
        var dec by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("চলমান") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("নতুন জরিপ দাগ যোগ", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(dag, { dag = it }, label = { Text("দাগ নম্বর") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(type, { type = it }, label = { Text("জমির শ্রেণি (ভিটা/নাল/পুকুর)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(dec, { dec = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("পরিমাণ (শতক)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("চলমান", "সম্পন্ন", "আপত্তি").forEach { st ->
                            SegmentChip(st, status == st, Modifier.weight(1f)) { status = st }
                        }
                    }
                    OutlinedTextField(note, { note = it }, label = { Text("মন্তব্য (ঐচ্ছিক)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (dag.isNotBlank()) {
                        plots.add(SurveyPlotEntry(dagNo = dag.trim(), landType = type.trim().ifBlank { "সাধারণ" }, decimalArea = dec.toDoubleOrNull() ?: 0.0, status = status, note = note.trim()))
                        persist()
                    }
                    showAdd = false
                }) { Text("যোগ করুন", color = MapGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("বাতিল") } },
        )
    }
    if (showHistory) SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
    pdfResult?.let { res -> ExportPdfSuccessDialog(res, { pdfResult = null }, { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") }, { AutoDagExportHelper.sharePdf(context, res.shareUri, null) }) }
}

// 3. CS-BS TRACKER
private data class CsBsRecord(
    val id: String = UUID.randomUUID().toString(),
    val mouza: String,
    val owner: String,
    val csDag: String,
    val saDag: String,
    val rsDag: String,
    val bsDag: String,
    val areaDecimal: Double,
    val status: String,
)

@Composable
internal fun CsBsTrackerScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val prefs = remember { context.getSharedPreferences("cs_bs_tracker_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    val records = remember {
        mutableStateListOf<CsBsRecord>().apply {
            val raw = prefs.getString("records_json", null)
            if (raw != null) {
                runCatching {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(CsBsRecord(o.optString("id"), o.optString("mouza"), o.optString("owner"), o.optString("cs"), o.optString("sa"), o.optString("rs"), o.optString("bs"), o.optDouble("dec", 0.0), o.optString("status")))
                    }
                }
            } else {
                add(CsBsRecord(mouza = "রামপুর", owner = "মোঃ করিম উল্লাহ", csDag = "২৫", saDag = "৪১", rsDag = "১১৪", bsDag = "২০৮", areaDecimal = 18.5, status = "মিল আছে"))
            }
        }
    }
    fun persist() {
        val arr = JSONArray()
        records.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id); put("mouza", r.mouza); put("owner", r.owner)
                put("cs", r.csDag); put("sa", r.saDag); put("rs", r.rsDag); put("bs", r.bsDag)
                put("dec", r.areaDecimal); put("status", r.status)
            })
        }
        prefs.edit().putString("records_json", arr.toString()).apply()
    }

    var query by remember { mutableStateOf("") }
    var filterStatus by remember { mutableStateOf("সব") }
    var showAdd by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val filtered = records.filter { r ->
        val matchesStatus = filterStatus == "সব" || r.status == filterStatus
        val q = query.trim().lowercase()
        val matchesQ = q.isEmpty() || r.mouza.lowercase().contains(q) || r.owner.lowercase().contains(q) ||
            r.csDag.lowercase().contains(q) || r.saDag.lowercase().contains(q) || r.rsDag.lowercase().contains(q) || r.bsDag.lowercase().contains(q)
        matchesStatus && matchesQ
    }
    val totalDec = filtered.sumOf { it.areaDecimal }

    Scaffold(
        containerColor = SoftCanvasTint,
        snackbarHost = { SnackbarHost(snack) },
        topBar = { SurveyToolTopBar(tool, onBack, { showHistory = true }, {
            persist()
            history = repo.saveEntry(SavedSurveyCalc(toolId = tool.id, title = "CS-BS ট্র্যাকার (${records.size} দাগ)", totalSqFeet = totalDec * 435.6, summaryText = "${SurveyMathEngine.bnNum(records.size)}টি রেকর্ড সংরক্ষিত"))
            scope.launch { snack.showSnackbar("সংরক্ষিত হয়েছে") }
        }) },
        bottomBar = {
            SurveyActionBottomBar(
                enabled = filtered.isNotEmpty(),
                isExporting = isExporting,
                onSave = { persist(); scope.launch { snack.showSnackbar("রেকর্ড সংরক্ষিত হয়েছে") } },
                onExportPdf = {
                    scope.launch {
                        isExporting = true
                        pdfResult = runCatching {
                            SurveyPdfExporter.exportReport(
                                context,
                                SurveyPdfReportPayload(
                                    tool = tool,
                                    title = "CS - SA - RS - BS দাগ ট্র্যাকিং রিপোর্ট",
                                    totalSqFeet = totalDec * 435.6,
                                    inputSummaryLines = listOf("মোট রেকর্ড" to SurveyMathEngine.bnNum(filtered.size), "মোট জমি" to "${SurveyMathEngine.formatNum(totalDec, 2)} শতক"),
                                    tableHeaders = listOf("CS→SA→RS→BS", "মৌজা/মালিক", "শতক", "অবস্থা"),
                                    tableRows = filtered.map { r -> listOf("${r.csDag}→${r.saDag}→${r.rsDag}→${r.bsDag}", "${r.mouza}/${r.owner}", SurveyMathEngine.formatNum(r.areaDecimal, 2), r.status) },
                                ),
                            )
                        }.onFailure { snack.showSnackbar("PDF তৈরিতে সমস্যা হয়েছে") }.getOrNull()
                        isExporting = false
                    }
                },
            )
        },
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = MutedText) },
                placeholder = { Text("দাগ, মৌজা বা মালিকের নাম খুঁজুন...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("সব", "মিল আছে", "অমিল", "বিচারাধীন", "সংশোধন দরকার").forEach { st ->
                    SegmentChip(st, filterStatus == st, Modifier.width(108.dp)) { filterStatus = st }
                }
            }

            AddRowOutlineButton("নতুন CS-BS দাগ রেকর্ড যোগ করুন") { showAdd = true }

            if (filtered.isEmpty()) {
                Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("কোনো রেকর্ড পাওয়া যায়নি।", color = MutedText, fontSize = 13.sp, modifier = Modifier.padding(18.dp))
                }
            } else {
                filtered.forEach { r ->
                    Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("${r.mouza}  •  ${r.owner}", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Surface(
                                    color = if (r.status == "মিল আছে") MapGreenSoftBg else MapOrangeSoftBg,
                                    shape = RoundedCornerShape(50),
                                ) {
                                    Text(r.status, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (r.status == "মিল আছে") MapGreen else MapOrange, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                DagBadge("CS", r.csDag, Modifier.weight(1f))
                                DagBadge("SA", r.saDag, Modifier.weight(1f))
                                DagBadge("RS", r.rsDag, Modifier.weight(1f))
                                DagBadge("BS", r.bsDag, Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("পরিমাণ: ${SurveyMathEngine.formatNum(r.areaDecimal, 2)} শতক", fontSize = 12.sp, color = MapGreen, fontWeight = FontWeight.Bold)
                                IconButton(onClick = { records.removeAll { it.id == r.id }; persist() }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var mouza by remember { mutableStateOf("") }
        var owner by remember { mutableStateOf("") }
        var cs by remember { mutableStateOf("") }
        var sa by remember { mutableStateOf("") }
        var rs by remember { mutableStateOf("") }
        var bs by remember { mutableStateOf("") }
        var dec by remember { mutableStateOf("") }
        var status by remember { mutableStateOf("মিল আছে") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("নতুন CS-BS রেকর্ড", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(mouza, { mouza = it }, label = { Text("মৌজা") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(owner, { owner = it }, label = { Text("মালিকের নাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(cs, { cs = it }, label = { Text("CS দাগ") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(sa, { sa = it }, label = { Text("SA দাগ") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(rs, { rs = it }, label = { Text("RS দাগ") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(bs, { bs = it }, label = { Text("BS দাগ") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(dec, { dec = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("জমির পরিমাণ (শতক)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("মিল আছে", "অমিল", "বিচারাধীন").forEach { st -> SegmentChip(st, status == st, Modifier.weight(1f)) { status = st } }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    records.add(0, CsBsRecord(mouza = mouza.trim().ifBlank { "অজানা" }, owner = owner.trim().ifBlank { "মালিক" }, csDag = cs.trim().ifBlank { "-" }, saDag = sa.trim().ifBlank { "-" }, rsDag = rs.trim().ifBlank { "-" }, bsDag = bs.trim().ifBlank { "-" }, areaDecimal = dec.toDoubleOrNull() ?: 0.0, status = status))
                    persist()
                    showAdd = false
                }) { Text("সংরক্ষণ", color = MapGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("বাতিল") } },
        )
    }
    if (showHistory) SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
    pdfResult?.let { res -> ExportPdfSuccessDialog(res, { pdfResult = null }, { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") }, { AutoDagExportHelper.sharePdf(context, res.shareUri, null) }) }
}

@Composable
private fun StatTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(color = SoftCanvasTint, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 11.sp, color = MutedText)
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DagBadge(stage: String, value: String, modifier: Modifier = Modifier) {
    Surface(color = SoftCanvasTint, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = modifier) {
        Column(modifier = Modifier.padding(vertical = 5.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stage, fontSize = 10.sp, color = MutedText, fontWeight = FontWeight.SemiBold)
            Text(value, fontSize = 12.5.sp, color = SurveyNavy, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}
