package com.example.ui.autodag

import com.example.ui.common.CompareDividerOverlay
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.model.PointFData
import com.example.ui.theme.SoftCanvasTint
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

class AutoDagCameraController {
    internal var zoomAction: ((Float) -> Unit)? = null
    internal var fitAction: (() -> Unit)? = null
    fun zoomIn() = zoomAction?.invoke(1.32f)
    fun zoomOut() = zoomAction?.invoke(1f / 1.32f)
    fun fit() = fitAction?.invoke()
}

@Composable
internal fun AutoDagCanvas(
    state: AutoDagUiState,
    cameraController: AutoDagCameraController,
    onTapImage: (Float, Float, Boolean) -> Unit,
    onDragVertexStart: () -> Unit,
    onDragVertex: (plotId: String, index: Int, imageX: Float, imageY: Float) -> Unit,
    onDragVertexEnd: () -> Unit,
    onRequestHdTile: (
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredScreenW: Float,
        desiredScreenH: Float,
        zoomRatioToFit: Float,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onCompareSplitChange: (Float) -> Unit = {},
    onZoomPercentChange: (Int) -> Unit = {},
    onSelectActiveVertex: (Int) -> Unit = {},
    onCancelTileScan: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val bmp = state.filteredBitmap ?: state.sourceBitmap
    val rawSrcBmp = state.sourceBitmap
    val imageBitmap = remember(bmp) { bmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val sourceImageBitmap = remember(rawSrcBmp) { rawSrcBmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val hdTile = state.hdTile
    val hdTileBitmap = remember(hdTile) { hdTile?.bitmap?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val rawHdTileBitmap = remember(hdTile) {
        val raw = hdTile?.rawBitmap?.takeIf { !it.isRecycled } ?: hdTile?.bitmap?.takeIf { !it.isRecycled }
        raw?.asImageBitmap()
    }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var scale by remember { mutableFloatStateOf(1f) }
    var fitScaleState by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var cameraAnimJob by remember { mutableStateOf<Job?>(null) }

    var activeLoupeScreenPos by remember { mutableStateOf<Offset?>(null) }
    var activeLoupeImagePos by remember { mutableStateOf<Offset?>(null) }
    var activeLoupeSnapTarget by remember { mutableStateOf<PointFData?>(null) }
    var activeDragPlotId by remember { mutableStateOf<String?>(null) }
    var activeDragVertexIdx by remember { mutableIntStateOf(-1) }
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTapScreenPos by remember { mutableStateOf(Offset.Zero) }
    var prevPlotCount by remember { mutableIntStateOf(state.plots.size) }

    val latestState by rememberUpdatedState(state)
    val latestOnTap by rememberUpdatedState(onTapImage)
    val latestDragStart by rememberUpdatedState(onDragVertexStart)
    val latestDrag by rememberUpdatedState(onDragVertex)
    val latestDragEnd by rememberUpdatedState(onDragVertexEnd)
    val latestOnRequestHdTile by rememberUpdatedState(onRequestHdTile)
    val latestOnZoomPercentChange by rememberUpdatedState(onZoomPercentChange)
    val latestOnSelectActiveVertex by rememberUpdatedState(onSelectActiveVertex)

    LaunchedEffect(state.plots.size) {
        if (state.plots.size > prevPlotCount) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        prevPlotCount = state.plots.size
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(if (state.filterPreset == AutoDagFilterPreset.NIGHT) Color(0xFF0F172A) else SoftCanvasTint)
    ) {
        val viewW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        val sheetKey = if (bmp == null) null else "${state.cachedSourcePath}|${state.pdfPageIndex}|${bmp.width}x${bmp.height}"

        fun clampOffsets(rawX: Float, rawY: Float, s: Float): Pair<Float, Float> {
            val b = latestState.filteredBitmap ?: latestState.sourceBitmap ?: return rawX to rawY
            return AutoDagGeometryHelper.clampPanOffset(rawX, rawY, b.width.toFloat(), b.height.toFloat(), s, viewW, viewH)
        }

        fun animateCameraTo(targetScale: Float, targetX: Float, targetY: Float, instant: Boolean = false) {
            cameraAnimJob?.cancel()
            val clampedScale = targetScale.coerceIn(0.06f, 20f)
            val (cx, cy) = clampOffsets(targetX, targetY, clampedScale)
            if (instant) {
                scale = clampedScale
                offsetX = cx
                offsetY = cy
                return
            }
            val startScale = scale
            val startX = offsetX
            val startY = offsetY
            cameraAnimJob = scope.launch {
                animate(0f, 1f, animationSpec = tween(220, easing = FastOutSlowInEasing)) { p, _ ->
                    scale = startScale + (clampedScale - startScale) * p
                    offsetX = startX + (cx - startX) * p
                    offsetY = startY + (cy - startY) * p
                }
            }
        }

        fun fitSheet(instant: Boolean = false) {
            val b = latestState.filteredBitmap ?: latestState.sourceBitmap ?: return
            val fitScale = (min(viewW / b.width.toFloat(), viewH / b.height.toFloat()) * 0.94f).coerceIn(0.06f, 12f)
            fitScaleState = fitScale
            val tx = (viewW - b.width * fitScale) / 2f
            val ty = (viewH - b.height * fitScale) / 2f
            animateCameraTo(fitScale, tx, ty, instant = instant)
        }

        fun focusPlot(plot: AutoDagPlot) {
            if (plot.points.isEmpty()) return
            val minX = plot.points.minOf { it.x }
            val maxX = plot.points.maxOf { it.x }
            val minY = plot.points.minOf { it.y }
            val maxY = plot.points.maxOf { it.y }
            val bw = (maxX - minX).coerceAtLeast(40f)
            val bh = (maxY - minY).coerceAtLeast(40f)
            val targetScale = min(viewW / (bw * 1.65f), viewH / (bh * 1.9f)).coerceIn(0.15f, 16f)
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            animateCameraTo(targetScale, viewW * 0.5f - cx * targetScale, viewH * 0.46f - cy * targetScale)
        }

        LaunchedEffect(sheetKey, state.fitCameraVersion, viewW, viewH) {
            if (sheetKey != null) fitSheet(instant = state.fitCameraVersion <= 1)
        }

        LaunchedEffect(state.focusPlotVersion) {
            if (state.focusPlotVersion > 0) {
                state.selectedPlot?.let(::focusPlot)
            }
        }

        // Request sharp 300–600 DPI sub-region tile directly from untouched original PDF / raster file
        LaunchedEffect(
            scale, offsetX, offsetY, viewW, viewH, bmp, fitScaleState,
            state.cachedSourcePath, state.pdfPageIndex,
            state.filterPreset, state.brightness, state.contrast,
        ) {
            val b = bmp ?: return@LaunchedEffect
            val s = scale.coerceAtLeast(0.01f)
            val bL = ((0f - offsetX) / s).coerceIn(0f, b.width.toFloat())
            val bT = ((0f - offsetY) / s).coerceIn(0f, b.height.toFloat())
            val bR = ((viewW - offsetX) / s).coerceIn(bL + 1f, b.width.toFloat())
            val bB = ((viewH - offsetY) / s).coerceIn(bT + 1f, b.height.toFloat())
            val zoomRatio = s / fitScaleState.coerceAtLeast(0.01f)
            latestOnZoomPercentChange((zoomRatio * 100f).roundToInt())
            latestOnRequestHdTile(bL, bT, bR, bB, (bR - bL) * s, (bB - bT) * s, zoomRatio)
        }

        LaunchedEffect(viewW, viewH, sheetKey) {
            cameraController.zoomAction = { factor ->
                val oldScale = scale
                val newScale = (oldScale * factor).coerceIn(0.08f, 20f)
                val cx = viewW * 0.5f
                val cy = viewH * 0.5f
                val tx = cx - (cx - offsetX) * (newScale / oldScale)
                val ty = cy - (cy - offsetY) * (newScale / oldScale)
                animateCameraTo(newScale, tx, ty)
            }
            cameraController.fitAction = { fitSheet(instant = false) }
        }

        val handleHitPx = with(density) { 26.dp.toPx() }
        val touchSlopPx = with(density) { 10.dp.toPx() }
        val doubleTapDistPx = with(density) { 38.dp.toPx() }

        val labelPaint = remember {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        }
        val haloPaint = remember {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                style = Paint.Style.STROKE
                color = android.graphics.Color.WHITE
            }
        }

        fun computeSnapIfEnabled(rawX: Float, rawY: Float, excludePlotId: String? = null, excludeIdx: Int = -1): PointFData? {
            val cur = latestState
            if (!cur.displaySettings.enableMagneticSnap) return null
            val b = cur.filteredBitmap ?: cur.sourceBitmap
            val others = buildList {
                cur.plots.forEach { p ->
                    p.points.forEachIndexed { idx, pt ->
                        if (!(p.id == excludePlotId && idx == excludeIdx)) add(pt)
                    }
                }
                if (cur.activeTool == AutoDagToolMode.MANUAL_DRAW) addAll(cur.manualDrawPoints)
                if (cur.activeTool == AutoDagToolMode.TAPE) addAll(cur.tapePoints)
            }
            return AutoDagFloodFillEngine.findMagneticSnapTarget(
                bitmap = b,
                candidate = PointFData(rawX, rawY),
                otherVertices = others,
                borderThreshold = cur.borderThreshold,
                isInvertedMode = cur.filterPreset == AutoDagFilterPreset.NIGHT,
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(sheetKey) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        cameraAnimJob?.cancel()
                        val downPos = down.position
                        var moved = false
                        var multiTouch = false
                        var dragPlotId: String? = null
                        var dragVertexIdx = -1
                        var loupeHoldMode = false
                        var lastLoupeImg = Offset((downPos.x - offsetX) / scale, (downPos.y - offsetY) / scale)
                        var lastSnap: PointFData? = null

                        val cur = latestState
                        val supportsPrecisionHold = cur.displaySettings.showMagnifier && (
                            cur.activeTool == AutoDagToolMode.MANUAL_DRAW ||
                                cur.activeTool == AutoDagToolMode.TAPE ||
                                cur.activeTool == AutoDagToolMode.SCALE_LINE ||
                                cur.isAddVertexMode ||
                                cur.isSplitMode
                            )

                        // Check if user grabbed a corner vertex on the selected plot
                        if (cur.displaySettings.showCornerDots && cur.activeTool != AutoDagToolMode.PAN) {
                            val selPlot = cur.selectedPlot
                            if (selPlot != null) {
                                var bestD = handleHitPx
                                selPlot.points.forEachIndexed { idx, pt ->
                                    val sx = pt.x * scale + offsetX
                                    val sy = pt.y * scale + offsetY
                                    val d = hypot(sx - downPos.x, sy - downPos.y)
                                    if (d < bestD) {
                                        bestD = d
                                        dragPlotId = selPlot.id
                                        dragVertexIdx = idx
                                    }
                                }
                            }
                        }

                        if (dragPlotId != null && dragVertexIdx >= 0) {
                            activeDragPlotId = dragPlotId
                            activeDragVertexIdx = dragVertexIdx
                            latestOnSelectActiveVertex(dragVertexIdx)
                            latestDragStart()
                        } else if (supportsPrecisionHold) {
                            // Wait briefly: quick tap places instantly, drag pans, 180ms hold opens precision loupe
                            val firstEvent = withTimeoutOrNull(180L) { awaitPointerEvent() }
                            if (firstEvent == null) {
                                loupeHoldMode = true
                                val ix = (downPos.x - offsetX) / scale
                                val iy = (downPos.y - offsetY) / scale
                                lastLoupeImg = Offset(ix, iy)
                                lastSnap = computeSnapIfEnabled(ix, iy)
                                activeLoupeScreenPos = downPos
                                activeLoupeImagePos = lastLoupeImg
                                activeLoupeSnapTarget = lastSnap
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else {
                                val pressed0 = firstEvent.changes.filter { it.pressed }
                                if (pressed0.isEmpty()) {
                                    // Instant quick tap
                                    val ix = (downPos.x - offsetX) / scale
                                    val iy = (downPos.y - offsetY) / scale
                                    latestOnTap(ix, iy, false)
                                    return@awaitEachGesture
                                }
                                if (pressed0.size >= 2) {
                                    multiTouch = true
                                } else {
                                    val delta = pressed0.first().position - downPos
                                    if (delta.getDistance() > touchSlopPx) {
                                        moved = true
                                        val pan = firstEvent.calculatePan()
                                        val (nx, ny) = clampOffsets(offsetX + pan.x, offsetY + pan.y, scale)
                                        offsetX = nx; offsetY = ny
                                        pressed0.first().consume()
                                    }
                                }
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                multiTouch = true
                                if (dragPlotId != null) {
                                    latestDragEnd()
                                    dragPlotId = null
                                    dragVertexIdx = -1
                                    activeDragPlotId = null
                                    activeDragVertexIdx = -1
                                }
                                loupeHoldMode = false
                                activeLoupeScreenPos = null
                                activeLoupeImagePos = null
                                activeLoupeSnapTarget = null
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = pressed.fold(Offset.Zero) { acc, c -> acc + c.position } / pressed.size.toFloat()
                                val oldScale = scale
                                val newScale = (oldScale * zoom).coerceIn(0.08f, 20f)
                                val rawX = centroid.x - (centroid.x - offsetX) * (newScale / oldScale) + pan.x
                                val rawY = centroid.y - (centroid.y - offsetY) * (newScale / oldScale) + pan.y
                                val (cx, cy) = clampOffsets(rawX, rawY, newScale)
                                offsetX = cx
                                offsetY = cy
                                scale = newScale
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else {
                                val change = pressed.first()
                                val delta = change.position - downPos
                                if (delta.getDistance() > touchSlopPx) moved = true

                                if (dragPlotId != null && dragVertexIdx >= 0 && !multiTouch) {
                                    val ix = (change.position.x - offsetX) / scale
                                    val iy = (change.position.y - offsetY) / scale
                                    lastSnap = computeSnapIfEnabled(ix, iy, dragPlotId, dragVertexIdx)
                                    latestDrag(dragPlotId!!, dragVertexIdx, ix, iy)
                                    if (latestState.displaySettings.showMagnifier) {
                                        activeLoupeScreenPos = change.position
                                        activeLoupeImagePos = Offset(ix, iy)
                                        activeLoupeSnapTarget = lastSnap
                                    }
                                    change.consume()
                                } else if (loupeHoldMode && !multiTouch) {
                                    val ix = (change.position.x - offsetX) / scale
                                    val iy = (change.position.y - offsetY) / scale
                                    lastLoupeImg = Offset(ix, iy)
                                    val prevSnap = lastSnap
                                    lastSnap = computeSnapIfEnabled(ix, iy)
                                    if (prevSnap == null && lastSnap != null) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    activeLoupeScreenPos = change.position
                                    activeLoupeImagePos = lastLoupeImg
                                    activeLoupeSnapTarget = lastSnap
                                    change.consume()
                                } else if (moved) {
                                    val pan = event.calculatePan()
                                    val (nx, ny) = clampOffsets(offsetX + pan.x, offsetY + pan.y, scale)
                                    offsetX = nx
                                    offsetY = ny
                                    change.consume()
                                }
                            }
                        }

                        activeLoupeScreenPos = null
                        activeLoupeImagePos = null
                        activeLoupeSnapTarget = null
                        activeDragPlotId = null
                        activeDragVertexIdx = -1

                        if (dragPlotId != null) {
                            latestDragEnd()
                        } else if (loupeHoldMode && !multiTouch) {
                            val wasSnapped = lastSnap != null
                            val pt = lastSnap ?: PointFData(lastLoupeImg.x, lastLoupeImg.y)
                            latestOnTap(pt.x, pt.y, wasSnapped)
                        } else if (!moved && !multiTouch) {
                            val now = System.currentTimeMillis()
                            val allowDoubleTapZoom = latestState.activeTool == AutoDagToolMode.PAN ||
                                (latestState.activeTool == AutoDagToolMode.AUTO_FILL &&
                                    !latestState.isAddVertexMode &&
                                    !latestState.isDeleteVertexMode &&
                                    !latestState.isSplitMode &&
                                    !latestState.isManualDiagonalMode)
                            val isDoubleTap = allowDoubleTapZoom &&
                                (now - lastTapTimeMs) in 40..280 &&
                                (downPos - lastTapScreenPos).getDistance() < doubleTapDistPx
                            if (isDoubleTap) {
                                lastTapTimeMs = 0L
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (scale > fitScaleState * 1.9f) {
                                    fitSheet(instant = false)
                                } else {
                                    val targetScale = (scale * 2.5f).coerceIn(fitScaleState * 1.8f, 16f)
                                    val tx = downPos.x - (downPos.x - offsetX) * (targetScale / scale)
                                    val ty = downPos.y - (downPos.y - offsetY) * (targetScale / scale)
                                    animateCameraTo(targetScale, tx, ty)
                                }
                            } else {
                                lastTapTimeMs = now
                                lastTapScreenPos = downPos
                                val ix = (downPos.x - offsetX) / scale
                                val iy = (downPos.y - offsetY) / scale
                                latestOnTap(ix, iy, false)
                            }
                        }
                    }
                }
        ) {
            val compareSplitX = if (state.showCompareSlider) {
                size.width * state.compareSplitFraction.coerceIn(0.08f, 0.92f)
            } else {
                0f
            }

            if (state.showCompareSlider && sourceImageBitmap != null) {
                // Left side: untouched original scanned sheet + crisp raw HD tile
                clipRect(left = 0f, top = 0f, right = compareSplitX, bottom = size.height) {
                    drawImage(
                        image = sourceImageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(sourceImageBitmap.width, sourceImageBitmap.height),
                        dstOffset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt()),
                        dstSize = IntSize(
                            (sourceImageBitmap.width * scale).roundToInt().coerceAtLeast(1),
                            (sourceImageBitmap.height * scale).roundToInt().coerceAtLeast(1),
                        ),
                        filterQuality = if (scale >= 3.8f) FilterQuality.None else FilterQuality.Low,
                    )
                    if (hdTile != null && rawHdTileBitmap != null) {
                        val hLeft = hdTile.baseLeft * scale + offsetX
                        val hTop = hdTile.baseTop * scale + offsetY
                        val hW = ((hdTile.baseRight - hdTile.baseLeft) * scale).roundToInt().coerceAtLeast(1)
                        val hH = ((hdTile.baseBottom - hdTile.baseTop) * scale).roundToInt().coerceAtLeast(1)
                        drawImage(
                            image = rawHdTileBitmap,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(rawHdTileBitmap.width, rawHdTileBitmap.height),
                            dstOffset = IntOffset(hLeft.roundToInt(), hTop.roundToInt()),
                            dstSize = IntSize(hW, hH),
                            filterQuality = FilterQuality.Low,
                        )
                    }
                }
                // Right side: filtered + HD sheet
                clipRect(left = compareSplitX, top = 0f, right = size.width, bottom = size.height) {
                    if (imageBitmap != null) {
                        drawImage(
                            image = imageBitmap,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                            dstOffset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt()),
                            dstSize = IntSize(
                                (imageBitmap.width * scale).roundToInt().coerceAtLeast(1),
                                (imageBitmap.height * scale).roundToInt().coerceAtLeast(1),
                            ),
                            filterQuality = if (scale >= 3.8f) FilterQuality.None else FilterQuality.Low,
                        )
                    }
                    if (hdTile != null && hdTileBitmap != null && !hdTile.bitmap.isRecycled) {
                        val hLeft = hdTile.baseLeft * scale + offsetX
                        val hTop = hdTile.baseTop * scale + offsetY
                        val hW = ((hdTile.baseRight - hdTile.baseLeft) * scale).roundToInt().coerceAtLeast(1)
                        val hH = ((hdTile.baseBottom - hdTile.baseTop) * scale).roundToInt().coerceAtLeast(1)
                        drawImage(
                            image = hdTileBitmap,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(hdTileBitmap.width, hdTileBitmap.height),
                            dstOffset = IntOffset(hLeft.roundToInt(), hTop.roundToInt()),
                            dstSize = IntSize(hW, hH),
                            filterQuality = FilterQuality.Low,
                        )
                    }
                }
            } else {
                if (imageBitmap != null) {
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                        dstOffset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt()),
                        dstSize = IntSize(
                            (imageBitmap.width * scale).roundToInt().coerceAtLeast(1),
                            (imageBitmap.height * scale).roundToInt().coerceAtLeast(1),
                        ),
                        filterQuality = if (scale >= 3.8f) FilterQuality.None else FilterQuality.Low,
                    )
                }

                // Overlay crisp high-DPI sub-region tile seamlessly over the zoomed visible region
                if (hdTile != null && hdTileBitmap != null && !hdTile.bitmap.isRecycled) {
                    val hLeft = hdTile.baseLeft * scale + offsetX
                    val hTop = hdTile.baseTop * scale + offsetY
                    val hW = ((hdTile.baseRight - hdTile.baseLeft) * scale).roundToInt().coerceAtLeast(1)
                    val hH = ((hdTile.baseBottom - hdTile.baseTop) * scale).roundToInt().coerceAtLeast(1)
                    drawImage(
                        image = hdTileBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(hdTileBitmap.width, hdTileBitmap.height),
                        dstOffset = IntOffset(hLeft.roundToInt(), hTop.roundToInt()),
                        dstSize = IntSize(hW, hH),
                        filterQuality = FilterQuality.Low,
                    )
                }
            }

            val plotClipLeft = if (state.showCompareSlider && sourceImageBitmap != null) compareSplitX else 0f
            clipRect(left = plotClipLeft, top = 0f, right = size.width, bottom = size.height) {
                drawAutoDagPlots(state, scale, offsetX, offsetY, fitScaleState, labelPaint, haloPaint)
                drawAutoDagToolOverlays(state, scale, offsetX, offsetY, labelPaint, haloPaint)
            }
            drawAutoDagScaleLine(state, scale, offsetX, offsetY, labelPaint, haloPaint)

            // Upgraded high-precision Magnifier Loupe overlay
            val loupeScreen = activeLoupeScreenPos
            val loupeImg = activeLoupeImagePos
            if (loupeScreen != null && loupeImg != null && imageBitmap != null) {
                drawAutoDagLoupe(
                    imageBitmap = imageBitmap,
                    state = state,
                    loupeScreen = loupeScreen,
                    loupeImgRaw = loupeImg,
                    snappedTarget = activeLoupeSnapTarget,
                    currentCanvasScale = scale,
                    activeDragPlotId = activeDragPlotId,
                    activeDragVertexIdx = activeDragVertexIdx,
                    labelPaint = labelPaint,
                    hdTile = hdTile,
                    hdTileBitmap = hdTileBitmap,
                )
            }
        }

        if (state.showCompareSlider && bmp != null && !state.isTileScanning) {
            CompareDividerOverlay(
                splitFraction = state.compareSplitFraction,
                onSplitChange = onCompareSplitChange,
            )
        }

        if (state.isTileScanning && bmp != null) {
            AutoDagTileScanOverlay(
                tileRectNorm = state.scanTileRectNorm,
                imageLeft = offsetX,
                imageTop = offsetY,
                imageW = bmp.width * scale,
                imageH = bmp.height * scale,
                progress = state.scanProgress,
                completedTiles = state.scanCompletedTiles,
                totalTiles = state.scanTotalTiles,
                stageLabelBn = state.scanStageLabelBn,
                onCancelScan = onCancelTileScan,
            )
        }

    }
}
