package com.example.ui.autodag

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot

internal fun DrawScope.drawAutoDagPlots(
    state: AutoDagUiState,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    fitScaleState: Float,
    labelPaint: Paint,
    haloPaint: Paint,
) {
    val ds = state.displaySettings
    val lineFactor = ds.lineWidthPercent / 100f
    val textFactor = ds.textSizePercent / 100f
    val fillAlpha = (ds.fillAlphaPercent / 100f).coerceIn(0f, 0.85f)
    val fpp = state.feetPerPx
    val isVeryZoomedOut = scale < fitScaleState * 0.85f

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
        val minScreenDim = minOf(screenW, screenH)
        val screenAreaPx = (plot.areaSqPx() * scale * scale)
        val centroid = plot.centroid()
        val cx = centroid.x * scale + offsetX
        val cy = centroid.y * scale + offsetY

        if (fillAlpha > 0.01f) {
            drawPath(
                path = path,
                color = baseColor.copy(alpha = if (isSelected) (fillAlpha + 0.08f).coerceAtMost(0.85f) else fillAlpha),
            )
        }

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
                val a = plot.points[i]
                val b = plot.points[j]
                val ax = a.x * scale + offsetX
                val ay = a.y * scale + offsetY
                val bx = b.x * scale + offsetX
                val by = b.y * scale + offsetY
                drawLine(Color(0xFF0284C7), Offset(ax, ay), Offset(bx, by), strokeWidth = 1.8.dp.toPx() * lineFactor, pathEffect = dash)
                val diagFt = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                drawHaloText(
                    AutoDagFormatter.formatLength(diagFt, ds.lengthUnit),
                    (ax + bx) * 0.5f,
                    (ay + by) * 0.5f - 4.dp.toPx(),
                    10.dp.toPx() * textFactor,
                    android.graphics.Color.parseColor("#0369A1"),
                    labelPaint,
                    haloPaint,
                )
            }
        }

        // Level-of-Detail (LOD): orient edge-length labels strictly OUTWARD from centroid
        // and suppress them on compact polygons so they never pile onto the centroid plot label.
        val minEdgeAreaPx = 74.dp.toPx() * 74.dp.toPx()
        val canShowEdges = ds.showEdgeLengths &&
            (!isVeryZoomedOut || isSelected) &&
            minScreenDim >= 64.dp.toPx() &&
            screenAreaPx >= minEdgeAreaPx
        if (canShowEdges) {
            val edgeMinLenPx = 54.dp.toPx()
            val outwardOffsetPx = 12.dp.toPx()
            val edges = plot.edgeLengthsFeet(fpp)
            edges.forEachIndexed { idx, ft ->
                val a = plot.points[idx]
                val b = plot.points[(idx + 1) % plot.points.size]
                val ax = a.x * scale + offsetX
                val ay = a.y * scale + offsetY
                val bx = b.x * scale + offsetX
                val by = b.y * scale + offsetY
                val edgeLen = hypot(bx - ax, by - ay)
                if (edgeLen < edgeMinLenPx) return@forEachIndexed
                val mx = (ax + bx) * 0.5f
                val my = (ay + by) * 0.5f
                val ux = (bx - ax) / edgeLen
                val uy = (by - ay) / edgeLen
                var nx = -uy
                var ny = ux
                // Flip normal so it always points away from the polygon centroid (CW/CCW safe)
                val dotOut = nx * (mx - cx) + ny * (my - cy)
                if (dotOut < 0f) {
                    nx = -nx
                    ny = -ny
                }
                val labelX = mx + nx * outwardOffsetPx
                val labelY = my + ny * outwardOffsetPx + 3.5.dp.toPx()
                drawHaloText(
                    AutoDagFormatter.formatLength(ft, ds.lengthUnit),
                    labelX,
                    labelY,
                    10.dp.toPx() * textFactor,
                    plot.colorArgb,
                    labelPaint,
                    haloPaint,
                )
            }
        }

        if (ds.showPlotLabels && (isSelected || maxScreenDim >= 28.dp.toPx())) {
            val showAreaLine = isSelected || (maxScreenDim >= 56.dp.toPx() && minScreenDim >= 36.dp.toPx())
            val titleSize = (if (minScreenDim < 60.dp.toPx()) 10.5.dp else 12.dp).toPx() * textFactor
            val areaSize = (if (minScreenDim < 60.dp.toPx()) 9.5.dp else 11.dp).toPx() * textFactor
            val labelY = if (showAreaLine) cy - 2.dp.toPx() * textFactor else cy + 3.dp.toPx() * textFactor
            drawHaloText(
                plot.label,
                cx,
                labelY,
                titleSize,
                plot.colorArgb,
                labelPaint,
                haloPaint,
            )
            if (showAreaLine) {
                val areaTxt = AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), ds.areaUnit)
                drawHaloText(
                    areaTxt,
                    cx,
                    cy + (11.5.dp.toPx() * textFactor),
                    areaSize,
                    android.graphics.Color.parseColor("#0A2447"),
                    labelPaint,
                    haloPaint,
                )
            }
        }

        if (ds.showCornerDots && (isSelected || maxScreenDim >= 44.dp.toPx())) {
            val outerR = if (isSelected) 7.dp.toPx() else 3.8.dp.toPx()
            val innerR = if (isSelected) 4.2.dp.toPx() else 2.2.dp.toPx()
            val sharedColor = Color(0xFF10B981)
            plot.points.forEachIndexed { vIdx, pt ->
                val isShared = state.plots.any { other ->
                    other.id != plot.id && other.points.any { opt ->
                        hypot(opt.x - pt.x, opt.y - pt.y) <= 2.5f
                    }
                }
                val isDeleteMode = isSelected && state.isDeleteVertexMode
                val isActiveVertex = isSelected && vIdx == state.activeVertexIndex
                val outerColor = when {
                    isDeleteMode -> Color(0xFFDC2626)
                    isShared -> sharedColor
                    else -> baseColor
                }
                val sx = pt.x * scale + offsetX
                val sy = pt.y * scale + offsetY
                if (isActiveVertex) {
                    drawCircle(Color(0xFFF59E0B).copy(alpha = 0.35f), radius = outerR + 5.dp.toPx(), center = Offset(sx, sy))
                }
                drawCircle(outerColor, radius = if (isShared && !isSelected) outerR + 1.2.dp.toPx() else outerR, center = Offset(sx, sy))
                drawCircle(Color.White, radius = innerR, center = Offset(sx, sy))
            }
        }
    }
}

internal fun DrawScope.drawAutoDagToolOverlays(
    state: AutoDagUiState,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    labelPaint: Paint,
    haloPaint: Paint,
) {
    val ds = state.displaySettings
    val textFactor = ds.textSizePercent / 100f
    val fpp = state.feetPerPx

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
                AutoDagFormatter.formatLength(segFt, ds.lengthUnit),
                (ax + bx) * 0.5f,
                (ay + by) * 0.5f - 6.dp.toPx(),
                11.dp.toPx() * textFactor,
                android.graphics.Color.parseColor("#C2410C"),
                labelPaint,
                haloPaint,
            )
        }
        state.tapePoints.forEach { pt ->
            val center = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY)
            drawCircle(tapeColor, radius = 6.dp.toPx(), center = center)
            drawCircle(Color.White, radius = 3.dp.toPx(), center = center)
        }
    }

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
            val a = mp[i]
            val b = mp[i + 1]
            val ax = a.x * scale + offsetX
            val ay = a.y * scale + offsetY
            val bx = b.x * scale + offsetX
            val by = b.y * scale + offsetY
            drawLine(drawColor, Offset(ax, ay), Offset(bx, by), strokeWidth = 2.6.dp.toPx())
            val ft = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
            drawHaloText(
                AutoDagFormatter.formatLength(ft, ds.lengthUnit),
                (ax + bx) * 0.5f,
                (ay + by) * 0.5f - 6.dp.toPx(),
                10.5.dp.toPx() * textFactor,
                android.graphics.Color.parseColor("#0369A1"),
                labelPaint,
                haloPaint,
            )
        }
        if (mp.size >= 3) {
            val first = mp.first()
            val last = mp.last()
            drawLine(
                drawColor.copy(alpha = 0.65f),
                Offset(last.x * scale + offsetX, last.y * scale + offsetY),
                Offset(first.x * scale + offsetX, first.y * scale + offsetY),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
            )
        }
        mp.forEachIndexed { idx, pt ->
            val center = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY)
            drawCircle(if (idx == 0) Color(0xFF00A66C) else drawColor, radius = 6.5.dp.toPx(), center = center)
            drawCircle(Color.White, radius = 3.2.dp.toPx(), center = center)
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
                val sx = pt.x * scale + offsetX
                val sy = pt.y * scale + offsetY
                val isStart = state.isManualDiagonalMode && state.manualDiagonalStartVertex == idx
                if (isStart) {
                    drawCircle(Color(0xFF00A66C), radius = 13.dp.toPx(), center = Offset(sx, sy), style = Stroke(3.dp.toPx()))
                }
                drawHaloText(
                    AutoDagTriangulationHelper.cornerLetter(idx),
                    sx,
                    sy - 11.dp.toPx(),
                    10.5.dp.toPx() * textFactor,
                    if (isStart) android.graphics.Color.parseColor("#00A66C") else android.graphics.Color.parseColor("#0A2447"),
                    labelPaint,
                    haloPaint,
                )
            }
        }
    }
}

internal fun DrawScope.drawAutoDagScaleLine(
    state: AutoDagUiState,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    labelPaint: Paint,
    haloPaint: Paint,
) {
    if (state.scaleLinePoints.isEmpty()) return
    val amber = Color(0xFFF59E0B)
    if (state.scaleLinePoints.size >= 2) {
        val a = state.scaleLinePoints[0]
        val b = state.scaleLinePoints[1]
        val ax = a.x * scale + offsetX
        val ay = a.y * scale + offsetY
        val bx = b.x * scale + offsetX
        val by = b.y * scale + offsetY
        drawLine(amber, Offset(ax, ay), Offset(bx, by), strokeWidth = 3.2.dp.toPx())
        val pxDist = hypot(b.x - a.x, b.y - a.y)
        drawHaloText(
            "${AutoDagFormatter.formatPx(pxDist, 1)} px",
            (ax + bx) * 0.5f,
            (ay + by) * 0.5f - 8.dp.toPx(),
            11.5.dp.toPx(),
            android.graphics.Color.parseColor("#92400E"),
            labelPaint,
            haloPaint,
        )
    }
    state.scaleLinePoints.forEach { pt ->
        val c = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY)
        drawCircle(amber, radius = 9.dp.toPx(), center = c, style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, radius = 4.dp.toPx(), center = c)
    }
}

internal fun DrawScope.drawHaloText(
    text: String,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Int,
    labelPaint: Paint,
    haloPaint: Paint,
) {
    if (text.isBlank() || abs(sizePx) < 1f) return
    labelPaint.textSize = sizePx
    labelPaint.color = color
    haloPaint.textSize = sizePx
    haloPaint.strokeWidth = sizePx * 0.28f
    drawContext.canvas.nativeCanvas.drawText(text, x, y, haloPaint)
    drawContext.canvas.nativeCanvas.drawText(text, x, y, labelPaint)
}
