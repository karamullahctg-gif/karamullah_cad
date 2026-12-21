package com.example.processing

import com.example.model.PointFData
import com.example.model.toBengaliDigits
import kotlin.math.abs
import kotlin.math.hypot

enum class MeasureMode(val labelBn: String) {
    DISTANCE("দূরত্ব"),
    AREA("ক্ষেত্রফল"),
}

data class MeasureSegment(
    val from: PointFData,
    val to: PointFData,
    val lengthPx: Float,
    val lengthFeet: Float?,
)

data class MeasurementResult(
    val mode: MeasureMode,
    val vertices: List<PointFData>,
    val segments: List<MeasureSegment>,
    val feetPerBasePx: Float?,
    val totalLengthPx: Float,
    val totalLengthFeet: Float?,
    val totalLengthLinks: Float?,
    val totalLengthMeters: Float?,
    val totalLengthHat: Float?,
    val areaSqPx: Float,
    val areaSqFeet: Float?,
    val areaSqMeters: Float?,
    val areaDecimals: Float?, // শতক / ডিসিমাল (435.6 sq ft)
    val areaKatha: Float?,    // কাঠা (720 sq ft — BD standard)
    val areaBigha: Float?,    // বিঘা (14400 sq ft — 20 katha / 33 decimal)
) {
    val hasRealScale: Boolean get() = feetPerBasePx != null && feetPerBasePx > 0f
}

/**
 * Exact Mouza land survey measurement engine converting base pixel coordinates into
 * real-world feet, Gunter's links, meters, hat (cubits), sq ft, decimals (শতক), katha, and bigha.
 */
object SurveyMeasurementCalculator {

    private const val FEET_PER_METER = 3.2808399f
    private const val FEET_PER_LINK = 0.66f      // 1 Gunter's chain = 66 ft = 100 links
    private const val FEET_PER_HAT = 1.5f        // 18 inches = 1.5 ft
    private const val SQ_FT_PER_DECIMAL = 435.6f // 100 decimals = 1 acre = 43560 sq ft
    private const val SQ_FT_PER_KATHA = 720.0f   // Standard Bangladesh Katha
    private const val SQ_FT_PER_BIGHA = 14400.0f // 20 Katha = 1 Bigha (≈ 33.06 decimal)
    private const val SQ_FT_TO_SQ_M = 0.09290304f

    fun computeFeetPerBasePx(
        scaleInchesPerMile: Float?,
        pdfPageWidthPt: Float,
        baseWidthPx: Int,
        manualFeetPerBasePx: Float? = null,
    ): Float? {
        if (manualFeetPerBasePx != null && manualFeetPerBasePx > 0f) {
            return manualFeetPerBasePx
        }
        if (scaleInchesPerMile == null || scaleInchesPerMile <= 0f) return null
        if (pdfPageWidthPt <= 0f || baseWidthPx <= 0) return null
        val inchesPerPx = (pdfPageWidthPt / 72f) / baseWidthPx.toFloat()
        val feetPerInch = 5280f / scaleInchesPerMile
        return inchesPerPx * feetPerInch
    }

    fun calculate(
        vertices: List<PointFData>,
        mode: MeasureMode,
        feetPerBasePx: Float?,
    ): MeasurementResult {
        val segments = mutableListOf<MeasureSegment>()
        var totalPx = 0f

        if (vertices.size >= 2) {
            for (i in 0 until vertices.size - 1) {
                val a = vertices[i]
                val b = vertices[i + 1]
                val lenPx = hypot(b.x - a.x, b.y - a.y)
                totalPx += lenPx
                segments.add(
                    MeasureSegment(
                        from = a,
                        to = b,
                        lengthPx = lenPx,
                        lengthFeet = feetPerBasePx?.let { lenPx * it },
                    )
                )
            }
            if (mode == MeasureMode.AREA && vertices.size >= 3) {
                val last = vertices.last()
                val first = vertices.first()
                val closingPx = hypot(first.x - last.x, first.y - last.y)
                totalPx += closingPx
                segments.add(
                    MeasureSegment(
                        from = last,
                        to = first,
                        lengthPx = closingPx,
                        lengthFeet = feetPerBasePx?.let { closingPx * it },
                    )
                )
            }
        }

        // Shoelace formula for polygon area
        val areaSqPx = if (mode == MeasureMode.AREA && vertices.size >= 3) {
            var sum = 0.0
            for (i in vertices.indices) {
                val a = vertices[i]
                val b = vertices[(i + 1) % vertices.size]
                sum += a.x.toDouble() * b.y.toDouble() - b.x.toDouble() * a.y.toDouble()
            }
            abs(sum * 0.5).toFloat()
        } else 0f

        val totalFeet = feetPerBasePx?.let { totalPx * it }
        val totalLinks = totalFeet?.let { it / FEET_PER_LINK }
        val totalMeters = totalFeet?.let { it / FEET_PER_METER }
        val totalHat = totalFeet?.let { it / FEET_PER_HAT }

        val areaSqFeet = feetPerBasePx?.let { areaSqPx * it * it }
        val areaSqMeters = areaSqFeet?.let { it * SQ_FT_TO_SQ_M }
        val areaDecimals = areaSqFeet?.let { it / SQ_FT_PER_DECIMAL }
        val areaKatha = areaSqFeet?.let { it / SQ_FT_PER_KATHA }
        val areaBigha = areaSqFeet?.let { it / SQ_FT_PER_BIGHA }

        return MeasurementResult(
            mode = mode,
            vertices = vertices,
            segments = segments,
            feetPerBasePx = feetPerBasePx,
            totalLengthPx = totalPx,
            totalLengthFeet = totalFeet,
            totalLengthLinks = totalLinks,
            totalLengthMeters = totalMeters,
            totalLengthHat = totalHat,
            areaSqPx = areaSqPx,
            areaSqFeet = areaSqFeet,
            areaSqMeters = areaSqMeters,
            areaDecimals = areaDecimals,
            areaKatha = areaKatha,
            areaBigha = areaBigha,
        )
    }

    fun formatEdgeLabel(lengthPx: Float, feetPerBasePx: Float?): String {
        return if (feetPerBasePx != null && feetPerBasePx > 0f) {
            val ft = lengthPx * feetPerBasePx
            "${toBengaliDigits("%.1f".format(ft))} ফু."
        } else {
            "${toBengaliDigits("%.0f".format(lengthPx))} px"
        }
    }

    fun formatAreaLabel(result: MeasurementResult): String {
        val dec = result.areaDecimals
        return if (dec != null) {
            "${toBengaliDigits("%.2f".format(dec))} শতক"
        } else {
            "${toBengaliDigits("%.0f".format(result.areaSqPx))} px²"
        }
    }
}
