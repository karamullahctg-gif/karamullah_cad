package com.example.ui.planning

import com.example.model.toBengaliDigits
import com.example.ui.mapnoksha.DistanceUnit
import com.example.ui.mapnoksha.GeoAreaCalculator
import com.example.ui.mapnoksha.MeasuredPlot
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Result of exact side-length polygon synthesis with honesty metadata.
 */
data class SideDesignResult(
    val plot: PlanningPlot?,
    val isApproximate: Boolean = false,
    val messageBn: String = "",
)

/**
 * Result of smart subdivision with explicit area conservation check.
 */
data class SubdivisionResult(
    val pieces: List<PlanningPlot>,
    val originalAreaSqFt: Double,
    val resultAreaSqFt: Double,
    val roadAreaSqFt: Double,
    val errorSqFt: Double,
    val warningBn: String? = null,
)

/**
 * Pure Kotlin 2D Survey-Grade CAD Geometry Engine (coordinates in feet, y down for Compose Canvas).
 * Features:
 * - Exact signed Shoelace area & centroid + interior Pole-of-Inaccessibility label center
 * - CCW orientation normalization & segment self-intersection (bowtie) detector
 * - Interior corner angle (°) & surveying azimuth/bearing (N/E/S/W)
 * - Exact 3-side (Law of Cosines), 4-side (Diagonal-locked OR Brahmagupta cyclic max-area),
 *   and 5+-side cyclic chord-length solver via circumradius bisection (< 0.001 ft edge accuracy)
 * - Constant-width miter-clamped road offset polyline (prevents pinching on sharp bends)
 * - High-precision area-conserving subdivision (handles middle road by area balance, custom road width)
 */
object PlotGeometryEngine {

    fun distance(a: PlanningPoint, b: PlanningPoint): Double = hypot(b.x - a.x, b.y - a.y)

    fun polylineLength(points: List<PlanningPoint>): Double {
        if (points.size < 2) return 0.0
        var sum = 0.0
        for (i in 0 until points.size - 1) sum += distance(points[i], points[i + 1])
        return sum
    }

    fun perimeterFeet(points: List<PlanningPoint>): Double {
        if (points.size < 2) return 0.0
        var sum = polylineLength(points)
        if (points.size >= 3) sum += distance(points.last(), points.first())
        return sum
    }

    fun edgeLengths(points: List<PlanningPoint>): List<Double> {
        if (points.size < 2) return emptyList()
        val count = if (points.size >= 3) points.size else points.size - 1
        return List(count) { i -> distance(points[i], points[(i + 1) % points.size]) }
    }

    fun signedArea(points: List<PlanningPoint>): Double {
        if (points.size < 3) return 0.0
        var sum = 0.0
        for (i in points.indices) {
            val j = (i + 1) % points.size
            sum += points[i].x * points[j].y - points[j].x * points[i].y
        }
        return sum * 0.5
    }

    fun areaSqFeet(points: List<PlanningPoint>): Double = abs(signedArea(points))

    /** Ensures consistent counter-clockwise winding (in standard math; positive signed area in y-down). */
    fun ensureConsistentWinding(points: List<PlanningPoint>): List<PlanningPoint> {
        if (points.size < 3) return points
        return if (signedArea(points) < 0.0) points.reversed() else points
    }

    /**
     * Exact area-weighted Shoelace centroid (never skewed by dense vertices).
     * Falls back to vertex average if polygon is nearly degenerate.
     */
    fun centroid(points: List<PlanningPoint>): PlanningPoint {
        if (points.isEmpty()) return PlanningPoint(0.0, 0.0)
        if (points.size < 3) {
            return PlanningPoint(points.map { it.x }.average(), points.map { it.y }.average())
        }
        var cx = 0.0
        var cy = 0.0
        var twiceArea = 0.0
        for (i in points.indices) {
            val j = (i + 1) % points.size
            val cross = points[i].x * points[j].y - points[j].x * points[i].y
            twiceArea += cross
            cx += (points[i].x + points[j].x) * cross
            cy += (points[i].y + points[j].y) * cross
        }
        if (abs(twiceArea) < 1e-6) {
            return PlanningPoint(points.map { it.x }.average(), points.map { it.y }.average())
        }
        val factor = 1.0 / (3.0 * twiceArea)
        return PlanningPoint(cx * factor, cy * factor)
    }

    /**
     * Safe interior point for plot labels: returns true Shoelace centroid if inside the polygon,
     * otherwise computes an approximate Pole of Inaccessibility via fast 2-stage grid sampling
     * so L-shapes, C-shapes, and concave plots NEVER place labels outside the land!
     */
    fun visualLabelCenter(points: List<PlanningPoint>): PlanningPoint {
        if (points.size < 3) return centroid(points)
        val c = centroid(points)
        if (pointInPolygon(c, points) && minDistToBoundary(c, points) > 1.0) return c

        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }
        val maxY = points.maxOf { it.y }
        val w = (maxX - minX).coerceAtLeast(1.0)
        val h = (maxY - minY).coerceAtLeast(1.0)

        var bestPt = c
        var bestDist = -1.0
        val steps = 10
        for (ix in 1 until steps) {
            val x = minX + (w * ix) / steps
            for (iy in 1 until steps) {
                val y = minY + (h * iy) / steps
                val p = PlanningPoint(x, y)
                if (pointInPolygon(p, points)) {
                    val d = minDistToBoundary(p, points)
                    if (d > bestDist) {
                        bestDist = d
                        bestPt = p
                    }
                }
            }
        }
        // Refine around best coarse sample
        if (bestDist >= 0.0) {
            val cellW = w / steps
            val cellH = h / steps
            for (ix in -2..2) {
                for (iy in -2..2) {
                    val p = PlanningPoint(bestPt.x + ix * cellW * 0.2, bestPt.y + iy * cellH * 0.2)
                    if (pointInPolygon(p, points)) {
                        val d = minDistToBoundary(p, points)
                        if (d > bestDist) {
                            bestDist = d
                            bestPt = p
                        }
                    }
                }
            }
        }
        return bestPt
    }

    fun minDistToBoundary(p: PlanningPoint, poly: List<PlanningPoint>): Double {
        if (poly.size < 2) return 0.0
        var best = Double.MAX_VALUE
        for (i in poly.indices) {
            val d = pointToSegmentDistance(p, poly[i], poly[(i + 1) % poly.size])
            if (d < best) best = d
        }
        return best
    }

    fun pointToSegmentDistance(p: PlanningPoint, a: PlanningPoint, b: PlanningPoint): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val l2 = dx * dx + dy * dy
        if (l2 < 1e-9) return distance(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
        return distance(p, PlanningPoint(a.x + t * dx, a.y + t * dy))
    }

    /** Detects bowtie / self-intersecting edges in a closed polygon. */
    fun hasSelfIntersection(points: List<PlanningPoint>): Boolean {
        val n = points.size
        if (n < 4) return false
        for (i in 0 until n) {
            val a1 = points[i]
            val a2 = points[(i + 1) % n]
            for (j in i + 2 until n) {
                if (i == 0 && j == n - 1) continue
                val b1 = points[j]
                val b2 = points[(j + 1) % n]
                if (segmentsProperlyIntersect(a1, a2, b1, b2)) return true
            }
        }
        return false
    }

    private fun segmentsProperlyIntersect(
        a: PlanningPoint,
        b: PlanningPoint,
        c: PlanningPoint,
        d: PlanningPoint,
    ): Boolean {
        fun orient(p: PlanningPoint, q: PlanningPoint, r: PlanningPoint): Double =
            (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        val o1 = orient(a, b, c)
        val o2 = orient(a, b, d)
        val o3 = orient(c, d, a)
        val o4 = orient(c, d, b)
        return (o1 * o2 < -1e-7) && (o3 * o4 < -1e-7)
    }

    /** Returns interior angle in degrees [0..360) at vertex [index]. */
    fun interiorAngleDeg(points: List<PlanningPoint>, index: Int): Double {
        val n = points.size
        if (n < 3) return 0.0
        val ccw = ensureConsistentWinding(points)
        val mappedIdx = if (signedArea(points) < 0.0) (n - 1 - index) else index
        val prev = ccw[(mappedIdx - 1 + n) % n]
        val curr = ccw[mappedIdx]
        val next = ccw[(mappedIdx + 1) % n]
        val v1x = prev.x - curr.x
        val v1y = prev.y - curr.y
        val v2x = next.x - curr.x
        val v2y = next.y - curr.y
        val l1 = hypot(v1x, v1y)
        val l2 = hypot(v2x, v2y)
        if (l1 < 1e-6 || l2 < 1e-6) return 0.0
        // In y-down screen coordinates with positive signedArea, interior angle turns clockwise from v2 to v1
        val dot = v1x * v2x + v1y * v2y
        val cross = v1x * v2y - v1y * v2x
        val ang = Math.toDegrees(atan2(abs(cross), dot))
        return if (cross > 0) 360.0 - ang else ang
    }

    /** Surveying azimuth clockwise from North (0°=N, 90°=E, 180°=S, 270°=W) adjusted for [northAngleDeg]. */
    fun edgeAzimuthDeg(a: PlanningPoint, b: PlanningPoint, northAngleDeg: Float = 0f): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y // y down means screen-north is (0, -1)
        val raw = (Math.toDegrees(atan2(dx, -dy)) + 360.0) % 360.0
        return (raw - northAngleDeg + 360.0) % 360.0
    }

    fun formatBearingShort(azimuthDeg: Double): String {
        val a = (azimuthDeg % 360.0 + 360.0) % 360.0
        val dir = when {
            a < 22.5 || a >= 337.5 -> "উ"
            a < 67.5 -> "উ-পূ"
            a < 112.5 -> "পূ"
            a < 157.5 -> "দ-পূ"
            a < 202.5 -> "দ"
            a < 247.5 -> "দ-প"
            a < 292.5 -> "প"
            else -> "উ-প"
        }
        return "$dir ${toBengaliDigits("%.0f".format(a))}°"
    }

    fun isConvex(points: List<PlanningPoint>): Boolean {
        val n = points.size
        if (n < 3) return false
        var sign = 0.0
        for (i in 0 until n) {
            val a = points[i]
            val b = points[(i + 1) % n]
            val c = points[(i + 2) % n]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) > 1e-6) {
                if (sign == 0.0) sign = cross
                else if (sign * cross < 0.0) return false
            }
        }
        return true
    }

    fun triangulateDiagonals(points: List<PlanningPoint>): List<Pair<Int, Int>> =
        GeoAreaCalculator.triangulate2D(points.map { it.x to it.y })

    fun fromMeasuredMapPlot(plot: MeasuredPlot): PlanningPlot {
        val local = GeoAreaCalculator.toLocalFeetPoints(plot.points)
        return PlanningPlot(
            id = "imported_${UUID.randomUUID().toString().take(6)}",
            label = plot.label.ifBlank { "দাগ ১" },
            subLabel = "দাগ: ${plot.label.ifBlank { "দাগ ১" }}",
            colorArgb = PLANNING_FILL_PALETTE[0].first,
            strokeArgb = PLANNING_FILL_PALETTE[0].second,
            points = ensureConsistentWinding(local.map { PlanningPoint(it.first, it.second) }),
        )
    }

    fun formatTapeMultiUnit(feet: Double): String {
        val meters = feet / 3.280839895
        return DistanceUnit.formatMultiUnit(meters)
    }

    fun pointInPolygon(pt: PlanningPoint, poly: List<PlanningPoint>): Boolean {
        if (poly.size < 3) return false
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val pi = poly[i]
            val pj = poly[j]
            val intersects = ((pi.y > pt.y) != (pj.y > pt.y)) &&
                (pt.x < (pj.x - pi.x) * (pt.y - pi.y) / ((pj.y - pi.y).takeIf { abs(it) > 1e-9 } ?: 1e-9) + pi.x)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    /** Clips polygon against half-plane: dot(p, normal) <= offset. */
    fun clipPolygonHalfPlane(
        poly: List<PlanningPoint>,
        nx: Double,
        ny: Double,
        offset: Double,
    ): List<PlanningPoint> {
        if (poly.size < 3) return emptyList()
        val out = mutableListOf<PlanningPoint>()
        for (i in poly.indices) {
            val curr = poly[i]
            val next = poly[(i + 1) % poly.size]
            val dc = curr.x * nx + curr.y * ny - offset
            val dn = next.x * nx + next.y * ny - offset
            val currIn = dc <= 1e-7
            val nextIn = dn <= 1e-7
            if (currIn) out.add(curr)
            if (currIn != nextIn) {
                val denom = (dc - dn)
                if (abs(denom) > 1e-12) {
                    val t = (dc / denom).coerceIn(0.0, 1.0)
                    out.add(
                        PlanningPoint(
                            x = curr.x + t * (next.x - curr.x),
                            y = curr.y + t * (next.y - curr.y),
                        )
                    )
                }
            }
        }
        return cleanupDuplicates(out)
    }

    private fun cleanupDuplicates(pts: List<PlanningPoint>): List<PlanningPoint> {
        val out = mutableListOf<PlanningPoint>()
        for (p in pts) {
            if (out.isEmpty() || distance(out.last(), p) > 1e-4) out.add(p)
        }
        if (out.size >= 2 && distance(out.first(), out.last()) <= 1e-4) out.removeAt(out.lastIndex)
        return out
    }

    /** Computes the exact chord intersection segment of an infinite line (a..b) with polygon edges (for live preview). */
    fun linePolygonIntersections(
        poly: List<PlanningPoint>,
        a: PlanningPoint,
        b: PlanningPoint,
    ): List<PlanningPoint> {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-4 || poly.size < 3) return emptyList()
        val ux = dx / len
        val uy = dy / len
        val nx = -uy
        val ny = ux
        val lineOffset = a.x * nx + a.y * ny
        val hits = mutableListOf<Pair<Double, PlanningPoint>>()
        for (i in poly.indices) {
            val p1 = poly[i]
            val p2 = poly[(i + 1) % poly.size]
            val d1 = p1.x * nx + p1.y * ny - lineOffset
            val d2 = p2.x * nx + p2.y * ny - lineOffset
            if ((d1 <= 0 && d2 > 0) || (d2 <= 0 && d1 > 0)) {
                val t = d1 / (d1 - d2)
                val hx = p1.x + t * (p2.x - p1.x)
                val hy = p1.y + t * (p2.y - p1.y)
                val proj = (hx - a.x) * ux + (hy - a.y) * uy
                hits.add(proj to PlanningPoint(hx, hy))
            }
        }
        return hits.sortedBy { it.first }.map { it.second }
    }

    /** Splits a polygon into 2 plots using a cutting line passing through [a] and [b]. */
    fun splitPlotByLine(
        plot: PlanningPlot,
        a: PlanningPoint,
        b: PlanningPoint,
    ): List<PlanningPlot> {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-4) return listOf(plot)
        val nx = -dy / len
        val ny = dx / len
        val offset = a.x * nx + a.y * ny
        val left = clipPolygonHalfPlane(plot.points, nx, ny, offset)
        val right = clipPolygonHalfPlane(plot.points, -nx, -ny, -offset)
        if (left.size < 3 || right.size < 3 || areaSqFeet(left) < 1.0 || areaSqFeet(right) < 1.0) {
            return listOf(plot)
        }
        val c1 = PLANNING_FILL_PALETTE[0]
        val c2 = PLANNING_FILL_PALETTE[1]
        return listOf(
            PlanningPlot(
                label = "${plot.label}-ক",
                subLabel = "দাগ: ${plot.label}",
                colorArgb = c1.first,
                strokeArgb = c1.second,
                points = ensureConsistentWinding(left),
            ),
            PlanningPlot(
                label = "${plot.label}-খ",
                subLabel = "দাগ: ${plot.label}",
                colorArgb = c2.first,
                strokeArgb = c2.second,
                points = ensureConsistentWinding(right),
            ),
        )
    }

    /**
     * Live preview of road deduction and net divisible plot area using the exact same
     * geometric solver as [subdividePlotDetailed].
     */
    data class SubdivisionPreviewEstimate(
        val totalAreaSqFt: Double,
        val roadAreaSqFt: Double,
        val netPlotAreaSqFt: Double,
        val effectiveRoadWidthFt: Double,
        val warningBn: String? = null,
    )

    fun estimateSubdivisionAreas(
        plot: PlanningPlot,
        refEdgeIndex: Int?,
        weights: List<Double>,
        roadOption: RoadOption,
        roadWidthFt: Double,
    ): SubdivisionPreviewEstimate = PlotSubdivisionHelper.estimateSubdivisionAreas(
        plot = plot,
        refEdgeIndex = refEdgeIndex,
        weights = weights,
        roadOption = roadOption,
        roadWidthFt = roadWidthFt,
    )

    fun subdividePlotDetailed(
        plot: PlanningPlot,
        refEdgeIndex: Int?,
        weights: List<Double>,
        customNames: List<String>,
        roadOption: RoadOption,
        roadWidthFt: Double = 8.0,
        keepSerial: Boolean = true,
    ): SubdivisionResult = PlotSubdivisionHelper.subdividePlotDetailed(
        plot = plot,
        refEdgeIndex = refEdgeIndex,
        weights = weights,
        customNames = customNames,
        roadOption = roadOption,
        roadWidthFt = roadWidthFt,
        keepSerial = keepSerial,
    )

    fun buildPolygonFromSidesDetailed(
        sides: List<Double>,
        label: String,
        diagonalFt: Double? = null,
        offsetX: Double = 0.0,
        offsetY: Double = 0.0,
    ): SideDesignResult = PlotShapeBuilder.buildPolygonFromSidesDetailed(
        sides = sides,
        label = label,
        diagonalFt = diagonalFt,
        offsetX = offsetX,
        offsetY = offsetY,
    )

    fun buildTemplate(template: PlotTemplate, plotNumber: Int, offsetX: Double, offsetY: Double): PlanningPlot =
        PlotShapeBuilder.buildTemplate(template, plotNumber, offsetX, offsetY)

    fun buildRoadStripFromPolyline(points: List<PlanningPoint>, widthFt: Double = 8.0, label: String): PlanningPlot? =
        PlotShapeBuilder.buildRoadStripFromPolyline(points, widthFt, label)

    /** Formats a plot's area nicely across multiple units. */
    fun formatAreaSummary(sqFt: Double): String {
        val dec = sqFt / 435.6
        val katha = sqFt / 720.0
        return "${toBengaliDigits("%.2f".format(dec))} শতক • ${toBengaliDigits("%.2f".format(katha))} কাঠা"
    }

    /** Finds nearest snap point from other plot vertices or optional grid step. */
    fun findSnapPoint(
        raw: PlanningPoint,
        plots: List<PlanningPlot>,
        excludePlotIndex: Int,
        excludeVertexIndex: Int,
        vertexSnapRadiusFt: Double,
        gridStepFt: Double = 1.0,
    ): Pair<PlanningPoint, Boolean> {
        var bestPt: PlanningPoint? = null
        var bestDist = vertexSnapRadiusFt
        plots.forEachIndexed { pIdx, plot ->
            plot.points.forEachIndexed { vIdx, wp ->
                if (pIdx == excludePlotIndex && vIdx == excludeVertexIndex) return@forEachIndexed
                val d = distance(raw, wp)
                if (d < bestDist) {
                    bestDist = d
                    bestPt = wp
                }
            }
        }
        if (bestPt != null) return bestPt!! to true
        val snappedX = kotlin.math.round(raw.x / gridStepFt) * gridStepFt
        val snappedY = kotlin.math.round(raw.y / gridStepFt) * gridStepFt
        return PlanningPoint(snappedX, snappedY) to false
    }
}
