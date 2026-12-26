package com.mouza.vectorizer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.MainViewModel
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CadMapCanvas(
    vm: MainViewModel,
    result: MapResult,
    isFullScreen: Boolean = false,
    onOpenReview: () -> Unit,
    onExportClick: () -> Unit = {},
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
    val splitState = remember { mutableFloatStateOf(0.5f) }
    val drawScratch = remember { CadDrawScratch() }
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
    var selectedCorner by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var dragCluster by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }
    var dragFinger by remember { mutableStateOf(Offset.Zero) }
    var dragWorld by remember { mutableStateOf<Offset?>(null) }
    var editSnapOn by remember { mutableStateOf(true) }
    var drawStartPt by remember { mutableStateOf<Offset?>(null) }
    var curveCtrlPt by remember { mutableStateOf<Offset?>(null) }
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

    val vp = CadDrawViewport(mapW, mapH, viewSize, zoom, pan)
    val effectiveScale = vp.effectiveScale
    fun toWorld(sx: Float, sy: Float): Offset = vp.toWorld(sx, sy)

    val scanImage = remember(scanBmp) { scanBmp?.asImageBitmap() }
    var hrTile by remember(result.width, result.height, scanBmp) { mutableStateOf<Pair<ImageBitmap, IntArray>?>(null) }
    var loupeTile by remember(result.width, result.height, scanBmp) { mutableStateOf<Pair<ImageBitmap, IntArray>?>(null) }

    // জুম >= ১.৮× হলে শুধু দৃশ্যমান অংশের হাই-রেজ ক্রপ লোড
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

    // কোণা টানার সময় ম্যাগনিফাইং গ্লাসের জন্য ছোট হাই-রেজ ক্রপ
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
        // ফুল-স্ক্রিন মোডে এডিট মোড স্ট্রিপ লুকিয়ে পুরো জায়গা ক্যানভাসকে দেওয়া
        AnimatedVisibility(
            visible = !isFullScreen,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            CadModeStrip(
                mode = mode,
                onSelectMode = { m ->
                    mode = m
                    mergeFirstId = null
                    livePlots = null
                    dragCluster = emptyList()
                    dragWorld = null
                    if (m != CadMapMode.MULTI) selectedPlotIds = emptySet()
                    if (m != CadMapMode.EDIT_CORNERS) selectedCorner = null
                    if (m != CadMapMode.DRAW_EDGE && m != CadMapMode.FREE_LINE && m != CadMapMode.CURVE_LINE) {
                        drawStartPt = null
                        curveCtrlPt = null
                        drawChainCount = 0
                    } else if (m != CadMapMode.CURVE_LINE) {
                        curveCtrlPt = null
                    }
                    vm.clearToast()
                },
                onWeldBorders = {
                    livePlots = null; dragCluster = emptyList(); dragWorld = null
                    selectedCorner = null; drawStartPt = null; curveCtrlPt = null
                    vm.weldSharedBorders()
                },
            )
        }

        val vertexHitPx = with(density) { 22.dp.toPx() }
        val snapScreenPx = with(density) { 18.dp.toPx() }
        val strokePx = with(density) { settings.strokeWidth.dp.toPx() }.coerceAtLeast(1.2f)
        val latestPlots by rememberUpdatedState(plots)
        val latestZoom by rememberUpdatedState(zoom)
        val latestPan by rememberUpdatedState(pan)
        val latestViewSize by rememberUpdatedState(viewSize)
        val latestSnapOn by rememberUpdatedState(editSnapOn)

        fun hitVertexCluster(pos: Offset, list: List<Plot>, z: Float, p: Offset, vs: IntSize) =
            CadMapGestureHelper.hitVertexCluster(pos, list, mapW, mapH, z, p, vs, vertexHitPx)

        fun moveCluster(base: List<Plot>, cluster: List<Pair<Int, Int>>, nx: Float, ny: Float) =
            CadMapGestureHelper.moveCluster(base, cluster, nx, ny)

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
                            .pointerInput(mode, mergeFirstId, selectedPlotIds, drawStartPt, curveCtrlPt, viewSize, plots, zoom) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        when (mode) {
                                            CadMapMode.DRAW_EDGE, CadMapMode.FREE_LINE, CadMapMode.CURVE_LINE -> {
                                                if (drawStartPt != null || curveCtrlPt != null) {
                                                    val unitLabel = when (mode) {
                                                        CadMapMode.FREE_LINE -> "রেখা"
                                                        CadMapMode.CURVE_LINE -> "বক্র রেখা"
                                                        else -> "বাহু"
                                                    }
                                                    val count = drawChainCount
                                                    drawStartPt = null; curveCtrlPt = null; drawChainCount = 0
                                                    vm.showToast(if (count > 0) "${BanglaDigits.toBn(count.toString())}টি $unitLabel আঁকা শেষ" else "বিন্দু বাতিল করা হয়েছে")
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
                                            CadMapMode.CURVE_LINE -> {
                                                val snapWorldR = (snapScreenPx / effectiveScale).coerceAtLeast(3f)
                                                val snapped = vm.snapIndex()?.snap(wPt.x, wPt.y, snapWorldR, excludePlot = -1)
                                                val pt = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) Offset(snapped.x, snapped.y) else wPt
                                                val snapNote = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) " (${snapped.kind.bn})" else ""
                                                when {
                                                    drawStartPt == null -> {
                                                        drawStartPt = pt; curveCtrlPt = null
                                                        vm.showToast("১ম বিন্দু বসেছে$snapNote; মাঝের বাঁকে ট্যাপ করুন")
                                                    }
                                                    curveCtrlPt == null -> {
                                                        curveCtrlPt = pt
                                                        vm.showToast("বাঁক বসেছে$snapNote; শেষ বিন্দুতে ট্যাপ করুন")
                                                    }
                                                    else -> {
                                                        val xy = CadCurveHelper.sampleQuadraticBezier(drawStartPt!!, curveCtrlPt!!, pt, 24)
                                                        if (vm.addFreeCurve(xy)) drawChainCount += 1
                                                        drawStartPt = null; curveCtrlPt = null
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
            // মূল ক্যানভাস আঁকা (drawScratch পুনঃব্যবহার ও splitState সরাসরি draw phase-এ পড়া হয়)
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (viewSize.width == 0 || viewSize.height == 0) return@Canvas
                drawCadMapScene(
                    vp = vp,
                    settings = settings,
                    splitFraction = splitState.floatValue,
                    mode = mode,
                    strokePx = strokePx,
                    scratch = drawScratch,
                    scanImage = scanImage,
                    hrTile = hrTile,
                    loupeTile = loupeTile,
                    mapLines = mapLines,
                    customLines = customLines,
                    cachedPlots = cachedPlots,
                    displayPlots = displayPlots,
                    selectedPlotIds = selectedPlotIds,
                    mergeFirstId = mergeFirstId,
                    sheetPlotId = sheetPlotId,
                    selectedCorner = selectedCorner,
                    dragWorld = dragWorld,
                    dragFinger = dragFinger,
                    drawStartPt = drawStartPt,
                    curveCtrlPt = curveCtrlPt,
                )
            }

            if ((mode == CadMapMode.DRAW_EDGE || mode == CadMapMode.FREE_LINE || mode == CadMapMode.CURVE_LINE) && drawStartPt != null && !settings.beforeAfter) {
                CadDrawChainChip(
                    mode = mode,
                    drawChainCount = drawChainCount,
                    curveHasCtrl = curveCtrlPt != null,
                    onStop = { drawStartPt = null; curveCtrlPt = null; drawChainCount = 0; vm.clearToast() },
                )
            }

            if (settings.beforeAfter && viewSize.width > 0) {
                CadBeforeAfterOverlay(
                    viewSize = viewSize,
                    splitState = splitState,
                )
            }

            CadTopHintPill(
                hintMsg = toast ?: mode.hint,
                isToast = toast != null,
            )

            CadFloatingButtonStack(
                canUndo = canUndo,
                canRedo = canRedo,
                showFitButton = zoom > 1.05f || pan != Offset.Zero,
                onUndo = { vm.undoPlots(); mergeFirstId = null; drawStartPt = null; curveCtrlPt = null },
                onRedo = { vm.redoPlots(); mergeFirstId = null; drawStartPt = null; curveCtrlPt = null },
                onZoomIn = { zoom = (zoom * 1.38f).coerceIn(0.8f, 80f) },
                onZoomOut = { zoom = (zoom * 0.72f).coerceIn(0.8f, 80f) },
                onFit = { zoom = 1f; pan = Offset.Zero },
                onOpenSettings = { showSettingsSheet = true },
            )

            // একাধিক প্লট বাছাই করলে ভাসমান অ্যাকশন বার
            if (mode == CadMapMode.MULTI && selectedPlotIds.isNotEmpty() && !settings.beforeAfter) {
                val selDecimal = remember(cachedPlots, selectedPlotIds) {
                    cachedPlots.filter { it.plot.id in selectedPlotIds }.sumOf { it.areaDecimal }
                }
                CadMultiSelectBar(
                    selectedCount = selectedPlotIds.size,
                    selDecimal = selDecimal,
                    showKindMenu = showKindMenu,
                    onShowKindMenuChange = { showKindMenu = it },
                    onClear = { selectedPlotIds = emptySet() },
                    onMerge = {
                        val (_, mergedId) = vm.mergeSelectedPlots(selectedPlotIds)
                        if (mergedId != null) selectedPlotIds = setOf(mergedId)
                    },
                    onStraighten = { showBatchStraightenConfirm = true },
                    onSetKind = { k -> vm.setPlotsKind(selectedPlotIds, k) },
                    onDelete = { showBatchDeleteConfirm = true },
                )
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
                            val (updated, nextSel) = CadMapGestureHelper.insertCorner(plots, selPlot, sel.second)
                            vm.commitLivePlots(updated, "নতুন কোণা যোগ করা হয়েছে")
                            selectedCorner = nextSel
                        }
                    },
                    onDeleteCorner = {
                        if (sel != null && selPlot != null && selPlot.n > 3 && sel.second in 0 until selPlot.n) {
                            val res = CadMapGestureHelper.deleteCorner(plots, selPlot, sel.second, selCluster)
                            selectedCorner = res.nextSelection
                            vm.commitLivePlots(res.plots, res.message)
                        }
                    },
                    onNudge = { dx, dy ->
                        if (selCluster.isNotEmpty() && selPlot != null && sel != null && sel.second in 0 until selPlot.n) {
                            vm.commitLivePlots(CadMapGestureHelper.nudgeCorner(plots, selCluster, selPlot, sel.second, dx, dy, mapW, mapH))
                        }
                    },
                    onClearSelection = { selectedCorner = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        // নিচের টুলবার ও ক্রসফেড স্লাইডার (ফুল-স্ক্রিন মোডে মসৃণভাবে লুকিয়ে যায়)
        AnimatedVisibility(
            visible = !isFullScreen,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (scanImage != null && settings.showScan && !settings.beforeAfter) {
                    MouzaCrossfadeBar(
                        opacity = settings.scanOpacity,
                        onOpacityChange = { op -> settings = settings.copy(scanOpacity = op, showScan = op > 0.01f) },
                    )
                }

                // স্ট্যাটাস স্ট্রিপ: মোট প্লট ও মোট শতক
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = CadColors.SoftCanvasTint,
                    border = BorderStroke(0.5.dp, CadColors.Border),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${BanglaDigits.toBn(plots.size.toString())}টি প্লট · মোট ${BanglaDigits.toBn(String.format(Locale.US, "%,.2f", totalDecimal))} শতক",
                            color = CadColors.Navy,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        if (settings.beforeAfter) {
                            Text(
                                "আগে-পরে চালু",
                                color = CadColors.Emerald,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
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

                CadCanvasBottomToolbar(
                    uncertainCount = uncertainCount,
                    hasScan = scanImage != null,
                    settings = settings,
                    showSettingsSheet = showSettingsSheet,
                    onOpenReview = { showReviewDialog = true },
                    onToggleScan = {
                        val next = !settings.showScan
                        settings = settings.copy(
                            showScan = next,
                            scanOpacity = if (next && settings.scanOpacity < 0.05f) 0.45f else settings.scanOpacity,
                        )
                    },
                    onToggleBeforeAfter = { settings = settings.copy(beforeAfter = !settings.beforeAfter) },
                    onToggleColorize = { settings = settings.copy(colorizePlots = !settings.colorizePlots) },
                    onToggleDags = { settings = settings.copy(showDags = !settings.showDags) },
                    onToggleArea = { settings = settings.copy(showArea = !settings.showArea) },
                    onToggleSides = {
                        val next = !settings.showSides
                        settings = settings.copy(showSides = next)
                        if (next && zoom < 2.2f) zoom = 2.6f
                    },
                    onOpenSettings = { showSettingsSheet = true },
                    onExportClick = onExportClick,
                )
            }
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

    CadBatchConfirmDialogs(
        selectedCount = selectedPlotIds.size,
        showDelete = showBatchDeleteConfirm,
        showStraighten = showBatchStraightenConfirm,
        onDismissDelete = { showBatchDeleteConfirm = false },
        onConfirmDelete = {
            vm.deletePlots(selectedPlotIds)
            selectedPlotIds = emptySet()
            showBatchDeleteConfirm = false
        },
        onDismissStraighten = { showBatchStraightenConfirm = false },
        onConfirmStraighten = {
            vm.straightenPlots(selectedPlotIds)
            showBatchStraightenConfirm = false
        },
    )
}

