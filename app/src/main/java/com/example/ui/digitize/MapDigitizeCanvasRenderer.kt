package com.example.ui.digitize

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * DrawScope rendering routines for [MapDigitizeCanvas].
 * Uses viewport culling, a reused [Path], and pre-computed shared vertex indices
 * to keep pan/zoom smooth on dense mouza maps.
 */
internal fun DrawScope.drawDigitizedContent(
    state: MapDigitizeUiState,
    imageBitmap: ImageBitmap,
    dstOffset: IntOffset,
    dstSize: IntSize,
    offsetX: Float,
    offsetY: Float,
    scale: Float,
    viewW: Float,
    viewH: Float,
    reusablePath: Path,
    sharedVertexIndices: Set<Int>,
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

    val safeScale = scale.coerceAtLeast(0.001f)
    val cullPad = 24f
    val visL = -offsetX / safeScale - cullPad
    val visT = -offsetY / safeScale - cullPad
    val visR = (viewW - offsetX) / safeScale + cullPad
    val visB = (viewH - offsetY) / safeScale + cullPad

    val lineFactor = state.display.lineWidthPercent / 100f
    val textFactor = state.display.textSizePercent / 100f
    val baseLineColor = Color(theme.lineArgb)
    val selectedColor = Color(theme.selectedLineArgb)
    val multiColor = Color(0xFF38BDF8)
    val fillColor = Color(theme.fillArgb)
    val fpp = state.feetPerPx

    state.plots.forEach { plot ->
        if (plot.points.size < 3) return@forEach
        val bounds = plot.bounds()
        if (bounds.right < visL || bounds.left > visR || bounds.bottom < visT || bounds.top > visB) {
            return@forEach
        }

        val isSel = plot.id == state.selectedPlotId
        val isMulti = plot.id in state.multiSelectedIds || plot.id in previewMultiIds

        reusablePath.reset()
        val p0 = plot.points[0]
        reusablePath.moveTo(p0.x * scale + offsetX, p0.y * scale + offsetY)
        for (i in 1 until plot.points.size) {
            val pt = plot.points[i]
            reusablePath.lineTo(pt.x * scale + offsetX, pt.y * scale + offsetY)
        }
        reusablePath.close()
        plot.holes.forEach { hole ->
            if (hole.size >= 3) {
                reusablePath.moveTo(hole[0].x * scale + offsetX, hole[0].y * scale + offsetY)
                for (hi in 1 until hole.size) {
                    val hp = hole[hi]
                    reusablePath.lineTo(hp.x * scale + offsetX, hp.y * scale + offsetY)
                }
                reusablePath.close()
            }
        }

        val screenW = bounds.width() * scale
        val screenH = bounds.height() * scale
        val maxDim = maxOf(screenW, screenH)

        if (isMulti) {
            drawPath(reusablePath, multiColor.copy(alpha = 0.28f))
        } else if (isSel) {
            drawPath(reusablePath, selectedColor.copy(alpha = 0.24f))
        } else if (!state.display.showRawScan || !theme.isDark) {
            drawPath(reusablePath, fillColor)
        }

        val strokeCol = when {
            isMulti -> multiColor
            isSel -> selectedColor
            plot.needsReview -> Color(0xFFEF4444)
            else -> baseLineColor
        }
        val strokeW = (if (isSel || isMulti) 2.6.dp.toPx() else 1.4.dp.toPx()) * lineFactor
        drawPath(
            path = reusablePath,
            color = strokeCol,
            style = Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Vertex dots in Edit Mode on the selected plot (shared corners highlighted emerald!)
        if (state.activeEditMode && isSel) {
            plot.points.forEachIndexed { idx, pt ->
                val c = Offset(pt.x * scale + offsetX, pt.y * scale + offsetY)
                val isShared = idx in sharedVertexIndices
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

internal fun DrawScope.drawHdTileOverlay(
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

internal fun DrawScope.drawAnnotations(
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
