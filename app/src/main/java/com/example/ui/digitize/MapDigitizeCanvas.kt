package com.example.ui.digitize

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.toBengaliDigits
import com.example.ui.common.CompareDividerOverlay
import com.example.ui.common.CanvasClampHelper
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun MapDigitizeCanvas(
    state: MapDigitizeUiState,
    onTapImage: (Float, Float, Float) -> Unit,
    onBeginVertexDrag: () -> Unit,
    onMoveVertex: (String, Int, Float, Float) -> Unit,
    onSelectVertex: (String, Int) -> Unit = { _, _ -> },
    onDragSelectPlots: (Set<String>) -> Unit = {},
    onCompareSplitChange: (Float) -> Unit,
    onViewportChanged: (Float, Float, Float, Float, Float, Float, Float) -> Unit = { _, _, _, _, _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val bmp = state.sourceBitmap
    val imageBitmap = remember(bmp) { bmp?.takeIf { !it.isRecycled }?.asImageBitmap() }
    val density = LocalDensity.current

    var scale by remember { mutableFloatStateOf(1f) }
    var fitScale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var activeDragPlotId by remember { mutableStateOf<String?>(null) }
    var activeDragVertexIdx by remember { mutableIntStateOf(-1) }
    var activeSnapKind by remember { mutableStateOf(DigitizeSnapKind.NONE) }
    var activeLoupeScreen by remember { mutableStateOf<Offset?>(null) }
    var activeLoupeImage by remember { mutableStateOf<Offset?>(null) }
    var dragSelectBoxScreen by remember { mutableStateOf<Rect?>(null) }
    var dragSelectPreviewIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val latestState by rememberUpdatedState(state)
    val latestOnTap by rememberUpdatedState(onTapImage)
    val latestBeginDrag by rememberUpdatedState(onBeginVertexDrag)
    val latestMoveVertex by rememberUpdatedState(onMoveVertex)
    val latestSelectVertex by rememberUpdatedState(onSelectVertex)
    val latestDragSelect by rememberUpdatedState(onDragSelectPlots)

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val theme = state.display.theme

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(theme.canvasBgArgb)),
    ) {
        val viewW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        LaunchedEffect(state.fitCameraVersion, bmp?.width, bmp?.height, viewW, viewH) {
            if (bmp != null && bmp.width > 0 && bmp.height > 0) {
                val pad = with(density) { 18.dp.toPx() }
                val s = min((viewW - pad * 2f) / bmp.width, (viewH - pad * 2f) / bmp.height).coerceIn(0.08f, 6f)
                fitScale = s
                scale = s
                offsetX = (viewW - bmp.width * s) * 0.5f
                offsetY = (viewH - bmp.height * s) * 0.5f
            }
        }

        LaunchedEffect(state.focusPlotVersion) {
            val p = state.selectedPlot ?: return@LaunchedEffect
            val b = p.bounds()
            if (b.width() <= 1f || b.height() <= 1f) return@LaunchedEffect
            val targetScale = min(viewW / (b.width() * 2.6f), viewH / (b.height() * 2.6f))
                .coerceIn(fitScale * 0.9f, (fitScale * 12f).coerceAtLeast(3f))
            scale = targetScale
            offsetX = viewW * 0.5f - b.centerX() * targetScale
            offsetY = viewH * 0.5f - b.centerY() * targetScale
        }

        LaunchedEffect(
            scale, offsetX, offsetY, viewW, viewH,
            state.display.showRawScan, state.showCompareSlider, state.activeEditMode,
            bmp?.width, bmp?.height, state.pdfPageIndex,
        ) {
            if (bmp != null && bmp.width > 0 && bmp.height > 0 && !state.isScanning) {
                val baseL = ((0f - offsetX) / scale).coerceIn(0f, bmp.width.toFloat())
                val baseT = ((0f - offsetY) / scale).coerceIn(0f, bmp.height.toFloat())
                val baseR = ((viewW - offsetX) / scale).coerceIn(baseL + 1f, bmp.width.toFloat())
                val baseB = ((viewH - offsetY) / scale).coerceIn(baseT + 1f, bmp.height.toFloat())
                val desW = (baseR - baseL) * scale
                val desH = (baseB - baseT) * scale
                onViewportChanged(baseL, baseT, baseR, baseB, desW, desH, scale / fitScale.coerceAtLeast(0.01f))
            }
        }

        val hitRadiusPx = with(density) { 26.dp.toPx() }
        val touchSlopPx = with(density) { 8.dp.toPx() }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bmp?.width, bmp?.height, state.isScanning) {
                    if (bmp == null || state.isScanning) return@pointerInput
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val startPos = firstDown.position
                        var moved = false
                        var isDraggingVertex = false
                        var isDraggingBox = false

                        val curState = latestState
                        val selPlot = curState.selectedPlot
                        if (curState.activeEditMode && curState.activeEditTool == DigitizeEditTool.DRAG_SELECT) {
                            isDraggingBox = true
                            dragSelectBoxScreen = Rect(startPos, startPos)
                            dragSelectPreviewIds = emptySet()
                        } else if (curState.activeEditMode &&
                            curState.activeEditTool == DigitizeEditTool.MOVE_POINT &&
                            selPlot != null
                        ) {
                            var bestIdx = -1
                            var bestDist = hitRadiusPx
                            selPlot.points.forEachIndexed { idx, pt ->
                                val sx = pt.x * scale + offsetX
                                val sy = pt.y * scale + offsetY
                                val d = hypot(sx - startPos.x, sy - startPos.y)
                                if (d < bestDist) { bestDist = d; bestIdx = idx }
                            }
                            if (bestIdx >= 0) {
                                isDraggingVertex = true
                                activeDragPlotId = selPlot.id
                                activeDragVertexIdx = bestIdx
                                activeSnapKind = DigitizeSnapKind.NONE
                                activeLoupeScreen = startPos
                                val pt = selPlot.points[bestIdx]
                                activeLoupeImage = Offset(pt.x, pt.y)
                                latestSelectVertex(selPlot.id, bestIdx)
                            }
                        }

                        var maxPointers = 1
                        var dragUndoPushed = false
                        val snapRadiusPx = with(density) { 16.dp.toPx() }
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size > maxPointers) maxPointers = pressed.size

                            if (isDraggingBox && pressed.size >= 2) {
                                isDraggingBox = false
                                dragSelectBoxScreen = null
                                dragSelectPreviewIds = emptySet()
                            }

                            if (isDraggingBox && pressed.size == 1) {
                                val p = pressed.first()
                                if (p.positionChanged()) {
                                    if (hypot(p.position.x - startPos.x, p.position.y - startPos.y) > touchSlopPx) {
                                        moved = true
                                    }
                                    val box = Rect(
                                        left = min(startPos.x, p.position.x),
                                        top = min(startPos.y, p.position.y),
                                        right = maxOf(startPos.x, p.position.x),
                                        bottom = maxOf(startPos.y, p.position.y),
                                    )
                                    dragSelectBoxScreen = box
                                    val imgRect = android.graphics.RectF(
                                        (box.left - offsetX) / scale,
                                        (box.top - offsetY) / scale,
                                        (box.right - offsetX) / scale,
                                        (box.bottom - offsetY) / scale,
                                    )
                                    dragSelectPreviewIds = MapDigitizeGeometryHelper.findPlotsInRect(latestState.plots, imgRect)
                                    p.consume()
                                }
                            } else if (isDraggingVertex && pressed.size == 1 && activeDragPlotId != null && activeDragVertexIdx >= 0) {
                                val p = pressed.first()
                                if (p.positionChanged()) {
                                    if (!dragUndoPushed) {
                                        dragUndoPushed = true
                                        latestBeginDrag()
                                    }
                                    moved = true
                                    val rawIx = ((p.position.x - offsetX) / scale).coerceIn(0f, (bmp.width - 1).toFloat())
                                    val rawIy = ((p.position.y - offsetY) / scale).coerceIn(0f, (bmp.height - 1).toFloat())
                                    val targetPoint: com.example.model.PointFData
                                    if (latestState.snapEnabled) {
                                        val snap = MapDigitizeGeometryHelper.findSnapTarget(
                                            plots = latestState.plots,
                                            excludePlotId = activeDragPlotId!!,
                                            rawX = rawIx,
                                            rawY = rawIy,
                                            snapRadiusPx = snapRadiusPx / scale.coerceAtLeast(0.05f),
                                        )
                                        activeSnapKind = snap.kind
                                        targetPoint = snap.point
                                    } else {
                                        activeSnapKind = DigitizeSnapKind.NONE
                                        targetPoint = com.example.model.PointFData(rawIx, rawIy)
                                    }
                                    latestMoveVertex(activeDragPlotId!!, activeDragVertexIdx, targetPoint.x, targetPoint.y)
                                    activeLoupeScreen = p.position
                                    activeLoupeImage = Offset(targetPoint.x, targetPoint.y)
                                    p.consume()
                                }
                            } else {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                if (abs(zoom - 1f) > 0.002f || pan.getDistance() > 0.5f) {
                                    if (hypot(pressed.first().position.x - startPos.x, pressed.first().position.y - startPos.y) > touchSlopPx || maxPointers > 1) {
                                        moved = true
                                    }
                                    val oldScale = scale
                                    val newScale = (oldScale * zoom).coerceIn(fitScale * 0.6f, (fitScale * 22f).coerceAtLeast(10f))
                                    val focus = if (pressed.size >= 2) {
                                        Offset(
                                            (pressed[0].position.x + pressed[1].position.x) * 0.5f,
                                            (pressed[0].position.y + pressed[1].position.y) * 0.5f,
                                        )
                                    } else {
                                        pressed.first().position
                                    }
                                    val ratio = newScale / oldScale
                                    scale = newScale
                                    val rawX = focus.x - (focus.x - offsetX) * ratio + pan.x
                                    val rawY = focus.y - (focus.y - offsetY) * ratio + pan.y
                                    val clamped = CanvasClampHelper.clampPanOffset(
                                        rawOffsetX = rawX,
                                        rawOffsetY = rawY,
                                        imageW = bmp.width.toFloat(),
                                        imageH = bmp.height.toFloat(),
                                        scale = newScale,
                                        viewW = viewW,
                                        viewH = viewH,
                                    )
                                    offsetX = clamped.first
                                    offsetY = clamped.second
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }

                        if (isDraggingBox && moved && dragSelectPreviewIds.isNotEmpty()) {
                            latestDragSelect(dragSelectPreviewIds)
                        }
                        dragSelectBoxScreen = null
                        dragSelectPreviewIds = emptySet()
                        activeDragPlotId = null
                        activeDragVertexIdx = -1
                        activeSnapKind = DigitizeSnapKind.NONE
                        activeLoupeScreen = null
                        activeLoupeImage = null

                        if (!moved && maxPointers == 1) {
                            val ix = (startPos.x - offsetX) / scale
                            val iy = (startPos.y - offsetY) / scale
                            if (ix in 0f..bmp.width.toFloat() && iy in 0f..bmp.height.toFloat()) {
                                latestOnTap(ix, iy, hitRadiusPx / scale.coerceAtLeast(0.01f))
                            }
                        }
                    }
                },
        ) {
            if (imageBitmap == null) return@Canvas
            val imgW = imageBitmap.width * scale
            val imgH = imageBitmap.height * scale
            val dstOffset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt())
            val dstSize = IntSize(imgW.roundToInt().coerceAtLeast(1), imgH.roundToInt().coerceAtLeast(1))
            val splitX = if (state.showCompareSlider) size.width * state.compareSplitFraction.coerceIn(0.08f, 0.92f) else 0f

            // Background sheet: compare left = raw full scan; right = digital CAD view
            if (state.showCompareSlider) {
                clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                        dstOffset = dstOffset,
                        dstSize = dstSize,
                        filterQuality = FilterQuality.Low,
                    )
                    drawHdTileOverlay(state.hdTile, offsetX, offsetY, scale, 1f)
                }
                clipRect(left = splitX, top = 0f, right = size.width, bottom = size.height) {
                    drawDigitizedContent(state, imageBitmap, dstOffset, dstSize, offsetX, offsetY, scale, labelPaint, dragSelectPreviewIds)
                }
            } else {
                drawDigitizedContent(state, imageBitmap, dstOffset, dstSize, offsetX, offsetY, scale, labelPaint, dragSelectPreviewIds)
            }

            // Sliding yellow tile-scan box during whole-sheet digitization
            if (state.isScanning) {
                drawImage(
                    image = imageBitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                    dstOffset = dstOffset,
                    dstSize = dstSize,
                    alpha = 0.85f,
                )
                drawRect(color = Color.Black.copy(alpha = 0.34f))
                val r = state.scanTileRectNorm
                if (r != null) {
                    val tx = offsetX + r.left * imgW
                    val ty = offsetY + r.top * imgH
                    val tw = ((r.right - r.left) * imgW).coerceAtLeast(10f)
                    val th = ((r.bottom - r.top) * imgH).coerceAtLeast(10f)
                    drawRect(Color(0x33FACC15), Offset(tx, ty), Size(tw, th))
                    drawRect(Color(0xFFFACC15), Offset(tx, ty), Size(tw, th), style = Stroke(3.dp.toPx()))
                }
            }

            // 2-point scale line calibration preview
            if (state.scaleLinePoints.isNotEmpty()) {
                val amber = Color(0xFFF59E0B)
                if (state.scaleLinePoints.size >= 2) {
                    val a = state.scaleLinePoints[0]
                    val b = state.scaleLinePoints[1]
                    drawLine(
                        amber,
                        Offset(a.x * scale + offsetX, a.y * scale + offsetY),
                        Offset(b.x * scale + offsetX, b.y * scale + offsetY),
                        strokeWidth = 3.dp.toPx(),
                    )
                }
                state.scaleLinePoints.forEach { pt ->
                    val c = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY)
                    drawCircle(amber, 9.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
                    drawCircle(Color.White, 3.5.dp.toPx(), c)
                }
            }

            // Drag-select marquee box
            dragSelectBoxScreen?.let { box ->
                drawRect(Color(0x2E0284C7), Offset(box.left, box.top), Size(box.width, box.height))
                drawRect(
                    Color(0xFF0284C7),
                    Offset(box.left, box.top),
                    Size(box.width, box.height),
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))),
                )
            }

            // Zoomed magnifier loupe during Edit Mode vertex dragging with live angle & snap status
            val lScreen = activeLoupeScreen
            val lImg = activeLoupeImage
            if (lScreen != null && lImg != null) {
                drawEditLoupeWithAngleAndSnap(
                    imageBitmap = imageBitmap,
                    fingerPos = lScreen,
                    imgPos = lImg,
                    state = state,
                    dragPlotId = activeDragPlotId,
                    dragVertexIdx = activeDragVertexIdx,
                    snapKind = activeSnapKind,
                    labelPaint = labelPaint,
                )
            }
        }

        if (state.showCompareSlider && !state.isScanning && bmp != null) {
            CompareDividerOverlay(
                splitFraction = state.compareSplitFraction,
                onSplitChange = onCompareSplitChange,
            )
        }

        // Fit Screen + Zoom % pill button (adapts to light/dark canvas theme)
        if (bmp != null && !state.isScanning) {
            val zoomPct = ((scale / fitScale.coerceAtLeast(0.01f)) * 100f).roundToInt()
            val pillBg = if (theme.isDark) Color(0xE60F172A) else Color(0xF5FFFFFF)
            val pillBorder = if (theme.isDark) Color(0x66FACC15) else Color(0xFFCBD5E1)
            val pillFg = if (theme.isDark) Color.White else Color(0xFF0A2447)
            val pillIconTint = if (theme.isDark) Color(0xFFFACC15) else Color(0xFF0A2447)
            Surface(
                color = pillBg,
                shape = RoundedCornerShape(50),
                shadowElevation = 3.dp,
                border = BorderStroke(1.dp, pillBorder),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 12.dp)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        val pad = with(density) { 18.dp.toPx() }
                        val s = min((viewW - pad * 2f) / bmp.width, (viewH - pad * 2f) / bmp.height).coerceIn(0.08f, 6f)
                        fitScale = s
                        scale = s
                        offsetX = (viewW - bmp.width * s) * 0.5f
                        offsetY = (viewH - bmp.height * s) * 0.5f
                    }
                    .testTag("digitize_fit_screen_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.FitScreen,
                        contentDescription = "পুরো নকশা স্ক্রিনে আনুন",
                        tint = pillIconTint,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = " ${toBengaliDigits(zoomPct)}%",
                        color = pillFg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawDigitizedContent(
    state: MapDigitizeUiState,
    imageBitmap: androidx.compose.ui.graphics.ImageBitmap,
    dstOffset: IntOffset,
    dstSize: IntSize,
    offsetX: Float,
    offsetY: Float,
    scale: Float,
    labelPaint: Paint,
    previewMultiIds: Set<String> = emptySet(),
) {
    val theme = state.display.theme
    drawRect(Color(theme.canvasBgArgb))

    // Pure green/red pre-bridge debug view: walls (GREEN) vs excluded blue-ink digits (RED)
    val dbg = state.debugMask
    if (state.showDebugMask && dbg != null && !dbg.bitmap.isRecycled) {
        drawRect(Color.White)
        drawImage(
            image = imageBitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(imageBitmap.width, imageBitmap.height),
            dstOffset = dstOffset,
            dstSize = dstSize,
            alpha = 0.25f,
            filterQuality = FilterQuality.Low,
        )
        val dbgOffset = IntOffset(
            (dbg.baseLeft * scale + offsetX).roundToInt(),
            (dbg.baseTop * scale + offsetY).roundToInt(),
        )
        val dbgSize = IntSize(
            ((dbg.baseRight - dbg.baseLeft) * scale).roundToInt().coerceAtLeast(1),
            ((dbg.baseBottom - dbg.baseTop) * scale).roundToInt().coerceAtLeast(1),
        )
        drawImage(
            image = dbg.bitmap.asImageBitmap(),
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(dbg.bitmap.width, dbg.bitmap.height),
            dstOffset = dbgOffset,
            dstSize = dbgSize,
            filterQuality = FilterQuality.None,
        )
        return
    }

    val showFallbackRaw = !state.display.showRawScan && state.plots.isEmpty()
    if (state.display.showRawScan || showFallbackRaw) {
        val rawAlpha = if (showFallbackRaw) 1f else state.display.rawScanOpacity.coerceIn(0.1f, 1f)
        val activeTile = state.hdTile?.takeIf { !it.bitmap.isRecycled }
        if (activeTile != null && rawAlpha < 0.99f) {
            val tl = activeTile.baseLeft * scale + offsetX
            val tt = activeTile.baseTop * scale + offsetY
            val tr = activeTile.baseRight * scale + offsetX
            val tb = activeTile.baseBottom * scale + offsetY
            clipRect(tl, tt, tr, tb, clipOp = ClipOp.Difference) {
                drawImage(
                    image = imageBitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                    dstOffset = dstOffset,
                    dstSize = dstSize,
                    alpha = rawAlpha,
                    filterQuality = FilterQuality.Low,
                )
            }
        } else {
            drawImage(
                image = imageBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                dstOffset = dstOffset,
                dstSize = dstSize,
                alpha = rawAlpha,
                filterQuality = FilterQuality.Low,
            )
        }
        drawHdTileOverlay(activeTile, offsetX, offsetY, scale, rawAlpha)
    }

    val lineFactor = state.display.lineWidthPercent / 100f
    val textFactor = state.display.textSizePercent / 100f
    val baseLineColor = Color(theme.lineArgb)
    val selectedColor = Color(theme.selectedLineArgb)
    val multiColor = Color(0xFF38BDF8)
    val fillColor = Color(theme.fillArgb)
    val fpp = state.feetPerPx
    val path = Path().apply { fillType = PathFillType.EvenOdd }

    state.plots.forEach { plot ->
        if (plot.points.size < 3) return@forEach
        val isSel = plot.id == state.selectedPlotId
        val isMulti = plot.id in state.multiSelectedIds || plot.id in previewMultiIds
        path.reset()
        val p0 = plot.points[0]
        path.moveTo(p0.x * scale + offsetX, p0.y * scale + offsetY)
        for (i in 1 until plot.points.size) {
            val pt = plot.points[i]
            path.lineTo(pt.x * scale + offsetX, pt.y * scale + offsetY)
        }
        path.close()
        plot.holes.forEach { hole ->
            if (hole.size >= 3) {
                path.moveTo(hole[0].x * scale + offsetX, hole[0].y * scale + offsetY)
                for (hi in 1 until hole.size) {
                    val hp = hole[hi]
                    path.lineTo(hp.x * scale + offsetX, hp.y * scale + offsetY)
                }
                path.close()
            }
        }

        val bounds = plot.bounds()
        val screenW = bounds.width() * scale
        val screenH = bounds.height() * scale
        val maxDim = maxOf(screenW, screenH)

        if (isMulti) {
            drawPath(path, multiColor.copy(alpha = 0.28f))
        } else if (isSel) {
            drawPath(path, selectedColor.copy(alpha = 0.24f))
        } else if (!state.display.showRawScan || !theme.isDark) {
            drawPath(path, fillColor)
        }

        val strokeCol = when {
            isMulti -> multiColor
            isSel -> selectedColor
            plot.needsReview -> Color(0xFFEF4444)
            else -> baseLineColor
        }
        val strokeW = (if (isSel || isMulti) 2.6.dp.toPx() else 1.4.dp.toPx()) * lineFactor
        drawPath(
            path = path,
            color = strokeCol,
            style = Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Vertex dots in Edit Mode on the selected plot (shared corners highlighted emerald!)
        if (state.activeEditMode && isSel) {
            val sharedTolPx = (10.dp.toPx() / scale.coerceAtLeast(0.1f)).coerceAtLeast(2f)
            val sharedSet = MapDigitizeGeometryHelper.findSharedVertexIndices(plot, state.plots, sharedTolPx)
            plot.points.forEachIndexed { idx, pt ->
                val c = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY)
                val isShared = idx in sharedSet
                val isActiveVertex = idx == state.selectedVertexIdx
                if (isActiveVertex) {
                    drawCircle(Color(0x66F59E0B), 11.dp.toPx(), c)
                }
                drawCircle(if (isShared) Color(0xFF065F46) else Color(0xFF0B1120), (if (isActiveVertex) 8.dp else 6.5.dp).toPx(), c)
                drawCircle(if (isShared) Color(0xFF10B981) else Color(0xFFEF4444), (if (isActiveVertex) 6.dp else 5.dp).toPx(), c)
                drawCircle(Color.White, 2.dp.toPx(), c)
            }
        }

        // Edge lengths (only when zoomed in enough to read cleanly)
        if (state.display.showEdgeLengths && (isSel || maxDim >= 76.dp.toPx())) {
            labelPaint.color = if (theme.isDark) 0xFFE2E8F0.toInt() else 0xFF1E293B.toInt()
            labelPaint.textSize = 9.dp.toPx() * textFactor
            plot.edgeLengthsFeet(fpp).forEachIndexed { idx, ft ->
                val a = plot.points[idx]
                val b = plot.points[(idx + 1) % plot.points.size]
                val ax = a.x * scale + offsetX
                val ay = a.y * scale + offsetY
                val bx = b.x * scale + offsetX
                val by = b.y * scale + offsetY
                if (hypot(bx - ax, by - ay) >= 40.dp.toPx()) {
                    drawContext.canvas.nativeCanvas.drawText(
                        MapDigitizeFormatter.formatFeet(ft) + "'",
                        (ax + bx) * 0.5f,
                        (ay + by) * 0.5f - 3.dp.toPx(),
                        labelPaint,
                    )
                }
            }
        }

        // Plot number + শতক + red "?" indicator (with subtle halo when overlaid on raw scan)
        if ((state.display.showPlotNumbers || state.display.showAreaDecimal) && (isSel || maxDim >= 26.dp.toPx())) {
            val cen = plot.centroid()
            val cx = cen.x * scale + offsetX
            val cy = cen.y * scale + offsetY
            val nc = drawContext.canvas.nativeCanvas
            val needHalo = state.display.showRawScan
            val haloColor = if (theme.isDark) 0xCC0B1120.toInt() else 0xEEFFFFFF.toInt()
            if (state.display.showPlotNumbers) {
                val txt = if (plot.needsReview) "${plot.displayNumber}?" else plot.displayNumber
                labelPaint.textSize = (maxDim * 0.16f).coerceIn(8.dp.toPx(), 13.dp.toPx()) * textFactor
                if (needHalo) {
                    labelPaint.style = Paint.Style.STROKE
                    labelPaint.strokeWidth = 3.2.dp.toPx()
                    labelPaint.color = haloColor
                    nc.drawText(txt, cx, cy, labelPaint)
                    labelPaint.style = Paint.Style.FILL
                }
                labelPaint.color = if (plot.needsReview) 0xFFDC2626.toInt() else theme.textArgb.toInt()
                nc.drawText(txt, cx, cy, labelPaint)
            }
            if (state.display.showAreaDecimal && (isSel || maxDim >= 52.dp.toPx())) {
                val areaTxt = "${MapDigitizeFormatter.formatDecimal(plot.areaDecimal(fpp))} শ."
                val ay = cy + 11.dp.toPx() * textFactor
                labelPaint.textSize = 8.5.dp.toPx() * textFactor
                if (needHalo) {
                    labelPaint.style = Paint.Style.STROKE
                    labelPaint.strokeWidth = 2.8.dp.toPx()
                    labelPaint.color = haloColor
                    nc.drawText(areaTxt, cx, ay, labelPaint)
                    labelPaint.style = Paint.Style.FILL
                }
                labelPaint.color = if (theme.isDark) 0xFFCBD5E1.toInt() else 0xFF334155.toInt()
                nc.drawText(areaTxt, cx, ay, labelPaint)
            }
        }
    }

    drawAnnotations(state, offsetX, offsetY, scale, labelPaint)
}

private fun DrawScope.drawHdTileOverlay(
    hdTile: DigitizeHdTile?,
    offsetX: Float,
    offsetY: Float,
    scale: Float,
    alpha: Float,
) {
    val tile = hdTile ?: return
    val bmp = tile.bitmap
    if (bmp.isRecycled) return
    val dstL = (tile.baseLeft * scale + offsetX).roundToInt()
    val dstT = (tile.baseTop * scale + offsetY).roundToInt()
    val dstW = ((tile.baseRight - tile.baseLeft) * scale).roundToInt().coerceAtLeast(1)
    val dstH = ((tile.baseBottom - tile.baseTop) * scale).roundToInt().coerceAtLeast(1)
    drawImage(
        image = bmp.asImageBitmap(),
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(bmp.width, bmp.height),
        dstOffset = IntOffset(dstL, dstT),
        dstSize = IntSize(dstW, dstH),
        alpha = alpha,
        filterQuality = FilterQuality.Medium,
    )
}

private fun DrawScope.drawAnnotations(
    state: MapDigitizeUiState,
    offsetX: Float,
    offsetY: Float,
    scale: Float,
    labelPaint: Paint,
) {
    val fpp = state.feetPerPx
    val isDark = state.display.theme.isDark
    state.annotations.forEach { ann ->
        val drawArgb = if (isDark) ann.colorArgb else when (ann.type) {
            DigitizeAnnotationType.LINE -> 0xFF0369A1.toInt()
            DigitizeAnnotationType.CIRCLE -> 0xFFBE185D.toInt()
            DigitizeAnnotationType.TEXT -> 0xFF9A3412.toInt()
        }
        val c = Color(drawArgb)
        val x1 = ann.p1.x * scale + offsetX
        val y1 = ann.p1.y * scale + offsetY
        val x2 = ann.p2.x * scale + offsetX
        val y2 = ann.p2.y * scale + offsetY
        when (ann.type) {
            DigitizeAnnotationType.LINE -> {
                drawLine(c, Offset(x1, y1), Offset(x2, y2), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(c, 3.5.dp.toPx(), Offset(x1, y1))
                drawCircle(c, 3.5.dp.toPx(), Offset(x2, y2))
                val lenFt = hypot((ann.p2.x - ann.p1.x).toDouble(), (ann.p2.y - ann.p1.y).toDouble()) * fpp
                labelPaint.color = drawArgb
                labelPaint.textSize = 9.5.dp.toPx()
                drawContext.canvas.nativeCanvas.drawText(
                    "${MapDigitizeFormatter.formatFeet(lenFt)}'",
                    (x1 + x2) * 0.5f,
                    (y1 + y2) * 0.5f - 4.dp.toPx(),
                    labelPaint,
                )
            }
            DigitizeAnnotationType.CIRCLE -> {
                val r = hypot(x2 - x1, y2 - y1).coerceAtLeast(4f)
                drawCircle(c.copy(alpha = 0.14f), r, Offset(x1, y1))
                drawCircle(c, r, Offset(x1, y1), style = Stroke(2.2.dp.toPx()))
                drawCircle(c, 3.dp.toPx(), Offset(x1, y1))
            }
            DigitizeAnnotationType.TEXT -> {
                drawCircle(c, 3.5.dp.toPx(), Offset(x1, y1))
                labelPaint.color = drawArgb
                labelPaint.textSize = 11.5.dp.toPx()
                drawContext.canvas.nativeCanvas.drawText(ann.text, x1, y1 - 8.dp.toPx(), labelPaint)
            }
        }
    }
    state.pendingAnnotationStart?.let { pt ->
        val p = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY)
        drawCircle(Color(0xFFF59E0B), 8.dp.toPx(), p, style = Stroke(2.4.dp.toPx()))
        drawCircle(Color.White, 3.dp.toPx(), p)
    }
}
