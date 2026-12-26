package com.mouza.vectorizer.ui

import android.graphics.Paint
import com.mouza.vectorizer.ui.theme.CadColors
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.core.PlotOps
import com.mouza.vectorizer.ocr.BanglaDigits
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** জুম/প্যান অবস্থা: স্ক্রিন = (ছবি − bounds.topLeft) × base × zoom + offset + pan */
internal class ViewXf(val bounds: FloatArray) {
    var size by mutableStateOf(Size.Zero)
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    val base get() = if (size.width == 0f) 1f else minOf(size.width / (bounds[2] - bounds[0]), size.height / (bounds[3] - bounds[1]))
    val s get() = base * zoom
    private val ox get() = if (size.width == 0f) 0f else (size.width - (bounds[2] - bounds[0]) * base) / 2
    private val oy get() = if (size.width == 0f) 0f else (size.height - (bounds[3] - bounds[1]) * base) / 2
    fun toScreen(x: Float, y: Float) = Offset((x - bounds[0]) * s + ox * zoom + pan.x, (y - bounds[1]) * s + oy * zoom + pan.y)
    fun toImage(o: Offset) = Offset((o.x - pan.x - ox * zoom) / s + bounds[0], (o.y - pan.y - oy * zoom) / s + bounds[1])
    /** স্ক্রিনের c বিন্দু স্থির রেখে জুম */
    fun zoomAt(c: Offset, factor: Float) {
        val img = toImage(c)
        zoom = (zoom * factor).coerceIn(1f, 80f)
        val after = toScreen(img.x, img.y)
        pan += c - after
    }
    fun reset() { zoom = 1f; pan = Offset.Zero }
}

/**
 * বহুভুজ আঁকা ও কোণা এডিট: পেছনে নকশার ছবি, পাশের প্লট (হালকা), বাহু (নীল), কর্ণ (ধূসর ড্যাশ),
 * কোণার নাম ও মাপ। কোণা টানার সময় ওপরের কোণে ৪ গুণ বড় করে দেখানো (ম্যাগনিফায়ার)।
 */
@Composable
internal fun PolygonCanvas(
    plot: Plot, m: PlotMeasure.Measurement, selV: Int, bounds: FloatArray,
    background: Pair<ImageBitmap, IntArray>?, neighbors: List<Plot>,
    isShared: (Int) -> Boolean, splitPts: List<PlotOps.EdgePoint>, onSplitTap: ((Float, Float, Float) -> Unit)?,
    onSelect: (Int) -> Unit, onDragStart: () -> Unit, onMove: (Int, Float, Float) -> Unit,
    onDragEnd: (Int, Float) -> Unit, onInsert: (Int, Float, Float, Float) -> Unit,
) {
    val xf = remember(plot.id) { ViewXf(bounds) }
    val latestPlot by rememberUpdatedState(plot)
    val cbSelect by rememberUpdatedState(onSelect)
    val cbStart by rememberUpdatedState(onDragStart)
    val cbMove by rememberUpdatedState(onMove)
    val cbEnd by rememberUpdatedState(onDragEnd)
    val cbInsert by rememberUpdatedState(onInsert)
    val cbSplit by rememberUpdatedState(onSplitTap)
    var dragIdx by remember { mutableIntStateOf(-1) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val vertexHitPx = with(density) { 28.dp.toPx() }
    val edgeHitPx = with(density) { 24.dp.toPx() }
    val snapScreenPx = with(density) { 20.dp.toPx() }
    /** স্ক্রিনের স্ন্যাপ দূরত্ব = কাজের পিক্সেলে কত */
    fun snapRadius() = (snapScreenPx / xf.s).coerceIn(1.5f, 12f)

    fun nearestVertex(pos: Offset): Int {
        var best = -1; var bd = vertexHitPx
        val p = latestPlot.pts
        for (k in 0 until latestPlot.n) {
            val q = xf.toScreen(p[2 * k], p[2 * k + 1]); val d = hypot(q.x - pos.x, q.y - pos.y)
            if (d < bd) { bd = d; best = k }
        }
        return best
    }

    Box(Modifier.fillMaxWidth().height(380.dp).padding(8.dp)) {
        Canvas(
            Modifier.fillMaxSize().background(Color(0xFFF7F7F2)).clipToBounds()
                .pointerInput(plot.id) {
                    detectTapGestures(
                        onTap = { pos ->
                            val sp = cbSplit
                            if (sp != null) { val img = xf.toImage(pos); sp(img.x, img.y, edgeHitPx / xf.s) } else cbSelect(nearestVertex(pos))
                        },
                        onDoubleTap = { pos -> xf.zoomAt(pos, 2f) },
                        onLongPress = { pos ->
                            if (nearestVertex(pos) >= 0) return@detectTapGestures
                            val img = xf.toImage(pos)
                            val (edge, d) = CornerEditor.nearestEdge(latestPlot.pts, img.x, img.y)
                            if (edge >= 0 && d * xf.s < edgeHitPx) {
                                val n = latestPlot.n; val j = (edge + 1) % n; val p = latestPlot.pts
                                val (_, t) = CornerEditor.segDist(img.x, img.y, p[2 * edge], p[2 * edge + 1], p[2 * j], p[2 * j + 1])
                                cbInsert(edge, p[2 * edge] + t * (p[2 * j] - p[2 * edge]), p[2 * edge + 1] + t * (p[2 * j + 1] - p[2 * edge + 1]), snapRadius())
                            }
                        },
                    )
                }
                .pointerInput(plot.id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val v = nearestVertex(down.position)
                        var moved = false; var multi = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                if (dragIdx >= 0) { cbEnd(dragIdx, snapRadius()); dragIdx = -1 }
                                multi = true
                                val z = ev.calculateZoom(); val c = ev.calculateCentroid()
                                if (c != Offset.Unspecified) xf.zoomAt(c, z)
                                xf.pan += ev.calculatePan()
                                ev.changes.forEach { it.consume() }
                            } else if (!multi) {
                                val ch = pressed[0]
                                if (!moved && (ch.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                    moved = true
                                    if (v >= 0) { cbSelect(v); cbStart(); dragIdx = v }
                                }
                                if (moved) {
                                    val d = ch.position - ch.previousPosition
                                    if (v >= 0) { finger = ch.position; cbMove(v, d.x / xf.s, d.y / xf.s) } else xf.pan += d
                                    ch.consume()
                                }
                            }
                        }
                        if (dragIdx >= 0) { cbEnd(dragIdx, snapRadius()); dragIdx = -1 }
                    }
                }
        ) {
            xf.size = this.size
            drawScene(xf, plot, m, selV, background, neighbors, isShared, labels = true)

            // সক্রিয়/টানা কোণায় লাইভ কোণের আর্চ ও ডিগ্রি (যেমন: ৯৭°)
            val activeV = if (dragIdx in 0 until plot.n) dragIdx else if (selV in 0 until plot.n) selV else -1
            if (activeV >= 0 && plot.n >= 3) {
                drawVertexAngle(xf, plot.pts, activeV, highlight = dragIdx >= 0)
            }

            // ভাগের বিন্দু ও রেখা
            if (splitPts.isNotEmpty()) {
                val red = Color(0xFFFF5252)
                val ss = splitPts.map { xf.toScreen(it.x, it.y) }
                if (ss.size == 2) drawLine(red, ss[0], ss[1], 5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f)))
                ss.forEach { drawCircle(Color.White, 15f, it); drawCircle(red, 11f, it) }
            }

            // ম্যাগনিফায়ার লেন্স (Area Expert স্টাইল): ৪ গুণ জুম + সবুজ ক্রসহেয়ার + স্ন্যাপ ব্যাজ
            if (dragIdx in 0 until plot.n) {
                val q = xf.toScreen(plot.pts[2 * dragIdx], plot.pts[2 * dragIdx + 1])
                val r = 132f
                val center = if (finger.x < size.width / 2) Offset(size.width - r - 18f, r + 18f) else Offset(r + 18f, r + 18f)
                val clip = Path().apply { addOval(Rect(center, r)) }
                drawCircle(Color(0xFF0E1219), r + 6f, center)
                clipPath(clip) {
                    withTransform({ translate(center.x - q.x, center.y - q.y); scale(4f, 4f, pivot = q) }) {
                        drawScene(xf, plot, m, dragIdx, background, neighbors, isShared, labels = false, thin = 4f, boostInk = true)
                    }
                }
                // ডাবল ক্রসহেয়ার ও গ্রিন রিং
                drawCircle(Color(0xFF22C55E), r, center, style = Stroke(5f))
                drawCircle(Color(0xAAFFC82C), r - 8f, center, style = Stroke(1.5f))
                drawLine(Color(0xFF22C55E), center - Offset(28f, 0f), center + Offset(28f, 0f), 3f)
                drawLine(Color(0xFF22C55E), center - Offset(0f, 28f), center + Offset(0f, 28f), 3f)
                drawCircle(Color(0xFFFFC82C), 5f, center)

                // লেন্সের নিচে লাইভ কোণ/স্ন্যাপ পিল
                val degVal = interiorAngleDeg(plot.pts, dragIdx)
                val badgeText = "${BanglaDigits.toBn(degVal.toInt().toString())}°"
                val pillW = 112f
                val pillH = 38f
                val pillTop = center.y + r - 14f
                drawRoundRect(
                    color = Color(0xEE141923),
                    topLeft = Offset(center.x - pillW / 2f, pillTop),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(19f, 19f),
                )
                drawRoundRect(
                    color = Color(0xFFFFC82C),
                    topLeft = Offset(center.x - pillW / 2f, pillTop),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(19f, 19f),
                    style = Stroke(2f),
                )
                drawContext.canvas.nativeCanvas.drawText(
                    badgeText,
                    center.x,
                    pillTop + 27f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.rgb(255, 200, 44)
                        textSize = 26f
                        textAlign = Paint.Align.CENTER
                        isFakeBoldText = true
                    },
                )
            }
        }
        // ডান পাশে ভাসমান কমপ্যাক্ট ভার্টিক্যাল টুল প্যানেল
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 3.dp,
            color = CadColors.PureWhite.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, CadColors.Border),
        ) {
            Column(
                modifier = Modifier.padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconButton(onClick = { xf.zoomAt(Offset(xf.size.width / 2, xf.size.height / 2), 1.6f) }) {
                    Text("+", color = CadColors.Navy, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = CadColors.Border, modifier = Modifier.width(28.dp))
                IconButton(onClick = { xf.zoomAt(Offset(xf.size.width / 2, xf.size.height / 2), 1 / 1.6f) }) {
                    Text("−", color = CadColors.TextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = CadColors.Border, modifier = Modifier.width(28.dp))
                IconButton(onClick = { xf.reset() }) {
                    Text("□", color = CadColors.TextSecondary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun interiorAngleDeg(pts: FloatArray, i: Int): Float {
    val n = pts.size / 2
    val prev = (i - 1 + n) % n
    val next = (i + 1) % n
    val ax = pts[2 * prev] - pts[2 * i]
    val ay = pts[2 * prev + 1] - pts[2 * i + 1]
    val bx = pts[2 * next] - pts[2 * i]
    val by = pts[2 * next + 1] - pts[2 * i + 1]
    val la = hypot(ax, ay)
    val lb = hypot(bx, by)
    if (la < 1e-3f || lb < 1e-3f) return 0f
    val c = ((ax * bx + ay * by) / (la * lb)).coerceIn(-1f, 1f)
    return Math.toDegrees(acos(c.toDouble())).toFloat()
}

private fun DrawScope.drawVertexAngle(
    xf: ViewXf,
    pts: FloatArray,
    i: Int,
    highlight: Boolean,
) {
    val n = pts.size / 2
    val prev = (i - 1 + n) % n
    val next = (i + 1) % n
    val c = xf.toScreen(pts[2 * i], pts[2 * i + 1])
    val p1 = xf.toScreen(pts[2 * prev], pts[2 * prev + 1])
    val p2 = xf.toScreen(pts[2 * next], pts[2 * next + 1])
    val a1 = Math.toDegrees(atan2((p1.y - c.y).toDouble(), (p1.x - c.x).toDouble())).toFloat()
    val a2 = Math.toDegrees(atan2((p2.y - c.y).toDouble(), (p2.x - c.x).toDouble())).toFloat()
    var sweep = a2 - a1
    while (sweep <= -180f) sweep += 360f
    while (sweep > 180f) sweep -= 360f
    val deg = abs(sweep)
    val arcR = if (highlight) 58f else 44f
    val arcColor = if (highlight) Color(0xFFFFC82C) else Color(0xCC38BDF8)

    drawArc(
        color = arcColor,
        startAngle = a1,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(c.x - arcR, c.y - arcR),
        size = Size(arcR * 2f, arcR * 2f),
        style = Stroke(width = if (highlight) 4f else 2.5f),
    )

    val midRad = Math.toRadians((a1 + sweep / 2f).toDouble())
    val tx = c.x + (cos(midRad) * (arcR + 28f)).toFloat()
    val ty = c.y + (sin(midRad) * (arcR + 28f)).toFloat()
    val label = "${BanglaDigits.toBn(deg.toInt().toString())}°"
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(255, 229, 143)
        textSize = if (highlight) 32f else 26f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(220, 15, 20, 30)
    }
    val tw = paint.measureText(label)
    drawContext.canvas.nativeCanvas.drawRoundRect(
        tx - tw / 2f - 10f,
        ty - 24f,
        tx + tw / 2f + 10f,
        ty + 10f,
        10f,
        10f,
        bgPaint,
    )
    drawContext.canvas.nativeCanvas.drawText(label, tx, ty, paint)
}

private fun DrawScope.drawScene(
    xf: ViewXf, plot: Plot, m: PlotMeasure.Measurement, sel: Int,
    background: Pair<ImageBitmap, IntArray>?, neighbors: List<Plot>,
    isShared: (Int) -> Boolean, labels: Boolean, thin: Float = 1f, boostInk: Boolean = false,
) {
    val hasBg = background != null
    val sideColor = if (hasBg) Color(0xFFFF5252) else Color(0xFFFFC82C)
    val diagColor = Color(0xFF94A3B8)
    val selColor = Color(0xFF38BDF8)
    val p = plot.pts; val n = plot.n
    fun sc(i: Int) = xf.toScreen(p[2 * i], p[2 * i + 1])

    if (!hasBg) {
        drawRect(Color(0xFF0E1219))
    }

    background?.let { (img, r) ->
        val a = xf.toScreen(r[0].toFloat(), r[1].toFloat()); val b = xf.toScreen(r[2].toFloat(), r[3].toFloat())
        drawImage(
            img,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset(a.x.toInt(), a.y.toInt()),
            dstSize = IntSize((b.x - a.x).toInt().coerceAtLeast(1), (b.y - a.y).toInt().coerceAtLeast(1)),
            alpha = if (boostInk) 1f else 0.90f,
            colorFilter = if (boostInk) CadCanvasSettings.LOUPE_INK_BOOST else null,
        )
    }
    // পাশের প্লট
    for (nb in neighbors) {
        val path = Path()
        for (k in 0 until nb.n) { val q = xf.toScreen(nb.pts[2 * k], nb.pts[2 * k + 1]); if (k == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
        path.close()
        drawPath(path, Color(0xBB22C55E), style = Stroke(2.2f / thin))
    }
    if (labels) m.diags.forEach { d ->
        drawLine(diagColor, sc(d.a), sc(d.b), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
    }
    val path = Path()
    for (k in 0 until n) { val q = sc(k); if (k == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
    path.close()
    drawPath(path, sideColor.copy(alpha = 0.08f))
    drawPath(path, sideColor, style = Stroke(4f / thin))
    if (sel in 0 until n) drawLine(selColor, sc(sel), sc((sel + 1) % n), 7f / thin)

    if (labels) {
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 28f
            textAlign = Paint.Align.CENTER
            color = if (hasBg) android.graphics.Color.rgb(17, 24, 39) else android.graphics.Color.rgb(255, 229, 143)
            isFakeBoldText = true
        }
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (hasBg) android.graphics.Color.argb(200, 255, 255, 255) else android.graphics.Color.argb(200, 15, 20, 30)
        }
        val dp = Paint(tp).apply { textSize = 23f; color = android.graphics.Color.rgb(148, 163, 184) }
        val vp = Paint(tp).apply {
            textSize = 32f
            isFakeBoldText = true
            color = if (hasBg) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        val nc = drawContext.canvas.nativeCanvas
        fun along(a: Offset, b: Offset, t: String, paint: Paint) {
            var ang = Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())).toFloat()
            if (ang > 90) ang -= 180f; if (ang < -90) ang += 180f
            nc.save()
            nc.translate((a.x + b.x) / 2, (a.y + b.y) / 2)
            nc.rotate(ang)
            val tw = paint.measureText(t)
            nc.drawRoundRect(-tw / 2 - 6f, -32f, tw / 2 + 6f, -2f, 6f, 6f, pillBg)
            nc.drawText(t, 0f, -9f, paint)
            nc.restore()
        }
        m.diags.forEachIndexed { k, d -> along(sc(d.a), sc(d.b), formatPlotNum(m.diagsFt[k], 1), dp) }
        for (k in 0 until n) along(sc(k), sc((k + 1) % n), formatPlotNum(m.sidesFt[k], 1) + "'", tp)
        val (cx, cy) = PlotMeasure.centroid(p)
        val c = xf.toScreen(cx, cy)
        for (k in 0 until n) {
            val q = sc(k); val dx = q.x - c.x; val dy = q.y - c.y; val l = hypot(dx, dy).coerceAtLeast(1f)
            nc.drawText(PlotMeasure.vertexName(k), q.x + dx / l * 32f, q.y + dy / l * 32f + 12f, vp)
        }
        val areaLabel = "${formatPlotNum(m.decimal, 2)} শতাংশ"
        val ap = Paint(vp).apply { color = android.graphics.Color.rgb(34, 197, 94); textSize = 30f }
        val aw = ap.measureText(areaLabel)
        nc.drawRoundRect(c.x - aw / 2 - 12f, c.y - 24f, c.x + aw / 2 + 12f, c.y + 18f, 10f, 10f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(220, 15, 20, 30) })
        nc.drawText(areaLabel, c.x, c.y + 8f, ap)
    }
    for (k in 0 until n) {
        val q = sc(k)
        if (isShared(k)) drawCircle(Color(0xFF22C55E), (if (k == sel) 22f else 17f) / thin, q, style = Stroke(3.5f / thin))
        drawCircle(Color.White, (if (k == sel) 15f else 11f) / thin, q)
        drawCircle(if (k == sel) selColor else sideColor, (if (k == sel) 11.5f else 8.5f) / thin, q)
    }
}

private fun formatPlotNum(v: Double, d: Int): String =
    BanglaDigits.toBn(String.format(java.util.Locale.US, "%.${d}f", v))
