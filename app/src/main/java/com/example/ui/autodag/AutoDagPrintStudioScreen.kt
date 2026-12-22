package com.example.ui.autodag

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BodyInk
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive A4 CAD Print Studio inspired by professional survey tools:
 * - Two tabs: প্রিন্ট স্টুডিও (কাস্টমাইজ) & ফাইনাল PDF ও প্রিন্ট
 * - Drag/zoom crop preview matching exported PDF output
 * - Toggle North Arrow, Scale Bar, Legend Table, Diagonals, Crop-to-Plots
 * - Edit report title, Mouza, Owner & footnote inline
 */
@Composable
internal fun AutoDagPrintStudioScreen(
    state: AutoDagUiState,
    onUpdatePrintSettings: ((AutoDagPrintSettings) -> AutoDagPrintSettings) -> Unit,
    onUpdateMetadata: (title: String, mouza: String, owner: String) -> Unit,
    onExportPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val ps = state.printSettings
    var showEditMeta by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SoftCanvasTint)
            .navigationBarsPadding(),
    ) {
        // Header
        Surface(color = SurveyNavy, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "বন্ধ করুন", tint = PureWhite)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("প্রিন্ট স্টুডিও", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 16.5.sp)
                    Text(
                        "${state.sessionTitle} • ১:${AutoDagFormatter.formatNumber(state.effectiveRfDenominator)}",
                        color = PureWhite.copy(alpha = 0.8f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = PureWhite.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showEditMeta = true }
                        .padding(end = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, tint = PureWhite, modifier = Modifier.size(15.dp))
                        Text("এডিট", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // 2 Tabs
        TabRow(selectedTabIndex = ps.activeTab, containerColor = PureWhite, contentColor = SurveyNavy) {
            Tab(
                selected = ps.activeTab == 0,
                onClick = { onUpdatePrintSettings { it.copy(activeTab = 0) } },
                text = { Text("প্রিন্ট স্টুডিও (কাস্টমাইজ)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1) },
            )
            Tab(
                selected = ps.activeTab == 1,
                onClick = { onUpdatePrintSettings { it.copy(activeTab = 1) } },
                text = { Text("ফাইনাল PDF ও প্রিন্ট", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1) },
            )
        }

        // Live A4 CAD Sheet Preview
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                color = PureWhite,
                shape = RoundedCornerShape(6.dp),
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1654f / 2339f)
                    .pointerInput(ps.activeTab) {
                        if (ps.activeTab == 0) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                onUpdatePrintSettings { cur ->
                                    val newZ = (cur.cropZoom * zoom).coerceIn(1f, 5f)
                                    val sens = 0.0014f / newZ
                                    cur.copy(
                                        cropZoom = newZ,
                                        cropCenterXNorm = (cur.cropCenterXNorm - pan.x * sens).coerceIn(0.05f, 0.95f),
                                        cropCenterYNorm = (cur.cropCenterYNorm - pan.y * sens).coerceIn(0.05f, 0.95f),
                                    )
                                }
                            }
                        }
                    },
            ) {
                CadSheetPreviewCanvas(state = state)
            }
        }

        // Bottom Controls
        Surface(color = PureWhite, shadowElevation = 8.dp, border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (ps.activeTab == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StudioToggleChip("ক্রপ ফোকাস", Icons.Filled.Crop, ps.cropToPlots) {
                            onUpdatePrintSettings { it.copy(cropToPlots = !it.cropToPlots) }
                        }
                        StudioToggleChip("কর্ণ", Icons.Filled.Tune, ps.showDiagonals) {
                            onUpdatePrintSettings { it.copy(showDiagonals = !it.showDiagonals) }
                        }
                        StudioToggleChip("উত্তর দিক", Icons.Filled.Explore, ps.showNorthArrow) {
                            onUpdatePrintSettings { it.copy(showNorthArrow = !it.showNorthArrow) }
                        }
                        StudioToggleChip("স্কেল বার", Icons.Filled.Straighten, ps.showScaleBar) {
                            onUpdatePrintSettings { it.copy(showScaleBar = !it.showScaleBar) }
                        }
                        StudioToggleChip("তালিকা", Icons.Filled.TableChart, ps.showLegendTable) {
                            onUpdatePrintSettings { it.copy(showLegendTable = !it.showLegendTable) }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("জুম:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
                        Slider(
                            value = ps.cropZoom,
                            onValueChange = { z -> onUpdatePrintSettings { it.copy(cropZoom = z) } },
                            valueRange = 1f..4.5f,
                            colors = SliderDefaults.colors(thumbColor = MapBlue, activeTrackColor = MapBlue),
                            modifier = Modifier.weight(1f),
                        )
                        Text("${AutoDagFormatter.formatPx(ps.cropZoom, 1)}x", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MapBlue)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onExportPdf,
                        colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("উচ্চ রেজুলেশন PDF ও শেয়ার", fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 13.sp, maxLines = 1)
                    }
                    Surface(
                        color = MapBlueSoftBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MapBlue.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onExportCsv),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.TableChart, contentDescription = "CSV শেয়ার", tint = MapBlue, modifier = Modifier.size(18.dp))
                            Text("CSV", color = MapBlue, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }

    if (showEditMeta) {
        var title by remember { mutableStateOf(state.sessionTitle) }
        var mouza by remember { mutableStateOf(state.mouzaName) }
        var owner by remember { mutableStateOf(state.ownerName) }
        var note by remember { mutableStateOf(ps.reportNote) }
        AlertDialog(
            onDismissRequest = { showEditMeta = false },
            title = { Text("প্রতিবেদনের তথ্য সম্পাদনা", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("শিরোনাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(mouza, { mouza = it }, label = { Text("মৌজার নাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(owner, { owner = it }, label = { Text("মালিকের নাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(note, { note = it }, label = { Text("মন্তব্য / ফুটার নোট") }, singleLine = false, maxLines = 2, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateMetadata(title, mouza, owner)
                    onUpdatePrintSettings { it.copy(reportNote = note.trim()) }
                    showEditMeta = false
                }) { Text("সংরক্ষণ", color = MapGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showEditMeta = false }) { Text("বাতিল") } },
        )
    }
}

@Composable
private fun StudioToggleChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, active: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (active) MapGreenSoftBg else SoftCanvasTint,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (active) MapGreen else SubtleBorder),
        modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = if (active) MapGreen else MutedText, modifier = Modifier.size(14.dp))
            Text(label, color = if (active) MapGreen else BodyInk, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun CadSheetPreviewCanvas(state: AutoDagUiState) {
    val bmp = state.filteredBitmap ?: state.sourceBitmap
    val imageBitmap = remember(bmp) { bmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val dateStr = remember { SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date()) }
    val titlePaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD) } }
    val labelPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER; typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD) } }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val ps = state.printSettings
        val s = size.width / AutoDagCadPdfExporter.PAGE_W.toFloat()
        val m = 42f * s
        val navy = Color(0xFF0A2447)
        drawRect(navy, Offset(m, m), Size(size.width - m * 2, size.height - m * 2), style = Stroke(5f * s))
        drawRect(Color(0xFF334155), Offset(m + 12f * s, m + 12f * s), Size(size.width - (m + 12f * s) * 2, size.height - (m + 12f * s) * 2), style = Stroke(2f * s))

        val tbL = m + 12f * s; val tbT = m + 12f * s; val tbW = size.width - tbL * 2; val tbH = 178f * s
        drawRect(Color(0xFFF8FAFC), Offset(tbL, tbT), Size(tbW, tbH))
        drawRect(navy, Offset(tbL, tbT), Size(14f * s, tbH))
        drawLine(navy, Offset(tbL, tbT + tbH), Offset(tbL + tbW, tbT + tbH), 4f * s)

        titlePaint.color = android.graphics.Color.parseColor("#0A2447")
        titlePaint.textSize = (36f * s).coerceAtLeast(8f)
        drawContext.canvas.nativeCanvas.drawText("ডিজিটাল সার্ভে • ${state.sessionTitle}", tbL + 30f * s, tbT + 56f * s, titlePaint)
        titlePaint.color = android.graphics.Color.parseColor("#475569")
        titlePaint.textSize = (22f * s).coerceAtLeast(6f)
        drawContext.canvas.nativeCanvas.drawText(
            "স্কেল: ১:${AutoDagFormatter.formatNumber(state.effectiveRfDenominator)} • তারিখ: $dateStr",
            tbL + 30f * s, tbT + 106f * s, titlePaint,
        )
        drawContext.canvas.nativeCanvas.drawText(
            "দাগ: ${AutoDagFormatter.formatNumber(state.plots.size)}টি • মোট: ${AutoDagFormatter.formatArea(state.totalSqFeet, state.displaySettings.areaUnit)}",
            tbL + 30f * s, tbT + 146f * s, titlePaint,
        )

        if (ps.showNorthArrow) {
            val nx = tbL + tbW - 86f * s; val ny = tbT + 88f * s; val r = 46f * s
            drawCircle(navy, radius = r, center = Offset(nx, ny), style = Stroke(3f * s))
            val tri = Path().apply { moveTo(nx, ny - r + 12f * s); lineTo(nx - 10f * s, ny + 4f * s); lineTo(nx + 10f * s, ny + 4f * s); close() }
            drawPath(tri, Color(0xFFDC2626))
            labelPaint.color = android.graphics.Color.parseColor("#0A2447")
            labelPaint.textSize = (18f * s).coerceAtLeast(6f)
            drawContext.canvas.nativeCanvas.drawText("উ", nx, ny + r - 8f * s, labelPaint)
        }

        val mapL = tbL + 22f * s; val mapT = tbT + tbH + 22f * s
        val mapW = tbW - 44f * s
        val legH = if (ps.showLegendTable && state.plots.isNotEmpty()) 250f * s else 0f
        val mapH = (size.height - tbL - 82f * s - legH - mapT).coerceAtLeast(60f)

        if (bmp != null && imageBitmap != null) {
            val crop = AutoDagCadPdfExporter.computeCropRect(state, bmp.width, bmp.height)
            val fit = min(mapW / crop.width, mapH / crop.height)
            val dw = crop.width * fit; val dh = crop.height * fit
            val ox = mapL + (mapW - dw) * 0.5f; val oy = mapT + (mapH - dh) * 0.5f

            drawRect(Color(0xFFCBD5E1), Offset(ox - 1f, oy - 1f), Size(dw + 2f, dh + 2f), style = Stroke(2f * s))
            clipRect(ox, oy, ox + dw, oy + dh) {
                drawImage(
                    image = imageBitmap,
                    srcOffset = IntOffset(crop.left.toInt().coerceIn(0, bmp.width - 1), crop.top.toInt().coerceIn(0, bmp.height - 1)),
                    srcSize = IntSize(crop.width.toInt().coerceIn(1, bmp.width), crop.height.toInt().coerceIn(1, bmp.height)),
                    dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
                    dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1)),
                )
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f * s, 8f * s), 0f)
                val fpp = state.feetPerPx
                state.plots.forEach { plot ->
                    if (plot.points.size < 3) return@forEach
                    val p = Path().apply {
                        moveTo(ox + (plot.points[0].x - crop.left) * fit, oy + (plot.points[0].y - crop.top) * fit)
                        for (i in 1 until plot.points.size) lineTo(ox + (plot.points[i].x - crop.left) * fit, oy + (plot.points[i].y - crop.top) * fit)
                        close()
                    }
                    val col = Color(plot.colorArgb)
                    drawPath(p, col.copy(alpha = 0.24f))
                    drawPath(p, col, style = Stroke(3.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    if (ps.showDiagonals || plot.showDiagonals) {
                        plot.triangulationIndices().forEach { (i1, i2) ->
                            val a = plot.points[i1]; val b = plot.points[i2]
                            drawLine(Color(0xFF0284C7), Offset(ox + (a.x - crop.left) * fit, oy + (a.y - crop.top) * fit), Offset(ox + (b.x - crop.left) * fit, oy + (b.y - crop.top) * fit), 2.2f * s, pathEffect = dash)
                        }
                    }
                    val c = plot.centroid()
                    labelPaint.color = plot.colorArgb
                    labelPaint.textSize = (22f * s).coerceAtLeast(6f)
                    drawContext.canvas.nativeCanvas.drawText(plot.label, ox + (c.x - crop.left) * fit, oy + (c.y - crop.top) * fit, labelPaint)
                    if (dw > 90f) {
                        labelPaint.color = android.graphics.Color.parseColor("#0A2447")
                        labelPaint.textSize = (18f * s).coerceAtLeast(5f)
                        drawContext.canvas.nativeCanvas.drawText(AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), state.displaySettings.areaUnit), ox + (c.x - crop.left) * fit, oy + (c.y - crop.top) * fit + 20f * s, labelPaint)
                    }
                }
            }
            if (ps.showScaleBar) {
                val sbW = (140f * s).coerceAtLeast(28f)
                drawRoundRect(Color.White.copy(alpha = 0.9f), Offset(ox + 12f * s, oy + dh - 28f * s), Size(sbW + 12f * s, 20f * s), CornerRadius(4f, 4f))
                drawRect(navy, Offset(ox + 18f * s, oy + dh - 18f * s), Size(sbW * 0.5f, 6f * s))
                drawRect(navy, Offset(ox + 18f * s + sbW * 0.5f, oy + dh - 18f * s), Size(sbW * 0.5f, 6f * s), style = Stroke(1.5f * s))
            }
        }

        if (ps.showLegendTable && state.plots.isNotEmpty()) {
            val lY = mapT + mapH + 16f * s
            drawRect(navy, Offset(mapL, lY), Size(mapW, 40f * s))
            val rowH = 38f * s
            state.plots.take(4).forEachIndexed { idx, plot ->
                val ry = lY + 40f * s + idx * rowH
                if (idx % 2 == 1) drawRect(Color(0xFFF8FAFC), Offset(mapL, ry), Size(mapW, rowH))
                drawCircle(Color(plot.colorArgb), radius = 6f * s, center = Offset(mapL + 16f * s, ry + rowH * 0.5f))
                titlePaint.color = android.graphics.Color.parseColor("#1E293B")
                titlePaint.textSize = (19f * s).coerceAtLeast(5f)
                drawContext.canvas.nativeCanvas.drawText("${plot.label}   —   ${AutoDagFormatter.formatArea(plot.areaSqFeet(state.feetPerPx), state.displaySettings.areaUnit)}", mapL + 34f * s, ry + rowH * 0.65f, titlePaint)
            }
        }

        val footY = size.height - tbL - 62f * s
        drawRect(Color(0xFFE6F7F1), Offset(tbL, footY), Size(tbW, 62f * s))
        titlePaint.color = android.graphics.Color.parseColor("#008F63")
        titlePaint.textSize = (23f * s).coerceAtLeast(6f)
        drawContext.canvas.nativeCanvas.drawText(
            "মোট: ${AutoDagFormatter.formatArea(state.totalSqFeet, state.displaySettings.areaUnit)}  •  শতক: ${AutoDagFormatter.formatDecimal(state.totalDecimal)}",
            tbL + 26f * s, footY + 38f * s, titlePaint,
        )
    }
}
