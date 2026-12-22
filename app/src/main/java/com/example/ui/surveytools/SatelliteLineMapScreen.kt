package com.example.ui.surveytools

import android.graphics.Color as AColor
import android.graphics.Paint as APaint
import android.graphics.Path as APath
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.HybridPdfExportResult
import com.example.ui.autodag.AutoDagExportHelper
import com.example.ui.components.ExportPdfSuccessDialog
import com.example.ui.mapnoksha.OsmTileSources
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapOrange
import com.example.ui.theme.MapRed
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private data class BoundaryStats(
    val perimeterFt: Double,
    val areaSqFt: Double,
    val segments: List<Pair<Double, Double>>, // (lengthFt, bearingDeg)
)

private fun computeGeoStats(points: List<GeoPoint>): BoundaryStats {
    if (points.size < 2) return BoundaryStats(0.0, 0.0, emptyList())
    val segs = mutableListOf<Pair<Double, Double>>()
    var perimM = 0.0
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        if (points.size == 2 && i == 1) break
        val distM = a.distanceToAsDouble(b)
        perimM += distM
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val brg = ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0)
        segs += (distM * 3.280839895) to brg
    }
    var areaSqM = 0.0
    if (points.size >= 3) {
        val refLat = points.map { it.latitude }.average()
        val refLon = points.map { it.longitude }.average()
        val mPerDegLat = 111320.0
        val mPerDegLon = 111320.0 * cos(Math.toRadians(refLat))
        val xy = points.map { (it.longitude - refLon) * mPerDegLon to (it.latitude - refLat) * mPerDegLat }
        var sum = 0.0
        for (i in xy.indices) {
            val (x1, y1) = xy[i]
            val (x2, y2) = xy[(i + 1) % xy.size]
            sum += (x1 * y2 - x2 * y1)
        }
        areaSqM = abs(sum) * 0.5
    }
    return BoundaryStats(perimM * 3.280839895, areaSqM * 10.7639104, segs)
}

/**
 * Interactive satellite boundary-line map using keyless Esri World Imagery / OSM tiles via osmdroid.
 * Tap map to drop boundary pins, inspect segment lengths & bearings, save & export A4 PDF diagram.
 */
@Composable
internal fun SatelliteLineMapScreen(
    tool: SurveyToolId,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val repo = remember { SurveyToolsRepository(context) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    val points = remember { mutableStateListOf<GeoPoint>() }
    var useSatellite by remember { mutableStateOf(true) }
    var latText by remember { mutableStateOf("") }
    var lonText by remember { mutableStateOf("") }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(repo.loadHistory(tool.id)) }
    var isExporting by remember { mutableStateOf(false) }
    var pdfResult by remember { mutableStateOf<HybridPdfExportResult?>(null) }

    val stats = remember(points.toList()) { computeGeoStats(points.toList()) }

    remember { OsmTileSources.ensureConfigured(context); true }

    val mapView = remember {
        MapView(context).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            setTileSource(OsmTileSources.ESRI_WORLD_IMAGERY)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(23.8103, 90.4125)) // Dhaka center default
        }
    }

    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose { mapView.onPause() }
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
                        val snapshotPts = points.toList()
                        val minLat = snapshotPts.minOf { it.latitude }
                        val minLon = snapshotPts.minOf { it.longitude }
                        val normPts = snapshotPts.map { (it.longitude - minLon).toFloat() to -(it.latitude - minLat).toFloat() }
                        val edgeLbls = stats.segments.map { "${SurveyMathEngine.formatNum(it.first, 1)}'" }
                        pdfResult = runCatching {
                            SurveyPdfExporter.exportReport(
                                context,
                                SurveyPdfReportPayload(
                                    tool = tool,
                                    title = "স্যাটেলাইট লাইন ম্যাপ রিপোর্ট",
                                    totalSqFeet = stats.areaSqFt,
                                    inputSummaryLines = listOf(
                                        "মোট পয়েন্ট" to SurveyMathEngine.bnNum(snapshotPts.size),
                                        "মোট পরিসীমা" to "${SurveyMathEngine.formatNum(stats.perimeterFt, 1)} ফুট",
                                        "আনুমানিক ক্ষেত্রফল" to SurveyMathEngine.formatArea(stats.areaSqFt, SurveyAreaUnit.DECIMAL),
                                    ),
                                    tableHeaders = listOf("রেখাংশ", "দৈর্ঘ্য (ফুট)", "বিয়ারিং (°)", "স্থানাঙ্ক"),
                                    tableRows = stats.segments.mapIndexed { idx, (len, brg) ->
                                        val p = snapshotPts[idx]
                                        listOf(
                                            "P${idx + 1}→P${(idx + 1) % snapshotPts.size + 1}",
                                            SurveyMathEngine.formatNum(len, 1),
                                            "${SurveyMathEngine.formatNum(brg, 1)}°",
                                            "${String.format(java.util.Locale.US, "%.5f", p.latitude)}, ${String.format(java.util.Locale.US, "%.5f", p.longitude)}",
                                        )
                                    },
                                    drawDiagram = { c, r ->
                                        SurveyPdfExporter.drawPolygonOnPdf(c, r, normPts, edgeLbls)
                                    },
                                    note = "স্যাটেলাইট ইমেজরি রেফারেন্সে প্রস্তুতকৃত। চূড়ান্ত সীমানা নির্ধারণে ফিজিক্যাল সার্ভে যাচাই করুন।",
                                ),
                            )
                        }.onFailure { snack.showSnackbar("PDF তৈরিতে সমস্যা হয়েছে") }.getOrNull()
                        isExporting = false
                    }
                },
            )
        },
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad)) {
            // Live interactive map panel
            Box(modifier = Modifier.fillMaxWidth().height(340.dp).background(SubtleBorder)) {
                AndroidView(
                    factory = { mapView },
                    update = { mv ->
                        val desiredSource = if (useSatellite) OsmTileSources.ESRI_WORLD_IMAGERY else TileSourceFactory.MAPNIK
                        if (mv.tileProvider.tileSource.name() != desiredSource.name()) {
                            mv.setTileSource(desiredSource)
                        }
                        mv.overlays.clear()
                        mv.overlays.add(
                            MapEventsOverlay(object : MapEventsReceiver {
                                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                                    if (p != null) points.add(p)
                                    return true
                                }
                                override fun longPressHelper(p: GeoPoint?): Boolean = false
                            }),
                        )
                        if (points.size >= 3) {
                            mv.overlays.add(
                                Polygon(mv).apply {
                                    setPoints(points.toList())
                                    fillPaint.color = AColor.argb(55, 0, 143, 99)
                                    outlinePaint.color = AColor.parseColor("#008F63")
                                    outlinePaint.strokeWidth = 5f
                                },
                            )
                        } else if (points.size >= 2) {
                            mv.overlays.add(
                                Polyline(mv).apply {
                                    setPoints(points.toList())
                                    outlinePaint.color = AColor.parseColor("#EF6C00")
                                    outlinePaint.strokeWidth = 5f
                                },
                            )
                        }
                        points.forEachIndexed { i, gp ->
                            mv.overlays.add(
                                Marker(mv).apply {
                                    position = gp
                                    title = "P${i + 1}"
                                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                                },
                            )
                        }
                        mv.invalidate()
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // Top-left hint chip
                Surface(
                    color = SurveyNavy.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                ) {
                    Text(
                        "ম্যাপে ট্যাপ করে সীমানা পয়েন্ট যোগ করুন (${SurveyMathEngine.bnNum(points.size)})",
                        color = PureWhite,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                // Floating map controls on right
                Column(
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(color = PureWhite, shape = RoundedCornerShape(12.dp), shadowElevation = 3.dp) {
                        IconButton(onClick = { useSatellite = !useSatellite }) {
                            Icon(Icons.Filled.Layers, contentDescription = "লেয়ার বদলান", tint = if (useSatellite) MapGreen else MapBlue)
                        }
                    }
                    Surface(color = PureWhite, shape = RoundedCornerShape(12.dp), shadowElevation = 3.dp) {
                        IconButton(onClick = { if (points.isNotEmpty()) points.removeAt(points.lastIndex) }, enabled = points.isNotEmpty()) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "আনডু", tint = SurveyNavy)
                        }
                    }
                    Surface(color = PureWhite, shape = RoundedCornerShape(12.dp), shadowElevation = 3.dp) {
                        IconButton(onClick = { points.clear() }, enabled = points.isNotEmpty()) {
                            Icon(Icons.Filled.ClearAll, contentDescription = "মুছে ফেলুন", tint = MapRed)
                        }
                    }
                }
            }

            // Summary & manual coordinate list
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Surface(color = MapGreenSoftBg, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MapGreenBorder), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("মোট ক্ষেত্রফল", fontSize = 11.5.sp, color = MutedText)
                            Text(SurveyMathEngine.formatArea(stats.areaSqFt, SurveyAreaUnit.DECIMAL), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MapGreen)
                        }
                    }
                    Surface(color = MapBlueSoftBg, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.35f)), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("পরিসীমা", fontSize = 11.5.sp, color = MutedText)
                            Text("${SurveyMathEngine.formatNum(stats.perimeterFt, 1)} ফুট", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MapBlue)
                        }
                    }
                }

                // Manual Lat/Lng add row
                Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("ম্যানুয়াল অক্ষাংশ / দ্রাঘিমাংশ যোগ করুন", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = SurveyNavy)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(latText, { latText = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, label = { Text("Lat") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            OutlinedTextField(lonText, { lonText = it.filter { c -> c.isDigit() || c == '.' || c == '-' } }, label = { Text("Lng") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            Surface(
                                color = MapGreen,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.minimumInteractiveComponentSize().height(52.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                    val la = latText.toDoubleOrNull()
                                    val lo = lonText.toDoubleOrNull()
                                    if (la != null && lo != null && la in -90.0..90.0 && lo in -180.0..180.0) {
                                        val gp = GeoPoint(la, lo)
                                        points.add(gp)
                                        mapView.controller.animateTo(gp)
                                        latText = ""; lonText = ""
                                    } else {
                                        scope.launch { snack.showSnackbar("সঠিক অক্ষাংশ ও দ্রাঘিমাংশ দিন") }
                                    }
                                },
                            ) {
                                Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Add, contentDescription = "পয়েন্ট যোগ", tint = PureWhite)
                                }
                            }
                        }
                    }
                }

                if (stats.segments.isNotEmpty()) {
                    Surface(color = PureWhite, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("সীমানা রেখাংশের বিবরণ", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = SurveyNavy)
                            stats.segments.forEachIndexed { i, (len, brg) ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("P${SurveyMathEngine.bnNum(i + 1)} → P${SurveyMathEngine.bnNum((i + 1) % points.size + 1)}", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = SurveyNavy)
                                    Text("${SurveyMathEngine.formatNum(len, 1)} ফুট  •  ${SurveyMathEngine.formatNum(brg, 1)}°", fontSize = 12.5.sp, color = MapGreen, fontWeight = FontWeight.Bold)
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
            defaultTitle = "স্যাটেলাইট সীমানা ম্যাপ",
            onSave = { t, m, d ->
                history = repo.saveEntry(SavedSurveyCalc(toolId = tool.id, title = t, mouza = m, dagOrKhatian = d, totalSqFeet = stats.areaSqFt, summaryText = "${points.size} পয়েন্ট • ${SurveyMathEngine.formatArea(stats.areaSqFt, SurveyAreaUnit.DECIMAL)}"))
                showSaveDialog = false
                scope.launch { snack.showSnackbar("সংরক্ষিত হয়েছে") }
            },
            onDismiss = { showSaveDialog = false },
        )
    }
    if (showHistory) SurveyHistorySheet(tool, history, { id -> history = repo.deleteEntry(id, tool.id) }, { showHistory = false })
    pdfResult?.let { res -> ExportPdfSuccessDialog(res, { pdfResult = null }, { AutoDagExportHelper.sharePdf(context, res.shareUri, "com.whatsapp") }, { AutoDagExportHelper.sharePdf(context, res.shareUri, null) }) }
}
