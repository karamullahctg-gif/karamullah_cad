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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    var mode by remember { mutableStateOf(CadMapMode.fromSavedName(vm.mapModeName)) }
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
    var vertexChain by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var chainPickMode by remember { mutableStateOf(false) }
    var editCardOpen by remember { mutableStateOf(false) }
    var eraseChain by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var freePoints by remember(result.width, result.height) { mutableStateOf<List<Offset>>(emptyList()) }
    var editOpRunning by remember { mutableStateOf(false) }

    LaunchedEffect(plots) {
        val valid = plots.map { it.id }.toSet()
        if (selectedPlotIds.any { it !in valid }) selectedPlotIds = selectedPlotIds.intersect(valid)
        selectedCorner?.let { (pid, vi) ->
            val p = plots.firstOrNull { it.id == pid }
            if (p == null || vi !in 0 until p.n) selectedCorner = null
        }
        if (freePoints.isNotEmpty()) freePoints = CadVertexChainHelper.pruneAttachedPoints(freePoints, plots)
    }

    val displayPlots = livePlots ?: plots
    val ftPerPx = scaleState.ftPerPx(result.mmPerPx)
    val plotCacheHolder = remember { PlotCacheHolder() }
    val (cachedPlots, totalDecimal) = remember(displayPlots, ftPerPx) { plotCacheHolder.get(displayPlots, ftPerPx) }
    val cachedMapLines = remember(mapLines) { buildLineCache(mapLines) }
    val cachedCustomLines = remember(customLines) { buildLineCache(customLines) }
    val uiScope = rememberCoroutineScope()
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
        kotlinx.coroutines.delay(180)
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
        if (mode != CadMapMode.EDIT || dPt == null || viewSize.width == 0) {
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
                    mode = m; mergeFirstId = null; livePlots = null; dragCluster = emptyList(); dragWorld = null
                    if (m != CadMapMode.MULTI) selectedPlotIds = emptySet()
                    if (m != CadMapMode.EDIT) { selectedCorner = null; vertexChain = emptyList(); chainPickMode = false; editCardOpen = false }
                    if (m != CadMapMode.ERASE) eraseChain = emptyList()
                    if (m != CadMapMode.DRAW_EDGE && m != CadMapMode.FREE_LINE && m != CadMapMode.CURVE_LINE) {
                        drawStartPt = null; curveCtrlPt = null; drawChainCount = 0
                    } else if (m != CadMapMode.CURVE_LINE) curveCtrlPt = null
                    vm.clearToast()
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
        val latestMergeFirst by rememberUpdatedState(mergeFirstId)
        val latestSelectedIds by rememberUpdatedState(selectedPlotIds)
        val latestDrawStart by rememberUpdatedState(drawStartPt)
        val latestCurveCtrl by rememberUpdatedState(curveCtrlPt)
        val latestVp by rememberUpdatedState(vp)
        val latestChainPick by rememberUpdatedState(chainPickMode)
        val latestVertexChain by rememberUpdatedState(vertexChain)
        val latestEraseChain by rememberUpdatedState(eraseChain)
        val latestFreePoints by rememberUpdatedState(freePoints)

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
                    if (mode == CadMapMode.EDIT) {
                        Modifier.pointerInput(CadMapMode.EDIT) {
                            var lastTapTime = 0L; var lastTapPos = Offset.Zero
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startPlots = livePlots ?: latestPlots
                                val cluster = hitVertexCluster(down.position, startPlots, latestZoom, latestPan, latestViewSize)
                                val edgeHit = if (cluster.isEmpty()) {
                                    CadMapGestureHelper.hitEdgeCluster(down.position, startPlots, mapW, mapH, latestZoom, latestPan, latestViewSize, vertexHitPx * 0.72f)
                                } else null
                                var moved = false; var multi = false
                                var draggingVertex = false; var draggingEdge = false
                                var edgeDx = 0f; var edgeDy = 0f
                                var curWorld = if (cluster.isNotEmpty()) {
                                    val (pid, vi) = cluster[0]
                                    startPlots.firstOrNull { it.id == pid }?.let { Offset(it.pts[2 * vi], it.pts[2 * vi + 1]) }
                                } else null
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val pressed = ev.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    if (pressed.size >= 2) {
                                        if (draggingVertex || draggingEdge) {
                                            draggingVertex = false; draggingEdge = false
                                            livePlots = null; dragCluster = emptyList(); dragWorld = null
                                        }
                                        multi = true
                                        val gZoom = ev.calculateZoom(); val c = ev.calculateCentroid(); val drag = ev.calculatePan()
                                        val oldZ = zoom; val newZ = (zoom * gZoom).coerceIn(0.8f, 80f); val ratio = newZ / oldZ
                                        val cx = viewSize.width * 0.5f; val cy = viewSize.height * 0.5f
                                        pan = if (c != Offset.Unspecified) {
                                            Offset(pan.x + drag.x - (c.x - cx - pan.x) * (ratio - 1f), pan.y + drag.y - (c.y - cy - pan.y) * (ratio - 1f))
                                        } else pan + drag
                                        zoom = newZ; ev.changes.forEach { it.consume() }
                                    } else if (!multi) {
                                        val ch = pressed[0]
                                        if (!moved && (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                            moved = true
                                            if (cluster.isNotEmpty() && curWorld != null) {
                                                draggingVertex = true; dragCluster = cluster; selectedCorner = cluster[0]; editCardOpen = true
                                                dragFinger = ch.position; dragWorld = curWorld; livePlots = startPlots
                                            } else if (edgeHit != null && latestZoom >= 1.25f) {
                                                draggingEdge = true; selectedCorner = edgeHit.primaryPlotId to edgeHit.primaryEdgeIdx; editCardOpen = true
                                                dragFinger = ch.position; livePlots = startPlots
                                            }
                                        }
                                        if (moved) {
                                            val delta = ch.position - ch.previousPosition
                                            val bs = if (viewSize.width == 0 || viewSize.height == 0) 1f else minOf(viewSize.width / mapW, viewSize.height / mapH) * 0.96f
                                            val eff = (bs * zoom).coerceAtLeast(1e-4f)
                                            if (draggingVertex && curWorld != null) {
                                                curWorld = Offset((curWorld.x + delta.x / eff).coerceIn(0f, mapW), (curWorld.y + delta.y / eff).coerceIn(0f, mapH))
                                                dragFinger = ch.position; dragWorld = curWorld
                                                // জালের মতো সরাসরি যুক্ত সব পাশের প্লট একসাথে টেনে দেখানো
                                                livePlots = moveCluster(startPlots, cluster, curWorld.x, curWorld.y)
                                            } else if (draggingEdge && edgeHit != null) {
                                                edgeDx += delta.x / eff; edgeDy += delta.y / eff
                                                dragFinger = ch.position
                                                livePlots = CadMapGestureHelper.moveEdgeCluster(startPlots, edgeHit, edgeDx, edgeDy, mapW, mapH)
                                            } else pan += delta
                                            ch.consume()
                                        }
                                    }
                                }
                                if (draggingVertex && curWorld != null) {
                                    val baseX = curWorld.x; val baseY = curWorld.y
                                    val bs = if (viewSize.width == 0 || viewSize.height == 0) 1f else minOf(viewSize.width / mapW, viewSize.height / mapH) * 0.96f
                                    val eff = (bs * zoom).coerceAtLeast(1e-4f)
                                    val snapOnNow = latestSnapOn; val snapR = (snapScreenPx / eff).coerceIn(1.5f, 12f)
                                    val provisional = moveCluster(startPlots, cluster, baseX, baseY)
                                    livePlots = provisional; dragCluster = emptyList(); dragWorld = null
                                    uiScope.launch {
                                        val (weldedRes, snapLabel) = withContext(Dispatchers.Default) {
                                            var fx = baseX; var fy = baseY; var sLbl = ""
                                            if (snapOnNow) {
                                                val sn = vm.snapIndex()?.snap(fx, fy, snapR, excludePlot = cluster[0].first)
                                                if (sn != null && sn.kind != CornerEditor.SnapKind.NONE) { fx = sn.x; fy = sn.y; sLbl = " · স্ন্যাপ: ${sn.kind.bn}" }
                                            }
                                            val snappedPlots = if (fx != baseX || fy != baseY) moveCluster(startPlots, cluster, fx, fy) else provisional
                                            com.mouza.vectorizer.core.PlotTopology.weld(snappedPlots, vertexTol = 5.5f, edgeTol = 5.5f, markEdited = false, passes = 2) to sLbl
                                        }
                                        val juncNote = if (weldedRes.insertedJunctions > 0) " · ${BanglaDigits.toBn(weldedRes.insertedJunctions.toString())} T-জংশন" else ""
                                        val msg = if (cluster.size > 1) "${BanglaDigits.toBn(cluster.size.toString())}টি প্লটের সাধারণ কোণা অ্যাডজাস্ট$snapLabel$juncNote" else "কোণা অ্যাডজাস্ট হয়েছে$snapLabel$juncNote"
                                        if (livePlots === provisional) { livePlots = null; vm.commitLivePlots(weldedRes.plots, msg) }
                                    }
                                } else if (draggingEdge && edgeHit != null) {
                                    val moved = CadMapGestureHelper.moveEdgeCluster(startPlots, edgeHit, edgeDx, edgeDy, mapW, mapH)
                                    livePlots = moved; dragCluster = emptyList(); dragWorld = null
                                    uiScope.launch {
                                        val weldedRes = withContext(Dispatchers.Default) { com.mouza.vectorizer.core.PlotTopology.weld(moved, vertexTol = 5.5f, edgeTol = 5.5f, markEdited = false, passes = 2) }
                                        if (livePlots === moved) { livePlots = null; vm.commitLivePlots(weldedRes.plots, "সাধারণ বাহু সরে গেছে (${BanglaDigits.toBn(edgeHit.uniquePlotCount.toString())}টি প্লট)") }
                                    }
                                } else if (!moved && !multi) {
                                    val now = android.os.SystemClock.uptimeMillis()
                                    val wPt = latestVp.toWorld(down.position.x, down.position.y)
                                    val freeHit = CadVertexChainHelper.hitFreePoint(down.position, latestFreePoints, latestVp, vertexHitPx)
                                    if (latestChainPick) {
                                        val pt = when {
                                            cluster.isNotEmpty() -> {
                                                val (pid, vi) = cluster[0]
                                                startPlots.firstOrNull { it.id == pid }?.let { Offset(it.pts[2 * vi], it.pts[2 * vi + 1]) } ?: wPt
                                            }
                                            freeHit != null -> freeHit
                                            else -> wPt
                                        }
                                        if (pt.x in 0f..mapW && pt.y in 0f..mapH) {
                                            val next = CadVertexChainHelper.toggleChainPoint(latestVertexChain, pt)
                                            vertexChain = next; editCardOpen = true
                                            vm.showToast(if (next.isEmpty()) "পরের বিন্দুগুলোতে ট্যাপ করুন—২+ হলে বাহু যোগ/মোছা যাবে" else "${BanglaDigits.toBn(next.size.toString())}টি বিন্দু বাছা—'বাহু যোগ' বা 'বাহু মোছা' চাপুন")
                                        }
                                    } else if (cluster.isNotEmpty() && latestZoom >= 1.5f) {
                                        selectedCorner = cluster[0]; editCardOpen = true; vertexChain = emptyList(); vm.clearToast()
                                    } else if (freeHit != null) {
                                        chainPickMode = true; editCardOpen = true; vertexChain = listOf(freeHit)
                                        vm.showToast("একা বিন্দু বাছা—পরের বিন্দুতে ট্যাপ করে 'বাহু যোগ' চাপুন")
                                    } else if (now - lastTapTime < 280L && (down.position - lastTapPos).getDistance() < 60f) {
                                        zoom = 1f; pan = Offset.Zero
                                    } else if (wPt.x in 0f..mapW && wPt.y in 0f..mapH) {
                                        val hit = vm.plotAt(wPt.x, wPt.y)?.takeIf { cluster.isEmpty() && edgeHit == null && CadMapGestureHelper.isPlotCenterTap(it, wPt.x, wPt.y, latestVp.effectiveScale, vertexHitPx * 0.9f) }
                                        if (hit != null) sheetPlotId = hit.id
                                    }
                                    lastTapTime = now; lastTapPos = down.position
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
                            .pointerInput(mode) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        when (mode) {
                                            CadMapMode.DRAW_EDGE, CadMapMode.FREE_LINE, CadMapMode.CURVE_LINE -> {
                                                if (latestDrawStart != null || latestCurveCtrl != null) {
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
                                            CadMapMode.ERASE -> Unit
                                            else -> { zoom = 1f; pan = Offset.Zero }
                                        }
                                    },
                                    onTap = { pos ->
                                        val curVp = latestVp
                                        val wPt = curVp.toWorld(pos.x, pos.y)
                                        if (wPt.x !in 0f..mapW || wPt.y !in 0f..mapH) return@detectTapGestures
                                        val eff = curVp.effectiveScale
                                        when (mode) {
                                            CadMapMode.EDIT -> Unit
                                            CadMapMode.MULTI -> {
                                                val hit = vm.plotAt(wPt.x, wPt.y)
                                                if (hit != null) {
                                                    val cur = latestSelectedIds
                                                    selectedPlotIds = if (hit.id in cur) cur - hit.id else cur + hit.id
                                                    vm.clearToast()
                                                }
                                            }
                                            CadMapMode.FILL -> vm.fillAt(wPt.x, wPt.y)
                                            CadMapMode.DRAW_EDGE -> {
                                                val snapWorldR = (snapScreenPx / eff).coerceAtLeast(3f)
                                                val snapped = vm.snapIndex()?.snap(wPt.x, wPt.y, snapWorldR, excludePlot = -1)
                                                val sx = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) snapped.x else wPt.x
                                                val sy = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) snapped.y else wPt.y
                                                val start = latestDrawStart
                                                if (start == null) {
                                                    drawStartPt = Offset(sx, sy); drawChainCount = 0
                                                    val snapLabel = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) " (${snapped.kind.bn})" else ""
                                                    vm.showToast("১ম বিন্দু বসেছে$snapLabel; পরের বিন্দুতে ট্যাপ করুন")
                                                } else if (vm.drawEdge(start.x, start.y, sx, sy, snapWorldR)) {
                                                    drawStartPt = Offset(sx, sy); drawChainCount += 1
                                                }
                                            }
                                            CadMapMode.ERASE -> {
                                                val vHit = hitVertexCluster(pos, latestPlots, latestZoom, latestPan, latestViewSize)
                                                if (vHit.isNotEmpty()) {
                                                    val (pid, vi) = vHit[0]
                                                    val pl = latestPlots.firstOrNull { it.id == pid }
                                                    if (pl != null) {
                                                        val pt = Offset(pl.pts[2 * vi], pl.pts[2 * vi + 1])
                                                        val cur = latestEraseChain
                                                        val sameLast = cur.isNotEmpty() && kotlin.math.hypot(cur.last().x - pt.x, cur.last().y - pt.y) < 3.5f
                                                        eraseChain = if (sameLast) cur.dropLast(1) else cur + pt
                                                        vm.clearToast()
                                                    }
                                                } else if (latestEraseChain.isEmpty()) {
                                                    vm.deleteLineAt(wPt.x, wPt.y, (vertexHitPx / eff).coerceAtLeast(4f))
                                                }
                                            }
                                            CadMapMode.FREE_LINE -> {
                                                val snapWorldR = (snapScreenPx / eff).coerceAtLeast(3f)
                                                val snapped = vm.snapIndex()?.snap(wPt.x, wPt.y, snapWorldR, excludePlot = -1)
                                                val sx = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) snapped.x else wPt.x
                                                val sy = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) snapped.y else wPt.y
                                                val start = latestDrawStart
                                                if (start == null) {
                                                    drawStartPt = Offset(sx, sy); drawChainCount = 0
                                                    val snapLabel = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) " (${snapped.kind.bn})" else ""
                                                    vm.showToast("১ম বিন্দু বসেছে$snapLabel; পরের বিন্দুতে ট্যাপ করুন")
                                                } else if (vm.addFreeLine(start.x, start.y, sx, sy)) {
                                                    drawStartPt = Offset(sx, sy); drawChainCount += 1
                                                }
                                            }
                                            CadMapMode.CURVE_LINE -> {
                                                val snapWorldR = (snapScreenPx / eff).coerceAtLeast(3f)
                                                val snapped = vm.snapIndex()?.snap(wPt.x, wPt.y, snapWorldR, excludePlot = -1)
                                                val pt = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) Offset(snapped.x, snapped.y) else wPt
                                                val snapNote = if (snapped != null && snapped.kind != CornerEditor.SnapKind.NONE) " (${snapped.kind.bn})" else ""
                                                val start = latestDrawStart; val ctrl = latestCurveCtrl
                                                when {
                                                    start == null -> { drawStartPt = pt; curveCtrlPt = null; vm.showToast("১ম বিন্দু বসেছে$snapNote; মাঝের বাঁকে ট্যাপ করুন") }
                                                    ctrl == null -> { curveCtrlPt = pt; vm.showToast("বাঁক বসেছে$snapNote; শেষ বিন্দুতে ট্যাপ করুন") }
                                                    else -> {
                                                        if (vm.addFreeCurve(CadCurveHelper.sampleQuadraticBezier(start, ctrl, pt, 24))) drawChainCount += 1
                                                        drawStartPt = null; curveCtrlPt = null
                                                    }
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                    },
                ),
        ) {
            val activeChain = if (mode == CadMapMode.ERASE) eraseChain else if (mode == CadMapMode.EDIT && chainPickMode) vertexChain else emptyList()
            val activeChainEdges = remember(displayPlots, activeChain) {
                CadVertexChainHelper.findChainEdges(displayPlots, activeChain, tol = 4.5f)
            }
            // মূল ক্যানভাস আঁকা (drawScratch পুনঃব্যবহার ও splitState সরাসরি draw phase-এ পড়া হয়)
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (viewSize.width == 0 || viewSize.height == 0) return@Canvas
                drawCadMapScene(
                    vp = vp, settings = settings, splitFraction = splitState.floatValue, mode = mode, strokePx = strokePx,
                    scratch = drawScratch, scanImage = scanImage, hrTile = hrTile, loupeTile = loupeTile,
                    cachedMapLines = cachedMapLines, cachedCustomLines = cachedCustomLines, cachedPlots = cachedPlots,
                    displayPlots = displayPlots, selectedPlotIds = selectedPlotIds, mergeFirstId = mergeFirstId,
                    sheetPlotId = sheetPlotId, selectedCorner = selectedCorner, dragWorld = dragWorld,
                    dragFinger = dragFinger, drawStartPt = drawStartPt, curveCtrlPt = curveCtrlPt,
                    vertexChain = activeChain, chainEdges = activeChainEdges,
                    chainIsErase = mode == CadMapMode.ERASE, freePoints = freePoints,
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
                onUndo = { vm.undoPlots(); mergeFirstId = null; drawStartPt = null; curveCtrlPt = null; vertexChain = emptyList(); eraseChain = emptyList(); chainPickMode = false },
                onRedo = { vm.redoPlots(); mergeFirstId = null; drawStartPt = null; curveCtrlPt = null; vertexChain = emptyList(); eraseChain = emptyList(); chainPickMode = false },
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

            // সম্পূর্ণ নকশা কোণা এডিটের ভাসমান টুলবার (একবার খুললে ✕ না চাপা পর্যন্ত খোলা থাকে)
            if (mode == CadMapMode.EDIT && (editCardOpen || selectedCorner != null || chainPickMode || vertexChain.isNotEmpty()) && !settings.beforeAfter) {
                val sel = selectedCorner
                val selPlot = sel?.let { (pid, _) -> displayPlots.firstOrNull { it.id == pid } }
                val selCluster = remember(sel, displayPlots) {
                    if (sel != null && selPlot != null && sel.second in 0 until selPlot.n) {
                        val ox = selPlot.pts[2 * sel.second]; val oy = selPlot.pts[2 * sel.second + 1]
                        listOf(sel) + CornerEditor.sharedCorners(displayPlots, sel.first, ox, oy, tol = 3.5f)
                    } else emptyList()
                }
                val selLabel = if (selPlot != null) {
                    if (selPlot.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(selPlot.dag)}" else "প্লট ${BanglaDigits.toBn(selPlot.id.toString())}"
                } else ""

                fun runEditOp(block: suspend () -> Unit) {
                    if (editOpRunning) return; editOpRunning = true
                    uiScope.launch { try { block() } finally { editOpRunning = false } }
                }

                CadVertexEditBar(
                    hasSelection = sel != null && selPlot != null,
                    selectedPlotLabel = selLabel,
                    sharedCount = selCluster.size,
                    canDelete = selPlot != null && selPlot.n > 3,
                    snapOn = editSnapOn,
                    onToggleSnap = { editSnapOn = !editSnapOn },
                    onInsertCorner = {
                        if (sel != null && selPlot != null && sel.second in 0 until selPlot.n) {
                            val (updated, nextSel, sharedCnt) = CadMapGestureHelper.insertCorner(plots, selPlot, sel.second)
                            vm.commitLivePlots(updated, if (sharedCnt > 0) "সাধারণ কোণা দুই পাশের প্লটে যোগ হয়েছে" else "নতুন কোণা যোগ করা হয়েছে")
                            selectedCorner = nextSel; editCardOpen = true
                        }
                    },
                    onDeleteCorner = {
                        if (sel != null && selPlot != null && selPlot.n > 3 && sel.second in 0 until selPlot.n) {
                            val pSnap = plots; val cSnap = selCluster
                            runEditOp {
                                val res = withContext(Dispatchers.Default) { CadMapGestureHelper.deleteCorner(pSnap, selPlot, sel.second, cSnap) }
                                selectedCorner = res.nextSelection; editCardOpen = true; vm.commitLivePlots(res.plots, res.message)
                            }
                        }
                    },
                    onNudge = { dx, dy ->
                        if (selCluster.isNotEmpty() && selPlot != null && sel != null && sel.second in 0 until selPlot.n) {
                            val pSnap = plots; val cSnap = selCluster
                            runEditOp { vm.commitLivePlots(withContext(Dispatchers.Default) { CadMapGestureHelper.nudgeCorner(pSnap, cSnap, selPlot, sel.second, dx, dy, mapW, mapH) }) }
                        }
                    },
                    onClearSelection = { selectedCorner = null; vertexChain = emptyList(); chainPickMode = false; editCardOpen = false },
                    chainMode = chainPickMode,
                    chainCount = if (chainPickMode) vertexChain.size else 0,
                    onToggleChainMode = {
                        val next = !chainPickMode; chainPickMode = next; editCardOpen = true
                        vertexChain = if (next && selPlot != null && sel != null && sel.second in 0 until selPlot.n) {
                            listOf(Offset(selPlot.pts[2 * sel.second], selPlot.pts[2 * sel.second + 1]))
                        } else emptyList()
                        if (next) vm.showToast("পরের বিন্দুগুলোতে ট্যাপ করুন—২+ হলে বাহু যোগ/মোছা যাবে")
                    },
                    onAddChainEdge = {
                        val snapWorldR = (snapScreenPx / effectiveScale).coerceIn(4f, 24f)
                        val pSnap = plots; val dSnap = dags; val cSnap = vertexChain; val fSnap = freePoints
                        val nextId = (pSnap.maxOfOrNull { it.id } ?: -1) + 1
                        runEditOp {
                            val (res, nextFree) = withContext(Dispatchers.Default) {
                                val r = CadVertexChainHelper.addEdgesAlongChain(pSnap, dSnap, cSnap, snapWorldR, nextId, ftPerPx)
                                r to (r.updated?.let { CadVertexChainHelper.pruneAttachedPoints(fSnap, it) } ?: fSnap)
                            }
                            if (res.updated != null) { freePoints = nextFree; vm.commitLivePlots(res.updated, res.message); vertexChain = emptyList(); editCardOpen = true }
                            else vm.showToast(res.message)
                        }
                    },
                    onDeleteChainEdge = {
                        val hitR = (vertexHitPx / effectiveScale).coerceIn(6f, 24f)
                        val pSnap = plots; val cSnap = vertexChain; val fSnap = freePoints
                        runEditOp {
                            val (res, nextFree) = withContext(Dispatchers.Default) { CadVertexChainHelper.deleteEdgesWithIsolated(pSnap, cSnap, hitR, ftPerPx, fSnap) }
                            if (res.updated != null) { freePoints = nextFree; vm.commitLivePlots(res.updated, res.message); vertexChain = emptyList(); editCardOpen = true }
                            else vm.showToast(res.message)
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            if (mode == CadMapMode.ERASE && eraseChain.isNotEmpty() && !settings.beforeAfter) {
                CadEraseChainBar(
                    pointCount = eraseChain.size,
                    edgeCount = activeChainEdges.size,
                    onDelete = {
                        if (!editOpRunning) {
                            val hitR = (vertexHitPx / effectiveScale).coerceIn(6f, 24f)
                            val pSnap = plots; val cSnap = eraseChain; val fSnap = freePoints; editOpRunning = true
                            uiScope.launch {
                                try {
                                    val (res, nextFree) = withContext(Dispatchers.Default) { CadVertexChainHelper.deleteEdgesWithIsolated(pSnap, cSnap, hitR, ftPerPx, fSnap) }
                                    if (res.updated != null) { freePoints = nextFree; vm.commitLivePlots(res.updated, res.message); eraseChain = emptyList() }
                                    else vm.showToast(res.message)
                                } finally { editOpRunning = false }
                            }
                        }
                    },
                    onClear = { eraseChain = emptyList(); vm.clearToast() },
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
                onWeldBorders = {
                    livePlots = null; dragCluster = emptyList(); dragWorld = null
                    selectedCorner = null; drawStartPt = null; curveCtrlPt = null
                    vm.weldSharedBorders()
                },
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

    if (sheetPlotId != null) {
        val orderedPlots = remember(plots) { plots.sortedBy { it.id } }
        val activeIdx = sheetPlotId?.let { id -> orderedPlots.indexOfFirst { it.id == id } } ?: -1
        val activeSheetPlot = if (activeIdx >= 0) orderedPlots[activeIdx] else null
        if (activeSheetPlot != null) {
            PlotInfoSheet(
                vm = vm, plot = activeSheetPlot, mapWidth = result.width, mapHeight = result.height,
                onDismiss = { sheetPlotId = null },
                onOpenEditor = { val id = activeSheetPlot.id; sheetPlotId = null; vm.openPlot(id) },
                onEditOnMap = {
                    val target = activeSheetPlot; sheetPlotId = null; mode = CadMapMode.EDIT
                    selectedCorner = target.id to 0; editCardOpen = true; if (zoom < 2.2f && target.n >= 3) zoom = 2.8f
                    vm.showToast("ম্যাপেই কোণা বা বাহু টানুন—অটো-সেভ হবে")
                },
                currentIndex = activeIdx, totalCount = orderedPlots.size,
                onPrev = if (activeIdx > 0) ({ sheetPlotId = orderedPlots[activeIdx - 1].id }) else null,
                onNext = if (activeIdx < orderedPlots.lastIndex) ({ sheetPlotId = orderedPlots[activeIdx + 1].id }) else null,
            )
        }
    }

    CadBatchConfirmDialogs(
        selectedCount = selectedPlotIds.size, showDelete = showBatchDeleteConfirm, showStraighten = showBatchStraightenConfirm,
        onDismissDelete = { showBatchDeleteConfirm = false },
        onConfirmDelete = { vm.deletePlots(selectedPlotIds); selectedPlotIds = emptySet(); showBatchDeleteConfirm = false },
        onDismissStraighten = { showBatchStraightenConfirm = false },
        onConfirmStraighten = { vm.straightenPlots(selectedPlotIds); showBatchStraightenConfirm = false },
    )
}

