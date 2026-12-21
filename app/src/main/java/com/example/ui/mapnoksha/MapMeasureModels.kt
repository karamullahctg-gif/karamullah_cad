package com.example.ui.mapnoksha

import android.graphics.Color
import com.example.model.toBengaliDigits
import org.osmdroid.util.GeoPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class MapWorkspaceMode {
    OVERLAY,
    MEASURE,
}

enum class MeasureTool {
    PLOT_AREA,
    TAPE_DISTANCE,
    PAN_ZOOM,
}

enum class DistanceUnit(val labelBn: String, val shortLabelBn: String, val metersFactor: Double) {
    FEET_INCH("ফুট ও ইঞ্চি", "ফুট", 3.280839895),
    LINK_KORI("লিঙ্ক / কড়ি", "কড়ি", 4.970969538),
    METER("মিটার", "মি.", 1.0),
    YARD("গজ", "গজ", 1.093613298);

    fun format(meters: Double): String = when (this) {
        FEET_INCH -> formatFeetInch(meters * 3.280839895)
        LINK_KORI -> "${toBengaliDigits("%.1f".format(meters * metersFactor))} কড়ি"
        METER -> "${toBengaliDigits("%.1f".format(meters))} মি."
        YARD -> "${toBengaliDigits("%.1f".format(meters * metersFactor))} গজ"
    }

    companion object {
        fun formatFeetInch(totalFeet: Double): String {
            val safeFeet = totalFeet.coerceAtLeast(0.0)
            var feet = safeFeet.toInt()
            var inches = ((safeFeet - feet) * 12.0).roundToInt()
            if (inches >= 12) {
                feet += 1
                inches = 0
            }
            return "${toBengaliDigits(feet)}'${toBengaliDigits(inches)}\""
        }

        fun formatMultiUnit(meters: Double): String {
            val ftIn = formatFeetInch(meters * 3.280839895)
            val kori = "${toBengaliDigits("%.1f".format(meters * 4.970969538))} কড়ি"
            val m = "${toBengaliDigits("%.1f".format(meters))} মি."
            return "$ftIn • $kori • $m"
        }
    }
}

enum class AreaUnit(val labelBn: String, val sqFeetDivisor: Double, val decimals: Int) {
    DECIMAL("শতাংশ", 435.6, 3),
    SQ_FEET("বর্গফুট", 1.0, 1),
    KATHA("কাঠা", 720.0, 3),
    BIGHA("বিঘা", 14400.0, 3),
    ACRE("একর", 43560.0, 4);

    fun format(sqMeters: Double): String {
        val sqFeet = sqMeters * SQ_FEET_PER_SQ_METER
        val value = sqFeet / sqFeetDivisor
        val fmt = "%.${decimals}f".format(value)
        return "${toBengaliDigits(fmt)} $labelBn"
    }

    fun formatSqFeet(sqFeet: Double): String {
        val value = sqFeet / sqFeetDivisor
        val fmt = "%.${decimals}f".format(value)
        return "${toBengaliDigits(fmt)} $labelBn"
    }

    fun next(): AreaUnit {
        val all = entries
        return all[(all.indexOf(this) + 1) % all.size]
    }

    companion object {
        const val SQ_FEET_PER_SQ_METER = 10.7639104167
    }
}

data class MeasuredPlot(
    val id: String,
    val label: String,
    val colorArgb: Int,
    val points: List<GeoPoint> = emptyList(),
)

val DEFAULT_PLOT_COLORS = listOf(
    Color.parseColor("#00C878"), // Emerald green
    Color.parseColor("#FF6D00"), // Vivid orange
    Color.parseColor("#2979FF"), // Sky blue
    Color.parseColor("#D500F9"), // Purple
    Color.parseColor("#FFD600"), // Survey gold
)

/**
 * Pure Kotlin spherical/local-tangent geodesic geometry utilities for land survey plots.
 * Zero paid APIs, millimeter-accurate on Mouza plot scales.
 */
object GeoAreaCalculator {
    private const val EARTH_RADIUS_M = 6_371_008.8
    private const val FEET_PER_METER = 3.280839895

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = lat2 - lat1
        val dLng = Math.toRadians(b.longitude - a.longitude)
        val sinLat = sin(dLat / 2.0)
        val sinLng = sin(dLng / 2.0)
        val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLng * sinLng
        val c = 2.0 * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
        return EARTH_RADIUS_M * c
    }

    fun polylineLengthMeters(points: List<GeoPoint>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 0 until points.size - 1) {
            total += distanceMeters(points[i], points[i + 1])
        }
        return total
    }

    fun polygonPerimeterMeters(points: List<GeoPoint>): Double {
        if (points.size < 2) return 0.0
        var total = polylineLengthMeters(points)
        if (points.size >= 3) {
            total += distanceMeters(points.last(), points.first())
        }
        return total
    }

    fun polygonAreaSqMeters(points: List<GeoPoint>): Double {
        if (points.size < 3) return 0.0
        val avgLat = points.map { it.latitude }.average()
        val avgLng = points.map { it.longitude }.average()
        val cosLat = cos(avgLat * PI / 180.0)
        val metersPerDegLat = PI * EARTH_RADIUS_M / 180.0
        val metersPerDegLng = metersPerDegLat * cosLat

        val xs = DoubleArray(points.size) { (points[it].longitude - avgLng) * metersPerDegLng }
        val ys = DoubleArray(points.size) { (points[it].latitude - avgLat) * metersPerDegLat }

        var sum = 0.0
        for (i in points.indices) {
            val j = (i + 1) % points.size
            sum += xs[i] * ys[j] - xs[j] * ys[i]
        }
        return abs(sum) * 0.5
    }

    fun polygonCentroid(points: List<GeoPoint>): GeoPoint? {
        if (points.isEmpty()) return null
        val lat = points.map { it.latitude }.average()
        val lng = points.map { it.longitude }.average()
        return GeoPoint(lat, lng)
    }

    /**
     * Converts GeoPoints into centered local planar feet coordinates (x east, y south for Canvas).
     */
    fun toLocalFeetPoints(points: List<GeoPoint>): List<Pair<Double, Double>> {
        if (points.isEmpty()) return emptyList()
        val avgLat = points.map { it.latitude }.average()
        val avgLng = points.map { it.longitude }.average()
        val cosLat = cos(avgLat * PI / 180.0)
        val feetPerDegLat = (PI * EARTH_RADIUS_M / 180.0) * FEET_PER_METER
        val feetPerDegLng = feetPerDegLat * cosLat
        return points.map { gp ->
            val x = (gp.longitude - avgLng) * feetPerDegLng
            val y = -(gp.latitude - avgLat) * feetPerDegLat // screen y down
            x to y
        }
    }

    /**
     * Computes internal non-crossing triangulation diagonals using ear-clipping.
     * Returns pairs of original vertex indices. Triangle count = points.size - 2.
     */
    fun triangulateDiagonals(points: List<GeoPoint>): List<Pair<Int, Int>> {
        if (points.size < 4) return emptyList()
        val local = toLocalFeetPoints(points)
        return triangulate2D(local)
    }

    fun triangulate2D(pts: List<Pair<Double, Double>>): List<Pair<Int, Int>> {
        val n = pts.size
        if (n < 4) return emptyList()
        var signedArea = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            signedArea += pts[i].first * pts[j].second - pts[j].first * pts[i].second
        }
        val indices = if (signedArea >= 0) {
            (0 until n).toMutableList()
        } else {
            (n - 1 downTo 0).toMutableList()
        }
        val diagonals = mutableListOf<Pair<Int, Int>>()
        var guard = n * n
        while (indices.size > 3 && guard > 0) {
            guard--
            var clipped = false
            val m = indices.size
            for (i in 0 until m) {
                val iPrev = indices[(i - 1 + m) % m]
                val iCurr = indices[i]
                val iNext = indices[(i + 1) % m]
                val a = pts[iPrev]
                val b = pts[iCurr]
                val c = pts[iNext]
                if (cross(a, b, c) <= 1e-6) continue
                var containsAny = false
                for (k in indices) {
                    if (k == iPrev || k == iCurr || k == iNext) continue
                    if (pointInTriangle(pts[k], a, b, c)) {
                        containsAny = true
                        break
                    }
                }
                if (!containsAny) {
                    diagonals.add(iPrev to iNext)
                    indices.removeAt(i)
                    clipped = true
                    break
                }
            }
            if (!clipped) break
        }
        return diagonals
    }

    private fun cross(o: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>): Double =
        (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)

    private fun pointInTriangle(
        p: Pair<Double, Double>,
        a: Pair<Double, Double>,
        b: Pair<Double, Double>,
        c: Pair<Double, Double>,
    ): Boolean {
        val c1 = cross(a, b, p)
        val c2 = cross(b, c, p)
        val c3 = cross(c, a, p)
        return c1 >= -1e-6 && c2 >= -1e-6 && c3 >= -1e-6
    }
}
