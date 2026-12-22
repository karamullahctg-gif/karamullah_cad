package com.example.ui.autodag

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.model.PointFData
import com.example.ui.theme.SoftCanvasTint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

class AutoDagCameraController {
    internal var zoomAction: ((Float) -> Unit)? = null
    internal var fitAction: (() -> Unit)? = null
    fun zoomIn() = zoomAction?.invoke(1.28f)
    fun zoomOut() = zoomAction?.invoke(1f / 1.28f)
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
    modifier: Modifier = Modifier,
) {
    val bmp = state.filteredBitmap ?: state.sourceBitmap
    val imageBitmap = remember(bmp) { bmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val density = LocalDensity.current

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var activeLoupeScreenPos by remember { mutableStateOf<Offset?>(null) }
    var activeLoupeImagePos by remember { mutableStateOf<Offset?>(null) }
    var activeDragPlotId by remember { mutableStateOf<String?>(null) }
    var activeDragVertexIdx by remember { mutableStateOf(-1) }

    val latestState by rememberUpdatedState(state)
    val latestOnTap by rememberUpdatedState(onTapImage)
    val latestDragStart by rememberUpdatedState(onDragVertexStart)
    val latestDrag by rememberUpdatedState(onDragVertex)
    val latestDragEnd by rememberUpdatedState(onDragVertexEnd)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(if (state.filterPreset == AutoDagFilterPreset.NIGHT) Color(0xFF0F172A) else SoftCanvasTint)
    ) {
        val viewW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        fun fitSheet() {
            val b = bmp ?: return
            val fitScale = min(viewW / b.width.toFloat(), viewH / b.height.toFloat()) * 0.94f
            scale = fitScale.coerceIn(0.05f, 12f)
            offsetX = (viewW - b.width * scale) / 2f
            offsetY = (viewH - b.height * scale) / 2f
        }

        fun focusPlot(plot: AutoDagPlot) {
            if (plot.points.isEmpty()) return
            val minX = plot.points.minOf { it.x }
            val maxX = plot.points.maxOf { it.x }
            val minY = plot.points.minOf { it.y }
            val maxY = plot.points.maxOf { it.y }
            val bw = (maxX - minX).coerceAtLeast(40f)
            val bh = (maxY - minY).coerceAtLeast(40f)
            val targetScale = min(viewW / (bw * 1.65f), viewH / (bh * 1.85f)).coerceIn(0.15f, 14f)
            scale = targetScale
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            offsetX = viewW * 0.5f - cx * scale
            offsetY = viewH * 0.48f - cy * scale
        }

        LaunchedEffect(bmp, state.fitCameraVersion, viewW, viewH) {
            if (bmp != null) fitSheet()
        }

        LaunchedEffect(state.focusPlotVersion) {
            if (state.focusPlotVersion > 0) {
                state.selectedPlot?.let(::focusPlot)
            }
        }

        LaunchedEffect(viewW, viewH, bmp) {
            cameraController.zoomAction = { factor ->
                val oldScale = scale
                val newScale = (oldScale * factor).coerceIn(0.08f, 18f)
                val cx = viewW * 0.5f
                val cy = viewH * 0.5f
                offsetX = cx - (cx - offsetX) * (newScale / oldScale)
                offsetY = cy - (cy - offsetY) * (newScale / oldScale)
                scale = newScale
            }
            cameraController.fitAction = { fitSheet() }
        }

        val handleHitPx = with(density) { 26.dp.toPx() }
        val touchSlopPx = with(density) { 10.dp.toPx() }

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

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bmp) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var moved = false
                        var multiTouch = false
                        var dragPlotId: String? = null
                        var dragVertexIdx = -1

                        // Check if user grabbed a corner vertex on the selected plot
                        val cur = latestState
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
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                multiTouch = true
                                dragPlotId = null
                                activeLoupeScreenPos = null
                                activeLoupeImagePos = null
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = pressed.fold(Offset.Zero) { acc, c -> acc + c.position } / pressed.size.toFloat()
                                val oldScale = scale
                                val newScale = (oldScale * zoom).coerceIn(0.08f, 18f)
                                offsetX = centroid.x - (centroid.x - offsetX) * (newScale / oldScale) + pan.x
                                offsetY = centroid.y - (centroid.y - offsetY) * (newScale / oldScale) + pan.y
                                scale = newScale
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else {
                                val change = pressed.first()
                                val delta = change.position - downPos
                                if (delta.getDistance() > touchSlopPx) moved = true

                                if (dragPlotId != null && dragVertexIdx >= 0 && !multiTouch) {
                                    val ix = (change.position.x - offsetX) / scale
                                    val iy = (change.position.y - offsetY) / scale
                                    latestDrag(dragPlotId!!, dragVertexIdx, ix, iy)
                                    if (latestState.displaySettings.showMagnifier) {
                                        activeLoupeScreenPos = change.position
                                        activeLoupeImagePos = Offset(ix, iy)
                                    }
                                    change.consume()
                                } else if (moved) {
                                    val pan = event.calculatePan()
                                    offsetX += pan.x
                                    offsetY += pan.y
                                    change.consume()
                                }
                            }
                        }

                        activeLoupeScreenPos = null
                        activeLoupeImagePos = null
                        activeDragPlotId = null
                        activeDragVertexIdx = -1

                        if (dragPlotId != null) {
                            latestDragEnd()
                        } else if (!moved && !multiTouch) {
                            val ix = (downPos.x - offsetX) / scale
                            val iy = (downPos.y - offsetY) / scale
                            latestOnTap(ix, iy)
                        }
                    }
                }
        ) {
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
                )
            }

            val ds = state.displaySettings
            val lineFactor = ds.lineWidthPercent / 100f
            val textFactor = ds.textSizePercent / 100f
            val fillAlpha = (ds.fillAlphaPercent / 100f).coerceIn(0f, 0.85f)
            val fpp = state.feetPerPx

            // Draw detected plots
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

                if (fillAlpha > 0.01f) {
                    drawPath(
                        path = path,
                        color = baseColor.copy(alpha = if (isSelected) (fillAlpha + 0.08f).coerceAtMost(0.85f) else fillAlpha),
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

                // Triangulation diagonals
                if (plot.showDiagonals) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    plot.triangulationIndices().forEach { (i, j) ->
                        val a = plot.points[i]
                        val b = plot.points[j]
                        val ax = a.x * scale + offsetX
                        val ay = a.y * scale + offsetY
                        val bx = b.x * scale + offsetX
                        val by = b.y * scale + offsetY
                        drawLine(
                            color = Color(0xFF0284C7),
                            start = Offset(ax, ay),
                            end = Offset(bx, by),
                            strokeWidth = 1.8.dp.toPx() * lineFactor,
                            pathEffect = dash,
                        )
                        val diagFt = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                        drawHaloText(
                            text = AutoDagFormatter.formatLength(diagFt, ds.lengthUnit),
                            x = (ax + bx) * 0.5f,
                            y = (ay + by) * 0.5f - 4.dp.toPx(),
                            sizePx = 10.dp.toPx() * textFactor,
                            color = android.graphics.Color.parseColor("#0369A1"),
                            labelPaint = labelPaint,
                            haloPaint = haloPaint,
                        )
                    }
                }

                // Edge lengths
                if (ds.showEdgeLengths) {
                    val edges = plot.edgeLengthsFeet(fpp)
                    edges.forEachIndexed { idx, ft ->
                        val a = plot.points[idx]
                        val b = plot.points[(idx + 1) % plot.points.size]
                        val ax = a.x * scale + offsetX
                        val ay = a.y * scale + offsetY
                        val bx = b.x * scale + offsetX
                        val by = b.y * scale + offsetY
                        if (hypot(bx - ax, by - ay) < 34.dp.toPx()) return@forEachIndexed
                        val mx = (ax + bx) * 0.5f
                        val my = (ay + by) * 0.5f
                        val angle = atan2((by - ay).toDouble(), (bx - ax).toDouble())
                        val nx = -sin(angle).toFloat() * 10.dp.toPx()
                        val ny = cos(angle).toFloat() * 10.dp.toPx()
                        drawHaloText(
                            text = AutoDagFormatter.formatLength(ft, ds.lengthUnit),
                            x = mx + nx,
                            y = my + ny + 3.dp.toPx(),
                            sizePx = 10.5.dp.toPx() * textFactor,
                            color = plot.colorArgb,
                            labelPaint = labelPaint,
                            haloPaint = haloPaint,
                        )
                    }
                }

                // Center label + area
                if (ds.showPlotLabels) {
                    val c = plot.centroid()
                    val cx = c.x * scale + offsetX
                    val cy = c.y * scale + offsetY
                    val areaTxt = AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), ds.areaUnit)
                    drawHaloText(
                        text = plot.label,
                        x = cx,
                        y = cy - 2.dp.toPx() * textFactor,
                        sizePx = 12.dp.toPx() * textFactor,
                        color = plot.colorArgb,
                        labelPaint = labelPaint,
                        haloPaint = haloPaint,
                    )
                    drawHaloText(
                        text = areaTxt,
                        x = cx,
                        y = cy + 12.dp.toPx() * textFactor,
                        sizePx = 11.dp.toPx() * textFactor,
                        color = android.graphics.Color.parseColor("#0A2447"),
                        labelPaint = labelPaint,
                        haloPaint = haloPaint,
                    )
                }

                // Corner dots (red halo when Delete Vertex mode is active)
                if (ds.showCornerDots) {
                    val outerColor = if (isSelected && state.isDeleteVertexMode) Color(0xFFDC2626) else baseColor
                    val outerR = if (isSelected) 7.dp.toPx() else 4.2.dp.toPx()
                    val innerR = if (isSelected) 4.2.dp.toPx() else 2.5.dp.toPx()
                    plot.points.forEach { pt ->
                        val sx = pt.x * scale + offsetX
                        val sy = pt.y * scale + offsetY
                        drawCircle(outerColor, radius = outerR, center = Offset(sx, sy))
                        drawCircle(Color.White, radius = innerR, center = Offset(sx, sy))
                    }
                }
            }

            // Tape measurement overlay
            if (state.tapePoints.isNotEmpty()) {
                val tapeColor = Color(0xFFEA580C)
                for (i in 0 until state.tapePoints.lastIndex) {
                    val a = state.tapePoints[i]
                    val b = state.tapePoints[i + 1]
                    val ax = a.x * scale + offsetX
                    val ay = a.y * scale + offsetY
                    val bx = b.x * scale + offsetX
                    val by = b.y * scale + offsetY
                    drawLine(tapeColor, Offset(ax, ay), Offset(bx, by), strokeWidth = 2.8.dp.toPx())
                    val segFt = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                    drawHaloText(
                        text = AutoDagFormatter.formatLength(segFt, ds.lengthUnit),
                        x = (ax + bx) * 0.5f,
                        y = (ay + by) * 0.5f - 6.dp.toPx(),
                        sizePx = 11.dp.toPx() * textFactor,
                        color = android.graphics.Color.parseColor("#C2410C"),
                        labelPaint = labelPaint,
                        haloPaint = haloPaint,
                    )
                }
                state.tapePoints.forEach { pt ->
                    val sx = pt.x * scale + offsetX
                    val sy = pt.y * scale + offsetY
                    drawCircle(tapeColor, radius = 6.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(sx, sy))
                }
            }

            // Manual draw live polygon preview ("দাগ পরিমাপ")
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
                        text = AutoDagFormatter.formatLength(ft, ds.lengthUnit),
                        x = (ax + bx) * 0.5f,
                        y = (ay + by) * 0.5f - 6.dp.toPx(),
                        sizePx = 10.5.dp.toPx() * textFactor,
                        color = android.graphics.Color.parseColor("#0369A1"),
                        labelPaint = labelPaint,
                        haloPaint = haloPaint,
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
                    val sx = pt.x * scale + offsetX; val sy = pt.y * scale + offsetY
                    drawCircle(if (idx == 0) Color(0xFF00A66C) else drawColor, radius = 6.5.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(Color.White, radius = 3.2.dp.toPx(), center = Offset(sx, sy))
                }
            }

            // 2-point split origin marker
            state.splitFirstPoint?.let { sp ->
                val sx = sp.x * scale + offsetX; val sy = sp.y * scale + offsetY
                drawCircle(Color(0xFFDC2626), radius = 11.dp.toPx(), center = Offset(sx, sy), style = Stroke(2.5.dp.toPx()))
                drawCircle(Color(0xFFDC2626), radius = 5.dp.toPx(), center = Offset(sx, sy))
            }

            // Corner letters & active manual diagonal start vertex marker
            state.selectedPlot?.let { sel ->
                if (sel.showDiagonals || state.isManualDiagonalMode) {
                    sel.points.forEachIndexed { idx, pt ->
                        val sx = pt.x * scale + offsetX
                        val sy = pt.y * scale + offsetY
                        val isStart = state.isManualDiagonalMode && state.manualDiagonalStartVertex == idx
                        if (isStart) {
                            drawCircle(Color(0xFF00A66C), radius = 13.dp.toPx(), center = Offset(sx, sy), style = Stroke(3.dp.toPx()))
                        }
                        drawHaloText(
                            text = AutoDagTriangulationHelper.cornerLetter(idx),
                            x = sx,
                            y = sy - 11.dp.toPx(),
                            sizePx = 10.5.dp.toPx() * textFactor,
                            color = if (isStart) android.graphics.Color.parseColor("#00A66C") else android.graphics.Color.parseColor("#0A2447"),
                            labelPaint = labelPaint,
                            haloPaint = haloPaint,
                        )
                    }
                }
            }

            // Scale calibration line & points
            if (state.scaleLinePoints.isNotEmpty()) {
                val amber = Color(0xFFF59E0B)
                if (state.scaleLinePoints.size >= 2) {
                    val a = state.scaleLinePoints[0]; val b = state.scaleLinePoints[1]
                    val ax = a.x * scale + offsetX; val ay = a.y * scale + offsetY
                    val bx = b.x * scale + offsetX; val by = b.y * scale + offsetY
                    drawLine(amber, Offset(ax, ay), Offset(bx, by), strokeWidth = 3.2.dp.toPx())
                    val pxDist = hypot(b.x - a.x, b.y - a.y)
                    drawHaloText(
                        text = "${AutoDagFormatter.formatPx(pxDist, 1)} px",
                        x = (ax + bx) * 0.5f,
                        y = (ay + by) * 0.5f - 8.dp.toPx(),
                        sizePx = 11.5.dp.toPx(),
                        color = android.graphics.Color.parseColor("#92400E"),
                        labelPaint = labelPaint,
                        haloPaint = haloPaint,
                    )
                }
                state.scaleLinePoints.forEach { pt ->
                    val sx = pt.x * scale + offsetX
                    val sy = pt.y * scale + offsetY
                    drawCircle(amber, radius = 9.dp.toPx(), center = Offset(sx, sy), style = Stroke(3.dp.toPx()))
                    drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(sx, sy))
                }
            }

            // Magnifier Loupe while dragging vertex
            val loupeScreen = activeLoupeScreenPos
            val loupeImg = activeLoupeImagePos
            if (loupeScreen != null && loupeImg != null && imageBitmap != null) {
                val radius = 46.dp.toPx()
                val loupeCenter = Offset(
                    loupeScreen.x.coerceIn(radius + 12f, size.width - radius - 12f),
                    (loupeScreen.y - radius - 34.dp.toPx()).coerceAtLeast(radius + 16f),
                )
                val loupePath = Path().apply {
                    addOval(
                        androidx.compose.ui.geometry.Rect(
                            loupeCenter.x - radius,
                            loupeCenter.y - radius,
                            loupeCenter.x + radius,
                            loupeCenter.y + radius,
                        )
                    )
                }
                drawCircle(Color.White, radius = radius + 4.dp.toPx(), center = loupeCenter)
                clipPath(loupePath) {
                    val magScale = (scale * 2.4f).coerceIn(1.2f, 18f)
                    val dx = loupeCenter.x - loupeImg.x * magScale
                    val dy = loupeCenter.y - loupeImg.y * magScale
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                        dstOffset = IntOffset(dx.roundToInt(), dy.roundToInt()),
                        dstSize = IntSize(
                            (imageBitmap.width * magScale).roundToInt().coerceAtLeast(1),
                            (imageBitmap.height * magScale).roundToInt().coerceAtLeast(1),
                        ),
                    )
                    // Precision crosshair inside loupe
                    drawLine(
                        Color(0xFFF50036),
                        Offset(loupeCenter.x - 14.dp.toPx(), loupeCenter.y),
                        Offset(loupeCenter.x + 14.dp.toPx(), loupeCenter.y),
                        strokeWidth = 1.6.dp.toPx(),
                    )
                    drawLine(
                        Color(0xFFF50036),
                        Offset(loupeCenter.x, loupeCenter.y - 14.dp.toPx()),
                        Offset(loupeCenter.x, loupeCenter.y + 14.dp.toPx()),
                        strokeWidth = 1.6.dp.toPx(),
                    )
                }
                drawCircle(Color(0xFF0A2447), radius = radius + 2.dp.toPx(), center = loupeCenter, style = Stroke(2.5.dp.toPx()))

                // Live distance readout badge directly beneath magnifier loupe
                val dragPlot = state.plots.firstOrNull { it.id == activeDragPlotId }
                if (dragPlot != null && activeDragVertexIdx in dragPlot.points.indices && dragPlot.points.size >= 2) {
                    val prevIdx = if (activeDragVertexIdx == 0) dragPlot.points.lastIndex else activeDragVertexIdx - 1
                    val prevPt = dragPlot.points[prevIdx]
                    val curPt = dragPlot.points[activeDragVertexIdx]
                    val ft = hypot((curPt.x - prevPt.x).toDouble(), (curPt.y - prevPt.y).toDouble()) * fpp
                    val link = ft / 0.66
                    val mapInches = ft / (state.effectiveRfDenominator / 12.0)
                    val badgeTxt = "${AutoDagFormatter.formatLength(ft, ds.lengthUnit)}  •  ${AutoDagFormatter.formatPx(link.toFloat(), 1)} লি.  •  ${AutoDagFormatter.formatPx(mapInches.toFloat(), 2)}\""
                    val badgeW = (badgeTxt.length * 6.8f).dp.toPx().coerceAtLeast(130.dp.toPx())
                    val bx = (loupeCenter.x - badgeW * 0.5f).coerceIn(8f, size.width - badgeW - 8f)
                    val by = loupeCenter.y + radius + 8.dp.toPx()
                    drawRoundRect(
                        color = Color(0xE60A2447),
                        topLeft = Offset(bx, by),
                        size = Size(badgeW, 24.dp.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f, 12f),
                    )
                    labelPaint.textSize = 10.5.dp.toPx()
                    labelPaint.color = android.graphics.Color.WHITE
                    drawContext.canvas.nativeCanvas.drawText(badgeTxt, bx + badgeW * 0.5f, by + 16.dp.toPx(), labelPaint)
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
