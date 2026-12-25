package com.mouza.vectorizer.ui

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotTopology
import com.mouza.vectorizer.core.Polyline
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

internal class CadDrawViewport(
    val mapW: Float,
    val mapH: Float,
    val viewSize: IntSize,
    val zoom: Float,
    val pan: Offset,
) {
    val baseScale: Float = if (viewSize.width == 0 || viewSize.height == 0) 1f
    else minOf(viewSize.width / mapW, viewSize.height / mapH) * 0.96f
    val effectiveScale: Float = baseScale * zoom
    private val originX = (viewSize.width - mapW * baseScale) * 0.5f
    private val originY = (viewSize.height - mapH * baseScale) * 0.5f

    fun toScreenX(wx: Float): Float =
        (wx * baseScale + originX - viewSize.width * 0.5f) * zoom + viewSize.width * 0.5f + pan.x

    fun toScreenY(wy: Float): Float =
        (wy * baseScale + originY - viewSize.height * 0.5f) * zoom + viewSize.height * 0.5f + pan.y

    fun toWorld(sx: Float, sy: Float): Offset {
        val ux = (sx - pan.x - viewSize.width * 0.5f) / zoom + viewSize.width * 0.5f
        val uy = (sy - pan.y - viewSize.height * 0.5f) / zoom + viewSize.height * 0.5f
        return Offset((ux - originX) / baseScale, (uy - originY) / baseScale)
    }
}

internal fun DrawScope.drawCadMapScene(
    vp: CadDrawViewport,
    settings: CadCanvasSettings,
    mode: CadMapMode,
    strokePx: Float,
    scanImage: ImageBitmap?,
    hrTile: Pair<ImageBitmap, IntArray>?,
    loupeTile: Pair<ImageBitmap, IntArray>?,
    mapLines: List<Polyline>,
    customLines: List<Polyline>,
    cachedPlots: List<CachedPlotGeom>,
    displayPlots: List<Plot>,
    selectedPlotIds: Set<Int>,
    mergeFirstId: Int?,
    sheetPlotId: Int?,
    selectedCorner: Pair<Int, Int>?,
    dragWorld: Offset?,
    dragFinger: Offset,
    drawStartPt: Offset?,
) {
    val splitX = if (settings.beforeAfter) size.width * settings.splitFraction else 0f
    val drawLeft = vp.toScreenX(0f).roundToInt()
    val drawTop = vp.toScreenY(0f).roundToInt()
    val drawW = (vp.mapW * vp.effectiveScale).roundToInt().coerceAtLeast(1)
    val drawH = (vp.mapH * vp.effectiveScale).roundToInt().coerceAtLeast(1)

    // ১. যদি আগে-পরে মোড চালু থাকে, বাঁ পাশে ১০০% মূল স্ক্যান (+ হাই-রেজ টাইল)
    if (settings.beforeAfter && scanImage != null) {
        clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
            drawRect(Color(0xFF1A1612))
            drawImage(scanImage, dstOffset = IntOffset(drawLeft, drawTop), dstSize = IntSize(drawW, drawH), alpha = 1f)
            hrTile?.let { (img, r) ->
                drawTileImage(vp, img, r, alpha = 1f)
            }
        }
    }

    // ২. ডান পাশ (বা পুরো পর্দা): ডার্ক CAD ভেক্টর নকশা
    clipRect(left = if (settings.beforeAfter) splitX else 0f, top = 0f, right = size.width, bottom = size.height) {
        drawRect(settings.backgroundColor)

        if (settings.showScan && scanImage != null && settings.scanOpacity > 0.01f) {
            drawImage(scanImage, dstOffset = IntOffset(drawLeft, drawTop), dstSize = IntSize(drawW, drawH), alpha = settings.scanOpacity)
            hrTile?.let { (img, r) ->
                drawTileImage(vp, img, r, alpha = settings.scanOpacity)
            }
        }

        val wMin = vp.toWorld(0f, 0f)
        val wMax = vp.toWorld(size.width, size.height)

        // প্লট-বহির্ভূত মূল রেখা
        if (settings.showRawLines) {
            val rawColor = settings.lineColor.copy(alpha = 0.28f)
            val rawStroke = Stroke(width = (strokePx * 0.7f).coerceAtLeast(1f), cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPolylines(vp, mapLines, rawColor, rawStroke)
        }

        // ব্যবহারকারীর আঁকা মুক্ত রেখা
        if (customLines.isNotEmpty()) {
            val customStroke = Stroke(width = (strokePx * 1.45f).coerceAtLeast(2.2f), cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPolylines(vp, customLines, CadColors.Cyan, customStroke)
        }

        // প্লট বহুভুজ
        val polyPath = drawCadPlotsAndLabels(
            vp = vp,
            settings = settings,
            strokePx = strokePx,
            cachedPlots = cachedPlots,
            wMin = wMin,
            wMax = wMax,
            selectedPlotIds = selectedPlotIds,
            mergeFirstId = mergeFirstId,
            sheetPlotId = sheetPlotId,
        )

        // সম্পূর্ণ নকশা কোণা এডিট মোডে কোণার হ্যান্ডেল ও ৪× ম্যাগনিফায়ার লেন্স
        if (mode == CadMapMode.EDIT_CORNERS) {
            drawEditCornerHandles(vp, cachedPlots, displayPlots, wMin, wMax, selectedCorner)
            val dPt = dragWorld
            if (dPt != null) {
                drawCornerLoupe(
                    vp = vp,
                    settings = settings,
                    strokePx = strokePx,
                    dPt = dPt,
                    dragFinger = dragFinger,
                    loupeBg = loupeTile ?: hrTile,
                    scanImage = scanImage,
                    drawLeft = drawLeft,
                    drawTop = drawTop,
                    drawW = drawW,
                    drawH = drawH,
                    cachedPlots = cachedPlots,
                    polyPath = polyPath,
                )
            }
        }
    }

    // নতুন বাহু / মুক্ত রেখা আঁকার প্রথম বিন্দু (A) চিহ্নিতকারী
    val ds = drawStartPt
    if ((mode == CadMapMode.DRAW_EDGE || mode == CadMapMode.FREE_LINE) && ds != null) {
        val sp = Offset(vp.toScreenX(ds.x), vp.toScreenY(ds.y))
        drawCircle(CadColors.Cyan.copy(alpha = 0.25f), radius = 22f, center = sp)
        drawCircle(CadColors.Cyan, radius = 12f, center = sp, style = Stroke(width = 3f))
        drawLine(CadColors.Cyan, sp - Offset(26f, 0f), sp + Offset(26f, 0f), strokeWidth = 2f)
        drawLine(CadColors.Cyan, sp - Offset(0f, 26f), sp + Offset(0f, 26f), strokeWidth = 2f)
        drawCircle(CadColors.Gold, radius = 5f, center = sp)
    }
}

private fun DrawScope.drawTileImage(vp: CadDrawViewport, img: ImageBitmap, r: IntArray, alpha: Float) {
    val tlX = vp.toScreenX(r[0].toFloat()).roundToInt()
    val tlY = vp.toScreenY(r[1].toFloat()).roundToInt()
    val tW = ((r[2] - r[0]) * vp.effectiveScale).roundToInt().coerceAtLeast(1)
    val tH = ((r[3] - r[1]) * vp.effectiveScale).roundToInt().coerceAtLeast(1)
    drawImage(
        image = img,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(img.width, img.height),
        dstOffset = IntOffset(tlX, tlY),
        dstSize = IntSize(tW, tH),
        alpha = alpha,
    )
}

private fun DrawScope.drawPolylines(vp: CadDrawViewport, lines: List<Polyline>, color: Color, stroke: Stroke) {
    val pth = Path()
    for (pl in lines) {
        val xy = pl.xy
        if (xy.size < 4) continue
        pth.reset()
        pth.moveTo(vp.toScreenX(xy[0]), vp.toScreenY(xy[1]))
        var i = 2
        while (i < xy.size) {
            pth.lineTo(vp.toScreenX(xy[i]), vp.toScreenY(xy[i + 1]))
            i += 2
        }
        drawPath(pth, color, style = stroke)
    }
}

private fun DrawScope.drawCadPlotsAndLabels(
    vp: CadDrawViewport,
    settings: CadCanvasSettings,
    strokePx: Float,
    cachedPlots: List<CachedPlotGeom>,
    wMin: Offset,
    wMax: Offset,
    selectedPlotIds: Set<Int>,
    mergeFirstId: Int?,
    sheetPlotId: Int?,
): Path {
    val borderStroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val dagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = settings.dagColor.toArgb()
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = settings.areaColor.toArgb()
        textAlign = Paint.Align.CENTER
    }
    val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = settings.sideColor.toArgb()
        textAlign = Paint.Align.CENTER
    }

    val polyPath = Path()
    val nc = drawContext.canvas.nativeCanvas
    val drawnSideKeys = HashSet<String>()

    for (cp in cachedPlots) {
        if (cp.maxX < wMin.x || cp.minX > wMax.x || cp.maxY < wMin.y || cp.minY > wMax.y) continue
        val xy = cp.plot.pts
        val n = xy.size / 2
        if (n < 3) continue

        polyPath.reset()
        polyPath.moveTo(vp.toScreenX(xy[0]), vp.toScreenY(xy[1]))
        for (i in 1 until n) polyPath.lineTo(vp.toScreenX(xy[2 * i]), vp.toScreenY(xy[2 * i + 1]))
        polyPath.close()

        val isMultiSelected = cp.plot.id in selectedPlotIds
        val isHighlighted = cp.plot.id == mergeFirstId || cp.plot.id == sheetPlotId
        val kindColor = CadCanvasSettings.plotKindColor(cp.plot.kind)
        if (isMultiSelected) {
            drawPath(polyPath, CadColors.Gold.copy(alpha = 0.30f))
            drawPath(polyPath, CadColors.Gold, style = Stroke(width = strokePx * 2.1f, join = StrokeJoin.Round))
        } else if (isHighlighted) {
            drawPath(polyPath, CadColors.Cyan.copy(alpha = 0.28f))
            drawPath(polyPath, CadColors.Cyan, style = Stroke(width = strokePx * 1.9f, join = StrokeJoin.Round))
        } else if (kindColor != null) {
            drawPath(polyPath, kindColor.copy(alpha = if (settings.isLightBg) 0.30f else 0.28f))
            drawPath(polyPath, kindColor.copy(alpha = 0.95f), style = Stroke(width = strokePx * 1.25f, join = StrokeJoin.Round))
        } else if (settings.colorizePlots) {
            val tint = CadCanvasSettings.plotTint(cp.plot.id)
            drawPath(polyPath, tint.copy(alpha = if (settings.isLightBg) 0.26f else 0.22f))
            drawPath(polyPath, tint.copy(alpha = if (settings.isLightBg) 0.90f else 0.85f), style = borderStroke)
        } else if (cp.plot.edited) {
            drawPath(polyPath, CadColors.Emerald.copy(alpha = 0.14f))
            drawPath(polyPath, settings.lineColor, style = borderStroke)
        } else {
            drawPath(polyPath, settings.lineColor, style = borderStroke)
        }

        val minDim = minOf((cp.maxX - cp.minX) * vp.effectiveScale, (cp.maxY - cp.minY) * vp.effectiveScale)
        if (minDim > 22f && (settings.showDags || settings.showArea)) {
            val cx = vp.toScreenX(cp.cx)
            val cy = vp.toScreenY(cp.cy)
            val dagTextSize = (minDim * 0.24f).coerceIn(13f, 40f)
            val kindTag = if (cp.plot.kind != com.mouza.vectorizer.core.PlotKind.PLOT) " [${cp.plot.kind.shortBn}]" else ""
            val showDagNow = settings.showDags && (cp.plot.dag.isNotEmpty() || kindTag.isNotEmpty())
            val showAreaNow = settings.showArea && minDim > 42f
            if (showDagNow) {
                dagPaint.textSize = dagTextSize
                val label = BanglaDigits.toBn(cp.plot.dag) + kindTag
                nc.drawText(label, cx, cy + if (showAreaNow) -dagTextSize * 0.15f else dagTextSize * 0.35f, dagPaint)
            }
            if (showAreaNow) {
                val areaSize = (dagTextSize * 0.62f).coerceIn(11f, 24f)
                areaPaint.textSize = areaSize
                val decText = BanglaDigits.toBn(String.format(Locale.US, "%.2f", cp.areaDecimal)) + " শতক"
                nc.drawText(decText, cx, cy + if (showDagNow) areaSize * 1.15f else areaSize * 0.35f, areaPaint)
            }
        }

        if (settings.showSides && vp.zoom >= 2.2f) {
            sidePaint.textSize = (18f + (vp.zoom - 2f).coerceAtMost(6f) * 1.2f).coerceIn(18f, 26f)
            for (i in 0 until n) {
                val j = (i + 1) % n
                val sx0 = vp.toScreenX(xy[2 * i])
                val sy0 = vp.toScreenY(xy[2 * i + 1])
                val sx1 = vp.toScreenX(xy[2 * j])
                val sy1 = vp.toScreenY(xy[2 * j + 1])
                if (hypot(sx1 - sx0, sy1 - sy0) < 64f) continue
                val eKey = PlotTopology.edgeKey(xy[2 * i], xy[2 * i + 1], xy[2 * j], xy[2 * j + 1])
                if (!drawnSideKeys.add(eKey)) continue
                var deg = Math.toDegrees(atan2((sy1 - sy0).toDouble(), (sx1 - sx0).toDouble())).toFloat()
                if (deg > 90f || deg < -90f) deg += 180f
                val mx = (sx0 + sx1) * 0.5f
                val my = (sy0 + sy1) * 0.5f
                val txt = BanglaDigits.toBn(String.format(Locale.US, "%.1f'", cp.sideFt[i]))
                nc.save()
                nc.rotate(deg, mx, my)
                nc.drawText(txt, mx, my - 7f, sidePaint)
                nc.restore()
            }
        }
    }
    return polyPath
}

private fun DrawScope.drawEditCornerHandles(
    vp: CadDrawViewport,
    cachedPlots: List<CachedPlotGeom>,
    displayPlots: List<Plot>,
    wMin: Offset,
    wMax: Offset,
    selectedCorner: Pair<Int, Int>?,
) {
    val seenCounts = HashMap<Long, Int>()
    val handlePos = HashMap<Long, Offset>()
    val selWorld = selectedCorner?.let { (pid, vi) ->
        displayPlots.firstOrNull { it.id == pid }?.let { pl ->
            if (vi in 0 until pl.n) Offset(pl.pts[2 * vi], pl.pts[2 * vi + 1]) else null
        }
    }
    for (cp in cachedPlots) {
        if (cp.maxX < wMin.x || cp.minX > wMax.x || cp.maxY < wMin.y || cp.minY > wMax.y) continue
        val xy = cp.plot.pts
        for (i in 0 until xy.size / 2) {
            val wx = xy[2 * i]; val wy = xy[2 * i + 1]
            if (wx < wMin.x || wx > wMax.x || wy < wMin.y || wy > wMax.y) continue
            val key = ((wx / 2.5f).roundToInt().toLong() shl 32) xor ((wy / 2.5f).roundToInt().toLong() and 0xffffffffL)
            seenCounts[key] = (seenCounts[key] ?: 0) + 1
            handlePos[key] = Offset(wx, wy)
        }
    }
    for ((key, cnt) in seenCounts) {
        val wp = handlePos[key] ?: continue
        val sc = Offset(vp.toScreenX(wp.x), vp.toScreenY(wp.y))
        val isSel = selWorld != null && hypot(wp.x - selWorld.x, wp.y - selWorld.y) <= 2.6f
        val isShared = cnt > 1
        if (isShared || isSel) {
            drawCircle(
                color = if (isSel) CadColors.Cyan else CadColors.Emerald,
                radius = if (isSel) 15f else 11.5f,
                center = sc,
                style = Stroke(width = if (isSel) 3.2f else 2.4f),
            )
        }
        drawCircle(Color.White, if (isSel) 8.5f else 6f, sc)
        drawCircle(
            color = when {
                isSel -> CadColors.Cyan
                isShared -> CadColors.Emerald
                else -> CadColors.Gold
            },
            radius = if (isSel) 6f else 4f,
            center = sc,
        )
    }
}

private fun DrawScope.drawCornerLoupe(
    vp: CadDrawViewport,
    settings: CadCanvasSettings,
    strokePx: Float,
    dPt: Offset,
    dragFinger: Offset,
    loupeBg: Pair<ImageBitmap, IntArray>?,
    scanImage: ImageBitmap?,
    drawLeft: Int,
    drawTop: Int,
    drawW: Int,
    drawH: Int,
    cachedPlots: List<CachedPlotGeom>,
    polyPath: Path,
) {
    val q = Offset(vp.toScreenX(dPt.x), vp.toScreenY(dPt.y))
    val r = 120f
    val center = if (dragFinger.x < size.width / 2f) Offset(size.width - r - 18f, r + 18f) else Offset(r + 18f, r + 18f)
    val clip = Path().apply { addOval(Rect(center, r)) }
    drawCircle(Color(0xFF0E1219), r + 6f, center)
    clipPath(clip) {
        withTransform({ translate(center.x - q.x, center.y - q.y); scale(4f, 4f, pivot = q) }) {
            drawRect(settings.backgroundColor)
            if (loupeBg != null) {
                val (img, rect) = loupeBg
                val tlX = vp.toScreenX(rect[0].toFloat()).roundToInt()
                val tlY = vp.toScreenY(rect[1].toFloat()).roundToInt()
                val tW = ((rect[2] - rect[0]) * vp.effectiveScale).roundToInt().coerceAtLeast(1)
                val tH = ((rect[3] - rect[1]) * vp.effectiveScale).roundToInt().coerceAtLeast(1)
                drawImage(
                    image = img, srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
                    dstOffset = IntOffset(tlX, tlY), dstSize = IntSize(tW, tH),
                    alpha = 1f, colorFilter = CadCanvasSettings.LOUPE_INK_BOOST,
                )
            } else if (scanImage != null) {
                drawImage(
                    image = scanImage, dstOffset = IntOffset(drawLeft, drawTop), dstSize = IntSize(drawW, drawH),
                    alpha = 1f, colorFilter = CadCanvasSettings.LOUPE_INK_BOOST,
                )
            }
            val magPad = 260f / vp.effectiveScale.coerceAtLeast(0.05f)
            for (cp in cachedPlots) {
                if (cp.maxX < dPt.x - magPad || cp.minX > dPt.x + magPad || cp.maxY < dPt.y - magPad || cp.minY > dPt.y + magPad) continue
                val xy = cp.plot.pts
                val n = xy.size / 2
                if (n < 3) continue
                polyPath.reset()
                polyPath.moveTo(vp.toScreenX(xy[0]), vp.toScreenY(xy[1]))
                for (i in 1 until n) polyPath.lineTo(vp.toScreenX(xy[2 * i]), vp.toScreenY(xy[2 * i + 1]))
                polyPath.close()
                val tint = if (settings.colorizePlots) CadCanvasSettings.plotTint(cp.plot.id) else CadColors.Gold
                drawPath(polyPath, tint, style = Stroke(width = (strokePx * 0.75f).coerceAtLeast(0.6f)))
            }
        }
    }
    drawCircle(CadColors.Emerald, r, center, style = Stroke(4.5f))
    drawCircle(CadColors.Gold.copy(alpha = 0.7f), r - 7f, center, style = Stroke(1.4f))
    drawLine(CadColors.Emerald, center - Offset(26f, 0f), center + Offset(26f, 0f), 2.5f)
    drawLine(CadColors.Emerald, center - Offset(0f, 26f), center + Offset(0f, 26f), 2.5f)
    drawCircle(CadColors.Gold, 4.5f, center)
}
