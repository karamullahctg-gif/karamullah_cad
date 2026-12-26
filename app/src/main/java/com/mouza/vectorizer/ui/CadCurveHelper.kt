package com.mouza.vectorizer.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mouza.vectorizer.ui.theme.CadColors

/**
 * ৩-বিন্দুর (শুরু → বাঁকের বিন্দু → শেষ) Quadratic Bézier বক্র রেখা স্যাম্পলিং ও প্রিভিউ হেল্পার।
 * পুকুর পাড়, রাস্তা বা বাঁকানো আইলের ওপর নিখুঁত কার্ভ তৈরি করে Polyline হিসেবে সেভ করে
 * (যা DXF / SVG / PDF সব ফরম্যাটেই সঠিকভাবে এক্সপোর্ট হয়)।
 */
internal object CadCurveHelper {
    private val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
    private val guideStroke = Stroke(width = 2.2f, cap = StrokeCap.Round, pathEffect = dashEffect)
    private val previewStroke = Stroke(width = 3.2f, cap = StrokeCap.Round)

    fun sampleQuadraticBezier(
        p0: Offset,
        ctrl: Offset,
        p2: Offset,
        segments: Int = 24,
    ): FloatArray {
        val segs = segments.coerceIn(8, 48)
        val out = FloatArray((segs + 1) * 2)
        for (i in 0..segs) {
            val t = i.toFloat() / segs
            val mt = 1f - t
            val x = mt * mt * p0.x + 2f * mt * t * ctrl.x + t * t * p2.x
            val y = mt * mt * p0.y + 2f * mt * t * ctrl.y + t * t * p2.y
            out[2 * i] = x
            out[2 * i + 1] = y
        }
        return out
    }

    /** বক্র রেখা আঁকার সময় শুরু বিন্দু (A) ও মাঝের বাঁক বিন্দু (B) চিহ্নিত করা। */
    fun drawCurveMarkers(
        scope: DrawScope,
        vp: CadDrawViewport,
        startPt: Offset?,
        ctrlPt: Offset?,
        scratchPath: Path,
    ) {
        if (startPt == null) return
        val sA = Offset(vp.toScreenX(startPt.x), vp.toScreenY(startPt.y))
        with(scope) {
            if (ctrlPt != null) {
                val sB = Offset(vp.toScreenX(ctrlPt.x), vp.toScreenY(ctrlPt.y))
                scratchPath.reset()
                scratchPath.moveTo(sA.x, sA.y)
                scratchPath.lineTo(sB.x, sB.y)
                drawPath(scratchPath, CadColors.Emerald, style = guideStroke)

                drawCircle(CadColors.Emerald.copy(alpha = 0.22f), radius = 20f, center = sB)
                drawCircle(CadColors.Emerald, radius = 10f, center = sB, style = Stroke(width = 2.8f))
                drawCircle(CadColors.PureWhite, radius = 4.5f, center = sB)
            }
            drawCircle(CadColors.Cyan.copy(alpha = 0.22f), radius = 22f, center = sA)
            drawCircle(CadColors.Cyan, radius = 12f, center = sA, style = previewStroke)
            drawLine(CadColors.Cyan, sA - Offset(24f, 0f), sA + Offset(24f, 0f), strokeWidth = 2f)
            drawLine(CadColors.Cyan, sA - Offset(0f, 24f), sA + Offset(0f, 24f), strokeWidth = 2f)
            drawCircle(CadColors.MapRed, radius = 5f, center = sA)
        }
    }
}
