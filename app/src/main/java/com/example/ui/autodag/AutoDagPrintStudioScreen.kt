package com.example.ui.autodag

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Upgraded Pro CAD Print Studio:
 * - 8 color/layout templates & 3 page sizes/orientations
 * - Tap-to-edit header fields directly on the preview
 * - 4-tab Print Studio Settings bottom sheet (টেমপ্লেট, হেডার, বডি + মাপ, ফুটার)
 * - Tab 2 ("ফাইনাল PDF ও প্রিন্ট") renders real PDF pages via PdfRenderer + PrintManager direct print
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ps = state.printSettings
    var showSettingsSheet by remember { mutableStateOf(false) }
    var settingsInitialTab by remember { mutableIntStateOf(0) }
    var showQuickHeaderEdit by remember { mutableStateOf(false) }
    var previewPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var isRenderingPreview by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            previewPages.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    // Regenerate multi-page PDF preview when entering Tab 1 or changing any print/metadata setting
    LaunchedEffect(
        ps.activeTab,
        ps.template,
        ps.pageSize,
        ps.institutionName,
        ps.reportTitle,
        ps.jlNo,
        ps.khatianNo,
        ps.upazilaDistrict,
        ps.surveyorName,
        ps.reportNote,
        ps.showNorthArrow,
        ps.showScaleBar,
        ps.showScaleGrid,
        ps.showLegendTable,
        ps.showMiniTable,
        ps.showDiagonals,
        ps.showHaloOutline,
        ps.showEdgeLengths,
        ps.showPlotLabels,
        ps.showCornerDots,
        ps.showCadRulerBorder,
        ps.showSignatures,
        ps.textSizePercent,
        ps.lineWidthPercent,
        ps.fillAlphaPercent,
        ps.cropToPlots,
        ps.cropZoom,
        ps.cropCenterXNorm,
        ps.cropCenterYNorm,
        ps.mapRotationDeg,
        state.sessionTitle,
        state.mouzaName,
        state.ownerName,
        state.plots,
        state.effectiveRfDenominator,
        state.displaySettings.areaUnit,
        state.displaySettings.lengthUnit,
    ) {
        if (ps.activeTab == 1 && state.sourceBitmap != null) {
            delay(260L)
            isRenderingPreview = true
            runCatching {
                val res = AutoDagCadPdfExporter.renderPreviewPdf(context, state)
                withContext(Dispatchers.IO) { renderPdfPagesToBitmaps(res.file) }
            }.onSuccess { bmps ->
                val oldPages = previewPages
                previewPages = bmps
                isRenderingPreview = false
                if (oldPages.isNotEmpty()) {
                    scope.launch {
                        delay(450L)
                        oldPages.forEach { old -> if (!old.isRecycled && bmps.none { it === old }) old.recycle() }
                    }
                }
            }.onFailure {
                isRenderingPreview = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SoftCanvasTint)
            .navigationBarsPadding(),
    ) {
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
                        "${ps.template.labelBn} • ${ps.pageSize.shortLabelBn}",
                        color = PureWhite.copy(alpha = 0.85f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = PureWhite.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            settingsInitialTab = 0
                            showSettingsSheet = true
                        }
                        .padding(end = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                        Text("সেটিংস", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        TabRow(selectedTabIndex = ps.activeTab, containerColor = PureWhite, contentColor = SurveyNavy) {
            Tab(
                selected = ps.activeTab == 0,
                onClick = { onUpdatePrintSettings { it.copy(activeTab = 0) } },
                text = { Text("প্রিন্ট স্টুডিও (কাস্টমাইজ)", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) },
            )
            Tab(
                selected = ps.activeTab == 1,
                onClick = { onUpdatePrintSettings { it.copy(activeTab = 1) } },
                text = { Text("ফাইনাল PDF ও প্রিন্ট", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) },
            )
        }

        if (ps.activeTab == 0) {
            // Live interactive CAD preview (tap header to quick-edit, drag/pinch to crop)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = PureWhite,
                    shape = RoundedCornerShape(6.dp),
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, SubtleBorder),
                    modifier = Modifier
                        .let { m -> if (ps.pageSize.aspectRatio > 1f) m.fillMaxWidth() else m.fillMaxWidth(0.95f) }
                        .aspectRatio(ps.pageSize.aspectRatio)
                        .pointerInput(ps.pageSize) {
                            detectTapGestures { offset ->
                                if (offset.y < size.height * 0.16f) {
                                    showQuickHeaderEdit = true
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                onUpdatePrintSettings { cur ->
                                    val newZ = (cur.cropZoom * zoom).coerceIn(1f, 4.5f)
                                    val sens = 0.0014f / newZ
                                    cur.copy(
                                        cropZoom = newZ,
                                        cropCenterXNorm = (cur.cropCenterXNorm - pan.x * sens).coerceIn(0.05f, 0.95f),
                                        cropCenterYNorm = (cur.cropCenterYNorm - pan.y * sens).coerceIn(0.05f, 0.95f),
                                    )
                                }
                            }
                        },
                ) {
                    CadSheetPreviewCanvas(state = state)
                }
            }
        } else {
            // Multi-page real PDF rendered preview
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isRenderingPreview) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = SurveyNavy)
                        Text("PDF প্রিভিউ তৈরি হচ্ছে...", color = SurveyNavy, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                } else if (previewPages.isEmpty()) {
                    Text("প্রিভিউ প্রস্তুত করতে কিছুক্ষণ অপেক্ষা করুন", color = MutedText, fontSize = 13.sp)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        previewPages.forEachIndexed { idx, bmp ->
                            Text(
                                "পৃষ্ঠা ${AutoDagFormatter.formatNumber(idx + 1)} / ${AutoDagFormatter.formatNumber(previewPages.size)}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = SurveyNavy,
                            )
                            Surface(
                                color = PureWhite,
                                shape = RoundedCornerShape(6.dp),
                                shadowElevation = 4.dp,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "PDF পৃষ্ঠা ${idx + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Toolbar
        Surface(color = PureWhite, shadowElevation = 8.dp, border = BorderStroke(1.dp, SubtleBorder), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (ps.activeTab == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AutoDagPageSize.entries.forEach { sz ->
                            val active = ps.pageSize == sz
                            Surface(
                                color = if (active) MapBlueSoftBg else SoftCanvasTint,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) MapBlue else SubtleBorder),
                                modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp))
                                    .clickable { onUpdatePrintSettings { it.copy(pageSize = sz) } },
                            ) {
                                Text(
                                    sz.shortLabelBn,
                                    color = if (active) MapBlue else BodyInk,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                )
                            }
                        }
                        AutoDagCadTemplate.entries.forEach { tpl ->
                            val active = ps.template == tpl
                            Surface(
                                color = if (active) tpl.softBgColor else SoftCanvasTint,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) tpl.primaryColor else SubtleBorder),
                                modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(10.dp))
                                    .clickable { onUpdatePrintSettings { it.copy(template = tpl) } },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(Modifier.size(12.dp).clip(CircleShape).background(tpl.primaryColor))
                                    Text(tpl.labelBn, color = tpl.primaryColor, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, fontSize = 10.5.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("জুম:", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = SurveyNavy)
                        Slider(
                            value = ps.cropZoom.coerceIn(1f, 4.5f),
                            onValueChange = { z -> onUpdatePrintSettings { it.copy(cropZoom = z) } },
                            valueRange = 1f..4.5f,
                            colors = SliderDefaults.colors(thumbColor = MapBlue, activeTrackColor = MapBlue),
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            color = if (ps.cropToPlots) MapGreenSoftBg else SoftCanvasTint,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (ps.cropToPlots) MapGreen else SubtleBorder),
                            modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(8.dp))
                                .clickable { onUpdatePrintSettings { it.copy(cropToPlots = !it.cropToPlots) } },
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Icon(Icons.Filled.Crop, contentDescription = null, tint = if (ps.cropToPlots) MapGreen else MutedText, modifier = Modifier.size(14.dp))
                                Text("ক্রপ", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (ps.cropToPlots) MapGreen else BodyInk)
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                isRenderingPreview = true
                                runCatching {
                                    AutoDagCadPdfExporter.renderPreviewPdf(context, state).file
                                }.onSuccess { file ->
                                    AutoDagCadPdfExporter.printPdfFile(context, file, ps.pageSize, state.sessionTitle)
                                }.onFailure {
                                    android.widget.Toast.makeText(
                                        context,
                                        "প্রিন্টের জন্য PDF তৈরি করা যায়নি",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                                isRenderingPreview = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SurveyNavy),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, tint = PureWhite, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("প্রিন্ট", fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 12.5.sp, maxLines = 1)
                    }
                    Button(
                        onClick = onExportPdf,
                        colors = ButtonDefaults.buttonColors(containerColor = MapGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.35f).height(48.dp),
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = PureWhite, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("PDF ও শেয়ার", fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 12.5.sp, maxLines = 1)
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
                        Row(modifier = Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(Icons.Filled.TableChart, contentDescription = "CSV", tint = MapBlue, modifier = Modifier.size(17.dp))
                            Text("CSV", color = MapBlue, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        AutoDagPrintSettingsSheet(
            state = state,
            initialTab = settingsInitialTab,
            onUpdatePrintSettings = onUpdatePrintSettings,
            onUpdateMetadata = onUpdateMetadata,
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showQuickHeaderEdit) {
        var title by remember { mutableStateOf(ps.reportTitle.ifBlank { state.sessionTitle }) }
        var mouza by remember { mutableStateOf(state.mouzaName) }
        var jl by remember { mutableStateOf(ps.jlNo) }
        var khatian by remember { mutableStateOf(ps.khatianNo) }
        var owner by remember { mutableStateOf(state.ownerName) }
        AlertDialog(
            onDismissRequest = { showQuickHeaderEdit = false },
            title = { Text("হেডার তথ্য দ্রুত সম্পাদনা", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("শিরোনাম") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(mouza, { mouza = it }, label = { Text("মৌজা") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(jl, { jl = it }, label = { Text("জে.এল") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(khatian, { khatian = it }, label = { Text("খতিয়ান") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(owner, { owner = it }, label = { Text("মালিক") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateMetadata(title, mouza, owner)
                    onUpdatePrintSettings { it.copy(reportTitle = title.trim(), jlNo = jl.trim(), khatianNo = khatian.trim()) }
                    showQuickHeaderEdit = false
                }) { Text("সংরক্ষণ", color = MapGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showQuickHeaderEdit = false }) { Text("বাতিল") } },
        )
    }
}

private fun renderPdfPagesToBitmaps(file: File): List<Bitmap> {
    if (!file.exists()) return emptyList()
    val out = mutableListOf<Bitmap>()
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            for (i in 0 until renderer.pageCount) {
                renderer.openPage(i).use { page ->
                    val targetW = 1080
                    val scale = targetW.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                    val targetH = (page.height * scale).roundToInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    out.add(bmp)
                }
            }
        }
    }
    return out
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
        val tpl = ps.template
        val isLand = ps.pageSize.aspectRatio > 1f
        val s = size.width / ps.pageSize.widthPx.toFloat()
        val m = 42f * s
        val innerOff = if (tpl.isDoubleFrame) 14f * s else 0f

        drawRect(tpl.borderColor, Offset(m, m), Size(size.width - m * 2, size.height - m * 2), style = Stroke(5f * s))
        if (tpl.isDoubleFrame) {
            drawRect(tpl.accentColor, Offset(m + innerOff, m + innerOff), Size(size.width - (m + innerOff) * 2, size.height - (m + innerOff) * 2), style = Stroke(2f * s))
        }
        if (ps.showCadRulerBorder) {
            val tickStep = 55f * s
            val tickMajor = 10f * s
            val tickMinor = 5f * s
            val left = m; val right = size.width - m; val top = m; val bottom = size.height - m
            var tx = left + tickStep
            var idx = 1
            while (tx < right - 10f * s) {
                val len = if (idx % 2 == 0) tickMajor else tickMinor
                drawLine(tpl.borderColor, Offset(tx, top), Offset(tx, top + len), 1.5f * s)
                drawLine(tpl.borderColor, Offset(tx, bottom), Offset(tx, bottom - len), 1.5f * s)
                tx += tickStep; idx++
            }
            var ty = top + tickStep
            idx = 1
            while (ty < bottom - 10f * s) {
                val len = if (idx % 2 == 0) tickMajor else tickMinor
                drawLine(tpl.borderColor, Offset(left, ty), Offset(left + len, ty), 1.5f * s)
                drawLine(tpl.borderColor, Offset(right, ty), Offset(right - len, ty), 1.5f * s)
                ty += tickStep; idx++
            }
        }

        val tbL = m + innerOff; val tbT = m + innerOff; val tbW = size.width - tbL * 2
        val tbH = (if (isLand) 152f else 198f) * s
        drawRect(tpl.softBgColor, Offset(tbL, tbT), Size(tbW, tbH))
        if (tpl.useAccentTopBand) drawRect(tpl.primaryColor, Offset(tbL, tbT), Size(tbW, 14f * s))
        drawRect(tpl.accentColor, Offset(tbL, tbT), Size(14f * s, tbH))
        drawLine(tpl.borderColor, Offset(tbL, tbT + tbH), Offset(tbL + tbW, tbT + tbH), 4f * s)

        titlePaint.color = tpl.primaryInt
        titlePaint.textSize = (34f * s).coerceAtLeast(8f)
        val mainTitle = ps.reportTitle.ifBlank { state.sessionTitle }
        drawContext.canvas.nativeCanvas.drawText(mainTitle, tbL + 30f * s, tbT + 72f * s, titlePaint)
        titlePaint.color = android.graphics.Color.parseColor("#475569")
        titlePaint.textSize = (20f * s).coerceAtLeast(6f)
        val sub = buildList {
            if (state.mouzaName.isNotBlank()) add("মৌজা: ${state.mouzaName}")
            if (ps.jlNo.isNotBlank()) add("জে.এল: ${ps.jlNo}")
            if (ps.khatianNo.isNotBlank()) add("খতিয়ান: ${ps.khatianNo}")
            add("১:${AutoDagFormatter.formatNumber(state.effectiveRfDenominator)}")
            add(dateStr)
        }.joinToString(" • ")
        drawContext.canvas.nativeCanvas.drawText(sub, tbL + 30f * s, tbT + 118f * s, titlePaint)

        if (ps.showNorthArrow) {
            val nx = tbL + tbW - 80f * s; val ny = tbT + tbH * 0.5f; val r = 42f * s
            drawCircle(tpl.primaryColor, radius = r, center = Offset(nx, ny), style = Stroke(3f * s))
            val tri = Path().apply { moveTo(nx, ny - r + 10f * s); lineTo(nx - 9f * s, ny + 4f * s); lineTo(nx + 9f * s, ny + 4f * s); close() }
            drawPath(tri, Color(0xFFDC2626))
            labelPaint.color = tpl.primaryInt; labelPaint.textSize = (16f * s).coerceAtLeast(5f)
            drawContext.canvas.nativeCanvas.drawText("উ", nx, ny + r - 7f * s, labelPaint)
        }

        val mapL = tbL + 22f * s; val mapT = tbT + tbH + 18f * s; val mapW = tbW - 44f * s
        val legH = if (ps.showLegendTable && ps.showMiniTable && state.plots.isNotEmpty() && !isLand) 220f * s else 0f
        val sigH = if (ps.showSignatures && !isLand) 66f * s else 0f
        val footH = 62f * s
        val mapH = (size.height - tbL - footH - sigH - legH - mapT - 16f * s).coerceAtLeast(60f)

        if (bmp != null && imageBitmap != null) {
            val rotDeg = ((ps.mapRotationDeg % 360) + 360) % 360
            val swapAxes = rotDeg == 90 || rotDeg == 270
            val crop = AutoDagCadPdfExporter.computeCropRect(state, bmp.width, bmp.height)
            val effW = if (swapAxes) crop.height else crop.width
            val effH = if (swapAxes) crop.width else crop.height
            val fit = min(mapW / effW, mapH / effH)
            val dw = effW * fit; val dh = effH * fit
            val ox = mapL + (mapW - dw) * 0.5f; val oy = mapT + (mapH - dh) * 0.5f
            val boxCx = ox + dw * 0.5f
            val boxCy = oy + dh * 0.5f
            val cropCx = crop.left + crop.width * 0.5f
            val cropCy = crop.top + crop.height * 0.5f
            val mapPt: (Float, Float) -> Offset = { ix, iy ->
                val dx = (ix - cropCx) * fit
                val dy = (iy - cropCy) * fit
                when (rotDeg) {
                    90 -> Offset(boxCx - dy, boxCy + dx)
                    180 -> Offset(boxCx - dx, boxCy - dy)
                    270 -> Offset(boxCx + dy, boxCy - dx)
                    else -> Offset(boxCx + dx, boxCy + dy)
                }
            }
            drawRect(Color(0xFFCBD5E1), Offset(ox - 1f, oy - 1f), Size(dw + 2f, dh + 2f), style = Stroke(2f * s))
            clipRect(ox, oy, ox + dw, oy + dh) {
                val unrotW = crop.width * fit
                val unrotH = crop.height * fit
                rotate(degrees = rotDeg.toFloat(), pivot = Offset(boxCx, boxCy)) {
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset(crop.left.toInt().coerceIn(0, bmp.width - 1), crop.top.toInt().coerceIn(0, bmp.height - 1)),
                        srcSize = IntSize(crop.width.toInt().coerceIn(1, bmp.width), crop.height.toInt().coerceIn(1, bmp.height)),
                        dstOffset = IntOffset((boxCx - unrotW * 0.5f).roundToInt(), (boxCy - unrotH * 0.5f).roundToInt()),
                        dstSize = IntSize(unrotW.roundToInt().coerceAtLeast(1), unrotH.roundToInt().coerceAtLeast(1)),
                    )
                }
                if (ps.showScaleGrid) {
                    val step = (100f * s).coerceAtLeast(16f)
                    var gx = ox + step; while (gx < ox + dw) { drawLine(tpl.accentColor.copy(alpha = 0.25f), Offset(gx, oy), Offset(gx, oy + dh), 1f); gx += step }
                    var gy = oy + step; while (gy < oy + dh) { drawLine(tpl.accentColor.copy(alpha = 0.25f), Offset(ox, gy), Offset(ox + dw, gy), 1f); gy += step }
                }
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f * s, 8f * s), 0f)
                val fpp = state.feetPerPx
                val textFactor = ps.textSizePercent / 100f
                val lineFactor = ps.lineWidthPercent / 100f
                val haloPaint = android.graphics.Paint(labelPaint).apply {
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 3f * s
                    color = android.graphics.Color.WHITE
                }
                state.plots.forEach { plot ->
                    if (plot.points.size < 3) return@forEach
                    val p = Path().apply {
                        val p0 = mapPt(plot.points[0].x, plot.points[0].y)
                        moveTo(p0.x, p0.y)
                        for (i in 1 until plot.points.size) {
                            val pt = mapPt(plot.points[i].x, plot.points[i].y)
                            lineTo(pt.x, pt.y)
                        }
                        close()
                    }
                    val col = Color(plot.colorArgb)
                    drawPath(p, col.copy(alpha = (ps.fillAlphaPercent / 100f).coerceIn(0f, 0.7f)))
                    drawPath(p, col, style = Stroke(3.5f * s * lineFactor, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    if (ps.showDiagonals || plot.showDiagonals) {
                        plot.triangulationIndices().forEach { (i1, i2) ->
                            val a = plot.points[i1]; val b = plot.points[i2]
                            drawLine(tpl.accentColor, mapPt(a.x, a.y), mapPt(b.x, b.y), 2.2f * s * lineFactor, pathEffect = dash)
                        }
                    }
                    if (ps.showEdgeLengths && dw > 110f) {
                        val edgeLens = plot.edgeLengthsFeet(fpp)
                        labelPaint.textSize = (15f * s * textFactor).coerceAtLeast(4.5f)
                        haloPaint.textSize = labelPaint.textSize
                        for (i in plot.points.indices) {
                            val a = plot.points[i]; val b = plot.points[(i + 1) % plot.points.size]
                            val ap = mapPt(a.x, a.y); val bp = mapPt(b.x, b.y)
                            val mx = (ap.x + bp.x) * 0.5f
                            val my = (ap.y + bp.y) * 0.5f
                            val eTxt = AutoDagFormatter.formatLength(edgeLens.getOrElse(i) { 0.0 }, state.displaySettings.lengthUnit)
                            if (ps.showHaloOutline) drawContext.canvas.nativeCanvas.drawText(eTxt, mx, my, haloPaint)
                            labelPaint.color = plot.colorArgb
                            drawContext.canvas.nativeCanvas.drawText(eTxt, mx, my, labelPaint)
                        }
                    }
                    if (ps.showCornerDots) {
                        plot.points.forEach { pt ->
                            val cp = mapPt(pt.x, pt.y)
                            drawCircle(col, radius = (5.5f * s * lineFactor).coerceAtLeast(2f), center = cp)
                            drawCircle(Color.White, radius = (2.6f * s * lineFactor).coerceAtLeast(1f), center = cp)
                        }
                    }
                    if (ps.showPlotLabels) {
                        val c = plot.centroid()
                        val cp = mapPt(c.x, c.y)
                        labelPaint.textSize = (21f * s * textFactor).coerceAtLeast(6f)
                        haloPaint.textSize = labelPaint.textSize
                        if (ps.showHaloOutline) drawContext.canvas.nativeCanvas.drawText(plot.label, cp.x, cp.y, haloPaint)
                        labelPaint.color = plot.colorArgb
                        drawContext.canvas.nativeCanvas.drawText(plot.label, cp.x, cp.y, labelPaint)
                        if (dw > 90f) {
                            val areaTxt = AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), state.displaySettings.areaUnit)
                            labelPaint.textSize = (18f * s * textFactor).coerceAtLeast(5f)
                            haloPaint.textSize = labelPaint.textSize
                            if (ps.showHaloOutline) drawContext.canvas.nativeCanvas.drawText(areaTxt, cp.x, cp.y + 20f * s, haloPaint)
                            labelPaint.color = tpl.primaryInt
                            drawContext.canvas.nativeCanvas.drawText(areaTxt, cp.x, cp.y + 20f * s, labelPaint)
                        }
                    }
                }
            }
            if (ps.showScaleBar) {
                val sbW = (130f * s).coerceAtLeast(28f)
                drawRoundRect(Color.White.copy(alpha = 0.9f), Offset(ox + 12f * s, oy + dh - 28f * s), Size(sbW + 12f * s, 20f * s), CornerRadius(4f, 4f))
                drawRect(tpl.primaryColor, Offset(ox + 18f * s, oy + dh - 18f * s), Size(sbW * 0.5f, 6f * s))
                drawRect(tpl.primaryColor, Offset(ox + 18f * s + sbW * 0.5f, oy + dh - 18f * s), Size(sbW * 0.5f, 6f * s), style = Stroke(1.5f * s))
            }
        }

        if (ps.showLegendTable && ps.showMiniTable && state.plots.isNotEmpty() && !isLand) {
            val lY = mapT + mapH + 12f * s
            drawRect(tpl.primaryColor, Offset(mapL, lY), Size(mapW, 36f * s))
            val rowH = 34f * s
            state.plots.take(4).forEachIndexed { idx, plot ->
                val ry = lY + 36f * s + idx * rowH
                if (idx % 2 == 1) drawRect(tpl.softBgColor, Offset(mapL, ry), Size(mapW, rowH))
                drawCircle(Color(plot.colorArgb), radius = 5f * s, center = Offset(mapL + 14f * s, ry + rowH * 0.5f))
                titlePaint.color = android.graphics.Color.parseColor("#1E293B"); titlePaint.textSize = (18f * s).coerceAtLeast(5f)
                drawContext.canvas.nativeCanvas.drawText("${plot.label} — ${AutoDagFormatter.formatArea(plot.areaSqFeet(state.feetPerPx), state.displaySettings.areaUnit)}", mapL + 30f * s, ry + rowH * 0.65f, titlePaint)
            }
        }

        val footY = size.height - tbL - footH
        if (ps.showSignatures && !isLand) {
            val lineY = footY - 30f * s
            val sigW = (mapW * 0.28f).coerceAtLeast(40f)
            drawLine(tpl.borderColor, Offset(mapL + 12f * s, lineY), Offset(mapL + 12f * s + sigW, lineY), 1.5f * s)
            drawLine(tpl.borderColor, Offset(mapL + mapW - 12f * s - sigW, lineY), Offset(mapL + mapW - 12f * s, lineY), 1.5f * s)
            labelPaint.color = android.graphics.Color.parseColor("#475569")
            labelPaint.textSize = (14f * s).coerceAtLeast(4.5f)
            val surveyorLbl = ps.surveyorName.ifBlank { "সার্ভেয়ারের স্বাক্ষর" }
            drawContext.canvas.nativeCanvas.drawText(surveyorLbl, mapL + 12f * s + sigW * 0.5f, lineY + 18f * s, labelPaint)
            drawContext.canvas.nativeCanvas.drawText("মালিক / সাক্ষীর স্বাক্ষর", mapL + mapW - 12f * s - sigW * 0.5f, lineY + 18f * s, labelPaint)
        }
        drawRect(tpl.footerBgColor, Offset(tbL, footY), Size(tbW, footH))
        titlePaint.color = tpl.footerTextInt; titlePaint.textSize = (22f * s).coerceAtLeast(6f)
        drawContext.canvas.nativeCanvas.drawText(
            "মোট: ${AutoDagFormatter.formatArea(state.totalSqFeet, state.displaySettings.areaUnit)} • শতক: ${AutoDagFormatter.formatDecimal(state.totalDecimal)}",
            tbL + 24f * s, footY + 38f * s, titlePaint,
        )
    }
}
