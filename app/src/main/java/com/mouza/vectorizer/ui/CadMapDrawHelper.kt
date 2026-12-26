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
import com.mouza.vectorizer.ui.theme.CadColors
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * প্রতি ফ্রেমে নতুন Paint/Path/Map তৈরি এড়াতে পুনঃব্যবহৃত স্ক্র্যাচ ক্যাশ।
 * এতে আগে-পরে স্লাইডার, জুম ও প্যান ৬০ fps স্মুথ থাকে।
 */
internal class CadDrawScratch {
    val linePath = Path()
    val polyPath = Path()
    val loupeClip = Path()
    val drawnSideKeys = HashSet<Long>(256)
    val seenCounts = HashMap<Long, Int>(256)
    val handlePos = HashMap<Long, Offset>(256)

    val dagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private var cachedStrokeWidth = -1f
    private var cachedBorderStroke = Stroke(width = 1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private var cachedRawStroke = Stroke(width = 1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private var cachedCustomStroke = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private var cachedMultiStroke = Stroke(width = 2.8f, join = StrokeJoin.Round)
    private var cachedHighlightStroke = Stroke(width = 2.5f, join = StrokeJoin.Round)
    private var cachedKindStroke = Stroke(width = 1.7f, join = StrokeJoin.Round)
    private var cachedLoupeStroke = Stroke(width = 1f)

    fun syncStrokes(strokePx: Float) {
        if (strokePx == cachedStrokeWidth) return
        cachedStrokeWidth = strokePx
        cachedBorderStroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        cachedRawStroke = Stroke(width = (strokePx * 0.7f).coerceAtLeast(1f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        cachedCustomStroke = Stroke(width = (strokePx * 1.45f).coerceAtLeast(2.2f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        cachedMultiStroke = Stroke(width = strokePx * 2.1f, join = StrokeJoin.Round)
        cachedHighlightStroke = Stroke(width = strokePx * 1.9f, join = StrokeJoin.Round)
        cachedKindStroke = Stroke(width = strokePx * 1.25f, join = StrokeJoin.Round)
        cachedLoupeStroke = Stroke(width = (strokePx * 0.75f).coerceAtLeast(0.6f))
    }

    val borderStroke get() = cachedBorderStroke
    val rawStroke get() = cachedRawStroke
    val customStroke get() = cachedCustomStroke
    val multiStroke get() = cachedMultiStroke
    val highlightStroke get() = cachedHighlightStroke
    val kindStroke get() = cachedKindStroke
    val loupeStroke get() = cachedLoupeStroke
}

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
    splitFraction: Float,
    mode: CadMapMode,
    strokePx: Float,
    scratch: CadDrawScratch,
    scanImage: ImageBitmap?,
    hrTile: Pair<ImageBitmap, IntArray>?,
    loupeTile: Pair<ImageBitmap, IntArray>?,
    cachedMapLines: List<CachedLineGeom>,
    cachedCustomLines: List<CachedLineGeom>,
    cachedPlots: List<CachedPlotGeom>,
    displayPlots: List<Plot>,
    selectedPlotIds: Set<Int>,
    mergeFirstId: Int?,
    sheetPlotId: Int?,
    selectedCorner: Pair<Int, Int>?,
    dragWorld: Offset?,
    dragFinger: Offset,
    drawStartPt: Offset?,
    curveCtrlPt: Offset? = null,
    vertexChain: List<Offset> = emptyList(),
    chainEdges: List<Pair<Offset, Offset>> = emptyList(),
    chainIsErase: Boolean = false,
    freePoints: List<Offset> = emptyList(),
    unmatchedEdges: List<Pair<Offset, Offset>> = emptyList(),
    hiddenEdges: List<Pair<Offset, Offset>> = emptyList(),
) {
    scratch.syncStrokes(strokePx)
    val splitX = if (settings.beforeAfter) size.width * splitFraction.coerceIn(0.05f, 0.95f) else 0f
    val drawLeft = vp.toScreenX(0f).roundToInt()
    val drawTop = vp.toScreenY(0f).roundToInt()
    val drawW = (vp.mapW * vp.effectiveScale).roundToInt().coerceAtLeast(1)
    val drawH = (vp.mapH * vp.effectiveScale).roundToInt().coerceAtLeast(1)

    // ১. আগে-পরে মোড চালু থাকলে বাঁ পাশে ১০০% মূল স্ক্যান (+ হাই-রেজ টাইল)
    if (settings.beforeAfter && scanImage != null) {
        clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
            drawRect(CadColors.CanvasPaper)
            drawImage(scanImage, dstOffset = IntOffset(drawLeft, drawTop), dstSize = IntSize(drawW, drawH), alpha = 1f)
            hrTile?.let { (img, r) ->
                drawTileImage(vp, img, r, alpha = 1f)
            }
        }
    }

    // ২. ডান পাশ (বা পুরো পর্দা): ডিজিটাল ভেক্টর নকশা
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

        // প্লট-বহির্ভূত মূল রেখা (একটিমাত্র ব্যাচড drawPath + viewport culling)
        if (settings.showRawLines && cachedMapLines.isNotEmpty()) {
            val rawColor = settings.lineColor.copy(alpha = if (settings.isLightBg) 0.24f else 0.28f)
            drawPolylinesBatched(vp, cachedMapLines, wMin, wMax, rawColor, scratch.rawStroke, scratch.linePath)
        }

        // ব্যবহারকারীর আঁকা মুক্ত ও বক্র রেখা (ব্যাচড drawPath + viewport culling)
        if (cachedCustomLines.isNotEmpty()) {
            drawPolylinesBatched(vp, cachedCustomLines, wMin, wMax, CadColors.Cyan, scratch.customStroke, scratch.linePath)
        }

        // প্লট বহুভুজ ও লেবেল
        drawCadPlotsAndLabels(
            vp = vp,
            settings = settings,
            scratch = scratch,
            cachedPlots = cachedPlots,
            wMin = wMin,
            wMax = wMax,
            selectedPlotIds = selectedPlotIds,
            mergeFirstId = mergeFirstId,
            sheetPlotId = sheetPlotId,
            hiddenEdges = hiddenEdges,
        )

        // সম্পূর্ণ নকশা জাল-এডিট মোডে কোণার হ্যান্ডেল (জুম করলে বা কোণা বাছা থাকলে) ও ৪× ম্যাগনিফায়ার লেন্স
        if (mode == CadMapMode.EDIT && (vp.zoom >= 1.5f || selectedCorner != null || dragWorld != null)) {
            drawEditCornerHandles(vp, scratch, cachedPlots, displayPlots, wMin, wMax, selectedCorner, onlySelected = vp.zoom < 1.5f && dragWorld == null)
            val dPt = dragWorld
            if (dPt != null) {
                drawCornerLoupe(
                    vp = vp,
                    settings = settings,
                    scratch = scratch,
                    dPt = dPt,
                    dragFinger = dragFinger,
                    loupeBg = loupeTile ?: hrTile,
                    scanImage = scanImage,
                    drawLeft = drawLeft,
                    drawTop = drawTop,
                    drawW = drawW,
                    drawH = drawH,
                    cachedPlots = cachedPlots,
                )
            }
        }
    }

    // নতুন বাহু / মুক্ত রেখা / বক্র রেখা আঁকার বিন্দু (A / B) চিহ্নিতকারী
    val ds = drawStartPt
    if (mode == CadMapMode.CURVE_LINE && ds != null) {
        CadCurveHelper.drawCurveMarkers(this, vp, ds, curveCtrlPt, scratch.linePath)
    } else if ((mode == CadMapMode.DRAW_EDGE || mode == CadMapMode.FREE_LINE) && ds != null) {
        val sp = Offset(vp.toScreenX(ds.x), vp.toScreenY(ds.y))
        drawCircle(CadColors.Cyan.copy(alpha = 0.22f), radius = 22f, center = sp)
        drawCircle(CadColors.Cyan, radius = 12f, center = sp, style = Stroke(width = 3f))
        drawLine(CadColors.Cyan, sp - Offset(26f, 0f), sp + Offset(26f, 0f), strokeWidth = 2f)
        drawLine(CadColors.Cyan, sp - Offset(0f, 26f), sp + Offset(0f, 26f), strokeWidth = 2f)
        drawCircle(CadColors.MapRed, radius = 5f, center = sp)
    }
    if (unmatchedEdges.isNotEmpty()) {
        CadVertexChainHelper.drawUnmatchedEdges(this, vp, unmatchedEdges)
    }
    if (freePoints.isNotEmpty()) {
        CadVertexChainHelper.drawFreePoints(this, vp, freePoints)
    }
    if (vertexChain.isNotEmpty()) {
        CadVertexChainHelper.drawChainOverlay(this, vp, vertexChain, chainEdges, chainIsErase)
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

private fun DrawScope.drawPolylinesBatched(
    vp: CadDrawViewport,
    lines: List<CachedLineGeom>,
    wMin: Offset,
    wMax: Offset,
    color: Color,
    stroke: Stroke,
    pth: Path,
) {
    pth.reset()
    var any = false
    for (lg in lines) {
        if (lg.maxX < wMin.x || lg.minX > wMax.x || lg.maxY < wMin.y || lg.minY > wMax.y) continue
        val xy = lg.xy
        pth.moveTo(vp.toScreenX(xy[0]), vp.toScreenY(xy[1]))
        var i = 2
        while (i < xy.size) {
            pth.lineTo(vp.toScreenX(xy[i]), vp.toScreenY(xy[i + 1]))
            i += 2
        }
        any = true
    }
    if (any) drawPath(pth, color, style = stroke)
}

private fun DrawScope.drawCadPlotsAndLabels(
    vp: CadDrawViewport,
    settings: CadCanvasSettings,
    scratch: CadDrawScratch,
    cachedPlots: List<CachedPlotGeom>,
    wMin: Offset,
    wMax: Offset,
    selectedPlotIds: Set<Int>,
    mergeFirstId: Int?,
    sheetPlotId: Int?,
    hiddenEdges: List<Pair<Offset, Offset>> = emptyList(),
) {
    val dagPaint = scratch.dagPaint.apply { color = settings.dagColor.toArgb() }
    val areaPaint = scratch.areaPaint.apply { color = settings.areaColor.toArgb() }
    val sidePaint = scratch.sidePaint.apply { color = settings.sideColor.toArgb() }

    val polyPath = scratch.polyPath
    val nc = drawContext.canvas.nativeCanvas
    val drawnSideKeys = scratch.drawnSideKeys
    drawnSideKeys.clear()

    val showSidesNow = settings.showSides && vp.zoom >= 2.2f
    if (showSidesNow) {
        val baseSide = (18f + (vp.zoom - 2f).coerceAtMost(6f) * 1.2f).coerceIn(18f, 26f)
        sidePaint.textSize = (baseSide * settings.sideFontScale).coerceIn(8f, 64f)
    }

    for (cp in cachedPlots) {
        if (cp.maxX < wMin.x || cp.minX > wMax.x || cp.maxY < wMin.y || cp.minY > wMax.y) continue
        val xy = cp.plot.pts
        val n = xy.size / 2
        if (n < 3) continue

        polyPath.reset()
        polyPath.moveTo(vp.toScreenX(xy[0]), vp.toScreenY(xy[1]))
        for (i in 1 until n) polyPath.lineTo(vp.toScreenX(xy[2 * i]), vp.toScreenY(xy[2 * i + 1]))
        polyPath.close()

        val plotHidden = if (hiddenEdges.isEmpty()) emptyList() else hiddenEdges.filter { (a, b) ->
            minOf(a.x, b.x) <= cp.maxX + 3f && maxOf(a.x, b.x) >= cp.minX - 3f &&
                minOf(a.y, b.y) <= cp.maxY + 3f && maxOf(a.y, b.y) >= cp.minY - 3f
        }
        val isMultiSelected = cp.plot.id in selectedPlotIds
        val isHighlighted = cp.plot.id == mergeFirstId || cp.plot.id == sheetPlotId
        val kindColor = CadCanvasSettings.plotKindColor(cp.plot.kind)
        if (plotHidden.isEmpty()) {
            if (isMultiSelected) {
                drawPath(polyPath, CadColors.Navy.copy(alpha = 0.24f))
                drawPath(polyPath, CadColors.MapRed, style = scratch.multiStroke)
            } else if (isHighlighted) {
                drawPath(polyPath, CadColors.Cyan.copy(alpha = 0.26f))
                drawPath(polyPath, CadColors.Cyan, style = scratch.highlightStroke)
            } else if (kindColor != null) {
                drawPath(polyPath, kindColor.copy(alpha = if (settings.isLightBg) 0.22f else 0.28f))
                drawPath(polyPath, kindColor.copy(alpha = 0.95f), style = scratch.kindStroke)
            } else if (settings.colorizePlots) {
                val tint = CadCanvasSettings.plotTint(cp.plot.id)
                drawPath(polyPath, tint.copy(alpha = if (settings.isLightBg) 0.16f else 0.22f))
                drawPath(polyPath, tint.copy(alpha = if (settings.isLightBg) 0.88f else 0.85f), style = scratch.borderStroke)
            } else if (cp.plot.edited) {
                drawPath(polyPath, CadColors.Emerald.copy(alpha = 0.12f))
                drawPath(polyPath, settings.lineColor, style = scratch.borderStroke)
            } else {
                drawPath(polyPath, settings.lineColor, style = scratch.borderStroke)
            }
        } else {
            val fillColor: Color?
            val borderColor: Color
            val borderStroke: Stroke
            when {
                isMultiSelected -> { fillColor = CadColors.Navy.copy(alpha = 0.24f); borderColor = CadColors.MapRed; borderStroke = scratch.multiStroke }
                isHighlighted -> { fillColor = CadColors.Cyan.copy(alpha = 0.26f); borderColor = CadColors.Cyan; borderStroke = scratch.highlightStroke }
                kindColor != null -> { fillColor = kindColor.copy(alpha = if (settings.isLightBg) 0.22f else 0.28f); borderColor = kindColor.copy(alpha = 0.95f); borderStroke = scratch.kindStroke }
                settings.colorizePlots -> { val tint = CadCanvasSettings.plotTint(cp.plot.id); fillColor = tint.copy(alpha = if (settings.isLightBg) 0.16f else 0.22f); borderColor = tint.copy(alpha = if (settings.isLightBg) 0.88f else 0.85f); borderStroke = scratch.borderStroke }
                cp.plot.edited -> { fillColor = CadColors.Emerald.copy(alpha = 0.12f); borderColor = settings.lineColor; borderStroke = scratch.borderStroke }
                else -> { fillColor = null; borderColor = settings.lineColor; borderStroke = scratch.borderStroke }
            }
            if (fillColor != null) drawPath(polyPath, fillColor)
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ax = xy[2 * i]; val ay = xy[2 * i + 1]
                val bx = xy[2 * j]; val by = xy[2 * j + 1]
                if (CadVertexChainHelper.isEdgeHidden(Offset(ax, ay), Offset(bx, by), plotHidden, 2.5f)) continue
                drawLine(borderColor, Offset(vp.toScreenX(ax), vp.toScreenY(ay)), Offset(vp.toScreenX(bx), vp.toScreenY(by)), strokeWidth = borderStroke.width)
            }
        }

        val minDim = minOf((cp.maxX - cp.minX) * vp.effectiveScale, (cp.maxY - cp.minY) * vp.effectiveScale)
        if (minDim > 22f && (settings.showDags || settings.showArea)) {
            val cx = vp.toScreenX(cp.cx)
            val cy = vp.toScreenY(cp.cy)
            val baseDagSize = (minDim * 0.24f).coerceIn(13f, 40f)
            val dagTextSize = (baseDagSize * settings.dagFontScale).coerceIn(7f, 88f)
            val showDagNow = settings.showDags && cp.dagLabel.isNotEmpty()
            val showAreaNow = settings.showArea && minDim > 42f
            if (showDagNow) {
                dagPaint.textSize = dagTextSize
                nc.drawText(cp.dagLabel, cx, cy + if (showAreaNow) -dagTextSize * 0.15f else dagTextSize * 0.35f, dagPaint)
            }
            if (showAreaNow) {
                val areaSize = ((baseDagSize * 0.62f).coerceIn(11f, 24f) * settings.areaFontScale).coerceIn(6f, 60f)
                areaPaint.textSize = areaSize
                nc.drawText(cp.areaLabel, cx, cy + if (showDagNow) areaSize * 1.15f else areaSize * 0.35f, areaPaint)
            }
        }

        if (showSidesNow) {
            for (i in 0 until n) {
                val j = (i + 1) % n
                if (plotHidden.isNotEmpty() && CadVertexChainHelper.isEdgeHidden(Offset(xy[2 * i], xy[2 * i + 1]), Offset(xy[2 * j], xy[2 * j + 1]), plotHidden, 2.5f)) continue
                val sx0 = vp.toScreenX(xy[2 * i])
                val sy0 = vp.toScreenY(xy[2 * i + 1])
                val sx1 = vp.toScreenX(xy[2 * j])
                val sy1 = vp.toScreenY(xy[2 * j + 1])
                if (hypot(sx1 - sx0, sy1 - sy0) < 64f) continue
                if (!drawnSideKeys.add(cp.edgeKeys[i])) continue
                var deg = Math.toDegrees(atan2((sy1 - sy0).toDouble(), (sx1 - sx0).toDouble())).toFloat()
                if (deg > 90f || deg < -90f) deg += 180f
                val mx = (sx0 + sx1) * 0.5f
                val my = (sy0 + sy1) * 0.5f
                nc.save()
                nc.rotate(deg, mx, my)
                nc.drawText(cp.sideLabels[i], mx, my - 7f, sidePaint)
                nc.restore()
            }
        }
    }
}

private fun DrawScope.drawEditCornerHandles(
    vp: CadDrawViewport,
    scratch: CadDrawScratch,
    cachedPlots: List<CachedPlotGeom>,
    displayPlots: List<Plot>,
    wMin: Offset,
    wMax: Offset,
    selectedCorner: Pair<Int, Int>?,
    onlySelected: Boolean = false,
) {
    val selWorld = selectedCorner?.let { (pid, vi) ->
        displayPlots.firstOrNull { it.id == pid }?.let { pl ->
            if (vi in 0 until pl.n) Offset(pl.pts[2 * vi], pl.pts[2 * vi + 1]) else null
        }
    }
    if (onlySelected) {
        if (selWorld != null) {
            val sc = Offset(vp.toScreenX(selWorld.x), vp.toScreenY(selWorld.y))
            drawCircle(CadColors.MapRed, 15f, sc, style = Stroke(width = 3.2f))
            drawCircle(Color.White, 8.5f, sc)
            drawCircle(CadColors.MapRed, 6f, sc)
        }
        return
    }
    val seenCounts = scratch.seenCounts
    val handlePos = scratch.handlePos
    seenCounts.clear()
    handlePos.clear()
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
                color = if (isSel) CadColors.MapRed else CadColors.Emerald,
                radius = if (isSel) 15f else 11.5f,
                center = sc,
                style = Stroke(width = if (isSel) 3.2f else 2.4f),
            )
        }
        drawCircle(Color.White, if (isSel) 8.5f else 6f, sc)
        drawCircle(
            color = when {
                isSel -> CadColors.MapRed
                isShared -> CadColors.Emerald
                else -> CadColors.Navy
            },
            radius = if (isSel) 6f else 4f,
            center = sc,
        )
    }
}

private fun DrawScope.drawCornerLoupe(
    vp: CadDrawViewport,
    settings: CadCanvasSettings,
    scratch: CadDrawScratch,
    dPt: Offset,
    dragFinger: Offset,
    loupeBg: Pair<ImageBitmap, IntArray>?,
    scanImage: ImageBitmap?,
    drawLeft: Int,
    drawTop: Int,
    drawW: Int,
    drawH: Int,
    cachedPlots: List<CachedPlotGeom>,
) {
    val q = Offset(vp.toScreenX(dPt.x), vp.toScreenY(dPt.y))
    val r = 120f
    val center = if (dragFinger.x < size.width / 2f) Offset(size.width - r - 18f, r + 18f) else Offset(r + 18f, r + 18f)
    val clip = scratch.loupeClip
    clip.reset()
    clip.addOval(Rect(center, r))
    val polyPath = scratch.polyPath

    drawCircle(CadColors.Navy, r + 6f, center)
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
                val tint = if (settings.colorizePlots) CadCanvasSettings.plotTint(cp.plot.id) else CadColors.Navy
                drawPath(polyPath, tint, style = scratch.loupeStroke)
            }
        }
    }
    drawCircle(CadColors.Emerald, r, center, style = Stroke(4.5f))
    drawCircle(CadColors.PureWhite.copy(alpha = 0.7f), r - 7f, center, style = Stroke(1.4f))
    drawLine(CadColors.Emerald, center - Offset(26f, 0f), center + Offset(26f, 0f), 2.5f)
    drawLine(CadColors.Emerald, center - Offset(0f, 26f), center + Offset(0f, 26f), 2.5f)
    drawCircle(CadColors.MapRed, 4.5f, center)
}
