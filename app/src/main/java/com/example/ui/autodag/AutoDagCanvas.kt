package com.example.ui.autodag

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.PointFData
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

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
    onTapImage: (Float, Float) -> Unit,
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
    modifier: Modifier = Modifier,
) {
    val bmp = state.filteredBitmap ?: state.sourceBitmap
    val rawSrcBmp = state.sourceBitmap
    val imageBitmap = remember(bmp) { bmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val sourceImageBitmap = remember(rawSrcBmp) { rawSrcBmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val hdTile = state.hdTile
    val hdTileBitmap = remember(hdTile) { hdTile?.bitmap?.takeIf { !it.isRecycled }?.asImageBitmap() }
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

        fun clampOffsets(rawX: Float, rawY: Float, s: Float): Pair<Float, Float> {
            val b = bmp ?: return rawX to rawY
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
            val b = bmp ?: return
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

        LaunchedEffect(bmp, state.fitCameraVersion, viewW, viewH) {
            if (bmp != null) fitSheet(instant = state.fitCameraVersion <= 1)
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
            latestOnRequestHdTile(bL, bT, bR, bB, (bR - bL) * s, (bB - bT) * s, zoomRatio)
        }

        LaunchedEffect(viewW, viewH, bmp) {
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
                .pointerInput(bmp) {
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
                                    latestOnTap(ix, iy)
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
                                dragPlotId = null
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
                            val pt = lastSnap ?: PointFData(lastLoupeImg.x, lastLoupeImg.y)
                            latestOnTap(pt.x, pt.y)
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
                                latestOnTap(ix, iy)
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
                // Left side: untouched original scanned sheet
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

            val ds = state.displaySettings
            val lineFactor = ds.lineWidthPercent / 100f
            val textFactor = ds.textSizePercent / 100f
            val fillAlpha = (ds.fillAlphaPercent / 100f).coerceIn(0f, 0.85f)
            val fpp = state.feetPerPx
            val isVeryZoomedOut = scale < fitScaleState * 0.85f

            val plotClipLeft = if (state.showCompareSlider && sourceImageBitmap != null) compareSplitX else 0f
            clipRect(left = plotClipLeft, top = 0f, right = size.width, bottom = size.height) {
            state.plots.forEach { plot ->
                if (plot.points.size < 3) return@forEach
                val isSelected = plot.id == state.selectedPlotId
                val baseColor = Color(plot.colorArgb)
                val path = Path().apply {
                    val p0 = plot.points[0]
                    moveTo(p0.x * scale + offsetX, p0.y * scale + offsetY)
                    for (i in 1 until plot.points.size) {
                        val pt = plot.points[i]
                        lineTo(pt.x * scale + offsetX, pt.y * scale + offsetY)
                    }
                    close()
                }
                val screenW = (plot.points.maxOf { it.x } - plot.points.minOf { it.x }) * scale
                val screenH = (plot.points.maxOf { it.y } - plot.points.minOf { it.y }) * scale
                val maxScreenDim = maxOf(screenW, screenH)

                if (fillAlpha > 0.01f) {
                    drawPath(
                        path = path,
                        color = baseColor.copy(alpha = if (isSelected) (fillAlpha + 0.08f).coerceAtMost(0.85f) else fillAlpha),
                    )
                }

                // Subtle soft halo on selected plot for instant visual recognition
                if (isSelected) {
                    drawPath(
                        path = path,
                        color = baseColor.copy(alpha = 0.25f),
                        style = Stroke(width = 7.dp.toPx() * lineFactor, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }

                drawPath(
                    path = path,
                    color = baseColor,
                    style = Stroke(
                        width = (if (isSelected) 3.2.dp.toPx() else 2.2.dp.toPx()) * lineFactor,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )

                if (plot.showDiagonals) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    plot.triangulationIndices().forEach { (i, j) ->
                        val a = plot.points[i]; val b = plot.points[j]
                        val ax = a.x * scale + offsetX; val ay = a.y * scale + offsetY
                        val bx = b.x * scale + offsetX; val by = b.y * scale + offsetY
                        drawLine(Color(0xFF0284C7), Offset(ax, ay), Offset(bx, by), strokeWidth = 1.8.dp.toPx() * lineFactor, pathEffect = dash)
                        val diagFt = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                        drawHaloText(
                            AutoDagFormatter.formatLength(diagFt, ds.lengthUnit),
                            (ax + bx) * 0.5f, (ay + by) * 0.5f - 4.dp.toPx(),
                            10.dp.toPx() * textFactor, android.graphics.Color.parseColor("#0369A1"),
                            labelPaint, haloPaint,
                        )
                    }
                }

                // Level-of-Detail (LOD): show edge lengths only when readable on screen
                if (ds.showEdgeLengths && (!isVeryZoomedOut || isSelected) && maxScreenDim >= 52.dp.toPx()) {
                    val edges = plot.edgeLengthsFeet(fpp)
                    edges.forEachIndexed { idx, ft ->
                        val a = plot.points[idx]; val b = plot.points[(idx + 1) % plot.points.size]
                        val ax = a.x * scale + offsetX; val ay = a.y * scale + offsetY
                        val bx = b.x * scale + offsetX; val by = b.y * scale + offsetY
                        if (hypot(bx - ax, by - ay) < 38.dp.toPx()) return@forEachIndexed
                        val mx = (ax + bx) * 0.5f; val my = (ay + by) * 0.5f
                        val angle = atan2((by - ay).toDouble(), (bx - ax).toDouble())
                        val nx = -sin(angle).toFloat() * 10.dp.toPx()
                        val ny = cos(angle).toFloat() * 10.dp.toPx()
                        drawHaloText(
                            AutoDagFormatter.formatLength(ft, ds.lengthUnit),
                            mx + nx, my + ny + 3.dp.toPx(),
                            10.5.dp.toPx() * textFactor, plot.colorArgb,
                            labelPaint, haloPaint,
                        )
                    }
                }

                if (ds.showPlotLabels && (isSelected || maxScreenDim >= 28.dp.toPx())) {
                    val c = plot.centroid()
                    val cx = c.x * scale + offsetX; val cy = c.y * scale + offsetY
                    drawHaloText(
                        plot.label, cx, cy - 2.dp.toPx() * textFactor,
                        12.dp.toPx() * textFactor, plot.colorArgb,
                        labelPaint, haloPaint,
                    )
                    if (isSelected || maxScreenDim >= 52.dp.toPx()) {
                        val areaTxt = AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), ds.areaUnit)
                        drawHaloText(
                            areaTxt, cx, cy + 12.dp.toPx() * textFactor,
                            11.dp.toPx() * textFactor, android.graphics.Color.parseColor("#0A2447"),
                            labelPaint, haloPaint,
                        )
                    }
                }

                if (ds.showCornerDots && (isSelected || maxScreenDim >= 44.dp.toPx())) {
                    val outerColor = if (isSelected && state.isDeleteVertexMode) Color(0xFFDC2626) else baseColor
                    val outerR = if (isSelected) 7.dp.toPx() else 3.8.dp.toPx()
                    val innerR = if (isSelected) 4.2.dp.toPx() else 2.2.dp.toPx()
                    plot.points.forEach { pt ->
                        val sx = pt.x * scale + offsetX; val sy = pt.y * scale + offsetY
                        drawCircle(outerColor, radius = outerR, center = Offset(sx, sy))
                        drawCircle(Color.White, radius = innerR, center = Offset(sx, sy))
                    }
                }
            }

            // Tape measurement overlay
            if (state.tapePoints.isNotEmpty()) {
                val tapeColor = Color(0xFFEA580C)
                for (i in 0 until state.tapePoints.lastIndex) {
                    val a = state.tapePoints[i]; val b = state.tapePoints[i + 1]
                    val ax = a.x * scale + offsetX; val ay = a.y * scale + offsetY
                    val bx = b.x * scale + offsetX; val by = b.y * scale + offsetY
                    drawLine(tapeColor, Offset(ax, ay), Offset(bx, by), strokeWidth = 2.8.dp.toPx())
                    val segFt = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                    drawHaloText(
                        AutoDagFormatter.formatLength(segFt, ds.lengthUnit),
                        (ax + bx) * 0.5f, (ay + by) * 0.5f - 6.dp.toPx(),
                        11.dp.toPx() * textFactor, android.graphics.Color.parseColor("#C2410C"),
                        labelPaint, haloPaint,
                    )
                }
                state.tapePoints.forEach { pt ->
                    drawCircle(tapeColor, radius = 6.dp.toPx(), center = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY))
                    drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY))
                }
            }

            // Manual draw live polygon preview
            if (state.manualDrawPoints.isNotEmpty()) {
                val drawColor = Color(0xFF0284C7)
                val mp = state.manualDrawPoints
                if (mp.size >= 3) {
                    val mPath = Path().apply {
                        moveTo(mp[0].x * scale + offsetX, mp[0].y * scale + offsetY)
                        for (i in 1 until mp.size) lineTo(mp[i].x * scale + offsetX, mp[i].y * scale + offsetY)
                        close()
                    }
                    drawPath(mPath, drawColor.copy(alpha = 0.16f))
                }
                for (i in 0 until mp.lastIndex) {
                    val a = mp[i]; val b = mp[i + 1]
                    val ax = a.x * scale + offsetX; val ay = a.y * scale + offsetY
                    val bx = b.x * scale + offsetX; val by = b.y * scale + offsetY
                    drawLine(drawColor, Offset(ax, ay), Offset(bx, by), strokeWidth = 2.6.dp.toPx())
                    val ft = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                    drawHaloText(
                        AutoDagFormatter.formatLength(ft, ds.lengthUnit),
                        (ax + bx) * 0.5f, (ay + by) * 0.5f - 6.dp.toPx(),
                        10.5.dp.toPx() * textFactor, android.graphics.Color.parseColor("#0369A1"),
                        labelPaint, haloPaint,
                    )
                }
                if (mp.size >= 3) {
                    val first = mp.first(); val last = mp.last()
                    drawLine(
                        drawColor.copy(alpha = 0.65f),
                        Offset(last.x * scale + offsetX, last.y * scale + offsetY),
                        Offset(first.x * scale + offsetX, first.y * scale + offsetY),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    )
                }
                mp.forEachIndexed { idx, pt ->
                    drawCircle(if (idx == 0) Color(0xFF00A66C) else drawColor, radius = 6.5.dp.toPx(), center = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY))
                    drawCircle(Color.White, radius = 3.2.dp.toPx(), center = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY))
                }
            }

            state.splitFirstPoint?.let { sp ->
                val c = Offset(sp.x * scale + offsetX, sp.y * scale + offsetY)
                drawCircle(Color(0xFFDC2626), radius = 11.dp.toPx(), center = c, style = Stroke(2.5.dp.toPx()))
                drawCircle(Color(0xFFDC2626), radius = 5.dp.toPx(), center = c)
            }

            state.selectedPlot?.let { sel ->
                if (sel.showDiagonals || state.isManualDiagonalMode) {
                    sel.points.forEachIndexed { idx, pt ->
                        val sx = pt.x * scale + offsetX; val sy = pt.y * scale + offsetY
                        val isStart = state.isManualDiagonalMode && state.manualDiagonalStartVertex == idx
                        if (isStart) drawCircle(Color(0xFF00A66C), radius = 13.dp.toPx(), center = Offset(sx, sy), style = Stroke(3.dp.toPx()))
                        drawHaloText(
                            AutoDagTriangulationHelper.cornerLetter(idx), sx, sy - 11.dp.toPx(),
                            10.5.dp.toPx() * textFactor,
                            if (isStart) android.graphics.Color.parseColor("#00A66C") else android.graphics.Color.parseColor("#0A2447"),
                            labelPaint, haloPaint,
                        )
                    }
                }
            }
            }

            if (state.scaleLinePoints.isNotEmpty()) {
                val amber = Color(0xFFF59E0B)
                if (state.scaleLinePoints.size >= 2) {
                    val a = state.scaleLinePoints[0]; val b = state.scaleLinePoints[1]
                    val ax = a.x * scale + offsetX; val ay = a.y * scale + offsetY
                    val bx = b.x * scale + offsetX; val by = b.y * scale + offsetY
                    drawLine(amber, Offset(ax, ay), Offset(bx, by), strokeWidth = 3.2.dp.toPx())
                    val pxDist = hypot(b.x - a.x, b.y - a.y)
                    drawHaloText(
                        "${AutoDagFormatter.formatPx(pxDist, 1)} px",
                        (ax + bx) * 0.5f, (ay + by) * 0.5f - 8.dp.toPx(),
                        11.5.dp.toPx(), android.graphics.Color.parseColor("#92400E"),
                        labelPaint, haloPaint,
                    )
                }
                state.scaleLinePoints.forEach { pt ->
                    val c = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY)
                    drawCircle(amber, radius = 9.dp.toPx(), center = c, style = Stroke(3.dp.toPx()))
                    drawCircle(Color.White, radius = 4.dp.toPx(), center = c)
                }
            }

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
            AutoDagCompareDividerOverlay(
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
            )
        }

        // Compact Zoom % + live HD DPI pill badge (tap to reset smoothly to Fit Sheet)
        val zoomPercent = ((scale / fitScaleState.coerceAtLeast(0.01f)) * 100f).roundToInt()
        if (bmp != null && (abs(zoomPercent - 100) >= 8 || hdTile != null)) {
            val hasBottomBar = state.activeTool == AutoDagToolMode.MANUAL_DRAW || state.selectedPlot != null
            Surface(
                color = PureWhite.copy(alpha = 0.94f),
                shape = RoundedCornerShape(50),
                shadowElevation = 3.dp,
                border = BorderStroke(1.dp, if (hdTile != null) Color(0xFF00A66C).copy(alpha = 0.45f) else SubtleBorder),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = if (hasBottomBar) 104.dp else 12.dp)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable { fitSheet(instant = false) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.FitScreen, contentDescription = "পুরো নকশা", tint = SurveyNavy, modifier = Modifier.size(14.dp))
                    Text(
                        text = " ${AutoDagFormatter.formatNumber(zoomPercent)}%",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = SurveyNavy,
                    )
                    if (hdTile != null) {
                        val dpiText = if (hdTile.effectiveDpi > 0) {
                            " • HD ${AutoDagFormatter.formatNumber(hdTile.effectiveDpi)} DPI"
                        } else {
                            " • HD"
                        }
                        Text(
                            text = dpiText,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF008F63),
                        )
                    } else if (state.isRenderingHdTile) {
                        Text(
                            text = " • HD...",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0284C7),
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawHaloText(
    text: String,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Int,
    labelPaint: Paint,
    haloPaint: Paint,
) {
    labelPaint.textSize = sizePx
    labelPaint.color = color
    haloPaint.textSize = sizePx
    haloPaint.strokeWidth = sizePx * 0.28f
    drawContext.canvas.nativeCanvas.drawText(text, x, y, haloPaint)
    drawContext.canvas.nativeCanvas.drawText(text, x, y, labelPaint)
}
