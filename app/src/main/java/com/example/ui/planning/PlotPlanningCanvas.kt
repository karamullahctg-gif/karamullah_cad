package com.example.ui.planning

import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.example.model.toBengaliDigits
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class PlanningCameraBridge {
    var scale by mutableFloatStateOf(7.5f)
    var offsetX by mutableFloatStateOf(0f)
    var offsetY by mutableFloatStateOf(0f)
    var widthPx by mutableFloatStateOf(0f)
    var heightPx by mutableFloatStateOf(0f)

    fun fitPlots(plots: List<PlanningPlot>) {
        if (widthPx <= 0f || heightPx <= 0f) return
        val pts = plots.flatMap { it.points }
        if (pts.isEmpty()) {
            scale = 7.5f
            offsetX = widthPx / 2f
            offsetY = heightPx / 2f
            return
        }
        val minX = pts.minOf { it.x }
        val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }
        val maxY = pts.maxOf { it.y }
        val worldW = (maxX - minX).coerceAtLeast(12.0).toFloat()
        val worldH = (maxY - minY).coerceAtLeast(12.0).toFloat()
        val newScale = min((widthPx * 0.66f) / worldW, (heightPx * 0.50f) / worldH).coerceIn(1.5f, 40f)
        val cx = ((minX + maxX) * 0.5).toFloat()
        val cy = ((minY + maxY) * 0.5).toFloat()
        scale = newScale
        offsetX = widthPx / 2f - cx * newScale
        offsetY = heightPx / 2f - cy * newScale
    }

    fun zoomBy(factor: Float) {
        val old = scale.coerceAtLeast(1f)
        val next = (old * factor).coerceIn(1.5f, 45f)
        val ratio = next / old
        val cx = widthPx / 2f
        val cy = heightPx / 2f
        offsetX = cx - (cx - offsetX) * ratio
        offsetY = cy - (cy - offsetY) * ratio
        scale = next
    }
}

@Composable
fun PlotPlanningCanvas(
    state: PlotPlanningUiState,
    bridge: PlanningCameraBridge,
    onCanvasTap: (PlanningPoint) -> Unit,
    onVertexDragStart: () -> Unit,
    onVertexDragged: (plotIndex: Int, vertexIndex: Int, newPoint: PlanningPoint) -> Unit,
    onVertexDragEnd: () -> Unit,
    onWholePlotDragStart: (plotIndex: Int) -> Unit,
    onWholePlotDragged: (plotIndex: Int, totalDx: Double, totalDy: Double) -> Unit,
    onWholePlotDragEnd: () -> Unit,
    onAddNoteTap: (PlanningPoint) -> Unit,
    isAddNoteMode: Boolean,
    onAutoCloseDrawing: () -> Unit = {},
    onDeleteVertex: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val currentState by rememberUpdatedState(state)
    val currentTap by rememberUpdatedState(onCanvasTap)
    val currentDragStart by rememberUpdatedState(onVertexDragStart)
    val currentDrag by rememberUpdatedState(onVertexDragged)
    val currentDragEnd by rememberUpdatedState(onVertexDragEnd)
    val currentWholeStart by rememberUpdatedState(onWholePlotDragStart)
    val currentWholeDrag by rememberUpdatedState(onWholePlotDragged)
    val currentWholeEnd by rememberUpdatedState(onWholePlotDragEnd)
    val currentNoteTap by rememberUpdatedState(onAddNoteTap)
    val currentNoteMode by rememberUpdatedState(isAddNoteMode)
    val currentAutoClose by rememberUpdatedState(onAutoCloseDrawing)
    val currentDeleteVertex by rememberUpdatedState(onDeleteVertex)

    var didInitialFit by remember { mutableStateOf(false) }
    var activeSnapTarget by remember { mutableStateOf<PlanningPoint?>(null) }
    var hoverSplitPreviewPt by remember { mutableStateOf<PlanningPoint?>(null) }

    LaunchedEffect(state.cameraResetVersion) {
        if (bridge.widthPx > 0f) bridge.fitPlots(state.plots)
    }

    LaunchedEffect(state.activeTool, state.splitPoints.size) {
        if (state.splitPoints.isEmpty()) hoverSplitPreviewPt = null
    }

    fun screenToWorld(sx: Float, sy: Float, camScale: Float, ox: Float, oy: Float, angleDeg: Float): PlanningPoint {
        val wx0 = (sx - ox) / camScale.coerceAtLeast(0.5f)
        val wy0 = (sy - oy) / camScale.coerceAtLeast(0.5f)
        if (angleDeg == 0f) return PlanningPoint(wx0.toDouble(), wy0.toDouble())
        val rad = -Math.toRadians(angleDeg.toDouble())
        val c = cos(rad)
        val s = sin(rad)
        return PlanningPoint(wx0 * c - wy0 * s, wx0 * s + wy0 * c)
    }

    fun worldToScreen(pt: PlanningPoint, camScale: Float, ox: Float, oy: Float, angleDeg: Float): Pair<Float, Float> {
        val rx: Double
        val ry: Double
        if (angleDeg == 0f) {
            rx = pt.x
            ry = pt.y
        } else {
            val rad = Math.toRadians(angleDeg.toDouble())
            val c = cos(rad)
            val s = sin(rad)
            rx = pt.x * c - pt.y * s
            ry = pt.x * s + pt.y * c
        }
        return (rx.toFloat() * camScale + ox) to (ry.toFloat() * camScale + oy)
    }

    val gridPaint = remember { Paint().apply { color = Color.parseColor("#E6EDF7"); strokeWidth = 1.4f } }
    val majorGridPaint = remember { Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 2f } }
    val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val strokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val glowPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(65, 0, 119, 230)
        }
    }
    val warnPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#DC2626")
            strokeCap = Paint.Cap.ROUND
        }
    }
    val diagPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#1E88E5")
            strokeCap = Paint.Cap.ROUND
        }
    }
    val tapePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#D98200")
            strokeCap = Paint.Cap.ROUND
        }
    }
    val drawLinePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#0288D1")
            strokeCap = Paint.Cap.ROUND
        }
    }
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A2447")
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val subLabelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textAlign = Paint.Align.CENTER
        }
    }
    val anglePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6A1B9A")
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val pillBgPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val pillTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val path = remember { Path() }
    val rect = remember { RectF() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color(0xFFF6F9FE))
            .onSizeChanged { size ->
                bridge.widthPx = size.width.toFloat()
                bridge.heightPx = size.height.toFloat()
                if (!didInitialFit && size.width > 0 && size.height > 0) {
                    bridge.fitPlots(currentState.plots)
                    didInitialFit = true
                }
            }
            .pointerInput(Unit) {
                val hitRadius = 26.dp.toPx()
                val slop = 10.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position
                    val st = currentState
                    val startWorld = screenToWorld(startPos.x, startPos.y, bridge.scale, bridge.offsetX, bridge.offsetY, st.northAngleDeg)
                    var draggingPlot = -1
                    var draggingVert = -1
                    var draggingWholePlot = -1
                    var moved = false

                    if (st.activeTool == PlanningTool.MOVE && !currentNoteMode) {
                        val selIdx = st.selectedPlotIndex
                        val selPlot = st.plots.getOrNull(selIdx)
                        selPlot?.points?.forEachIndexed { vIdx, wp ->
                            val (px, py) = worldToScreen(wp, bridge.scale, bridge.offsetX, bridge.offsetY, st.northAngleDeg)
                            if (hypot((startPos.x - px).toDouble(), (startPos.y - py).toDouble()) <= hitRadius) {
                                draggingPlot = selIdx
                                draggingVert = vIdx
                            }
                        }
                    } else if (st.activeTool == PlanningTool.MOVE_WHOLE_PLOT && !currentNoteMode) {
                        val hitIdx = st.plots.indexOfLast { PlotGeometryEngine.pointInPolygon(startWorld, it.points) }
                        if (hitIdx >= 0) draggingWholePlot = hitIdx
                    }

                    if (draggingPlot >= 0) currentDragStart()
                    if (draggingWholePlot >= 0) currentWholeStart(draggingWholePlot)

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            if (draggingPlot >= 0) {
                                draggingPlot = -1
                                draggingVert = -1
                                activeSnapTarget = null
                                currentDragEnd()
                            }
                            if (draggingWholePlot >= 0) {
                                draggingWholePlot = -1
                                currentWholeEnd()
                            }
                            moved = true
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = pressed.fold(androidx.compose.ui.geometry.Offset.Zero) { acc, c -> acc + c.position } / pressed.size.toFloat()
                            val oldScale = bridge.scale.coerceAtLeast(1f)
                            val newScale = (oldScale * zoom).coerceIn(1.5f, 45f)
                            val ratio = newScale / oldScale
                            bridge.offsetX = centroid.x - (centroid.x - bridge.offsetX) * ratio + pan.x
                            bridge.offsetY = centroid.y - (centroid.y - bridge.offsetY) * ratio + pan.y
                            bridge.scale = newScale
                            event.changes.forEach { it.consume() }
                        } else {
                            val change = pressed.first()
                            val delta = change.position - change.previousPosition
                            if (hypot((change.position.x - startPos.x).toDouble(), (change.position.y - startPos.y).toDouble()) > slop) {
                                moved = true
                            }
                            val liveSt = currentState
                            val rawWp = screenToWorld(change.position.x, change.position.y, bridge.scale, bridge.offsetX, bridge.offsetY, liveSt.northAngleDeg)

                            if ((liveSt.activeTool == PlanningTool.SPLIT_TWO_POINT || liveSt.activeTool == PlanningTool.DIRECT_CUT) && liveSt.splitPoints.size == 1) {
                                hoverSplitPreviewPt = rawWp
                            }

                            if (draggingPlot >= 0 && draggingVert >= 0) {
                                val targetPt = if (liveSt.snapEnabled) {
                                    val snapRadiusFt = (20.dp.toPx() / bridge.scale.coerceAtLeast(1f)).toDouble()
                                    val (snapped, hitVertex) = PlotGeometryEngine.findSnapPoint(
                                        raw = rawWp,
                                        plots = liveSt.plots,
                                        excludePlotIndex = draggingPlot,
                                        excludeVertexIndex = draggingVert,
                                        vertexSnapRadiusFt = snapRadiusFt,
                                        gridStepFt = 0.5,
                                    )
                                    activeSnapTarget = if (hitVertex) snapped else null
                                    snapped
                                } else {
                                    activeSnapTarget = null
                                    rawWp
                                }
                                currentDrag(draggingPlot, draggingVert, targetPt)
                                change.consume()
                            } else if (draggingWholePlot >= 0 && moved) {
                                currentWholeDrag(draggingWholePlot, rawWp.x - startWorld.x, rawWp.y - startWorld.y)
                                change.consume()
                            } else if (moved) {
                                bridge.offsetX += delta.x
                                bridge.offsetY += delta.y
                                change.consume()
                            }
                        }
                    }

                    if (draggingPlot >= 0) {
                        activeSnapTarget = null
                        currentDragEnd()
                    }
                    if (draggingWholePlot >= 0) {
                        currentWholeEnd()
                    }

                    if (!moved) {
                        val tapSt = currentState
                        val snapClosePx = 28.dp.toPx()
                        if (currentNoteMode) {
                            currentNoteTap(startWorld)
                        } else if (tapSt.activeTool == PlanningTool.DRAW_PLOT && tapSt.drawingPoints.size >= 3) {
                            val (p1x, p1y) = worldToScreen(tapSt.drawingPoints.first(), bridge.scale, bridge.offsetX, bridge.offsetY, tapSt.northAngleDeg)
                            if (hypot((startPos.x - p1x).toDouble(), (startPos.y - p1y).toDouble()) <= snapClosePx) {
                                currentAutoClose()
                            } else {
                                currentTap(startWorld)
                            }
                        } else if (tapSt.activeTool == PlanningTool.DELETE_VERTEX) {
                            val selPlot = tapSt.selectedPlot
                            var hitVert = -1
                            var bestDist = Double.MAX_VALUE
                            selPlot?.points?.forEachIndexed { vIdx, wp ->
                                val (vx, vy) = worldToScreen(wp, bridge.scale, bridge.offsetX, bridge.offsetY, tapSt.northAngleDeg)
                                val d = hypot((startPos.x - vx).toDouble(), (startPos.y - vy).toDouble())
                                if (d <= snapClosePx && d < bestDist) {
                                    bestDist = d
                                    hitVert = vIdx
                                }
                            }
                            if (hitVert >= 0) currentDeleteVertex(hitVert)
                        } else {
                            currentTap(startWorld)
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val density = this.density
            val s = bridge.scale
            val ox = bridge.offsetX
            val oy = bridge.offsetY
            val angleDeg = state.northAngleDeg

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas

                // 1. Blueprint Grid
                if (state.showGrid) {
                    val minorStep = (5f * s).coerceAtLeast(22.dp.toPx())
                    val majorEvery = 4
                    val startX = ((ox % minorStep) + minorStep) % minorStep
                    val startY = ((oy % minorStep) + minorStep) % minorStep
                    var idxX = 0
                    var gx = startX - minorStep
                    while (gx < size.width + minorStep) {
                        nc.drawLine(gx, 0f, gx, size.height, if (idxX % majorEvery == 0) majorGridPaint else gridPaint)
                        gx += minorStep
                        idxX++
                    }
                    var idxY = 0
                    var gy = startY - minorStep
                    while (gy < size.height + minorStep) {
                        nc.drawLine(0f, gy, size.width, gy, if (idxY % majorEvery == 0) majorGridPaint else gridPaint)
                        gy += minorStep
                        idxY++
                    }
                }

                // 2. Plots
                state.plots.forEachIndexed { plotIdx, plot ->
                    if (plot.points.size < 3) return@forEachIndexed
                    val isSelected = plotIdx == state.selectedPlotIndex
                    val selfCrossing = PlotGeometryEngine.hasSelfIntersection(plot.points)

                    path.reset()
                    plot.points.forEachIndexed { i, wp ->
                        val (px, py) = worldToScreen(wp, s, ox, oy, angleDeg)
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()

                    fillPaint.color = if (selfCrossing) Color.argb(120, 254, 202, 202) else plot.colorArgb
                    nc.drawPath(path, fillPaint)

                    // Subtle halo glow on selected plot for crisp modern hierarchy
                    if (isSelected && !selfCrossing) {
                        glowPaint.strokeWidth = 7f * density
                        glowPaint.color = Color.argb(55, 0, 119, 230)
                        nc.drawPath(path, glowPaint)
                    }

                    if (selfCrossing) {
                        warnPaint.strokeWidth = 2.8f * density
                        warnPaint.pathEffect = DashPathEffect(floatArrayOf(8f * density, 5f * density), 0f)
                        nc.drawPath(path, warnPaint)
                    } else {
                        strokePaint.color = if (isSelected && !plot.isRoad) Color.parseColor("#0077E6") else plot.strokeArgb
                        strokePaint.strokeWidth = (if (isSelected) 2.6f else 1.7f) * density
                        nc.drawPath(path, strokePaint)
                    }

                    // Optional Triangulation Diagonals
                    if (state.showDiagonals && plot.points.size >= 4 && !plot.isRoad) {
                        diagPaint.strokeWidth = 1.5f * density
                        diagPaint.pathEffect = DashPathEffect(floatArrayOf(7f * density, 5f * density), 0f)
                        PlotGeometryEngine.triangulateDiagonals(plot.points).forEach { (i1, i2) ->
                            val (x1, y1) = worldToScreen(plot.points[i1], s, ox, oy, angleDeg)
                            val (x2, y2) = worldToScreen(plot.points[i2], s, ox, oy, angleDeg)
                            nc.drawLine(x1, y1, x2, y2, diagPaint)
                            val lenFt = PlotGeometryEngine.distance(plot.points[i1], plot.points[i2])
                            drawRotatedText(nc, state.unit.format(lenFt), x1, y1, x2, y2, subLabelPaint, 9.2f * density, Color.parseColor("#0277BD"))
                        }
                    }

                    val labelCenterWorld = PlotGeometryEngine.visualLabelCenter(plot.points)
                    val labelCenterScreen = worldToScreen(labelCenterWorld, s, ox, oy, angleDeg)

                    // Edge lengths (+ optional surveying bearing)
                    for (i in plot.points.indices) {
                        val a = plot.points[i]
                        val b = plot.points[(i + 1) % plot.points.size]
                        val (x1, y1) = worldToScreen(a, s, ox, oy, angleDeg)
                        val (x2, y2) = worldToScreen(b, s, ox, oy, angleDeg)
                        val segScreenLen = hypot((x2 - x1).toDouble(), (y2 - y1).toDouble())
                        if (segScreenLen > 30f * density) {
                            val mx = (x1 + x2) / 2f
                            val my = (y1 + y2) / 2f
                            val dx = labelCenterScreen.first - mx
                            val dy = labelCenterScreen.second - my
                            val dl = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                            val off = 11f * density
                            val edgeText = if (state.showBearings && segScreenLen > 68f * density) {
                                val az = PlotGeometryEngine.edgeAzimuthDeg(a, b, angleDeg)
                                "${state.unit.format(PlotGeometryEngine.distance(a, b))} (${PlotGeometryEngine.formatBearingShort(az)})"
                            } else {
                                state.unit.format(PlotGeometryEngine.distance(a, b))
                            }
                            drawRotatedText(
                                nc,
                                edgeText,
                                x1 + dx / dl * off,
                                y1 + dy / dl * off,
                                x2 + dx / dl * off,
                                y2 + dy / dl * off,
                                subLabelPaint,
                                10f * density,
                                Color.parseColor("#0F2A38"),
                            )
                        }
                    }

                    // Optional Interior Corner Angles (°)
                    if (state.showAngles && !plot.isRoad && plot.points.size >= 3) {
                        anglePaint.textSize = 9.2f * density
                        plot.points.forEachIndexed { vIdx, wp ->
                            val (px, py) = worldToScreen(wp, s, ox, oy, angleDeg)
                            val dx = labelCenterScreen.first - px
                            val dy = labelCenterScreen.second - py
                            val dl = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
                            val deg = PlotGeometryEngine.interiorAngleDeg(plot.points, vIdx)
                            val tx = px + dx / dl * (15f * density)
                            val ty = py + dy / dl * (15f * density)
                            nc.drawText("${toBengaliDigits("%.0f".format(deg))}°", tx, ty, anglePaint)
                        }
                    }

                    // Center label + exact decimal area (always inside parcel!)
                    val (cx, cy) = labelCenterScreen
                    labelPaint.textSize = 12.2f * density
                    labelPaint.color = if (selfCrossing) Color.parseColor("#991B1B") else Color.parseColor("#0A2447")
                    nc.drawText(plot.label, cx, cy - 2f * density, labelPaint)
                    if (selfCrossing) {
                        subLabelPaint.textSize = 9.5f * density
                        subLabelPaint.color = Color.parseColor("#DC2626")
                        nc.drawText("⚠ রেখা ক্রস করেছে", cx, cy + 12f * density, subLabelPaint)
                    } else if (!plot.isRoad) {
                        val areaDecimal = PlotGeometryEngine.areaSqFeet(plot.points) / 435.6
                        subLabelPaint.textSize = 10f * density
                        subLabelPaint.color = Color.parseColor("#1B4D3E")
                        nc.drawText("${toBengaliDigits("%.2f".format(areaDecimal))} শতক", cx, cy + 12f * density, subLabelPaint)
                    }

                    // Corner handles on selected plot in MOVE or DELETE_VERTEX mode
                    if (isSelected && state.activeTool == PlanningTool.MOVE) {
                        plot.points.forEach { wp ->
                            val (px, py) = worldToScreen(wp, s, ox, oy, angleDeg)
                            fillPaint.color = Color.WHITE
                            nc.drawCircle(px, py, 6.2f * density, fillPaint)
                            strokePaint.color = Color.parseColor("#0077E6")
                            strokePaint.strokeWidth = 2f * density
                            nc.drawCircle(px, py, 6.2f * density, strokePaint)
                        }
                    } else if (isSelected && state.activeTool == PlanningTool.DELETE_VERTEX) {
                        plot.points.forEach { wp ->
                            val (px, py) = worldToScreen(wp, s, ox, oy, angleDeg)
                            fillPaint.color = Color.argb(55, 220, 38, 38)
                            nc.drawCircle(px, py, 13f * density, fillPaint)
                            fillPaint.color = Color.parseColor("#DC2626")
                            nc.drawCircle(px, py, 8f * density, fillPaint)
                            strokePaint.color = Color.WHITE
                            strokePaint.strokeWidth = 1.8f * density
                            nc.drawCircle(px, py, 8f * density, strokePaint)
                            val xOff = 3.2f * density
                            nc.drawLine(px - xOff, py - xOff, px + xOff, py + xOff, strokePaint)
                            nc.drawLine(px + xOff, py - xOff, px - xOff, py + xOff, strokePaint)
                        }
                    }
                }

                // Magnetic Snap Ring Feedback
                activeSnapTarget?.let { sp ->
                    val (px, py) = worldToScreen(sp, s, ox, oy, angleDeg)
                    strokePaint.color = Color.parseColor("#00A86B")
                    strokePaint.strokeWidth = 2.4f * density
                    nc.drawCircle(px, py, 14f * density, strokePaint)
                    fillPaint.color = Color.argb(60, 0, 168, 107)
                    nc.drawCircle(px, py, 14f * density, fillPaint)
                }

                // 3. Custom Notes
                state.notes.forEach { note ->
                    val (nx, ny) = worldToScreen(PlanningPoint(note.x, note.y), s, ox, oy, angleDeg)
                    labelPaint.textSize = 11f * density
                    labelPaint.color = Color.parseColor("#0A2447")
                    val tw = labelPaint.measureText(note.text)
                    rect.set(nx - tw / 2f - 8f * density, ny - 10f * density, nx + tw / 2f + 8f * density, ny + 8f * density)
                    fillPaint.color = Color.argb(242, 255, 248, 225)
                    nc.drawRoundRect(rect, 8f * density, 8f * density, fillPaint)
                    strokePaint.color = Color.parseColor("#FFB300")
                    strokePaint.strokeWidth = 1.2f * density
                    nc.drawRoundRect(rect, 8f * density, 8f * density, strokePaint)
                    nc.drawText(note.text, nx, ny + 3f * density, labelPaint)
                }

                // 4. Custom Drawing / Road Polyline Preview (with subtle closing line for plots!)
                if (state.drawingPoints.isNotEmpty()) {
                    drawLinePaint.strokeWidth = 3f * density
                    drawLinePaint.pathEffect = null
                    for (i in 0 until state.drawingPoints.size - 1) {
                        val (x1, y1) = worldToScreen(state.drawingPoints[i], s, ox, oy, angleDeg)
                        val (x2, y2) = worldToScreen(state.drawingPoints[i + 1], s, ox, oy, angleDeg)
                        nc.drawLine(x1, y1, x2, y2, drawLinePaint)
                    }
                    if (state.activeTool == PlanningTool.DRAW_PLOT && state.drawingPoints.size >= 3) {
                        drawLinePaint.pathEffect = DashPathEffect(floatArrayOf(8f * density, 6f * density), 0f)
                        val (sx, sy) = worldToScreen(state.drawingPoints.last(), s, ox, oy, angleDeg)
                        val (ex, ey) = worldToScreen(state.drawingPoints.first(), s, ox, oy, angleDeg)
                        nc.drawLine(sx, sy, ex, ey, drawLinePaint)
                        drawLinePaint.pathEffect = null
                    }
                    state.drawingPoints.forEachIndexed { idx, wp ->
                        val (px, py) = worldToScreen(wp, s, ox, oy, angleDeg)
                        if (idx == 0 && state.activeTool == PlanningTool.DRAW_PLOT && state.drawingPoints.size >= 3) {
                            fillPaint.color = Color.argb(65, 0, 168, 84)
                            nc.drawCircle(px, py, 19f * density, fillPaint)
                            strokePaint.color = Color.parseColor("#00A854")
                            strokePaint.strokeWidth = 2.4f * density
                            nc.drawCircle(px, py, 15f * density, strokePaint)
                        }
                        fillPaint.color = if (idx == 0) Color.parseColor("#00A854") else Color.parseColor("#0288D1")
                        nc.drawCircle(px, py, (if (idx == 0) 8f else 6f) * density, fillPaint)
                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = 2f * density
                        nc.drawCircle(px, py, (if (idx == 0) 8f else 6f) * density, strokePaint)
                    }
                }

                // 5. Split / Cut LIVE Dashed Red Line Preview
                if (state.splitPoints.isNotEmpty()) {
                    val p1 = state.splitPoints[0]
                    val (px1, py1) = worldToScreen(p1, s, ox, oy, angleDeg)
                    val previewP2 = hoverSplitPreviewPt
                    if (previewP2 != null && PlotGeometryEngine.distance(p1, previewP2) > 0.5) {
                        warnPaint.strokeWidth = 2.4f * density
                        warnPaint.pathEffect = DashPathEffect(floatArrayOf(9f * density, 6f * density), 0f)
                        val (px2, py2) = worldToScreen(previewP2, s, ox, oy, angleDeg)
                        nc.drawLine(px1, py1, px2, py2, warnPaint)
                        warnPaint.pathEffect = null
                        // Highlight exact intersection points on selected plot!
                        state.selectedPlot?.let { selPlot ->
                            PlotGeometryEngine.linePolygonIntersections(selPlot.points, p1, previewP2).forEach { hit ->
                                val (hx, hy) = worldToScreen(hit, s, ox, oy, angleDeg)
                                fillPaint.color = Color.parseColor("#F59E0B")
                                nc.drawCircle(hx, hy, 5.5f * density, fillPaint)
                            }
                        }
                    }
                    state.splitPoints.forEach { wp ->
                        val (px, py) = worldToScreen(wp, s, ox, oy, angleDeg)
                        fillPaint.color = Color.parseColor("#E53935")
                        nc.drawCircle(px, py, 7.5f * density, fillPaint)
                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = 2f * density
                        nc.drawCircle(px, py, 7.5f * density, strokePaint)
                    }
                }

                // 6. Tape Measure Dashed Orange Line + Pill Badge
                if (state.tapePoints.isNotEmpty()) {
                    if (state.tapePoints.size >= 2) {
                        tapePaint.strokeWidth = 3f * density
                        tapePaint.pathEffect = DashPathEffect(floatArrayOf(10f * density, 7f * density), 0f)
                        pillBgPaint.color = Color.parseColor("#A64B00")
                        for (i in 0 until state.tapePoints.size - 1) {
                            val (x1, y1) = worldToScreen(state.tapePoints[i], s, ox, oy, angleDeg)
                            val (x2, y2) = worldToScreen(state.tapePoints[i + 1], s, ox, oy, angleDeg)
                            nc.drawLine(x1, y1, x2, y2, tapePaint)
                            val segFt = PlotGeometryEngine.distance(state.tapePoints[i], state.tapePoints[i + 1])
                            val text = PlotGeometryEngine.formatTapeMultiUnit(segFt)
                            pillTextPaint.textSize = 10.5f * density
                            val tw = pillTextPaint.measureText(text)
                            val mx = (x1 + x2) / 2f
                            val my = (y1 + y2) / 2f
                            rect.set(mx - tw / 2f - 9f * density, my - 11f * density, mx + tw / 2f + 9f * density, my + 11f * density)
                            nc.drawRoundRect(rect, 8f * density, 8f * density, pillBgPaint)
                            val fm = pillTextPaint.fontMetrics
                            nc.drawText(text, mx, my - (fm.descent + fm.ascent) / 2f, pillTextPaint)
                        }
                    }
                    state.tapePoints.forEachIndexed { idx, wp ->
                        val (px, py) = worldToScreen(wp, s, ox, oy, angleDeg)
                        fillPaint.color = if (idx == 0) Color.parseColor("#E67E00") else Color.parseColor("#00A86B")
                        nc.drawCircle(px, py, 8f * density, fillPaint)
                        fillPaint.color = Color.WHITE
                        nc.drawCircle(px, py, 3.2f * density, fillPaint)
                    }
                }
            }
        }
    }
}

private fun drawRotatedText(
    canvas: android.graphics.Canvas,
    text: String,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    paint: Paint,
    textSizePx: Float,
    colorArgb: Int,
) {
    val mx = (x1 + x2) / 2f
    val my = (y1 + y2) / 2f
    var angleDeg = Math.toDegrees(atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())).toFloat()
    if (angleDeg > 90f) angleDeg -= 180f
    if (angleDeg < -90f) angleDeg += 180f
    paint.textSize = textSizePx
    paint.color = colorArgb
    val fm = paint.fontMetrics
    val baseline = -(fm.descent + fm.ascent) / 2f
    canvas.save()
    canvas.translate(mx, my)
    canvas.rotate(angleDeg)
    canvas.drawText(text, 0f, baseline, paint)
    canvas.restore()
}
