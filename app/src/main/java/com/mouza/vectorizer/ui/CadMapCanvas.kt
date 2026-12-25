package com.mouza.vectorizer.ui

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CadMapCanvas(
    vm: MainViewModel,
    result: MapResult,
    onOpenReview: () -> Unit,
) {
    val plots by vm.plots.collectAsState()
    val mapLines by vm.lines.collectAsState()
    val customLines by vm.customLines.collectAsState()
    val dags by vm.dags.collectAsState()
    val scaleState by vm.scale.collectAsState()
    val scanBmp by vm.scanPreview.collectAsState()
    val toast by vm.toast.collectAsState()
    val canUndo by vm.canUndoPlots.collectAsState()
    val canRedo by vm.canRedoPlots.collectAsState()

    var settings by remember { mutableStateOf(CadCanvasSettings()) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showReviewDialog by remember { mutableStateOf(false) }
    var sheetPlotId by remember { mutableStateOf<Int?>(null) }
    var mode by remember {
        mutableStateOf(CadMapMode.entries.firstOrNull { it.name == vm.mapModeName } ?: CadMapMode.OPEN)
    }
    var mergeFirstId by remember { mutableStateOf<Int?>(null) }
    var selectedPlotIds by remember { mutableStateOf(emptySet<Int>()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var showBatchStraightenConfirm by remember { mutableStateOf(false) }
    var showKindMenu by remember { mutableStateOf(false) }

    // সম্পূর্ণ নকশা কোণা এডিটের অবস্থা
    var livePlots by remember { mutableStateOf<List<Plot>?>(null) }
    var selectedCorner by remember { mutableStateOf<Pair<Int, Int>?>(null) } // (plotId, vertexIdx)
    var dragCluster by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }
    var dragFinger by remember { mutableStateOf(Offset.Zero) }
    var dragWorld by remember { mutableStateOf<Offset?>(null) }
    var editSnapOn by remember { mutableStateOf(true) }
    var drawStartPt by remember { mutableStateOf<Offset?>(null) }
    var drawChainCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(plots) {
        val valid = plots.map { it.id }.toSet()
        if (selectedPlotIds.any { it !in valid }) {
            selectedPlotIds = selectedPlotIds.intersect(valid)
        }
        selectedCorner?.let { (pid, vi) ->
            val p = plots.firstOrNull { it.id == pid }
            if (p == null || vi !in 0 until p.n) selectedCorner = null
        }
    }

    val displayPlots = livePlots ?: plots
    val ftPerPx = scaleState.ftPerPx(result.mmPerPx)
    val cachedPlots = remember(displayPlots, ftPerPx) { buildPlotCache(displayPlots, ftPerPx) }
    val totalDecimal = remember(cachedPlots) { cachedPlots.sumOf { it.areaDecimal } }
    val uncertainCount = remember(dags) {
        dags.count { it.status == DagStatus.UNCERTAIN || it.status == DagStatus.FRAGMENT || it.issues.isNotEmpty() }
    }

    var zoom by remember { mutableFloatStateOf(vm.mapZoom.coerceIn(0.8f, 80f)) }
    var pan by remember { mutableStateOf(Offset(vm.mapPanX, vm.mapPanY)) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    SideEffect {
        vm.mapZoom = zoom
        vm.mapPanX = pan.x
        vm.mapPanY = pan.y
        vm.mapModeName = mode.name
    }

    val mapW = result.width.toFloat().coerceAtLeast(1f)
    val mapH = result.height.toFloat().coerceAtLeast(1f)
    val density = LocalDensity.current

    fun fitScale(): Float = if (viewSize.width == 0 || viewSize.height == 0) 1f
    else minOf(viewSize.width / mapW, viewSize.height / mapH) * 0.96f

    val baseScale = fitScale()
    val effectiveScale = baseScale * zoom
    val originX = (viewSize.width - mapW * baseScale) * 0.5f
    val originY = (viewSize.height - mapH * baseScale) * 0.5f

    fun toScreenX(wx: Float) = (wx * baseScale + originX - viewSize.width * 0.5f) * zoom + viewSize.width * 0.5f + pan.x
    fun toScreenY(wy: Float) = (wy * baseScale + originY - viewSize.height * 0.5f) * zoom + viewSize.height * 0.5f + pan.y
    fun toWorld(sx: Float, sy: Float): Offset {
        val ux = (sx - pan.x - viewSize.width * 0.5f) / zoom + viewSize.width * 0.5f
        val uy = (sy - pan.y - viewSize.height * 0.5f) / zoom + viewSize.height * 0.5f
        return Offset((ux - originX) / baseScale, (uy - originY) / baseScale)
    }

    val scanImage = remember(scanBmp) { scanBmp?.asImageBitmap() }
    var hrTile by remember(result.width, result.height, scanBmp) { mutableStateOf<Pair<androidx.compose.ui.graphics.ImageBitmap, IntArray>?>(null) }
    var loupeTile by remember(result.width, result.height, scanBmp) { mutableStateOf<Pair<androidx.compose.ui.graphics.ImageBitmap, IntArray>?>(null) }

    // জুম >= ১.৮× হলে শুধু স্ক্রিনে দৃশ্যমান অংশের হাই-রেজ ক্রপ লোড (হ্যাং-মুক্ত, মাত্র ~৫–১৫ MB RAM)
    LaunchedEffect(zoom, pan, viewSize, settings.beforeAfter, settings.showScan, result.width, result.height, scanBmp) {
        val wantHr = (settings.beforeAfter || settings.showScan) && zoom >= 1.8f && viewSize.width > 0 && viewSize.height > 0
        if (!wantHr) {
            if (zoom < 1.5f) hrTile = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(140)
        val w0 = toWorld(0f, 0f)
        val w1 = toWorld(viewSize.width.toFloat(), viewSize.height.toFloat())
        val padX = (w1.x - w0.x) * 0.12f
        val padY = (w1.y - w0.y) * 0.12f
        val x0 = (w0.x - padX).coerceIn(0f, mapW - 1f)
        val y0 = (w0.y - padY).coerceIn(0f, mapH - 1f)
        val x1 = (w1.x + padX).coerceIn(x0 + 1f, mapW)
        val y1 = (w1.y + padY).coerceIn(y0 + 1f, mapH)
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            vm.mapCrop(x0, y0, x1, y1, maxSide = 1600)?.let { (bmp, rect) -> bmp.asImageBitmap() to rect }
        }
        if (loaded != null) hrTile = loaded
    }

    // কোণা টানার সময় ম্যাগনিফাইং গ্লাসের জন্য ছোট হাই-রেজ ক্রপ (< ১ MB RAM)
    LaunchedEffect(dragWorld, effectiveScale, mode) {
        val dPt = dragWorld
        if (mode != CadMapMode.EDIT_CORNERS || dPt == null || viewSize.width == 0) {
            loupeTile = null
            return@LaunchedEffect
        }
        val cur = loupeTile
        if (cur != null) {
            val r = cur.second
            val margin = 40f / effectiveScale.coerceAtLeast(0.05f)
            if (dPt.x in (r[0] + margin)..(r[2] - margin) && dPt.y in (r[1] + margin)..(r[3] - margin)) {
                return@LaunchedEffect
            }
        }
        val half = (160f / effectiveScale.coerceAtLeast(0.05f)).coerceIn(36f, 600f)
        val x0 = (dPt.x - half).coerceIn(0f, mapW - 1f)
        val y0 = (dPt.y - half).coerceIn(0f, mapH - 1f)
        val x1 = (dPt.x + half).coerceIn(x0 + 1f, mapW)
        val y1 = (dPt.y + half).coerceIn(y0 + 1f, mapH)
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            vm.mapCrop(x0, y0, x1, y1, maxSide = 640)?.let { (bmp, rect) -> bmp.asImageBitmap() to rect }
        }
        if (loaded != null) loupeTile = loaded
    }

    Column(modifier = Modifier.fillMaxSize().background(CadColors.Bg)) {
        // উপরের কমপ্যাক্ট মোড স্ট্রিপ (খুলুন / দাগ ফিল / জোড়া / আনডু)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CadColors.Surface)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CadMapMode.entries.forEach { m ->
                    val selected = mode == m
                    FilterChip(
                        selected = selected,
                        onClick = {
                            mode = m
                            mergeFirstId = null
                            livePlots = null
                            dragCluster = emptyList()
                            dragWorld = null
                            if (m != CadMapMode.MULTI) selectedPlotIds = emptySet()
                            if (m != CadMapMode.EDIT_CORNERS) selectedCorner = null
                            if (m != CadMapMode.DRAW_EDGE && m != CadMapMode.FREE_LINE) {
                                drawStartPt = null
                                drawChainCount = 0
                            }
                            vm.clearToast()
                        },
                        label = {
                            Text(
                                m.bn,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CadColors.GoldSoft,
                            selectedLabelColor = CadColors.Gold,
                            containerColor = CadColors.SurfaceHigh,
                            labelColor = CadColors.TextSecondary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = CadColors.Border,
                            selectedBorderColor = CadColors.Gold,
                        ),
                        modifier = Modifier.testTag("mode_${m.name.lowercase()}"),
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = {
                        livePlots = null
                        dragCluster = emptyList()
                        dragWorld = null
                        selectedCorner = null
                        drawStartPt = null
                        vm.weldSharedBorders()
                    },
                    label = {
                        Text(
                            "সীমানা মেলান",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = CadColors.SurfaceHigh,
                        labelColor = CadColors.Emerald,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = false,
                        borderColor = CadColors.Emerald.copy(alpha = 0.55f),
                        selectedBorderColor = CadColors.Emerald,
                    ),
                    modifier = Modifier.testTag("weld_shared_borders_chip"),
                )
            }
            IconButton(
                onClick = {
                    vm.undoPlots()
                    mergeFirstId = null
                    drawStartPt = null
                },
                enabled = canUndo,
                modifier = Modifier.testTag("canvas_undo_button"),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Undo,
                    contentDescription = "আনডু",
                    tint = if (canUndo) CadColors.Gold else CadColors.TextMuted,
                )
            }
            IconButton(
                onClick = {
                    vm.redoPlots()
                    mergeFirstId = null
                    drawStartPt = null
                },
                enabled = canRedo,
                modifier = Modifier.testTag("canvas_redo_button"),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Redo,
                    contentDescription = "রিডু",
                    tint = if (canRedo) CadColors.Gold else CadColors.TextMuted,
                )
            }
        }

        val vertexHitPx = with(density) { 22.dp.toPx() }
        val snapScreenPx = with(density) { 18.dp.toPx() }
        val latestPlots by rememberUpdatedState(plots)
        val latestZoom by rememberUpdatedState(zoom)
        val latestPan by rememberUpdatedState(pan)
        val latestViewSize by rememberUpdatedState(viewSize)
        val latestSnapOn by rememberUpdatedState(editSnapOn)

        fun worldToScreen(wx: Float, wy: Float, z: Float, p: Offset, vs: IntSize): Offset {
            val bs = if (vs.width == 0 || vs.height == 0) 1f else minOf(vs.width / mapW, vs.height / mapH) * 0.96f
            val ox = (vs.width - mapW * bs) * 0.5f
            val oy = (vs.height - mapH * bs) * 0.5f
            return Offset(
                (wx * bs + ox - vs.width * 0.5f) * z + vs.width * 0.5f + p.x,
                (wy * bs + oy - vs.height * 0.5f) * z + vs.height * 0.5f + p.y,
            )
        }

        fun screenToWorld(sx: Float, sy: Float, z: Float, p: Offset, vs: IntSize): Offset {
            val bs = if (vs.width == 0 || vs.height == 0) 1f else minOf(vs.width / mapW, vs.height / mapH) * 0.96f
            val ox = (vs.width - mapW * bs) * 0.5f
            val oy = (vs.height - mapH * bs) * 0.5f
            val ux = (sx - p.x - vs.width * 0.5f) / z + vs.width * 0.5f
            val uy = (sy - p.y - vs.height * 0.5f) / z + vs.height * 0.5f
            return Offset((ux - ox) / bs, (uy - oy) / bs)
        }

        fun hitVertexCluster(pos: Offset, list: List<Plot>, z: Float, p: Offset, vs: IntSize): List<Pair<Int, Int>> {
            var bestPid = -1
            var bestVi = -1
            var bestD = vertexHitPx
            for (pl in list) {
                for (i in 0 until pl.n) {
                    val s = worldToScreen(pl.pts[2 * i], pl.pts[2 * i + 1], z, p, vs)
                    val d = hypot(s.x - pos.x, s.y - pos.y)
                    if (d < bestD) {
                        bestD = d
                        bestPid = pl.id
                        bestVi = i
                    }
                }
            }
            if (bestPid < 0) return emptyList()
            val targetPlot = list.firstOrNull { it.id == bestPid } ?: return emptyList()
            val ox = targetPlot.pts[2 * bestVi]
            val oy = targetPlot.pts[2 * bestVi + 1]
            val cluster = mutableListOf(bestPid to bestVi)
            for ((spid, svi) in CornerEditor.sharedCorners(list, bestPid, ox, oy, tol = 2.5f)) {
                cluster.add(spid to svi)
            }
            return cluster
        }

        fun moveCluster(base: List<Plot>, cluster: List<Pair<Int, Int>>, nx: Float, ny: Float): List<Plot> {
            val grouped = cluster.groupBy({ it.first }, { it.second })
            return base.map { pl ->
                val vis = grouped[pl.id] ?: return@map pl
                val np = pl.pts.copyOf()
                for (vi in vis) {
                    if (vi in 0 until pl.n) {
                        np[2 * vi] = nx
                        np[2 * vi + 1] = ny
                    }
                }
                pl.copy(pts = np, edited = true)
            }
        }

        // মূল ইন্টারেক্টিভ ভেক্টর CAD ক্যানভাস
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(settings.backgroundColor)
                .onSizeChanged { viewSize = it }
                .then(
                    if (mode == CadMapMode.EDIT_CORNERS) {
                        Modifier.pointerInput(CadMapMode.EDIT_CORNERS) {
                            var lastTapTime = 0L
                            var lastTapPos = Offset.Zero
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startPlots = latestPlots
                                val cluster = hitVertexCluster(down.position, startPlots, latestZoom, latestPan, latestViewSize)
                                var moved = false
                                var multi = false
                                var curWorld = if (cluster.isNotEmpty()) {
                                    val (pid, vi) = cluster[0]
                                    val pl = startPlots.firstOrNull { it.id == pid }
                                    if (pl != null) Offset(pl.pts[2 * vi], pl.pts[2 * vi + 1]) else null
                                } else null
                                var draggingVertex = false

                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val pressed = ev.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    if (pressed.size >= 2) {
                                        if (draggingVertex) {
                                            draggingVertex = false
                                            livePlots = null
                                            dragCluster = emptyList()
                                            dragWorld = null
                                        }
                                        multi = true
                                        val gZoom = ev.calculateZoom()
                                        val c = ev.calculateCentroid()
                                        val drag = ev.calculatePan()
                                        val oldZ = zoom
                                        val newZ = (zoom * gZoom).coerceIn(0.8f, 80f)
                                        val ratio = newZ / oldZ
                                        val cx = viewSize.width * 0.5f
                                        val cy = viewSize.height * 0.5f
                                        if (c != Offset.Unspecified) {
                                            val dx = c.x - cx - pan.x
                                            val dy = c.y - cy - pan.y
                                            pan = Offset(pan.x + drag.x - dx * (ratio - 1f), pan.y + drag.y - dy * (ratio - 1f))
                                        } else {
                                            pan += drag
                                        }
                                        zoom = newZ
                                        ev.changes.forEach { it.consume() }
                                    } else if (!multi) {
                                        val ch = pressed[0]
                                        if (!moved && (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                            moved = true
                                            if (cluster.isNotEmpty() && curWorld != null) {
                                                draggingVertex = true
                                                dragCluster = cluster
                                                selectedCorner = cluster[0]
                                                dragFinger = ch.position
                                                dragWorld = curWorld
                                                livePlots = startPlots
                                            }
                                        }
                                        if (moved) {
                                            val delta = ch.position - ch.previousPosition
                                            if (draggingVertex && curWorld != null) {
                                                val bs = if (viewSize.width == 0 || viewSize.height == 0) 1f else minOf(viewSize.width / mapW, viewSize.height / mapH) * 0.96f
                                                val eff = (bs * zoom).coerceAtLeast(1e-4f)
                                                curWorld = Offset(
                                                    (curWorld!!.x + delta.x / eff).coerceIn(0f, mapW),
                                                    (curWorld!!.y + delta.y / eff).coerceIn(0f, mapH),
                                                )
                                                dragFinger = ch.position
                                                dragWorld = curWorld
                                                // টানার সময় অন্য প্লট ও বাহু স্থির রাখুন; ছাড়ার পর সব প্লট অটো-অ্যাডজাস্ট হবে
                                                livePlots = moveCluster(startPlots, listOf(cluster[0]), curWorld!!.x, curWorld!!.y)
                                            } else {
                                                pan += delta
                                            }
                                            ch.consume()
                                        }
                                    }
                                }

                                if (draggingVertex && curWorld != null) {
                                    var finalX = curWorld!!.x
                                    var finalY = curWorld!!.y
                                    var snapLabel = ""
                                    if (latestSnapOn) {
                                        val bs = if (viewSize.width == 0 || viewSize.height == 0) 1f else minOf(viewSize.width / mapW, viewSize.height / mapH) * 0.96f
                                        val eff = (bs * zoom).coerceAtLeast(1e-4f)
                                        val rad = (snapScreenPx / eff).coerceIn(1.5f, 12f)
                                        val snap = vm.snapIndex()?.snap(finalX, finalY, rad, excludePlot = cluster[0].first)
                                        if (snap != null && snap.kind != CornerEditor.SnapKind.NONE) {
                                            finalX = snap.x
                                            finalY = snap.y
                                            snapLabel = " · স্ন্যাপ: ${snap.kind.bn}"
                                        }
                                    }
                                    val movedPlots = moveCluster(startPlots, cluster, finalX, finalY)
                                    val weldedRes = com.mouza.vectorizer.core.PlotTopology.weld(
                                        movedPlots,
                                        vertexTol = 4.5f,
                                        edgeTol = 4.5f,
                                        markEdited = false,
                                    )
                                    livePlots = null
                                    dragCluster = emptyList()
                                    dragWorld = null
                                    val juncNote = if (weldedRes.insertedJunctions > 0) " · ${BanglaDigits.toBn(weldedRes.insertedJunctions.toString())} T-জংশন" else ""
                                    val msg = if (cluster.size > 1) {
                                        "${BanglaDigits.toBn(cluster.size.toString())}টি প্লটের সংযোগস্থল অ্যাডজাস্ট হয়েছে$snapLabel$juncNote"
                                    } else {
                                        "কোণা অ্যাডজাস্ট হয়েছে$snapLabel$juncNote"
                                    }
                                    vm.commitLivePlots(weldedRes.plots, msg)
                                } else if (!moved && !multi) {
                                    val now = android.os.SystemClock.uptimeMillis()
                                    if (cluster.isNotEmpty()) {
                                        selectedCorner = cluster[0]
                                        vm.clearToast()
                                    } else if (now - lastTapTime < 280L && (down.position - lastTapPos).getDistance() < 60f) {
                                        zoom = 1f
                                        pan = Offset.Zero
                                    } else {
                                        selectedCorner = null
                                    }
                                    lastTapTime = now
                                    lastTapPos = down.position
                                }
                            }
                        }
                    } else {
                        Modifier
                            .pointerInput(mode) {
                                detectTransformGestures { centroid, drag, gestureZoom, _ ->
                                    val oldZoom = zoom
                                    val newZoom = (zoom * gestureZoom).coerceIn(0.8f, 80f)
                                    val ratio = newZoom / oldZoom
                                    val cx = viewSize.width * 0.5f
                                    val cy = viewSize.height * 0.5f
                                    val dx = centroid.x - cx - pan.x
                                    val dy = centroid.y - cy - pan.y
                                    pan = Offset(
                                        pan.x + drag.x - dx * (ratio - 1f),
                                        pan.y + drag.y - dy * (ratio - 1f),
                                    )
                                    zoom = newZoom
                                }
                            }
                            .pointerInput(mode, mergeFirstId, selectedPlotIds, drawStartPt, viewSize, plots, zoom) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        when (mode) {
                                            CadMapMode.DRAW_EDGE, CadMapMode.FREE_LINE -> {
                                                if (drawStartPt != null) {
                                                    val unitLabel = if (mode == CadMapMode.FREE_LINE) "রেখা" else "বাহু"
                                                    val count = drawChainCount
                                                    drawStartPt = null
                                                    drawChainCount = 0
                                                    vm.showToast(
                                                        if (count > 0) "${BanglaDigits.toBn(count.toString())}টি $unitLabel আঁকা শেষ"
                                                        else "বিন্দু বাতিল করা হয়েছে"
                                                    )
                                                }
                                            }
                                            CadMapMode.DELETE_EDGE, CadMapMode.DELETE_LINE -> Unit
                                            else -> {
                                                zoom = 1f
                                                pan = Offset.Zero
                                            }
                                        }
                                    },
                                    onTap = { pos ->
                                        val wPt = toWorld(pos.x, pos.y)
                                        if (wPt.x !in 0f..mapW || wPt.y !in 0f..mapH) return@detectTapGestures
                                        when (mode) {
                                            CadMapMode.OPEN -> {
                                                val hit = vm.plotAt(wPt.x, wPt.y)
                                                sheetPlotId = hit?.id
                                            }
                                            CadMapMode.MULTI -> {
                                                val hit = vm.plotAt(wPt.x, wPt.y)
                                                if (hit != null) {
                                                    selectedPlotIds = if (hit.id in selectedPlotIds) {
                                                        selectedPlotIds - hit.id
                                                    } else {
                                                        selectedPlotIds + hit.id
                                                    }
                                                    vm.clearToast()
                                                }
                                            }
                                            CadMapMode.FILL -> vm.fillAt(wPt.x, wPt.y)
                                            CadMapMode.MERGE -> {
                                                val first = mergeFirstId
                                                if (first == null) {
                                                    val p = vm.plotAt(wPt.x, wPt.y)
                                                    if (p == null) {
                                                        vm.clearToast()
                                                    } else {
                                                        mergeFirstId = p.id
                                                        vm.showToast("প্রথম প্লট বাছা হয়েছে; এবার পাশের প্লটে ট্যাপ করুন")
                                                    }
                                                } else {
                                                    vm.mergeAt(first, wPt.x, wPt.y)
                                                    mergeFirstId = null
                                                }
                                            }
                                            CadMapMode.DRAW_EDGE -> {
                                                val snapWorldR = (snapScreenPx / effectiveScale).coerceAtLeast(3f)
                                                val snapped = vm.snapIndex()?.snap(wPt.x, wPt.y, snapWorldR, excludePlot = -1)
                                                val sx = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) snapped.x else wPt.x
                                                val sy = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) snapped.y else wPt.y
                                                val start = drawStartPt
                                                if (start == null) {
                                                    drawStartPt = Offset(sx, sy)
                                                    drawChainCount = 0
                                                    val snapLabel = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) " (${snapped.kind.bn})" else ""
                                                    vm.showToast("১ম বিন্দু বসেছে$snapLabel; পরের বিন্দুতে ট্যাপ করুন")
                                                } else {
                                                    val ok = vm.drawEdge(start.x, start.y, sx, sy, snapWorldR)
                                                    if (ok) {
                                                        // একটানা একাধিক বাহু যোগ করার জন্য নতুন বিন্দুটিকে পরের শুরুর বিন্দু করা
                                                        drawStartPt = Offset(sx, sy)
                                                        drawChainCount += 1
                                                    }
                                                }
                                            }
                                            CadMapMode.DELETE_EDGE -> {
                                                val hitWorldR = (vertexHitPx / effectiveScale).coerceAtLeast(4f)
                                                vm.deleteEdgeAt(wPt.x, wPt.y, hitWorldR)
                                            }
                                            CadMapMode.FREE_LINE -> {
                                                val snapWorldR = (snapScreenPx / effectiveScale).coerceAtLeast(3f)
                                                val snapped = vm.snapIndex()?.snap(wPt.x, wPt.y, snapWorldR, excludePlot = -1)
                                                val sx = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) snapped.x else wPt.x
                                                val sy = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) snapped.y else wPt.y
                                                val start = drawStartPt
                                                if (start == null) {
                                                    drawStartPt = Offset(sx, sy)
                                                    drawChainCount = 0
                                                    val snapLabel = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) " (${snapped.kind.bn})" else ""
                                                    vm.showToast("১ম বিন্দু বসেছে$snapLabel; পরের বিন্দুতে ট্যাপ করুন")
                                                } else {
                                                    if (vm.addFreeLine(start.x, start.y, sx, sy)) {
                                                        drawStartPt = Offset(sx, sy)
                                                        drawChainCount += 1
                                                    }
                                                }
                                            }
                                            CadMapMode.DELETE_LINE -> {
                                                val hitWorldR = (vertexHitPx / effectiveScale).coerceAtLeast(4f)
                                                vm.deleteLineAt(wPt.x, wPt.y, hitWorldR)
                                            }
                                            CadMapMode.EDIT_CORNERS -> Unit
                                        }
                                    },
                                )
                            }
                    },
                ),
        ) {
            // মূল ক্যানভাস আঁকা
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (viewSize.width == 0 || viewSize.height == 0) return@Canvas
                val splitX = if (settings.beforeAfter) size.width * settings.splitFraction else 0f

                val drawLeft = toScreenX(0f).roundToInt()
                val drawTop = toScreenY(0f).roundToInt()
                val drawW = (mapW * effectiveScale).roundToInt().coerceAtLeast(1)
                val drawH = (mapH * effectiveScale).roundToInt().coerceAtLeast(1)

                // ১. যদি আগে-পরে মোড চালু থাকে, বাঁ পাশে ১০০% মূল স্ক্যান (+ হাই-রেজ টাইল)
                if (settings.beforeAfter && scanImage != null) {
                    clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                        drawRect(Color(0xFF1A1612))
                        drawImage(
                            image = scanImage,
                            dstOffset = IntOffset(drawLeft, drawTop),
                            dstSize = IntSize(drawW, drawH),
                            alpha = 1f,
                        )
                        hrTile?.let { (img, r) ->
                            val tlX = toScreenX(r[0].toFloat()).roundToInt()
                            val tlY = toScreenY(r[1].toFloat()).roundToInt()
                            val tW = ((r[2] - r[0]) * effectiveScale).roundToInt().coerceAtLeast(1)
                            val tH = ((r[3] - r[1]) * effectiveScale).roundToInt().coerceAtLeast(1)
                            drawImage(
                                image = img,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(img.width, img.height),
                                dstOffset = IntOffset(tlX, tlY),
                                dstSize = IntSize(tW, tH),
                                alpha = 1f,
                            )
                        }
                    }
                }

                // ২. ডান পাশ (বা পুরো পর্দা): ডার্ক CAD ভেক্টর নকশা
                clipRect(
                    left = if (settings.beforeAfter) splitX else 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                ) {
                    drawRect(settings.backgroundColor)

                    if (settings.showScan && scanImage != null && settings.scanOpacity > 0.01f) {
                        drawImage(
                            image = scanImage,
                            dstOffset = IntOffset(drawLeft, drawTop),
                            dstSize = IntSize(drawW, drawH),
                            alpha = settings.scanOpacity,
                        )
                        hrTile?.let { (img, r) ->
                            val tlX = toScreenX(r[0].toFloat()).roundToInt()
                            val tlY = toScreenY(r[1].toFloat()).roundToInt()
                            val tW = ((r[2] - r[0]) * effectiveScale).roundToInt().coerceAtLeast(1)
                            val tH = ((r[3] - r[1]) * effectiveScale).roundToInt().coerceAtLeast(1)
                            drawImage(
                                image = img,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(img.width, img.height),
                                dstOffset = IntOffset(tlX, tlY),
                                dstSize = IntSize(tW, tH),
                                alpha = settings.scanOpacity,
                            )
                        }
                    }

                    // ভিউপোর্ট কালিংয়ের জন্য ওয়ার্ল্ড বাউন্ড
                    val wMin = toWorld(0f, 0f)
                    val wMax = toWorld(size.width, size.height)
                    val strokePx = with(density) { settings.strokeWidth.dp.toPx() }.coerceAtLeast(1.2f)

                    // প্লট-বহির্ভূত মূল রেখা (সূক্ষ্ম ব্যাকগ্রাউন্ড হিসেবে — ডিলিট করলে সাথে সাথে মুছে যাবে)
                    if (settings.showRawLines) {
                        val rawColor = settings.lineColor.copy(alpha = 0.28f)
                        val rawStroke = Stroke(width = (strokePx * 0.7f).coerceAtLeast(1f), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val pth = Path()
                        for (pl in mapLines) {
                            val xy = pl.xy
                            if (xy.size < 4) continue
                            pth.reset()
                            pth.moveTo(toScreenX(xy[0]), toScreenY(xy[1]))
                            var i = 2
                            while (i < xy.size) {
                                pth.lineTo(toScreenX(xy[i]), toScreenY(xy[i + 1]))
                                i += 2
                            }
                            drawPath(pth, rawColor, style = rawStroke)
                        }
                    }

                    // ব্যবহারকারীর আঁকা মুক্ত রেখা (প্লটের ভেতরে ও বাইরে সবসময় স্পষ্ট সায়ান রঙে দৃশ্যমান)
                    if (customLines.isNotEmpty()) {
                        val customStroke = Stroke(width = (strokePx * 1.45f).coerceAtLeast(2.2f), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val cpth = Path()
                        for (pl in customLines) {
                            val xy = pl.xy
                            if (xy.size < 4) continue
                            cpth.reset()
                            cpth.moveTo(toScreenX(xy[0]), toScreenY(xy[1]))
                            var i = 2
                            while (i < xy.size) {
                                cpth.lineTo(toScreenX(xy[i]), toScreenY(xy[i + 1]))
                                i += 2
                            }
                            drawPath(cpth, CadColors.Cyan, style = customStroke)
                        }
                    }

                    // প্লট বহুভুজ
                    val borderStroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val dagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = settings.dagColor.toArgb()
                        textAlign = Paint.Align.CENTER
                        isFakeBoldText = true
                    }
                    val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = settings.areaColor.toArgb()
                        textAlign = Paint.Align.CENTER
                    }
                    val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = settings.sideColor.toArgb()
                        textAlign = Paint.Align.CENTER
                    }

                    val polyPath = Path()
                    val nc = drawContext.canvas.nativeCanvas
                    val drawnSideKeys = HashSet<String>()

                    for (cp in cachedPlots) {
                        if (cp.maxX < wMin.x || cp.minX > wMax.x || cp.maxY < wMin.y || cp.minY > wMax.y) continue
                        val xy = cp.plot.pts
                        val n = xy.size / 2
                        if (n < 3) continue

                        polyPath.reset()
                        polyPath.moveTo(toScreenX(xy[0]), toScreenY(xy[1]))
                        for (i in 1 until n) {
                            polyPath.lineTo(toScreenX(xy[2 * i]), toScreenY(xy[2 * i + 1]))
                        }
                        polyPath.close()

                        val isMultiSelected = cp.plot.id in selectedPlotIds
                        val isHighlighted = cp.plot.id == mergeFirstId || cp.plot.id == sheetPlotId
                        if (isMultiSelected) {
                            drawPath(polyPath, CadColors.Gold.copy(alpha = 0.30f))
                            drawPath(polyPath, CadColors.Gold, style = Stroke(width = strokePx * 2.1f, join = StrokeJoin.Round))
                        } else if (isHighlighted) {
                            drawPath(polyPath, CadColors.Cyan.copy(alpha = 0.28f))
                            drawPath(polyPath, CadColors.Cyan, style = Stroke(width = strokePx * 1.9f, join = StrokeJoin.Round))
                        } else if (settings.colorizePlots) {
                            val tint = CadCanvasSettings.plotTint(cp.plot.id)
                            val fillAlpha = if (settings.isLightBg) 0.26f else 0.22f
                            drawPath(polyPath, tint.copy(alpha = fillAlpha))
                            drawPath(
                                polyPath,
                                tint.copy(alpha = if (settings.isLightBg) 0.90f else 0.85f),
                                style = borderStroke,
                            )
                        } else if (cp.plot.edited) {
                            drawPath(polyPath, CadColors.Emerald.copy(alpha = 0.14f))
                            drawPath(polyPath, settings.lineColor, style = borderStroke)
                        } else {
                            drawPath(polyPath, settings.lineColor, style = borderStroke)
                        }

                        val boxScreenW = (cp.maxX - cp.minX) * effectiveScale
                        val boxScreenH = (cp.maxY - cp.minY) * effectiveScale
                        val minDim = minOf(boxScreenW, boxScreenH)

                        // দাগ নম্বর ও শতক (যথেষ্ট বড় দেখালেই আঁকা হবে যাতে হিজিবিজি না হয়)
                        if (minDim > 22f && (settings.showDags || settings.showArea)) {
                            val cx = toScreenX(cp.cx)
                            val cy = toScreenY(cp.cy)
                            val dagTextSize = (minDim * 0.24f).coerceIn(13f, 40f)
                            val showDagNow = settings.showDags && cp.plot.dag.isNotEmpty()
                            val showAreaNow = settings.showArea && minDim > 42f

                            if (showDagNow) {
                                dagPaint.textSize = dagTextSize
                                val label = BanglaDigits.toBn(cp.plot.dag)
                                val dy = if (showAreaNow) -dagTextSize * 0.15f else dagTextSize * 0.35f
                                nc.drawText(label, cx, cy + dy, dagPaint)
                            }
                            if (showAreaNow) {
                                val areaSize = (dagTextSize * 0.62f).coerceIn(11f, 24f)
                                areaPaint.textSize = areaSize
                                val decText = BanglaDigits.toBn(String.format(Locale.US, "%.2f", cp.areaDecimal)) + " শতক"
                                val dy = if (showDagNow) areaSize * 1.15f else areaSize * 0.35f
                                nc.drawText(decText, cx, cy + dy, areaPaint)
                            }
                        }

                        // বাহুর মাপ (বাহু পর্যাপ্ত লম্বা দেখালে)
                        if (settings.showSides && zoom >= 2.2f) {
                            sidePaint.textSize = (18f + (zoom - 2f).coerceAtMost(6f) * 1.2f).coerceIn(18f, 26f)
                            for (i in 0 until n) {
                                val j = (i + 1) % n
                                val sx0 = toScreenX(xy[2 * i])
                                val sy0 = toScreenY(xy[2 * i + 1])
                                val sx1 = toScreenX(xy[2 * j])
                                val sy1 = toScreenY(xy[2 * j + 1])
                                val segLen = kotlin.math.hypot(sx1 - sx0, sy1 - sy0)
                                if (segLen < 64f) continue
                                val eKey = com.mouza.vectorizer.core.PlotTopology.edgeKey(
                                    xy[2 * i], xy[2 * i + 1], xy[2 * j], xy[2 * j + 1]
                                )
                                if (!drawnSideKeys.add(eKey)) continue
                                var deg = Math.toDegrees(atan2((sy1 - sy0).toDouble(), (sx1 - sx0).toDouble())).toFloat()
                                if (deg > 90f || deg < -90f) deg += 180f
                                val mx = (sx0 + sx1) * 0.5f
                                val my = (sy0 + sy1) * 0.5f
                                val txt = BanglaDigits.toBn(String.format(Locale.US, "%.1f'", cp.sideFt[i]))
                                nc.save()
                                nc.rotate(deg, mx, my)
                                nc.drawText(txt, mx, my - 7f, sidePaint)
                                nc.restore()
                            }
                        }
                    }

                    // সম্পূর্ণ নকশা কোণা এডিট মোডে দৃশ্যমান সব কোণার হ্যান্ডেল (ক্লাস্টার্ড)
                    if (mode == CadMapMode.EDIT_CORNERS) {
                        val seenCounts = HashMap<Long, Int>()
                        val handlePos = HashMap<Long, Offset>()
                        val selWorld = selectedCorner?.let { (pid, vi) ->
                            displayPlots.firstOrNull { it.id == pid }?.let { pl ->
                                if (vi in 0 until pl.n) Offset(pl.pts[2 * vi], pl.pts[2 * vi + 1]) else null
                            }
                        }
                        for (cp in cachedPlots) {
                            if (cp.maxX < wMin.x || cp.minX > wMax.x || cp.maxY < wMin.y || cp.minY > wMax.y) continue
                            val xy = cp.plot.pts
                            val n = xy.size / 2
                            for (i in 0 until n) {
                                val wx = xy[2 * i]
                                val wy = xy[2 * i + 1]
                                if (wx < wMin.x || wx > wMax.x || wy < wMin.y || wy > wMax.y) continue
                                val key = ((wx / 2.5f).roundToInt().toLong() shl 32) xor ((wy / 2.5f).roundToInt().toLong() and 0xffffffffL)
                                seenCounts[key] = (seenCounts[key] ?: 0) + 1
                                handlePos[key] = Offset(wx, wy)
                            }
                        }
                        for ((key, cnt) in seenCounts) {
                            val wp = handlePos[key] ?: continue
                            val sc = Offset(toScreenX(wp.x), toScreenY(wp.y))
                            val isSel = selWorld != null && hypot(wp.x - selWorld.x, wp.y - selWorld.y) <= 2.6f
                            val isShared = cnt > 1
                            if (isShared || isSel) {
                                drawCircle(
                                    color = if (isSel) CadColors.Cyan else CadColors.Emerald,
                                    radius = if (isSel) 15f else 11.5f,
                                    center = sc,
                                    style = Stroke(width = if (isSel) 3.2f else 2.4f),
                                )
                            }
                            drawCircle(Color.White, if (isSel) 8.5f else 6f, sc)
                            drawCircle(
                                color = when {
                                    isSel -> CadColors.Cyan
                                    isShared -> CadColors.Emerald
                                    else -> CadColors.Gold
                                },
                                radius = if (isSel) 6f else 4f,
                                center = sc,
                            )
                        }

                        // কোণা টানার সময় ৪× ম্যাগনিফায়ার লেন্স
                        val dPt = dragWorld
                        if (dPt != null) {
                            val q = Offset(toScreenX(dPt.x), toScreenY(dPt.y))
                            val r = 120f
                            val center = if (dragFinger.x < size.width / 2f) {
                                Offset(size.width - r - 18f, r + 18f)
                            } else {
                                Offset(r + 18f, r + 18f)
                            }
                            val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
                            drawCircle(Color(0xFF0E1219), r + 6f, center)
                            clipPath(clip) {
                                withTransform({ translate(center.x - q.x, center.y - q.y); scale(4f, 4f, pivot = q) }) {
                                    drawRect(settings.backgroundColor)
                                    val crispBg = loupeTile ?: hrTile
                                    if (crispBg != null) {
                                        val (img, r) = crispBg
                                        val tlX = toScreenX(r[0].toFloat()).roundToInt()
                                        val tlY = toScreenY(r[1].toFloat()).roundToInt()
                                        val tW = ((r[2] - r[0]) * effectiveScale).roundToInt().coerceAtLeast(1)
                                        val tH = ((r[3] - r[1]) * effectiveScale).roundToInt().coerceAtLeast(1)
                                        drawImage(
                                            image = img,
                                            srcOffset = IntOffset.Zero,
                                            srcSize = IntSize(img.width, img.height),
                                            dstOffset = IntOffset(tlX, tlY),
                                            dstSize = IntSize(tW, tH),
                                            alpha = 1f,
                                            colorFilter = CadCanvasSettings.LOUPE_INK_BOOST,
                                        )
                                    } else if (scanImage != null) {
                                        drawImage(
                                            image = scanImage,
                                            dstOffset = IntOffset(drawLeft, drawTop),
                                            dstSize = IntSize(drawW, drawH),
                                            alpha = 1f,
                                            colorFilter = CadCanvasSettings.LOUPE_INK_BOOST,
                                        )
                                    }
                                    val magPad = 260f / effectiveScale.coerceAtLeast(0.05f)
                                    for (cp in cachedPlots) {
                                        if (cp.maxX < dPt.x - magPad || cp.minX > dPt.x + magPad || cp.maxY < dPt.y - magPad || cp.minY > dPt.y + magPad) continue
                                        val xy = cp.plot.pts
                                        val n = xy.size / 2
                                        if (n < 3) continue
                                        polyPath.reset()
                                        polyPath.moveTo(toScreenX(xy[0]), toScreenY(xy[1]))
                                        for (i in 1 until n) polyPath.lineTo(toScreenX(xy[2 * i]), toScreenY(xy[2 * i + 1]))
                                        polyPath.close()
                                        val tint = if (settings.colorizePlots) CadCanvasSettings.plotTint(cp.plot.id) else CadColors.Gold
                                        drawPath(polyPath, tint, style = Stroke(width = (strokePx * 0.75f).coerceAtLeast(0.6f)))
                                    }
                                }
                            }
                            drawCircle(CadColors.Emerald, r, center, style = Stroke(4.5f))
                            drawCircle(CadColors.Gold.copy(alpha = 0.7f), r - 7f, center, style = Stroke(1.4f))
                            drawLine(CadColors.Emerald, center - Offset(26f, 0f), center + Offset(26f, 0f), 2.5f)
                            drawLine(CadColors.Emerald, center - Offset(0f, 26f), center + Offset(0f, 26f), 2.5f)
                            drawCircle(CadColors.Gold, 4.5f, center)
                        }
                    }
                }

                // নতুন বাহু / মুক্ত রেখা আঁকার প্রথম বিন্দু (A) চিহ্নিতকারী
                val ds = drawStartPt
                if ((mode == CadMapMode.DRAW_EDGE || mode == CadMapMode.FREE_LINE) && ds != null) {
                    val sp = Offset(toScreenX(ds.x), toScreenY(ds.y))
                    drawCircle(CadColors.Cyan.copy(alpha = 0.25f), radius = 22f, center = sp)
                    drawCircle(CadColors.Cyan, radius = 12f, center = sp, style = Stroke(width = 3f))
                    drawLine(CadColors.Cyan, sp - Offset(26f, 0f), sp + Offset(26f, 0f), strokeWidth = 2f)
                    drawLine(CadColors.Cyan, sp - Offset(0f, 26f), sp + Offset(0f, 26f), strokeWidth = 2f)
                    drawCircle(CadColors.Gold, radius = 5f, center = sp)
                }
            }

            // বাহু / মুক্ত রেখা আঁকার ১ম বিন্দু বাতিল/শেষ চিপ
            if ((mode == CadMapMode.DRAW_EDGE || mode == CadMapMode.FREE_LINE) && drawStartPt != null && !settings.beforeAfter) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CadColors.Surface.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, CadColors.Cyan.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val unitLabel = if (mode == CadMapMode.FREE_LINE) "রেখা" else "বাহু"
                        Text(
                            if (drawChainCount > 0) {
                                "${BanglaDigits.toBn(drawChainCount.toString())}টি $unitLabel যুক্ত · থামাতে ডাবল-ট্যাপ"
                            } else {
                                "১ম বিন্দু বসেছে · পরের বিন্দু (থামাতে ডাবল-ট্যাপ)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = CadColors.Cyan,
                        )
                        TextButton(
                            onClick = {
                                drawStartPt = null
                                drawChainCount = 0
                                vm.clearToast()
                            },
                            modifier = Modifier.testTag("cancel_draw_edge_point"),
                        ) {
                            Text(if (drawChainCount > 0) "শেষ" else "বাতিল", color = CadColors.Coral)
                        }
                    }
                }
            }

            // আগে-পরে ড্র্যাগেবল বিভাজক লাইন ও হ্যান্ডেল
            if (settings.beforeAfter && viewSize.width > 0) {
                val handleX = with(density) { (viewSize.width * settings.splitFraction).toDp() }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .offset(x = handleX - 24.dp)
                        .width(48.dp)
                        .pointerInput(viewSize.width) {
                            detectHorizontalDragGestures { _, dragAmount ->
                                val w = viewSize.width.toFloat().coerceAtLeast(1f)
                                settings = settings.copy(
                                    splitFraction = (settings.splitFraction + dragAmount / w).coerceIn(0.05f, 0.95f),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(2.5.dp)
                            .background(CadColors.Gold),
                    )
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = CircleShape,
                        color = CadColors.Gold,
                        shadowElevation = 6.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.CompareArrows,
                                contentDescription = "আগে-পরে স্লাইডার",
                                tint = CadColors.OnGold,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }

                // বাম ও ডান লেবেল ব্যাজ
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xCC1E1A14),
                    ) {
                        Text(
                            "মূল স্ক্যান",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            color = Color(0xFFF3E6CA),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xCC0D1117),
                        border = BorderStroke(0.6.dp, CadColors.Gold.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            "ডিজিটাল নকশা",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            color = CadColors.Gold,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }

            // উপরের বাম পাশে টোস্ট / মোড হিন্ট পিল
            val hintMsg = toast ?: mode.hint
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                shape = RoundedCornerShape(10.dp),
                color = CadColors.Surface.copy(alpha = 0.9f),
                border = BorderStroke(0.8.dp, if (toast != null) CadColors.Gold else CadColors.Border),
            ) {
                Text(
                    hintMsg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    color = if (toast != null) CadColors.Gold else CadColors.TextPrimary,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // উপরের ডান পাশে ক্যানভাস সেটিংস ও রিসেট জুম ফ্লোটিং বাটন
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CadColors.Surface.copy(alpha = 0.92f),
                    border = BorderStroke(0.8.dp, CadColors.Border),
                ) {
                    IconButton(
                        onClick = { showSettingsSheet = true },
                        modifier = Modifier.testTag("canvas_settings_button"),
                    ) {
                        Icon(
                            Icons.Outlined.Palette,
                            contentDescription = "ক্যানভাস সেটিংস",
                            tint = CadColors.Gold,
                        )
                    }
                }
                if (zoom > 1.05f || pan != Offset.Zero) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CadColors.Surface.copy(alpha = 0.92f),
                        border = BorderStroke(0.8.dp, CadColors.Border),
                    ) {
                        IconButton(
                            onClick = {
                                zoom = 1f
                                pan = Offset.Zero
                            },
                            modifier = Modifier.testTag("canvas_reset_zoom"),
                        ) {
                            Icon(
                                Icons.Outlined.CenterFocusStrong,
                                contentDescription = "পুরো নকশা দেখুন",
                                tint = CadColors.TextPrimary,
                            )
                        }
                    }
                }
            }

            // একাধিক প্লট বাছাই করলে ভাসমান অ্যাকশন বার
            if (mode == CadMapMode.MULTI && selectedPlotIds.isNotEmpty() && !settings.beforeAfter) {
                val selDecimal = remember(cachedPlots, selectedPlotIds) {
                    cachedPlots.filter { it.plot.id in selectedPlotIds }.sumOf { it.areaDecimal }
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = CadColors.Surface.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, CadColors.Gold.copy(alpha = 0.7f)),
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${BanglaDigits.toBn(selectedPlotIds.size.toString())}টি প্লট বাছা · ${BanglaDigits.toBn(String.format(Locale.US, "%.2f", selDecimal))} শতক",
                                color = CadColors.Gold,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            TextButton(
                                onClick = { selectedPlotIds = emptySet() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("batch_clear_selection"),
                            ) {
                                Text("বাদ দিন", color = CadColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    val (_, mergedId) = vm.mergeSelectedPlots(selectedPlotIds)
                                    if (mergedId != null) selectedPlotIds = setOf(mergedId)
                                },
                                enabled = selectedPlotIds.size >= 2,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = CadColors.GoldSoft,
                                    contentColor = CadColors.Gold,
                                ),
                                modifier = Modifier.weight(1f).testTag("batch_merge_button"),
                            ) {
                                Icon(Icons.Outlined.MergeType, contentDescription = "জোড়া", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("জোড়া", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                            }
                            FilledTonalButton(
                                onClick = { showBatchStraightenConfirm = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = CadColors.SurfaceHighest,
                                    contentColor = CadColors.Cyan,
                                ),
                                modifier = Modifier.weight(1f).testTag("batch_straighten_button"),
                            ) {
                                Icon(Icons.Outlined.AutoFixHigh, contentDescription = "সোজা করো", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("সোজা", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                            }
                            Box {
                                FilledTonalButton(
                                    onClick = { showKindMenu = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = CadColors.SurfaceHighest,
                                        contentColor = CadColors.TextPrimary,
                                    ),
                                    modifier = Modifier.testTag("batch_kind_button"),
                                ) {
                                    Icon(Icons.Outlined.Category, contentDescription = "ধরন", modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = showKindMenu, onDismissRequest = { showKindMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("সাধারণ প্লট হিসেবে") },
                                        onClick = {
                                            showKindMenu = false
                                            vm.setPlotsKind(selectedPlotIds, PlotKind.PLOT)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("রাস্তা/খাল হিসেবে") },
                                        onClick = {
                                            showKindMenu = false
                                            vm.setPlotsKind(selectedPlotIds, PlotKind.STRIP)
                                        },
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = { showBatchDeleteConfirm = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = CadColors.Coral.copy(alpha = 0.16f),
                                    contentColor = CadColors.Coral,
                                ),
                                modifier = Modifier.testTag("batch_delete_button"),
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "বাদ দিন", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // সম্পূর্ণ নকশা কোণা এডিটের ভাসমান টুলবার
            if (mode == CadMapMode.EDIT_CORNERS && !settings.beforeAfter) {
                val sel = selectedCorner
                val selPlot = sel?.let { (pid, _) -> displayPlots.firstOrNull { it.id == pid } }
                val selCluster = remember(sel, displayPlots) {
                    if (sel != null && selPlot != null && sel.second in 0 until selPlot.n) {
                        val ox = selPlot.pts[2 * sel.second]
                        val oy = selPlot.pts[2 * sel.second + 1]
                        listOf(sel) + CornerEditor.sharedCorners(displayPlots, sel.first, ox, oy, tol = 2.5f)
                    } else emptyList()
                }
                val selLabel = if (selPlot != null) {
                    if (selPlot.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(selPlot.dag)}" else "প্লট ${BanglaDigits.toBn(selPlot.id.toString())}"
                } else ""

                CadVertexEditBar(
                    hasSelection = sel != null && selPlot != null,
                    selectedPlotLabel = selLabel,
                    sharedCount = selCluster.size,
                    canDelete = selPlot != null && selPlot.n > 3,
                    snapOn = editSnapOn,
                    onToggleSnap = { editSnapOn = !editSnapOn },
                    onInsertCorner = {
                        if (sel != null && selPlot != null && sel.second in 0 until selPlot.n) {
                            val edge = sel.second
                            val j = (edge + 1) % selPlot.n
                            val mx = (selPlot.pts[2 * edge] + selPlot.pts[2 * j]) * 0.5f
                            val my = (selPlot.pts[2 * edge + 1] + selPlot.pts[2 * j + 1]) * 0.5f
                            val updated = plots.map { pl ->
                                if (pl.id == selPlot.id) {
                                    pl.copy(
                                        pts = CornerEditor.insertOnEdge(pl.pts, edge, mx, my),
                                        sideOverrideFt = CornerEditor.remapSidesInsert(pl.sideOverrideFt, edge),
                                        diagOverrideFt = emptyMap(),
                                        edited = true,
                                    )
                                } else pl
                            }
                            vm.commitLivePlots(updated, "নতুন কোণা যোগ করা হয়েছে")
                            selectedCorner = selPlot.id to (edge + 1)
                        }
                    },
                    onDeleteCorner = {
                        if (sel != null && selPlot != null && selPlot.n > 3 && sel.second in 0 until selPlot.n) {
                            val v = sel.second
                            val ox = selPlot.pts[2 * v]
                            val oy = selPlot.pts[2 * v + 1]
                            val clusterMap = selCluster.groupBy({ it.first }, { it.second })
                            val rawUpdated = plots.map { pl ->
                                val vids = clusterMap[pl.id]
                                if (vids == null || pl.n <= 3) pl
                                else {
                                    var cur = pl
                                    for (vi in vids.sortedDescending()) {
                                        if (cur.n <= 3 || vi !in 0 until cur.n) continue
                                        cur = cur.copy(
                                            pts = CornerEditor.deleteVertex(cur.pts, vi),
                                            sideOverrideFt = CornerEditor.remapSidesDelete(cur.sideOverrideFt, vi, cur.n),
                                            diagOverrideFt = emptyMap(),
                                            edited = true,
                                        )
                                    }
                                    cur
                                }
                            }
                            val weldedRes = com.mouza.vectorizer.core.PlotTopology.weld(
                                rawUpdated,
                                vertexTol = 4.5f,
                                edgeTol = 4.5f,
                                markEdited = false,
                            )
                            val updatedPlot = weldedRes.plots.firstOrNull { it.id == selPlot.id }
                            selectedCorner = if (updatedPlot != null && updatedPlot.n > 0) {
                                // ডিলিট করা অবস্থানের সবচেয়ে কাছের কোণাটি অটো-সিলেক্ট
                                var bestI = 0
                                var bestD = Float.MAX_VALUE
                                for (k in 0 until updatedPlot.n) {
                                    val d = kotlin.math.hypot(updatedPlot.pts[2 * k] - ox, updatedPlot.pts[2 * k + 1] - oy)
                                    if (d < bestD) { bestD = d; bestI = k }
                                }
                                updatedPlot.id to bestI
                            } else null
                            val juncNote = if (weldedRes.insertedJunctions > 0) " (${BanglaDigits.toBn(weldedRes.insertedJunctions.toString())} T-জংশন)" else ""
                            vm.commitLivePlots(weldedRes.plots, "কোণা বাদ ও অটো-অ্যাডজাস্ট হয়েছে$juncNote")
                        }
                    },
                    onNudge = { dx, dy ->
                        if (selCluster.isNotEmpty() && selPlot != null && sel != null && sel.second in 0 until selPlot.n) {
                            val nx = (selPlot.pts[2 * sel.second] + dx).coerceIn(0f, mapW)
                            val ny = (selPlot.pts[2 * sel.second + 1] + dy).coerceIn(0f, mapH)
                            val movedPlots = moveCluster(plots, selCluster, nx, ny)
                            val welded = com.mouza.vectorizer.core.PlotTopology.weld(movedPlots, vertexTol = 4.0f, edgeTol = 4.0f).plots
                            vm.commitLivePlots(welded)
                        }
                    },
                    onClearSelection = { selectedCorner = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        // স্ট্যাটাস স্ট্রিপ: মোট প্লট ও মোট শতক
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = CadColors.Surface,
            border = BorderStroke(0.5.dp, CadColors.Border),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "${BanglaDigits.toBn(plots.size.toString())}টি প্লট · মোট ${BanglaDigits.toBn(String.format(Locale.US, "%,.2f", totalDecimal))} শতক",
                    color = CadColors.TextPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (settings.beforeAfter) {
                    Text(
                        "আগে-পরে চালু",
                        color = CadColors.Gold,
                        style = MaterialTheme.typography.labelSmall,
                    )
                } else {
                    Text(
                        "জুম ${BanglaDigits.toBn(String.format(Locale.US, "%.1f", zoom))}×",
                        color = CadColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        // নিচের কমপ্যাক্ট লেয়ার ও টুলবার (Area Expert স্টাইল)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0E1219))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (uncertainCount > 0) {
                CadToolbarAction(
                    icon = Icons.Outlined.FactCheck,
                    label = "দেখে নিন (${BanglaDigits.toBn(uncertainCount.toString())})",
                    active = true,
                    activeColor = CadColors.Gold,
                    isHighlighted = true,
                    testTag = "toolbar_review_dags",
                    onClick = { showReviewDialog = true },
                )
            }
            CadToolbarAction(
                icon = Icons.Outlined.Image,
                label = "মূল স্ক্যান",
                active = settings.showScan,
                enabled = scanImage != null,
                testTag = "toolbar_toggle_scan",
                onClick = { settings = settings.copy(showScan = !settings.showScan) },
            )
            CadToolbarAction(
                icon = Icons.Outlined.Compare,
                label = "আগে-পরে",
                active = settings.beforeAfter,
                enabled = scanImage != null,
                testTag = "toolbar_before_after",
                onClick = { settings = settings.copy(beforeAfter = !settings.beforeAfter) },
            )
            CadToolbarAction(
                icon = Icons.Outlined.ColorLens,
                label = "রঙিন",
                active = settings.colorizePlots,
                testTag = "toolbar_toggle_colorize",
                onClick = { settings = settings.copy(colorizePlots = !settings.colorizePlots) },
            )
            CadToolbarAction(
                icon = Icons.Outlined.Tag,
                label = "নম্বর",
                active = settings.showDags,
                testTag = "toolbar_toggle_dags",
                onClick = { settings = settings.copy(showDags = !settings.showDags) },
            )
            CadToolbarAction(
                icon = Icons.Outlined.SquareFoot,
                label = "শতক",
                active = settings.showArea,
                testTag = "toolbar_toggle_area",
                onClick = { settings = settings.copy(showArea = !settings.showArea) },
            )
            CadToolbarAction(
                icon = Icons.Outlined.Straighten,
                label = "বাহুর মাপ",
                active = settings.showSides,
                testTag = "toolbar_toggle_sides",
                onClick = {
                    val next = !settings.showSides
                    settings = settings.copy(showSides = next)
                    if (next && zoom < 2.2f) {
                        zoom = 2.6f
                    }
                },
            )
            CadToolbarAction(
                icon = Icons.Outlined.Tune,
                label = "সেটিংস",
                active = showSettingsSheet,
                testTag = "toolbar_settings",
                onClick = { showSettingsSheet = true },
            )
        }
    }

    if (showSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            containerColor = CadColors.Surface,
            contentColor = CadColors.TextPrimary,
        ) {
            CanvasSettingsSheetContent(
                settings = settings,
                hasScan = scanImage != null,
                onChange = { settings = it },
                onDone = { showSettingsSheet = false },
            )
        }
    }

    if (showReviewDialog) {
        DagReviewDialog(
            vm = vm,
            mapWidth = result.width,
            mapHeight = result.height,
            onDismiss = { showReviewDialog = false },
        )
    }

    val orderedPlots = remember(plots) { plots.sortedBy { it.id } }
    val activeIdx = sheetPlotId?.let { id -> orderedPlots.indexOfFirst { it.id == id } } ?: -1
    val activeSheetPlot = if (activeIdx >= 0) orderedPlots[activeIdx] else null
    if (activeSheetPlot != null) {
        PlotInfoSheet(
            vm = vm,
            plot = activeSheetPlot,
            mapWidth = result.width,
            mapHeight = result.height,
            onDismiss = { sheetPlotId = null },
            onOpenEditor = {
                val id = activeSheetPlot.id
                sheetPlotId = null
                vm.openPlot(id)
            },
            currentIndex = activeIdx,
            totalCount = orderedPlots.size,
            onPrev = if (activeIdx > 0) ({ sheetPlotId = orderedPlots[activeIdx - 1].id }) else null,
            onNext = if (activeIdx < orderedPlots.lastIndex) ({ sheetPlotId = orderedPlots[activeIdx + 1].id }) else null,
        )
    }

    if (showBatchDeleteConfirm) {
        val countBn = BanglaDigits.toBn(selectedPlotIds.size.toString())
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            containerColor = CadColors.Surface,
            titleContentColor = CadColors.TextPrimary,
            textContentColor = CadColors.TextSecondary,
            title = { Text("${countBn}টি প্লট বাদ দেবেন?") },
            text = { Text("ভুল করে বাদ পড়লে উপরের আনডু বাটনে চাপলেই সাথে সাথে ফিরে আসবে।") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deletePlots(selectedPlotIds)
                        selectedPlotIds = emptySet()
                        showBatchDeleteConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CadColors.Coral, contentColor = CadColors.OnGold),
                    modifier = Modifier.testTag("confirm_batch_delete"),
                ) { Text("বাদ দিন") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("না") }
            },
        )
    }

    if (showBatchStraightenConfirm) {
        val countBn = BanglaDigits.toBn(selectedPlotIds.size.toString())
        AlertDialog(
            onDismissRequest = { showBatchStraightenConfirm = false },
            containerColor = CadColors.Surface,
            titleContentColor = CadColors.TextPrimary,
            textContentColor = CadColors.TextSecondary,
            title = { Text("${countBn}টি প্লট সোজা করবেন?") },
            text = { Text("সোজা রেখার ওপর থাকা বাড়তি কোণাগুলো একসাথে বাদ যাবে। প্রয়োজনে আনডু করতে পারবেন।") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.straightenPlots(selectedPlotIds)
                        showBatchStraightenConfirm = false
                    },
                    modifier = Modifier.testTag("confirm_batch_straighten"),
                ) { Text("হ্যাঁ, সোজা করুন") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchStraightenConfirm = false }) { Text("না") }
            },
        )
    }
}

@Composable
private fun CadToolbarAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    activeColor: Color = CadColors.Gold,
    isHighlighted: Boolean = false,
    testTag: String,
    onClick: () -> Unit,
) {
    val bg = when {
        isHighlighted -> activeColor
        active -> activeColor.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val tint = when {
        !enabled -> CadColors.TextMuted.copy(alpha = 0.5f)
        isHighlighted -> CadColors.OnGold
        active -> activeColor
        else -> CadColors.TextSecondary
    }
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = if (active && !isHighlighted) BorderStroke(0.8.dp, activeColor.copy(alpha = 0.45f)) else null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
            Text(
                label,
                color = tint,
                fontSize = 11.sp,
                fontWeight = if (active || isHighlighted) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CanvasSettingsSheetContent(
    settings: CadCanvasSettings,
    hasScan: Boolean,
    onChange: (CadCanvasSettings) -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("ক্যানভাস সেটিংস", style = MaterialTheme.typography.titleLarge, color = CadColors.TextPrimary)

        // পেছনের রঙ
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("পেছনের রঙ", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CadCanvasSettings.BG_SWATCHES.forEach { (name, color) ->
                    val selected = settings.backgroundColor == color
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val nextLine = if (name == "কাগজ" && settings.lineColor == CadColors.Gold) {
                                    Color(0xFF111827)
                                } else if (name != "কাগজ" && settings.lineColor == Color(0xFF111827)) {
                                    CadColors.Gold
                                } else settings.lineColor
                                val nextDag = if (name == "কাগজ") Color(0xFF1E293B) else Color(0xFFFFE58F)
                                val nextArea = if (name == "কাগজ") Color(0xFF047857) else Color(0xFF94A3B8)
                                onChange(
                                    settings.copy(
                                        backgroundColor = color,
                                        lineColor = nextLine,
                                        dagColor = nextDag,
                                        areaColor = nextArea,
                                    ),
                                )
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = color,
                        border = BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) CadColors.Gold else CadColors.Border,
                        ),
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                name,
                                color = if (name == "কাগজ") Color(0xFF111827) else CadColors.TextPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }

        // মূল নকশার স্বচ্ছতা (Opacity)
        if (hasScan) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("পেছনের মূল নকশা কতটা স্পষ্ট", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
                    Text(
                        "${BanglaDigits.toBn((settings.scanOpacity * 100).roundToInt().toString())}%",
                        color = CadColors.Gold,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Slider(
                    value = settings.scanOpacity,
                    onValueChange = { onChange(settings.copy(scanOpacity = it, showScan = it > 0.02f)) },
                    valueRange = 0f..1f,
                )
            }
        }

        // লাইনের রঙ
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("লাইনের রঙ", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CadCanvasSettings.LINE_SWATCHES.forEach { c ->
                    ColorDot(
                        color = c,
                        selected = settings.lineColor == c,
                        onClick = { onChange(settings.copy(lineColor = c)) },
                    )
                }
            }
        }

        // দাগ নম্বরের রঙ
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("নম্বরের রঙ", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CadCanvasSettings.TEXT_SWATCHES.forEach { c ->
                    ColorDot(
                        color = c,
                        selected = settings.dagColor == c,
                        onClick = { onChange(settings.copy(dagColor = c)) },
                    )
                }
            }
        }

        // লাইনের পুরুত্ব
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("রেখার পুরুত্ব", style = MaterialTheme.typography.labelLarge, color = CadColors.TextSecondary)
                Text(
                    BanglaDigits.toBn(String.format(Locale.US, "%.1f", settings.strokeWidth)),
                    color = CadColors.Gold,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Slider(
                value = settings.strokeWidth,
                onValueChange = { onChange(settings.copy(strokeWidth = it)) },
                valueRange = 0.8f..3.0f,
            )
        }

        // প্রতিটি প্লটে আলাদা রঙ টগল
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("প্রতিটি প্লটে আলাদা রঙ", style = MaterialTheme.typography.bodyMedium, color = CadColors.TextPrimary)
            Switch(
                checked = settings.colorizePlots,
                onCheckedChange = { onChange(settings.copy(colorizePlots = it)) },
                modifier = Modifier.testTag("settings_toggle_colorize"),
            )
        }

        // অতিরিক্ত রেখা টগল
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("অমিলিত অতিরিক্ত রেখা দেখান", style = MaterialTheme.typography.bodyMedium, color = CadColors.TextPrimary)
            Switch(
                checked = settings.showRawLines,
                onCheckedChange = { onChange(settings.copy(showRawLines = it)) },
            )
        }

        Button(
            onClick = onDone,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text("ঠিক আছে", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(34.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) CadColors.Gold else CadColors.Border,
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
    )
}
