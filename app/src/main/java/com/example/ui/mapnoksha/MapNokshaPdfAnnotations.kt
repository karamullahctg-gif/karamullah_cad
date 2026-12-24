package com.example.ui.mapnoksha

import com.example.ui.common.GeoAreaCalculator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.example.model.toBengaliDigits
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

internal data class MercatorBounds(
    val westX: Double,
    val eastX: Double,
    val northY: Double,
    val southY: Double,
) {
    val width: Double get() = (eastX - westX).coerceAtLeast(1e-9)
    val height: Double get() = (southY - northY).coerceAtLeast(1e-9)
}

/**
 * Vector annotation, Bengali footer, scale bar, and Web Mercator projection helpers
 * for [MapNokshaPdfExporter].
 */
internal object MapNokshaPdfAnnotations {

    fun lonToMercatorX(lon: Double): Double = (lon + 180.0) / 360.0

    fun latToMercatorY(lat: Double): Double {
        val clamped = lat.coerceIn(-85.05112878, 85.05112878)
        val rad = Math.toRadians(clamped)
        return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) * 0.5
    }

    fun mercatorXToLon(x: Double): Double = x * 360.0 - 180.0
    fun mercatorYToLat(y: Double): Double = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * y))))

    fun mercatorXToPx(mx: Double, b: MercatorBounds, w: Int): Float =
        (((mx - b.westX) / b.width) * w).toFloat()

    fun mercatorYToPx(my: Double, b: MercatorBounds, h: Int): Float =
        (((my - b.northY) / b.height) * h).toFloat()

    fun drawVectorAnnotations(
        canvas: Canvas,
        state: MapNokshaUiState,
        bounds: MercatorBounds,
        mapW: Int,
        mapH: Int,
    ) {
        val unitScale = (min(mapW, mapH) / 1080f).coerceIn(0.8f, 6.0f)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 26f * unitScale
        }
        val haloPaint = Paint(textPaint).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 6f * unitScale
            strokeJoin = Paint.Join.ROUND
        }

        // Measured plots (vector polygons + Bengali area labels)
        state.plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            val path = Path()
            var sumX = 0f
            var sumY = 0f
            plot.points.forEachIndexed { idx, gp ->
                val px = mercatorXToPx(lonToMercatorX(gp.longitude), bounds, mapW)
                val py = mercatorYToPx(latToMercatorY(gp.latitude), bounds, mapH)
                if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                sumX += px; sumY += py
            }
            path.close()
            fillPaint.color = Color.argb(65, Color.red(plot.colorArgb), Color.green(plot.colorArgb), Color.blue(plot.colorArgb))
            strokePaint.color = plot.colorArgb
            strokePaint.strokeWidth = 4.5f * unitScale
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)

            val cx = sumX / plot.points.size
            val cy = sumY / plot.points.size
            val areaSqM = GeoAreaCalculator.polygonAreaSqMeters(plot.points)
            val areaLabel = state.areaUnit.format(areaSqM)
            textPaint.color = Color.parseColor("#0A2447")
            canvas.drawText(plot.label, cx, cy - 8f * unitScale, haloPaint)
            canvas.drawText(plot.label, cx, cy - 8f * unitScale, textPaint)
            val smallSize = 20f * unitScale
            haloPaint.textSize = smallSize; textPaint.textSize = smallSize
            canvas.drawText(areaLabel, cx, cy + 20f * unitScale, haloPaint)
            canvas.drawText(areaLabel, cx, cy + 20f * unitScale, textPaint)
            haloPaint.textSize = 26f * unitScale; textPaint.textSize = 26f * unitScale
        }

        // Tape distance polyline
        if (state.tapePoints.size >= 2) {
            val tapePath = Path()
            state.tapePoints.forEachIndexed { idx, gp ->
                val px = mercatorXToPx(lonToMercatorX(gp.longitude), bounds, mapW)
                val py = mercatorYToPx(latToMercatorY(gp.latitude), bounds, mapH)
                if (idx == 0) tapePath.moveTo(px, py) else tapePath.lineTo(px, py)
            }
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = 8f * unitScale
            canvas.drawPath(tapePath, strokePaint)
            strokePaint.color = Color.parseColor("#FF9800")
            strokePaint.strokeWidth = 4.5f * unitScale
            canvas.drawPath(tapePath, strokePaint)
            val mid = state.tapePoints[state.tapePoints.size / 2]
            val mx = mercatorXToPx(lonToMercatorX(mid.longitude), bounds, mapW)
            val my = mercatorYToPx(latToMercatorY(mid.latitude), bounds, mapH)
            val lenLabel = state.distanceUnit.format(GeoAreaCalculator.polylineLengthMeters(state.tapePoints))
            textPaint.color = Color.parseColor("#B45309")
            canvas.drawText(lenLabel, mx, my - 12f * unitScale, haloPaint)
            canvas.drawText(lenLabel, mx, my - 12f * unitScale, textPaint)
        }

        // Subtle control pins for active sheet
        state.effectiveMapPoints.forEachIndexed { idx, gp ->
            val px = mercatorXToPx(lonToMercatorX(gp.longitude), bounds, mapW)
            val py = mercatorYToPx(latToMercatorY(gp.latitude), bounds, mapH)
            fillPaint.color = Color.parseColor("#0A2447")
            canvas.drawCircle(px, py, 13f * unitScale, fillPaint)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = 3f * unitScale
            canvas.drawCircle(px, py, 13f * unitScale, strokePaint)
            val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 16f * unitScale
            }
            canvas.drawText(toBengaliDigits(idx + 1), px, py + 5.5f * unitScale, pinPaint)
        }
    }

    fun drawFooterBar(
        canvas: Canvas,
        mapW: Int,
        mapH: Int,
        footerH: Int,
        title: String,
        layerCount: Int,
        mapLayerType: NokshaMapLayerType,
        centerLat: Double,
        centerLon: Double,
        mapSpanMetersW: Double,
        offlineNote: Boolean,
        effectiveDpi: Int = 0,
    ) {
        val bgPaint = Paint().apply { color = Color.parseColor("#0A2447") }
        canvas.drawRect(0f, mapH.toFloat(), mapW.toFloat(), (mapH + footerH).toFloat(), bgPaint)

        val padX = mapW * 0.03f
        val titleSize = (footerH * 0.27f).coerceIn(24f, 110f)
        val subSize = (footerH * 0.17f).coerceIn(15f, 70f)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = titleSize
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = subSize
        }
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date())
        val coordStr = String.format(Locale.US, "%.5f, %.5f", centerLat, centerLon)
        val layerLabel = if (layerCount > 0) "লেয়ার: ${toBengaliDigits(layerCount)}টি" else "ম্যাপ ভিউ"
        val mapLabel = if (offlineNote) "অফলাইন ম্যাপ ব্যাকগ্রাউন্ড" else mapLayerType.labelBn
        val dpiTag = if (effectiveDpi > 0) "  •  ${toBengaliDigits(effectiveDpi)} DPI HD" else ""

        canvas.drawText(title.take(44), padX, mapH + footerH * 0.42f, titlePaint)
        canvas.drawText(
            "$layerLabel  •  $mapLabel$dpiTag  •  কেন্দ্র: $coordStr  •  $dateStr",
            padX,
            mapH + footerH * 0.74f,
            subPaint,
        )

        // Graphic scale bar on the right side of the footer
        val niceMeters = pickNiceScaleMeters(mapSpanMetersW * 0.18)
        val barPx = ((niceMeters / mapSpanMetersW.coerceAtLeast(1.0)) * mapW).toFloat().coerceIn(mapW * 0.07f, mapW * 0.22f)
        val barRight = mapW - padX
        val barLeft = barRight - barPx
        val barY = mapH + footerH * 0.58f
        val tickHalf = (footerH * 0.08f).coerceIn(8f, 30f)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = (footerH * 0.028f).coerceIn(3f, 12f)
        }
        canvas.drawLine(barLeft, barY, barRight, barY, barPaint)
        canvas.drawLine(barLeft, barY - tickHalf, barLeft, barY + tickHalf, barPaint)
        canvas.drawLine(barRight, barY - tickHalf, barRight, barY + tickHalf, barPaint)
        val scaleText = if (niceMeters >= 1000.0) {
            "${toBengaliDigits(String.format(Locale.US, "%.1f", niceMeters / 1000.0))} কিমি"
        } else {
            "${toBengaliDigits(niceMeters.roundToInt())} মিটার"
        }
        val scaleLabelPaint = Paint(subPaint).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(scaleText, (barLeft + barRight) * 0.5f, barY - tickHalf * 1.45f, scaleLabelPaint)
    }

    private fun pickNiceScaleMeters(rawMeters: Double): Double {
        val candidates = doubleArrayOf(5.0, 10.0, 20.0, 25.0, 50.0, 100.0, 200.0, 250.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0)
        return candidates.minByOrNull { abs(it - rawMeters) } ?: 100.0
    }
}
