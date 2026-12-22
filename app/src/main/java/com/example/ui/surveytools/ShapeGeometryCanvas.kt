package com.example.ui.surveytools

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy

@Composable
internal fun ShapePreviewCard(
    pointsNorm: List<Pair<Float, Float>>,
    edgeLabels: List<String>,
    diagA: Pair<Int, Int>? = null,
    diagALabel: String? = null,
    diagB: Pair<Int, Int>? = null,
    diagBLabel: String? = null,
    cornerLabels: List<String> = listOf("ক", "খ", "গ", "ঘ"),
    accentColor: Color = MapGreen,
) {
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = android.graphics.Color.parseColor("#0A2447")
        }
    }
    val haloPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE
            color = android.graphics.Color.WHITE
            strokeWidth = 6f
        }
    }

    Surface(
        color = PureWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, SubtleBorder),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(172.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle drafting grid
            val step = 22.dp.toPx()
            val gridCol = Color(0xFFE8EEF5)
            var gx = step
            while (gx < size.width) { drawLine(gridCol, Offset(gx, 0f), Offset(gx, size.height), 1f); gx += step }
            var gy = step
            while (gy < size.height) { drawLine(gridCol, Offset(0f, gy), Offset(size.width, gy), 1f); gy += step }

            if (pointsNorm.size < 3) return@Canvas
            val pad = 34.dp.toPx()
            val minX = pointsNorm.minOf { it.first }; val maxX = pointsNorm.maxOf { it.first }
            val minY = pointsNorm.minOf { it.second }; val maxY = pointsNorm.maxOf { it.second }
            val spanX = (maxX - minX).coerceAtLeast(0.01f)
            val spanY = (maxY - minY).coerceAtLeast(0.01f)
            val fit = minOf((size.width - pad * 2f) / spanX, (size.height - pad * 2f) / spanY)
            val ox = size.width * 0.5f - (minX + maxX) * 0.5f * fit
            val oy = size.height * 0.5f - (minY + maxY) * 0.5f * fit
            val pts = pointsNorm.map { Offset(ox + it.first * fit, oy + it.second * fit) }

            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                close()
            }
            drawPath(path, accentColor.copy(alpha = 0.16f))
            drawPath(path, accentColor, style = Stroke(2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            val txtSize = 11.5.dp.toPx()
            labelPaint.textSize = txtSize
            haloPaint.textSize = txtSize

            fun drawDiag(pair: Pair<Int, Int>?, lbl: String?, col: Color, intCol: Int) {
                if (pair == null || pair.first !in pts.indices || pair.second !in pts.indices) return
                val a = pts[pair.first]; val b = pts[pair.second]
                drawLine(col, a, b, strokeWidth = 2.dp.toPx(), pathEffect = dash)
                if (!lbl.isNullOrBlank()) {
                    val mx = (a.x + b.x) * 0.5f; val my = (a.y + b.y) * 0.5f - 4.dp.toPx()
                    labelPaint.color = intCol
                    drawContext.canvas.nativeCanvas.drawText(lbl, mx, my, haloPaint)
                    drawContext.canvas.nativeCanvas.drawText(lbl, mx, my, labelPaint)
                }
            }
            drawDiag(diagA, diagALabel, MapBlue, android.graphics.Color.parseColor("#0077E6"))
            drawDiag(diagB, diagBLabel, Color(0xFFD97706), android.graphics.Color.parseColor("#B45309"))

            labelPaint.color = android.graphics.Color.parseColor("#0A2447")
            pts.forEachIndexed { idx, a ->
                val b = pts[(idx + 1) % pts.size]
                if (idx < edgeLabels.size && edgeLabels[idx].isNotBlank()) {
                    val mx = (a.x + b.x) * 0.5f
                    val my = (a.y + b.y) * 0.5f + if (idx == 0) -7.dp.toPx() else if (idx == 2 && pts.size == 4) 13.dp.toPx() else 0f
                    drawContext.canvas.nativeCanvas.drawText(edgeLabels[idx], mx, my, haloPaint)
                    drawContext.canvas.nativeCanvas.drawText(edgeLabels[idx], mx, my, labelPaint)
                }
            }

            pts.forEachIndexed { idx, p ->
                drawCircle(SurveyNavy, radius = 5.5.dp.toPx(), center = p)
                drawCircle(PureWhite, radius = 3.dp.toPx(), center = p)
                if (idx in cornerLabels.indices) {
                    val offsetY = if (p.y < size.height * 0.5f) -10.dp.toPx() else 16.dp.toPx()
                    labelPaint.color = android.graphics.Color.parseColor("#0A2447")
                    drawContext.canvas.nativeCanvas.drawText(cornerLabels[idx], p.x, p.y + offsetY, haloPaint)
                    drawContext.canvas.nativeCanvas.drawText(cornerLabels[idx], p.x, p.y + offsetY, labelPaint)
                }
            }
        }
    }
}
