package com.example.ui.digitize

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.model.toBengaliDigits
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Draws the Edit Mode magnifier loupe with:
 * - Magnified source scan + active plot outline + neighboring plot outlines
 * - Live interior corner angle arc & degree badge (e.g. ১৭৬°, ৯৭°)
 * - Snap-aware crosshair & floating status pill ("কোণায় বসেছে" / "বাহুতে বসেছে")
 */
internal fun DrawScope.drawEditLoupeWithAngleAndSnap(
    imageBitmap: ImageBitmap,
    fingerPos: Offset,
    imgPos: Offset,
    state: MapDigitizeUiState,
    dragPlotId: String?,
    dragVertexIdx: Int,
    snapKind: DigitizeSnapKind,
    labelPaint: Paint,
) {
    val radius = 62.dp.toPx()
    val centerY = (fingerPos.y - 116.dp.toPx()).coerceAtLeast(radius + 18.dp.toPx())
    val centerX = fingerPos.x.coerceIn(radius + 16.dp.toPx(), size.width - radius - 16.dp.toPx())
    val center = Offset(centerX, centerY)
    val zoom = 3.2f
    val circlePath = Path().apply {
        addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
    }

    val isDark = state.display.theme.isDark
    val isSnapped = snapKind != DigitizeSnapKind.NONE
    val ringColor = when {
        snapKind == DigitizeSnapKind.VERTEX -> Color(0xFF10B981)
        snapKind == DigitizeSnapKind.EDGE -> Color(0xFFF59E0B)
        isDark -> Color(0xFFFACC15)
        else -> Color(0xFF0A2447)
    }
    val activeLineColor = if (isDark) Color(0xFFFACC15) else Color(0xFFDC2626)

    drawCircle(Color.Black.copy(alpha = 0.36f), radius + 3.dp.toPx(), center + Offset(0f, 3.dp.toPx()))
    var angleDegText: String? = null

    clipPath(circlePath) {
        drawRect(Color.White, Offset(center.x - radius, center.y - radius), Size(radius * 2f, radius * 2f))
        val dx = (center.x - imgPos.x * zoom).roundToInt()
        val dy = (center.y - imgPos.y * zoom).roundToInt()
        drawImage(
            image = imageBitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(imageBitmap.width, imageBitmap.height),
            dstOffset = IntOffset(dx, dy),
            dstSize = IntSize((imageBitmap.width * zoom).roundToInt(), (imageBitmap.height * zoom).roundToInt()),
            filterQuality = FilterQuality.None,
        )

        // Neighboring plot boundaries inside loupe for crisp shared-edge alignment
        val viewSpanImg = radius / zoom + 24f
        state.plots.forEach { other ->
            if (other.id == dragPlotId || other.points.size < 3) return@forEach
            val ob = other.bounds()
            if (ob.right < imgPos.x - viewSpanImg || ob.left > imgPos.x + viewSpanImg ||
                ob.bottom < imgPos.y - viewSpanImg || ob.top > imgPos.y + viewSpanImg
            ) return@forEach
            val np = Path().apply {
                moveTo(center.x + (other.points[0].x - imgPos.x) * zoom, center.y + (other.points[0].y - imgPos.y) * zoom)
                for (i in 1 until other.points.size) {
                    lineTo(center.x + (other.points[i].x - imgPos.x) * zoom, center.y + (other.points[i].y - imgPos.y) * zoom)
                }
                close()
            }
            drawPath(np, Color(0xFF0EA5E9).copy(alpha = 0.8f), style = Stroke(1.8.dp.toPx()))
            other.points.forEach { pt ->
                val sx = center.x + (pt.x - imgPos.x) * zoom
                val sy = center.y + (pt.y - imgPos.y) * zoom
                drawCircle(Color(0xFF10B981), 3.2.dp.toPx(), Offset(sx, sy))
            }
        }

        val plot = state.plots.firstOrNull { it.id == dragPlotId }
        if (plot != null && plot.points.size >= 3) {
            val path = Path().apply {
                moveTo(center.x + (plot.points[0].x - imgPos.x) * zoom, center.y + (plot.points[0].y - imgPos.y) * zoom)
                for (i in 1 until plot.points.size) {
                    lineTo(center.x + (plot.points[i].x - imgPos.x) * zoom, center.y + (plot.points[i].y - imgPos.y) * zoom)
                }
                close()
            }
            drawPath(path, activeLineColor, style = Stroke(2.2.dp.toPx()))

            // Corner angle arc around the active vertex
            if (dragVertexIdx in plot.points.indices) {
                val deg = MapDigitizeGeometryHelper.cornerAngleDegrees(plot.points, dragVertexIdx)
                if (deg > 0.5) {
                    angleDegText = "${toBengaliDigits(deg.roundToInt())}°"
                    val prev = plot.points[(dragVertexIdx - 1 + plot.points.size) % plot.points.size]
                    val cur = plot.points[dragVertexIdx]
                    val next = plot.points[(dragVertexIdx + 1) % plot.points.size]
                    val a1 = Math.toDegrees(atan2((prev.y - cur.y).toDouble(), (prev.x - cur.x).toDouble())).toFloat()
                    val a2 = Math.toDegrees(atan2((next.y - cur.y).toDouble(), (next.x - cur.x).toDouble())).toFloat()
                    var sweep = (a2 - a1 + 360f) % 360f
                    if (sweep > 180f) sweep -= 360f
                    val arcR = 22.dp.toPx()
                    drawArc(
                        color = Color(0xFF2563EB).copy(alpha = 0.25f),
                        startAngle = a1,
                        sweepAngle = sweep,
                        useCenter = true,
                        topLeft = Offset(center.x - arcR, center.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                    )
                    drawArc(
                        color = Color(0xFF2563EB),
                        startAngle = a1,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(center.x - arcR, center.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }

        val crossColor = if (isSnapped) ringColor else Color(0xFF008F63)
        drawLine(crossColor, Offset(center.x - 16.dp.toPx(), center.y), Offset(center.x + 16.dp.toPx(), center.y), 1.6.dp.toPx())
        drawLine(crossColor, Offset(center.x, center.y - 16.dp.toPx()), Offset(center.x, center.y + 16.dp.toPx()), 1.6.dp.toPx())
        drawCircle(
            crossColor,
            if (isSnapped) 6.5.dp.toPx() else 5.dp.toPx(),
            center,
            style = Stroke(2.dp.toPx(), pathEffect = if (isSnapped) null else PathEffect.dashPathEffect(floatArrayOf(4f, 3f))),
        )
    }

    drawCircle(ringColor, radius, center, style = Stroke(3.2.dp.toPx()))

    // Floating Angle + Snap Badge right above or below the loupe
    val badgeParts = buildList {
        angleDegText?.let { add("কোণ $it") }
        if (isSnapped) add(snapKind.labelBn)
    }
    if (badgeParts.isNotEmpty()) {
        val badgeText = badgeParts.joinToString(" • ")
        val nc = drawContext.canvas.nativeCanvas
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (snapKind) {
                DigitizeSnapKind.VERTEX -> 0xFF065F46.toInt()
                DigitizeSnapKind.EDGE -> 0xFFB45309.toInt()
                DigitizeSnapKind.NONE -> 0xFF0A2447.toInt()
            }
        }
        val oldType = labelPaint.typeface
        labelPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        labelPaint.textSize = 11.dp.toPx()
        labelPaint.color = android.graphics.Color.WHITE
        val txtW = labelPaint.measureText(badgeText)
        val pillW = txtW + 20.dp.toPx()
        val pillH = 22.dp.toPx()
        val badgeY = if (center.y + radius + pillH + 10.dp.toPx() < size.height) {
            center.y + radius + 8.dp.toPx()
        } else {
            center.y - radius - pillH - 8.dp.toPx()
        }
        val badgeL = (center.x - pillW * 0.5f).coerceIn(8.dp.toPx(), size.width - pillW - 8.dp.toPx())
        nc.drawRoundRect(
            badgeL, badgeY, badgeL + pillW, badgeY + pillH,
            pillH * 0.5f, pillH * 0.5f, bgPaint,
        )
        nc.drawText(badgeText, badgeL + pillW * 0.5f, badgeY + pillH * 0.68f, labelPaint)
        labelPaint.typeface = oldType
    }
}
