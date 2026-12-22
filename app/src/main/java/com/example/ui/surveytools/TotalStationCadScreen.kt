package com.example.ui.surveytools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.HybridPdfExportResult
import com.example.ui.autodag.AutoDagExportHelper
import com.example.ui.components.ExportPdfSuccessDialog
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private data class TsPoint(
    val id: String,
    val easting: Double,
    val northing: Double,
    val elevation: Double = 0.0,
    val desc: String = "",
)

private fun parseCsvCoordinates(raw: String): List<TsPoint> = buildList {
    raw.lines().forEachIndexed { idx, line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEachIndexed
        val parts = trimmed.split(",", ";", "\t", " ").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 3) return@forEachIndexed
        val e = parts[1].toDoubleOrNull() ?: return@forEachIndexed
        val n = parts[2].toDoubleOrNull() ?: return@forEachIndexed
        val z = parts.getOrNull(3)?.toDoubleOrNull() ?: 0.0
        val desc = parts.drop(4).joinToString(" ")
        add(TsPoint(parts[0].ifBlank { "P${idx + 1}" }, e, n, z, desc))
    }
}

/**
 * Total Station Coordinate Importer & Interactive 2D Auto-CAD Viewer/Editor.
 * Supports CSV (Pt, E, N, Z, Desc) paste import, manual point entry, pan/zoom CAD canvas,
 * auto-polygon area & perimeter computation, local save, and A4 PDF CAD drawing export.
 */
@Composable
internal fun TotalStationCadScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    val points = remember {
        mutableStateListOf(
            TsPoint("P1", 100.0, 100.0, 10.2, "উত্তর-পশ্চিম"),
            TsPoint("P2", 160.0, 102.0, 10.4, "উত্তর-পূর্ব"),
            TsPoint("P3", 158.0, 145.0, 10.1, "দক্ষিণ-পূর্ব"),
            TsPoint("P4", 101.0, 142.0, 10.0, "দক্ষিণ-পশ্চিম"),
        )
    }
    var closePolygon by remember { mutableStateOf(true) }
    var unitIsMeter by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    var showImportDialog by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val unitMult = if (unitIsMeter) 10.7639104 else 1.0
    val lenFactor = if (unitIsMeter) 3.280839895 else 1.0
    val areaSqFt = remember(points.toList(), closePolygon, unitIsMeter) {
        if (points.size < 3 || !closePolygon) 0.0
        else {
            var s = 0.0
            for (i in points.indices) {
                val a = points[i]
                val b = points[(i + 1) % points.size]
                s += (a.easting * b.northing - b.easting * a.northing)
            }
            abs(s) * 0.5 * unitMult
        }
    }
    val perimeterFt = remember(points.toList(), closePolygon, unitIsMeter) {
        if (points.size < 2) 0.0
        else {
            var p = 0.0
            val count = if (closePolygon) points.size else points.size - 1
            for (i in 0 until count) {
                val a = points[i]
                val b = points[(i + 1) % points.size]
                p += hypot(b.easting - a.easting, b.northing - a.northing)
            }
            p * lenFactor
        }
    }

    Scaffold(
        containerColor = SoftCanvasTint,
        snackbarHost = { SnackbarHost(snack) },
        topBar = { SurveyToolTopBar(tool, onBack, { showHistory = true }, { showSaveDialog = true }) },
        bottomBar = {
            SurveyActionBottomBar(
                enabled = points.size >= 2,
                isExporting = isExporting,
                onSave = { showSaveDialog = true },
                onExportPdf = {
                    scope.launch {
                        isExporting = true
                        val snap = points.toList()
                        val minE = snap.minOf { it.easting }
                        val minN = snap.minOf { it.northing }
                        val normPts = snap.map { (it.easting - minE).toFloat() to -(it.northing - minN).toFloat() }
                        val edgeLabels = snap.indices.map { i ->
                            val a = snap[i]; val b = snap[(i + 1) % snap.size]
                            "${SurveyMathEngine.formatNum(hypot(b.easting - a.easting, b.northing - a.northing), 1)}${if (unitIsMeter) "m" else "'"}"
                        }
                        pdfResult = runCatching {
                            SurveyPdfExporter.exportReport(
                                context,
                                SurveyPdfReportPayload(
                                    tool = tool,
                                    title = "টোটাল স্টেশন ও অটো CAD রিপোর্ট",
                                    totalSqFeet = areaSqFt,
                                    inputSummaryLines = listOf(
                                        "মোট পয়েন্ট" to SurveyMathEngine.bnNum(snap.size),
                                        "একক" to if (unitIsMeter) "মিটার" else "ফুট",
                                        "পরিসীমা" to "${SurveyMathEngine.formatNum(perimeterFt, 2)} ফুট",
                                        "ক্ষেত্রফল" to SurveyMathEngine.formatArea(areaSqFt, SurveyAreaUnit.DECIMAL),
                                    ),
                                    tableHeaders = listOf("Pt", "Easting (E)", "Northing (N)", "Elev (Z)"),
                                    tableRows = snap.map { p ->
                                        listOf(p.id, SurveyMathEngine.formatNum(p.easting, 2), SurveyMathEngine.formatNum(p.northing, 2), SurveyMathEngine.formatNum(p.elevation, 2))
                                    },
                                    drawDiagram = { c, r -> SurveyPdfExporter.drawPolygonOnPdf(c, r, normPts, edgeLabels) },
                                    note = "টোটাল স্টেশন কো-অর্ডিনেট (E, N, Z) থেকে স্বয়ংক্রিয়ভাবে প্রস্তুতকৃত CAD নকশা।",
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
            // Interactive dark blueprint CAD Canvas
            Surface(color = Color(0xFF0A192F), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, SurveyNavy), modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.fillMaxWidth().height(290.dp)) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, z, _ ->
                                    zoom = (zoom * z).coerceIn(0.6f, 6f)
                                    panX += pan.x
                                    panY += pan.y
                                }
                            },
                    ) {
                        // Subtle blueprint grid
                        val step = 36f
                        var gx = 0f
                        while (gx < size.width) {
                            drawLine(Color(0xFF1E3A5F).copy(alpha = 0.45f), Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                            gx += step
                        }
                        var gy = 0f
                        while (gy < size.height) {
                            drawLine(Color(0xFF1E3A5F).copy(alpha = 0.45f), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                            gy += step
                        }

                        if (points.isNotEmpty()) {
                            val minE = points.minOf { it.easting }; val maxE = points.maxOf { it.easting }
                            val minN = points.minOf { it.northing }; val maxN = points.maxOf { it.northing }
                            val spanE = (maxE - minE).coerceAtLeast(1.0)
                            val spanN = (maxN - minN).coerceAtLeast(1.0)
                            val baseScale = minOf((size.width - 96f) / spanE, (size.height - 96f) / spanN).toFloat() * zoom
                            val cx = size.width * 0.5f + panX
                            val cy = size.height * 0.5f + panY
                            val midE = (minE + maxE) * 0.5
                            val midN = (minN + maxN) * 0.5

                            fun toPx(p: TsPoint) = Offset(
                                cx + ((p.easting - midE) * baseScale).toFloat(),
                                cy - ((p.northing - midN) * baseScale).toFloat(),
                            )

                            val screenPts = points.map(::toPx)
                            if (screenPts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(screenPts[0].x, screenPts[0].y)
                                    for (i in 1 until screenPts.size) lineTo(screenPts[i].x, screenPts[i].y)
                                    if (closePolygon && screenPts.size >= 3) close()
                                }
                                if (closePolygon && screenPts.size >= 3) drawPath(path, Color(0xFF00E676).copy(alpha = 0.16f))
                                drawPath(path, Color(0xFF00E676), style = Stroke(width = 3.2f))
                            }

                            val txtPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.WHITE
                                textSize = 24f
                                isFakeBoldText = true
                            }
                            val edgePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.parseColor("#64B5F6")
                                textSize = 20f
                                textAlign = android.graphics.Paint.Align.CENTER
                            }
                            screenPts.forEachIndexed { idx, sp ->
                                val nextIdx = (idx + 1) % screenPts.size
                                if (idx < screenPts.size - 1 || (closePolygon && screenPts.size >= 3)) {
                                    val np = screenPts[nextIdx]
                                    val d = hypot(points[nextIdx].easting - points[idx].easting, points[nextIdx].northing - points[idx].northing)
                                    drawContext.canvas.nativeCanvas.drawText(
                                        SurveyMathEngine.formatNum(d, 1),
                                        (sp.x + np.x) * 0.5f,
                                        (sp.y + np.y) * 0.5f - 8f,
                                        edgePaint,
                                    )
                                }
                                drawCircle(Color(0xFFFBBF24), 7.5f, sp)
                                drawCircle(Color(0xFF0A192F), 3f, sp)
                                drawContext.canvas.nativeCanvas.drawText(points[idx].id, sp.x + 10f, sp.y - 8f, txtPaint)
                            }
                        }
                    }

                    // Top bar overlay inside CAD view
                    Row(modifier = Modifier.align(Alignment.TopStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(color = Color(0xFF102A43).copy(alpha = 0.9f), shape = RoundedCornerShape(8.dp)) {
                            Text("জুম ${SurveyMathEngine.formatNum(zoom * 100.0, 0)}% • ${SurveyMathEngine.bnNum(points.size)} Pt", color = Color(0xFF64FFDA), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                    Surface(color = Color(0xFF102A43).copy(alpha = 0.9f), shape = RoundedCornerShape(10.dp), modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        IconButton(onClick = { zoom = 1f; panX = 0f; panY = 0f }) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = "রিসেট ভিউ", tint = PureWhite)
                        }
                    }
                }
            }

            // Metrics summary
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MapGreenBorder), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("মোট ক্ষেত্রফল", fontSize = 11.5.sp, color = MutedText)
                        Text(SurveyMathEngine.formatArea(areaSqFt, SurveyAreaUnit.DECIMAL), fontWeight = FontWeight.Bold, fontSize = 16.5.sp, color = MapGreen)
                    }
                }
                Surface(color = MapBlueSoftBg, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.35f)), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("পরিসীমা", fontSize = 11.5.sp, color = MutedText)
                        Text("${SurveyMathEngine.formatNum(perimeterFt, 1)} ফুট", fontWeight = FontWeight.Bold, fontSize = 16.5.sp, color = MapBlue)
                    }
                }
            }

            // Controls bar
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SegmentChip("ফুট (ft)", !unitIsMeter, Modifier.weight(1f)) { unitIsMeter = false }
                SegmentChip("মিটার (m)", unitIsMeter, Modifier.weight(1f)) { unitIsMeter = true }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = MapBlueSoftBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.4f)), modifier = Modifier.weight(1f)) {
                    TextButton(onClick = { showImportDialog = true }) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, tint = MapBlue, modifier = Modifier.size(18.dp))
                        Text(" CSV ইমপোর্ট", color = MapBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MapGreenBorder), modifier = Modifier.weight(1f)) {
                    TextButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = MapGreen, modifier = Modifier.size(18.dp))
                        Text(" পয়েন্ট যোগ", color = MapGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
            Surface(color = PureWhite, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("পলিগন অটো ক্লোজ (ক্ষেত্রফল হিসাব)", fontSize = 13.sp, color = SurveyNavy, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Switch(checked = closePolygon, onCheckedChange = { closePolygon = it }, colors = SwitchDefaults.colors(checkedTrackColor = MapGreen))
                }
            }

            // Coordinate table
            Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("কো-অর্ডিনেট তালিকা (Pt, E, N, Z)", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                    points.forEachIndexed { idx, p ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.id, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = SurveyNavy, modifier = Modifier.weight(0.7f))
                            Text("E:${SurveyMathEngine.formatNum(p.easting, 1)}  N:${SurveyMathEngine.formatNum(p.northing, 1)}  Z:${SurveyMathEngine.formatNum(p.elevation, 1)}", fontSize = 12.sp, color = MutedText, modifier = Modifier.weight(2.2f))
                            IconButton(onClick = { points.removeAt(idx) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "মুছুন", tint = MapRed, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var csv by remember { mutableStateOf("P1,100,100,10.2,Corner\nP2,180,100,10.5,Road\nP3,178,150,10.1,Wall\nP4,98,148,9.9,Tree") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("CSV কো-অর্ডিনেট ইমপোর্ট", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ফরম্যাট: Pt, Easting, Northing, Elevation, Desc", fontSize = 11.5.sp, color = MutedText)
                    OutlinedTextField(csv, { csv = it }, minLines = 5, maxLines = 10, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = parseCsvCoordinates(csv)
                    if (parsed.size >= 2) {
                        points.clear(); points.addAll(parsed)
                        zoom = 1f; panX = 0f; panY = 0f
                        scope.launch { snack.showSnackbar("${SurveyMathEngine.bnNum(parsed.size)}টি পয়েন্ট ইমপোর্ট হয়েছে") }
                    } else {
                        scope.launch { snack.showSnackbar("সঠিক ফরম্যাটে অন্তত ২টি পয়েন্ট দিন") }
                    }
                    showImportDialog = false
                }) { Text("ইমপোর্ট", color = MapGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("বাতিল") } },
        )
    }
    if (showAddDialog) {
        var pid by remember { mutableStateOf("P${points.size + 1}") }
        var eTxt by remember { mutableStateOf("") }
        var nTxt by remember { mutableStateOf("") }
        var zTxt by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("নতুন কো-অর্ডিনেট পয়েন্ট", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(pid, { pid = it }, label = { Text("পয়েন্ট আইডি") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(eTxt, { eTxt = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, label = { Text("Easting (E)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(nTxt, { nTxt = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, label = { Text("Northing (N)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(zTxt, { zTxt = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, label = { Text("Elevation (Z)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val e = eTxt.toDoubleOrNull(); val n = nTxt.toDoubleOrNull()
                    if (e != null && n != null) points.add(TsPoint(pid.trim().ifBlank { "P${points.size + 1}" }, e, n, zTxt.toDoubleOrNull() ?: 0.0))
                    showAddDialog = false
                }) { Text("যোগ করুন", color = MapGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("বাতিল") } },
        )
    }
    if (showSaveDialog) {
        SurveySaveDialog("টোটাল স্টেশন CAD", { t, m, d ->
            history = repo.saveEntry(SavedSurveyCalc(toolId = tool.id, title = t, mouza = m, dagOrKhatian = d, totalSqFeet = areaSqFt, summaryText = "${points.size} Pt • ${SurveyMathEngine.formatArea(areaSqFt, SurveyAreaUnit.DECIMAL)}"))
            showSaveDialog = false
            scope.launch { snack.showSnackbar("সংরক্ষিত হয়েছে") }
        }) { showSaveDialog = false }
    }
    if (showHistory) SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
    pdfResult?.let { res -> ExportPdfSuccessDialog(res, { pdfResult = null }, { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") }, { AutoDagExportHelper.sharePdf(context, res.shareUri, null) }) }
}
