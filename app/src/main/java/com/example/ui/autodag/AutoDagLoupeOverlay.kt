package com.example.ui.autodag

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Precision CAD-style Magnifier Loupe overlay:
 * - Crops only the local bitmap patch around the active crosshair for 60fps smoothness.
 * - Renders plot outlines, vertices, manual/tape/scale lines & magnetic snap target inside.
 * - Places distance badge ABOVE the loupe (never hidden beneath the user's thumb).
 * - Flips below the finger if the user works near the top toolbar.
 */
internal fun DrawScope.drawAutoDagLoupe(
    imageBitmap: ImageBitmap,
    state: AutoDagUiState,
    loupeScreen: Offset,
    loupeImgRaw: Offset,
    snappedTarget: PointFData?,
    currentCanvasScale: Float,
    activeDragPlotId: String?,
    activeDragVertexIdx: Int,
    labelPaint: Paint,
    hdTile: AutoDagHdTile? = null,
    hdTileBitmap: ImageBitmap? = null,
) {
    val radius = 50.dp.toPx()
    val topSafeY = 74.dp.toPx()
    val badgeH = 24.dp.toPx()
    val badgeGap = 6.dp.toPx()

    val desiredAboveY = loupeScreen.y - radius - 42.dp.toPx()
    val flippedBelow = desiredAboveY - radius - badgeH - badgeGap < topSafeY
    val loupeCenter = Offset(
        x = loupeScreen.x.coerceIn(radius + 14.dp.toPx(), size.width - radius - 14.dp.toPx()),
        y = if (flippedBelow) {
            (loupeScreen.y + radius + 54.dp.toPx()).coerceAtMost(size.height - radius - 16.dp.toPx())
        } else {
            desiredAboveY
        },
    )

    // Ensure crisp effective magnification even when zoomed far out on a huge Mouza sheet
    val magScale = (currentCanvasScale * 2.6f).coerceIn(2.0f, 18f)
    val focusImg = snappedTarget?.let { Offset(it.x, it.y) } ?: loupeImgRaw

    // Soft outer drop shadow halo
    drawCircle(Color(0x300A2447), radius = radius + 7.dp.toPx(), center = Offset(loupeCenter.x, loupeCenter.y + 2.dp.toPx()))
    drawCircle(Color.White, radius = radius + 4.dp.toPx(), center = loupeCenter)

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

    clipPath(loupePath) {
        drawRect(
            color = if (state.filterPreset == AutoDagFilterPreset.NIGHT) Color(0xFF0F172A) else Color.White,
            topLeft = Offset(loupeCenter.x - radius, loupeCenter.y - radius),
            size = Size(radius * 2f, radius * 2f),
        )

        // Crop strictly the visible patch from the source bitmap (fast even for 4K TIFF/PDF sheets)
        val halfSrcW = radius / magScale
        val halfSrcH = radius / magScale
        val srcLeft = (focusImg.x - halfSrcW).coerceIn(0f, (imageBitmap.width - 1).toFloat())
        val srcTop = (focusImg.y - halfSrcH).coerceIn(0f, (imageBitmap.height - 1).toFloat())
        val srcRight = (focusImg.x + halfSrcW).coerceIn(srcLeft + 1f, imageBitmap.width.toFloat())
        val srcBottom = (focusImg.y + halfSrcH).coerceIn(srcTop + 1f, imageBitmap.height.toFloat())

        val dstLeft = loupeCenter.x + (srcLeft - focusImg.x) * magScale
        val dstTop = loupeCenter.y + (srcTop - focusImg.y) * magScale
        val dstW = (srcRight - srcLeft) * magScale
        val dstH = (srcBottom - srcTop) * magScale

        drawImage(
            image = imageBitmap,
            srcOffset = IntOffset(srcLeft.roundToInt().coerceIn(0, imageBitmap.width - 1), srcTop.roundToInt().coerceIn(0, imageBitmap.height - 1)),
            srcSize = IntSize((srcRight - srcLeft).roundToInt().coerceAtLeast(1), (srcBottom - srcTop).roundToInt().coerceAtLeast(1)),
            dstOffset = IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()),
            dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
            filterQuality = if (magScale >= 4.5f) FilterQuality.None else FilterQuality.Low,
        )

        // Draw razor-sharp HD sub-region tile inside loupe whenever available
        if (hdTile != null && hdTileBitmap != null && !hdTile.bitmap.isRecycled) {
            val ovL = maxOf(srcLeft, hdTile.baseLeft)
            val ovT = maxOf(srcTop, hdTile.baseTop)
            val ovR = min(srcRight, hdTile.baseRight)
            val ovB = min(srcBottom, hdTile.baseBottom)
            if (ovR - ovL > 0.5f && ovB - ovT > 0.5f) {
                val tx = hdTileBitmap.width.toFloat() / (hdTile.baseRight - hdTile.baseLeft).coerceAtLeast(1f)
                val ty = hdTileBitmap.height.toFloat() / (hdTile.baseBottom - hdTile.baseTop).coerceAtLeast(1f)
                val hSrcL = ((ovL - hdTile.baseLeft) * tx).roundToInt().coerceIn(0, hdTileBitmap.width - 1)
                val hSrcT = ((ovT - hdTile.baseTop) * ty).roundToInt().coerceIn(0, hdTileBitmap.height - 1)
                val hSrcW = ((ovR - ovL) * tx).roundToInt().coerceIn(1, hdTileBitmap.width - hSrcL)
                val hSrcH = ((ovB - ovT) * ty).roundToInt().coerceIn(1, hdTileBitmap.height - hSrcT)
                val hDstL = loupeCenter.x + (ovL - focusImg.x) * magScale
                val hDstT = loupeCenter.y + (ovT - focusImg.y) * magScale
                val hDstW = (ovR - ovL) * magScale
                val hDstH = (ovB - ovT) * magScale
                drawImage(
                    image = hdTileBitmap,
                    srcOffset = IntOffset(hSrcL, hSrcT),
                    srcSize = IntSize(hSrcW, hSrcH),
                    dstOffset = IntOffset(hDstL.roundToInt(), hDstT.roundToInt()),
                    dstSize = IntSize(hDstW.roundToInt().coerceAtLeast(1), hDstH.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Low,
                )
            }
        }

        fun toLoupe(pt: PointFData): Offset = Offset(
            loupeCenter.x + (pt.x - focusImg.x) * magScale,
            loupeCenter.y + (pt.y - focusImg.y) * magScale,
        )

        // Overlay nearby detected plots inside the loupe for exact edge alignment
        state.plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            val col = Color(plot.colorArgb)
            val isSel = plot.id == state.selectedPlotId
            val p = Path().apply {
                val p0 = toLoupe(plot.points[0])
                moveTo(p0.x, p0.y)
                for (i in 1 until plot.points.size) {
                    val np = toLoupe(plot.points[i])
                    lineTo(np.x, np.y)
                }
                close()
            }
            drawPath(
                path = p,
                color = col.copy(alpha = if (isSel) 0.9f else 0.72f),
                style = Stroke(width = if (isSel) 2.2.dp.toPx() else 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            plot.points.forEach { pt ->
                val lp = toLoupe(pt)
                if ((lp - loupeCenter).getDistance() <= radius + 6f) {
                    drawCircle(col, radius = 3.5.dp.toPx(), center = lp)
                    drawCircle(Color.White, radius = 1.8.dp.toPx(), center = lp)
                }
            }
        }

        // Overlay active manual draw / tape / scale line inside loupe
        val overlayPoints = when (state.activeTool) {
            AutoDagToolMode.MANUAL_DRAW -> state.manualDrawPoints
            AutoDagToolMode.TAPE -> state.tapePoints
            AutoDagToolMode.SCALE_LINE -> state.scaleLinePoints
            else -> emptyList()
        }
        if (overlayPoints.isNotEmpty()) {
            val lineCol = when (state.activeTool) {
                AutoDagToolMode.TAPE -> Color(0xFFEA580C)
                AutoDagToolMode.SCALE_LINE -> Color(0xFFF59E0B)
                else -> Color(0xFF0284C7)
            }
            for (i in 0 until overlayPoints.lastIndex) {
                drawLine(lineCol, toLoupe(overlayPoints[i]), toLoupe(overlayPoints[i + 1]), 2.dp.toPx())
            }
            val anchor = overlayPoints.last()
            drawLine(lineCol.copy(alpha = 0.7f), toLoupe(anchor), loupeCenter, 1.5.dp.toPx())
            overlayPoints.forEach { pt ->
                val lp = toLoupe(pt)
                if ((lp - loupeCenter).getDistance() <= radius + 6f) {
                    drawCircle(lineCol, radius = 4.dp.toPx(), center = lp)
                    drawCircle(Color.White, radius = 2.dp.toPx(), center = lp)
                }
            }
        }

        // Subtle magnetic snap target highlight ring
        val isSnapped = snappedTarget != null
        if (isSnapped) {
            drawCircle(Color(0xFF00A66C), radius = 10.dp.toPx(), center = loupeCenter, style = Stroke(2.2.dp.toPx()))
        }

        // Live corner angle arc inside the loupe when dragging a plot corner vertex
        if (activeDragPlotId != null && activeDragVertexIdx >= 0) {
            val dragPlot = state.plots.firstOrNull { it.id == activeDragPlotId }
            if (dragPlot != null && activeDragVertexIdx in dragPlot.points.indices && dragPlot.points.size >= 3) {
                val n = dragPlot.points.size
                val prevPt = dragPlot.points[(activeDragVertexIdx - 1 + n) % n]
                val curPt = dragPlot.points[activeDragVertexIdx]
                val nextPt = dragPlot.points[(activeDragVertexIdx + 1) % n]
                val cLp = toLoupe(curPt)
                val pLp = toLoupe(prevPt)
                val nLp = toLoupe(nextPt)
                val a1 = atan2((pLp.y - cLp.y).toDouble(), (pLp.x - cLp.x).toDouble()) * 180.0 / PI
                val a2 = atan2((nLp.y - cLp.y).toDouble(), (nLp.x - cLp.x).toDouble()) * 180.0 / PI
                var sweep = ((a2 - a1 + 540.0) % 360.0) - 180.0
                if (abs(sweep) in 2.0..179.0) {
                    val arcR = 20.dp.toPx()
                    val isNear90 = abs(abs(sweep) - 90.0) <= 3.0
                    val arcColor = if (isNear90) Color(0xFF10B981) else Color(0xFFF59E0B)
                    drawArc(
                        color = arcColor.copy(alpha = 0.22f),
                        startAngle = a1.toFloat(),
                        sweepAngle = sweep.toFloat(),
                        useCenter = true,
                        topLeft = Offset(cLp.x - arcR, cLp.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                    )
                    drawArc(
                        color = arcColor,
                        startAngle = a1.toFloat(),
                        sweepAngle = sweep.toFloat(),
                        useCenter = false,
                        topLeft = Offset(cLp.x - arcR, cLp.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }

        // Precision crosshair lines
        val chCol = if (isSnapped) Color(0xFF00A66C) else Color(0xFFF50036)
        val gap = 4.dp.toPx()
        val arm = 16.dp.toPx()
        drawLine(chCol, Offset(loupeCenter.x - arm, loupeCenter.y), Offset(loupeCenter.x - gap, loupeCenter.y), 1.6.dp.toPx())
        drawLine(chCol, Offset(loupeCenter.x + gap, loupeCenter.y), Offset(loupeCenter.x + arm, loupeCenter.y), 1.6.dp.toPx())
        drawLine(chCol, Offset(loupeCenter.x, loupeCenter.y - arm), Offset(loupeCenter.x, loupeCenter.y - gap), 1.6.dp.toPx())
        drawLine(chCol, Offset(loupeCenter.x, loupeCenter.y + gap), Offset(loupeCenter.x, loupeCenter.y + arm), 1.6.dp.toPx())
        drawCircle(chCol, radius = 2.dp.toPx(), center = loupeCenter)
    }

    // Loupe bezel ring
    val ringColor = if (snappedTarget != null) Color(0xFF00A66C) else Color(0xFF0A2447)
    drawCircle(ringColor, radius = radius + 2.dp.toPx(), center = loupeCenter, style = Stroke(2.6.dp.toPx()))

    // Small zoom factor badge on the loupe rim
    val zoomFactorLabel = "${AutoDagFormatter.formatPx(magScale / currentCanvasScale.coerceAtLeast(0.1f), 1)}x"
    val zW = 34.dp.toPx()
    val zH = 16.dp.toPx()
    val zx = loupeCenter.x - zW * 0.5f
    val zy = loupeCenter.y + radius - zH * 0.65f
    drawRoundRect(ringColor, Offset(zx, zy), Size(zW, zH), CornerRadius(8.dp.toPx(), 8.dp.toPx()))
    labelPaint.textSize = 9.5.dp.toPx()
    labelPaint.color = android.graphics.Color.WHITE
    drawContext.canvas.nativeCanvas.drawText(zoomFactorLabel, loupeCenter.x, zy + 11.5.dp.toPx(), labelPaint)

    // Live measurement badge placed ABOVE the loupe (or below if flipped) so thumb never blocks it
    val fpp = state.feetPerPx
    val ds = state.displaySettings
    val badgeTxt: String? = when {
        activeDragPlotId != null -> {
            val dragPlot = state.plots.firstOrNull { it.id == activeDragPlotId }
            if (dragPlot != null && activeDragVertexIdx in dragPlot.points.indices && dragPlot.points.size >= 3) {
                val prevIdx = if (activeDragVertexIdx == 0) dragPlot.points.lastIndex else activeDragVertexIdx - 1
                val nextIdx = (activeDragVertexIdx + 1) % dragPlot.points.size
                val prevPt = dragPlot.points[prevIdx]
                val curPt = dragPlot.points[activeDragVertexIdx]
                val nextPt = dragPlot.points[nextIdx]
                val v1x = (prevPt.x - curPt.x).toDouble()
                val v1y = (prevPt.y - curPt.y).toDouble()
                val v2x = (nextPt.x - curPt.x).toDouble()
                val v2y = (nextPt.y - curPt.y).toDouble()
                val len1 = hypot(v1x, v1y)
                val len2 = hypot(v2x, v2y)
                val angleDeg = if (len1 > 1e-3 && len2 > 1e-3) {
                    val cosA = ((v1x * v2x + v1y * v2y) / (len1 * len2)).coerceIn(-1.0, 1.0)
                    (acos(cosA) * 180.0 / PI).roundToInt()
                } else null
                val prevFt = len1 * fpp
                val nextFt = len2 * fpp
                val snapPrefix = if (snappedTarget != null) "স্ন্যাপ • " else ""
                val anglePart = if (angleDeg != null) "কোণ ${toBengaliDigits(angleDeg)}° • " else ""
                "$snapPrefix$anglePart${AutoDagFormatter.formatLength(prevFt, ds.lengthUnit)} | ${AutoDagFormatter.formatLength(nextFt, ds.lengthUnit)}"
            } else null
        }
        state.activeTool == AutoDagToolMode.MANUAL_DRAW && state.manualDrawPoints.isNotEmpty() -> {
            val last = state.manualDrawPoints.last()
            val ft = hypot((focusImg.x - last.x).toDouble(), (focusImg.y - last.y).toDouble()) * fpp
            val snapPrefix = if (snappedTarget != null) "স্ন্যাপ • " else ""
            "${snapPrefix}বাহু: ${AutoDagFormatter.formatLength(ft, ds.lengthUnit)}"
        }
        state.activeTool == AutoDagToolMode.TAPE && state.tapePoints.isNotEmpty() -> {
            val last = state.tapePoints.last()
            val ft = hypot((focusImg.x - last.x).toDouble(), (focusImg.y - last.y).toDouble()) * fpp
            "ফিতা অংশ: ${AutoDagFormatter.formatLength(ft, ds.lengthUnit)}"
        }
        state.activeTool == AutoDagToolMode.SCALE_LINE && state.scaleLinePoints.size == 1 -> {
            val first = state.scaleLinePoints.first()
            val px = hypot(focusImg.x - first.x, focusImg.y - first.y)
            "দূরত্ব: ${AutoDagFormatter.formatPx(px, 1)} px"
        }
        snappedTarget != null -> "আইল/কোণায় স্ন্যাপ হয়েছে"
        else -> null
    }

    if (!badgeTxt.isNullOrBlank()) {
        labelPaint.textSize = 10.5.dp.toPx()
        val textBounds = Rect()
        labelPaint.getTextBounds(badgeTxt, 0, badgeTxt.length, textBounds)
        val badgeW = (textBounds.width() + 20.dp.toPx()).coerceIn(96.dp.toPx(), size.width - 16.dp.toPx())
        val bx = (loupeCenter.x - badgeW * 0.5f).coerceIn(8.dp.toPx(), size.width - badgeW - 8.dp.toPx())
        val by = if (flippedBelow) {
            loupeCenter.y + radius + 12.dp.toPx()
        } else {
            (loupeCenter.y - radius - badgeH - badgeGap).coerceAtLeast(topSafeY)
        }
        drawRoundRect(
            color = Color(0xEB0A2447),
            topLeft = Offset(bx, by),
            size = Size(badgeW, badgeH),
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
        )
        labelPaint.color = android.graphics.Color.WHITE
        drawContext.canvas.nativeCanvas.drawText(badgeTxt, bx + badgeW * 0.5f, by + 16.dp.toPx(), labelPaint)
    }
}
