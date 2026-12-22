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

    private data class CutAxis(
        val nx: Double,
        val ny: Double,
        val minProj: Double,
        val maxProj: Double,
        val span: Double,
    )

    private data class RoadPlacement(
        val rStart: Double,
        val rEnd: Double,
        val effectiveWidthFt: Double,
        val bestSplitK: Int,
        val roadApplied: Boolean,
        val warningBn: String? = null,
    )

    /**
     * Builds the projection axis perpendicular to [refEdgeIndex] of the ORIGINAL [rawPoints]
     * (so reversed/CW polygons never invert the user's selected edge index!).
     * Guarantees the normal points inward from the chosen reference edge.
     */
    private fun resolveCutAxis(rawPoints: List<PlanningPoint>, refEdgeIndex: Int?): CutAxis {
        val n = rawPoints.size
        val edgeIdx = refEdgeIndex?.takeIf { it in rawPoints.indices }
            ?: rawPoints.indices.maxByOrNull { i ->
                distance(rawPoints[i], rawPoints[(i + 1) % n])
            } ?: 0
        val p1 = rawPoints[edgeIdx]
        val p2 = rawPoints[(edgeIdx + 1) % n]
        val edx = p2.x - p1.x
        val edy = p2.y - p1.y
        val elen = hypot(edx, edy).coerceAtLeast(1e-6)
        var nx = -edy / elen
        var ny = edx / elen
        // Flip normal if original polygon has negative signedArea so it always points inward
        if (signedArea(rawPoints) < 0.0) {
            nx = -nx
            ny = -ny
        }
        val projections = rawPoints.map { it.x * nx + it.y * ny }
        val minProj = projections.minOrNull() ?: 0.0
        val maxProj = projections.maxOrNull() ?: 0.0
        val span = (maxProj - minProj).coerceAtLeast(1e-4)
        return CutAxis(nx, ny, minProj, maxProj, span)
    }

    private fun formatRoadWidthBn(widthFt: Double): String {
        val isWhole = abs(widthFt - kotlin.math.round(widthFt)) < 0.05
        return toBengaliDigits(if (isWhole) "%.0f".format(widthFt) else "%.1f".format(widthFt))
    }

    /**
     * Dynamically solves road placement without hardcoded 50% or fixed margin clamping:
     * - Prevents IllegalArgumentException on thin plots
     * - For MIDDLE roads, picks split index k whose cumulative weight is closest to 0.5,
     *   then binary-searches rStart so leftArea / (leftArea + rightArea) == targetLeftFrac EXACTLY
     *   (fixes unequal 3-part splits, tapered triangles, and prevents overlapping plots).
     */
    private fun computeRoadPlacement(
        cleanPlotPts: List<PlanningPoint>,
        axis: CutAxis,
        normalizedWeights: List<Double>,
        roadOption: RoadOption,
        roadWidthFt: Double,
    ): RoadPlacement {
        if (roadOption == RoadOption.NONE) {
            return RoadPlacement(axis.maxProj, axis.maxProj, 0.0, 0, roadApplied = false)
        }
        val maxAllowed = axis.span * 0.35
        if (axis.span < 2.0 || maxAllowed < 0.5) {
            return RoadPlacement(
                rStart = axis.maxProj,
                rEnd = axis.maxProj,
                effectiveWidthFt = 0.0,
                bestSplitK = 0,
                roadApplied = false,
                warningBn = "প্লটটি রাস্তার জন্য খুব সরু হওয়ায় রাস্তা ছাড়া ভাগ করা হয়েছে।",
            )
        }
        val clamped = roadWidthFt.coerceIn(0.5, maxAllowed)
        val widthWarn = if (clamped < roadWidthFt - 0.1) {
            "প্লটের মাপ অনুযায়ী রাস্তার প্রস্থ ${formatRoadWidthBn(clamped)}' করা হয়েছে।"
        } else null

        return when (roadOption) {
            RoadOption.NONE -> RoadPlacement(axis.maxProj, axis.maxProj, 0.0, 0, roadApplied = false)
            RoadOption.SIDE -> RoadPlacement(
                rStart = axis.maxProj - clamped,
                rEnd = axis.maxProj,
                effectiveWidthFt = clamped,
                bestSplitK = 0,
                roadApplied = true,
                warningBn = widthWarn,
            )
            RoadOption.MIDDLE -> {
                var bestK = 1
                var bestDiff = Double.MAX_VALUE
                var cum = 0.0
                for (i in 0 until normalizedWeights.size - 1) {
                    cum += normalizedWeights[i]
                    val diff = abs(cum - 0.5)
                    if (diff < bestDiff - 1e-9) {
                        bestDiff = diff
                        bestK = i + 1
                    }
                }
                val targetLeftFrac = normalizedWeights.take(bestK).sum().coerceIn(1e-4, 1.0 - 1e-4)
                val loLimit = axis.minProj + 1e-3
                val hiLimit = (axis.maxProj - clamped - 1e-3).coerceAtLeast(loLimit)
                var a = loLimit
                var b = hiLimit
                repeat(50) {
                    val mid = (a + b) * 0.5
                    val leftA = areaSqFeet(clipRange(cleanPlotPts, axis.nx, axis.ny, axis.minProj, mid))
                    val rightA = areaSqFeet(clipRange(cleanPlotPts, axis.nx, axis.ny, mid + clamped, axis.maxProj))
                    val denom = leftA + rightA
                    val frac = if (denom > 1e-9) leftA / denom else 0.5
                    if (frac < targetLeftFrac) a = mid else b = mid
                }
                val rStart = (a + b) * 0.5
                val rEnd = rStart + clamped
                RoadPlacement(
                    rStart = rStart,
                    rEnd = rEnd,
                    effectiveWidthFt = clamped,
                    bestSplitK = bestK,
                    roadApplied = true,
                    warningBn = widthWarn,
                )
            }
        }
    }

    /**
     * Computes live road and net divisible area preview for SmartSubdivideSheet
     * using the exact same geometric solver as [subdividePlotDetailed].
     */
    fun estimateSubdivisionAreas(
        plot: PlanningPlot,
        refEdgeIndex: Int?,
        weights: List<Double>,
        roadOption: RoadOption,
        roadWidthFt: Double,
    ): SubdivisionPreviewEstimate {
        val total = areaSqFeet(plot.points)
        if (plot.points.size < 3 || total < 1.0 || roadOption == RoadOption.NONE) {
            return SubdivisionPreviewEstimate(total, 0.0, total, 0.0)
        }
        val cleanPlotPts = ensureConsistentWinding(plot.points)
        val safeWeights = if (weights.size >= 2 && weights.sum() > 1e-6) {
            val s = weights.sum()
            weights.map { it.coerceAtLeast(0.0) / s }
        } else {
            listOf(0.5, 0.5)
        }
        val axis = resolveCutAxis(plot.points, refEdgeIndex)
        val placement = computeRoadPlacement(cleanPlotPts, axis, safeWeights, roadOption, roadWidthFt)
        if (!placement.roadApplied) {
            return SubdivisionPreviewEstimate(total, 0.0, total, 0.0, placement.warningBn)
        }
        val roadPts = clipRange(cleanPlotPts, axis.nx, axis.ny, placement.rStart, placement.rEnd)
        val roadArea = if (roadPts.size >= 3) areaSqFeet(roadPts) else 0.0
        val netArea = (total - roadArea).coerceAtLeast(0.0)
        return SubdivisionPreviewEstimate(
            totalAreaSqFt = total,
            roadAreaSqFt = roadArea,
            netPlotAreaSqFt = netArea,
            effectiveRoadWidthFt = placement.effectiveWidthFt,
            warningBn = placement.warningBn,
        )
    }

    /**
     * Survey-grade Smart Auto Subdivision with:
     * - Winding-safe reference edge mapping
     * - Self-intersection guard (prevents nonsensical bowtie splits)
     * - Dynamic road width safety (no crash on thin plots)
     * - Exact weight-aware area-balanced MIDDLE road placement (50-iter binary search)
     * - Explicit area conservation report & concave-polygon caution warning
     */
    fun subdividePlotDetailed(
        plot: PlanningPlot,
        refEdgeIndex: Int?,
        weights: List<Double>,
        customNames: List<String>,
        roadOption: RoadOption,
        roadWidthFt: Double = 8.0,
        keepSerial: Boolean = true,
    ): SubdivisionResult {
        val origArea = areaSqFeet(plot.points)
        if (plot.points.size < 3 || weights.size < 2 || origArea < 1.0) {
            return SubdivisionResult(listOf(plot), origArea, origArea, 0.0, 0.0)
        }
        if (hasSelfIntersection(plot.points)) {
            return SubdivisionResult(
                pieces = listOf(plot),
                originalAreaSqFt = origArea,
                resultAreaSqFt = origArea,
                roadAreaSqFt = 0.0,
                errorSqFt = 0.0,
                warningBn = "প্লটের সীমানা পরস্পর ক্রস করেছে — আগে কোণা ঠিক করে নিন।",
            )
        }
        val warnings = mutableListOf<String>()
        if (!isConvex(plot.points)) {
            warnings.add("প্লটটি বাঁকা/অবতল হওয়ায় কিছু প্রান্তে ‘২-বিন্দু ভাগ’ দিয়ে হাতে যাচাই করুন।")
        }

        val cleanPlotPts = ensureConsistentWinding(plot.points)
        val totalWeight = weights.sum().coerceAtLeast(1e-6)
        val normalizedWeights = weights.map { it.coerceAtLeast(0.0) / totalWeight }

        // Compute axis from original plot.points so refEdgeIndex always matches UI edge labels!
        val axis = resolveCutAxis(plot.points, refEdgeIndex)
        val placement = computeRoadPlacement(cleanPlotPts, axis, normalizedWeights, roadOption, roadWidthFt)
        placement.warningBn?.let { warnings.add(it) }

        val roadPolys = mutableListOf<PlanningPlot>()
        if (placement.roadApplied) {
            val roadPts = clipRange(cleanPlotPts, axis.nx, axis.ny, placement.rStart, placement.rEnd)
            if (roadPts.size >= 3 && areaSqFeet(roadPts) >= 0.5) {
                val widthLabel = formatRoadWidthBn(placement.effectiveWidthFt)
                val roadSub = if (roadOption == RoadOption.MIDDLE) "মাঝের রাস্তা" else "প্রস্তাবিত রাস্তা"
                roadPolys.add(
                    PlanningPlot(
                        label = "রাস্তা ($widthLabel')",
                        subLabel = roadSub,
                        colorArgb = ROAD_FILL_COLOR,
                        strokeArgb = ROAD_STROKE_COLOR,
                        points = ensureConsistentWinding(roadPts),
                        isRoad = true,
                    )
                )
            }
        }

        val results = mutableListOf<PlanningPlot>()
        if (roadOption == RoadOption.MIDDLE && placement.roadApplied) {
            val k = placement.bestSplitK
            val leftWeights = normalizedWeights.take(k)
            val rightWeights = normalizedWeights.drop(k)
            results.addAll(
                sliceInterval(
                    cleanPlotPts, axis.nx, axis.ny, axis.minProj, placement.rStart,
                    leftWeights, 0, plot.label, customNames, keepSerial,
                )
            )
            results.addAll(roadPolys)
            results.addAll(
                sliceInterval(
                    cleanPlotPts, axis.nx, axis.ny, placement.rEnd, axis.maxProj,
                    rightWeights, k, plot.label, customNames, keepSerial,
                )
            )
        } else {
            val plotEnd = if (placement.roadApplied) placement.rStart else axis.maxProj
            results.addAll(
                sliceInterval(
                    cleanPlotPts, axis.nx, axis.ny, axis.minProj, plotEnd,
                    normalizedWeights, 0, plot.label, customNames, keepSerial,
                )
            )
            results.addAll(roadPolys)
        }

        val finalPieces = if (results.isEmpty()) listOf(plot) else results
        val sumArea = finalPieces.sumOf { areaSqFeet(it.points) }
        val roadArea = finalPieces.filter { it.isRoad }.sumOf { areaSqFeet(it.points) }
        return SubdivisionResult(
            pieces = finalPieces,
            originalAreaSqFt = origArea,
            resultAreaSqFt = sumArea,
            roadAreaSqFt = roadArea,
            errorSqFt = abs(origArea - sumArea),
            warningBn = warnings.takeIf { it.isNotEmpty() }?.joinToString(" • "),
        )
    }

    private fun clipRange(
        poly: List<PlanningPoint>,
        nx: Double,
        ny: Double,
        lo: Double,
        hi: Double,
    ): List<PlanningPoint> {
        val afterLo = clipPolygonHalfPlane(poly, -nx, -ny, -lo)
        return clipPolygonHalfPlane(afterLo, nx, ny, hi)
    }

    private fun sliceInterval(
        source: List<PlanningPoint>,
        nx: Double,
        ny: Double,
        lo: Double,
        hi: Double,
        weights: List<Double>,
        startIdx: Int,
        parentLabel: String,
        customNames: List<String>,
        keepSerial: Boolean,
    ): List<PlanningPlot> {
        if (weights.isEmpty()) return emptyList()
        val region = clipRange(source, nx, ny, lo, hi)
        val regionArea = areaSqFeet(region)
        if (regionArea < 1.0) return emptyList()
        val sumW = weights.sum().coerceAtLeast(1e-6)
        val out = mutableListOf<PlanningPlot>()

        var prevCut = lo
        var cumulative = 0.0
        for (i in weights.indices) {
            cumulative += weights[i] / sumW
            val nextCut = if (i == weights.lastIndex) {
                hi
            } else {
                val targetArea = regionArea * cumulative
                var a = prevCut
                var b = hi
                repeat(40) {
                    val mid = (a + b) * 0.5
                    val area = areaSqFeet(clipRange(region, nx, ny, lo, mid))
                    if (area < targetArea) a = mid else b = mid
                }
                (a + b) * 0.5
            }
            val subPts = clipRange(region, nx, ny, prevCut, nextCut)
            if (subPts.size >= 3 && areaSqFeet(subPts) >= 0.5) {
                val globalIdx = startIdx + i
                val palette = PLANNING_FILL_PALETTE[globalIdx % PLANNING_FILL_PALETTE.size]
                val name = if (keepSerial) {
                    customNames.getOrNull(globalIdx)?.takeIf { it.isNotBlank() }
                        ?: "প্লট ${toBengaliDigits(globalIdx + 1)}"
                } else {
                    "$parentLabel (${toBengaliDigits(globalIdx + 1)})"
                }
                out.add(
                    PlanningPlot(
                        label = name,
                        subLabel = "দাগ: $parentLabel",
                        colorArgb = palette.first,
                        strokeArgb = palette.second,
                        points = ensureConsistentWinding(subPts),
                    )
                )
            }
            prevCut = nextCut
        }
        return out
    }

    /**
     * Exact survey-grade polygon synthesis from side lengths (in feet).
     * - 3 sides: Exact Law of Cosines (checks triangle inequality)
     * - 4 sides: Exact 2-triangle Law of Cosines when [diagonalFt] (A→C) is provided;
     *            otherwise exact cyclic quadrilateral via circumradius bisection (Brahmagupta max area!).
     * - 5+ sides: Exact cyclic chord-length polygon via circumradius bisection (< 0.001 ft edge error!).
     */
    fun buildPolygonFromSidesDetailed(
        sides: List<Double>,
        label: String,
        diagonalFt: Double? = null,
        offsetX: Double = 0.0,
        offsetY: Double = 0.0,
    ): SideDesignResult {
        val clean = sides.filter { it > 0.0 }
        if (clean.size < 3) {
            return SideDesignResult(null, messageBn = "কমপক্ষে ৩টি সঠিক বাহুর মাপ দিন")
        }
        val maxSide = clean.maxOrNull() ?: 0.0
        val restSum = clean.sum() - maxSide
        if (maxSide >= restSum - 1e-4) {
            return SideDesignResult(
                null,
                messageBn = "একটি বাহু (${toBengaliDigits("%.1f".format(maxSide))}') বাকি বাহুগুলোর যোগফলের চেয়ে ছোট হতে হবে",
            )
        }

        val pts: List<PlanningPoint>
        var isApprox = false
        var note = "বাহু দিয়ে তৈরি (নিখুঁত)"

        when (clean.size) {
            3 -> {
                val (a, b, c) = clean
                // Place edge a along top, c from A, b from B meeting at C
                val cosA = ((a * a + c * c - b * b) / (2.0 * a * c)).coerceIn(-1.0, 1.0)
                val sinA = sqrt((1.0 - cosA * cosA).coerceAtLeast(0.0))
                pts = listOf(
                    PlanningPoint(0.0, 0.0),
                    PlanningPoint(a, 0.0),
                    PlanningPoint(c * cosA, c * sinA),
                )
                note = "ত্রিভুজ (হিরোন সূত্র — নিখুঁত)"
            }
            4 -> {
                val (ab, bc, cd, da) = clean
                if (diagonalFt != null && diagonalFt > 0.0) {
                    // Validate both triangles: (ab, bc, d) and (cd, da, d)
                    val d = diagonalFt
                    if (ab + bc <= d || ab + d <= bc || bc + d <= ab) {
                        return SideDesignResult(null, messageBn = "কর্ণ (${toBengaliDigits("%.1f".format(d))}') প্রথম দুই বাহুর সাথে ত্রিভুজ গঠন করতে পারে না")
                    }
                    if (cd + da <= d || cd + d <= da || da + d <= cd) {
                        return SideDesignResult(null, messageBn = "কর্ণ (${toBengaliDigits("%.1f".format(d))}') শেষ দুই বাহুর সাথে ত্রিভুজ গঠন করতে পারে না")
                    }
                    // A=(0,0), B=(ab,0); find C using (ab, bc, d)
                    val cosAngleB = ((ab * ab + bc * bc - d * d) / (2.0 * ab * bc)).coerceIn(-1.0, 1.0)
                    val sinAngleB = sqrt((1.0 - cosAngleB * cosAngleB).coerceAtLeast(0.0))
                    val pA = PlanningPoint(0.0, 0.0)
                    val pB = PlanningPoint(ab, 0.0)
                    val pC = PlanningPoint(ab - bc * cosAngleB, bc * sinAngleB)
                    // Find D on the opposite side of AC using (da from A, cd from C)
                    val ux = pC.x / d
                    val uy = pC.y / d
                    val proj = (da * da + d * d - cd * cd) / (2.0 * d)
                    val h = sqrt((da * da - proj * proj).coerceAtLeast(0.0))
                    // Normal pointing outward from B
                    val nx = -uy
                    val ny = ux
                    val pD1 = PlanningPoint(pA.x + ux * proj + nx * h, pA.y + uy * proj + ny * h)
                    val pD2 = PlanningPoint(pA.x + ux * proj - nx * h, pA.y + uy * proj - ny * h)
                    val sideCheck1 = (pB.x - pA.x) * (pC.y - pA.y) - (pB.y - pA.y) * (pC.x - pA.x)
                    val dSide1 = (pD1.x - pA.x) * (pC.y - pA.y) - (pD1.y - pA.y) * (pC.x - pA.x)
                    val pD = if (sideCheck1 * dSide1 < 0) pD1 else pD2
                    pts = listOf(pA, pB, pC, pD)
                    note = "৪-বাহু (কর্ণ ${toBengaliDigits("%.1f".format(d))}' — নিখুঁত)"
                } else {
                    val cyclic = solveCyclicPolygon(clean)
                        ?: return SideDesignResult(null, messageBn = "এই ৪টি বাহু দিয়ে আবদ্ধ আকৃতি তৈরি সম্ভব নয়")
                    pts = cyclic
                    isApprox = true
                    note = "৪-বাহু (কর্ণ ছাড়া সর্বোচ্চ ক্ষেত্রফল)"
                }
            }
            else -> {
                val cyclic = solveCyclicPolygon(clean)
                    ?: return SideDesignResult(null, messageBn = "এই বাহুগুলো দিয়ে বৃত্তস্থ আকৃতি সমাধান করা যায়নি")
                pts = cyclic
                isApprox = true
                note = "${toBengaliDigits(clean.size)}-বাহু (বৃত্তস্থ নিখুঁত কর্ড)"
            }
        }

        val c = centroid(pts)
        val centered = ensureConsistentWinding(pts.map { PlanningPoint(it.x - c.x + offsetX, it.y - c.y + offsetY) })
        val palette = PLANNING_FILL_PALETTE[1]
        val plot = PlanningPlot(
            label = label.ifBlank { "নতুন প্লট" },
            subLabel = note,
            colorArgb = palette.first,
            strokeArgb = palette.second,
            points = centered,
        )
        return SideDesignResult(
            plot = plot,
            isApproximate = isApprox,
            messageBn = if (isApprox && clean.size == 4) {
                "‘${plot.label}’ তৈরি হয়েছে (সর্বোচ্চ ক্ষেত্রফল ধরে — আসল জমির জন্য কর্ণ দিলে ১০০% নিখুঁত হবে)"
            } else {
                "‘${plot.label}’ নিখুঁতভাবে তৈরি হয়েছে"
            },
        )
    }

    /**
     * Exact cyclic polygon solver: finds circumradius R by bisection so that
     * sum(2 * asin(side_i / (2R))) == 2π. Every resulting chord matches side_i to < 0.001 ft!
     * Handles both center-inside (sum <= 2π at R_min -> > 2π) and center-outside (one large edge) cases.
     */
    private fun solveCyclicPolygon(sides: List<Double>): List<PlanningPoint>? {
        val maxSide = sides.maxOrNull() ?: return null
        val rMin = maxSide * 0.5 + 1e-7

        fun angleSumInside(r: Double): Double =
            sides.sumOf { 2.0 * asin((it / (2.0 * r)).coerceIn(-1.0, 1.0)) }

        val sumAtMin = angleSumInside(rMin)
        val rSolved: Double
        val maxIdx = sides.indexOfFirst { it == maxSide }

        if (sumAtMin >= 2.0 * PI) {
            // Standard case: circumcenter lies inside polygon
            var lo = rMin
            var hi = rMin * 2.0
            while (angleSumInside(hi) > 2.0 * PI && hi < 1e9) hi *= 2.0
            repeat(60) {
                val mid = (lo + hi) * 0.5
                if (angleSumInside(mid) > 2.0 * PI) lo = mid else hi = mid
            }
            rSolved = (lo + hi) * 0.5
            var theta = -PI * 0.5
            return sides.map { s ->
                val p = PlanningPoint(cos(theta) * rSolved, sin(theta) * rSolved)
                theta += 2.0 * asin((s / (2.0 * rSolved)).coerceIn(-1.0, 1.0))
                p
            }
        } else {
            // Circumcenter lies outside polygon past the longest edge
            fun diffOutside(r: Double): Double {
                val others = sides.withIndex().filter { it.index != maxIdx }.sumOf {
                    2.0 * asin((it.value / (2.0 * r)).coerceIn(-1.0, 1.0))
                }
                val big = 2.0 * asin((maxSide / (2.0 * r)).coerceIn(-1.0, 1.0))
                return others - big
            }
            var lo = rMin
            var hi = rMin * 2.0
            if (diffOutside(lo) < 0.0) return null
            while (diffOutside(hi) > 0.0 && hi < 1e9) hi *= 2.0
            repeat(60) {
                val mid = (lo + hi) * 0.5
                if (diffOutside(mid) > 0.0) lo = mid else hi = mid
            }
            rSolved = (lo + hi) * 0.5
            var theta = 0.0
            val out = MutableList(sides.size) { PlanningPoint(0.0, 0.0) }
            // Walk remaining edges forward from 0, then close back along longest edge
            val order = (1 until sides.size).map { (maxIdx + it) % sides.size }
            out[maxIdx] = PlanningPoint(cos(theta) * rSolved, sin(theta) * rSolved)
            for (edgeIdx in order) {
                val s = sides[edgeIdx]
                theta += 2.0 * asin((s / (2.0 * rSolved)).coerceIn(-1.0, 1.0))
                val nextVert = (edgeIdx + 1) % sides.size
                out[nextVert] = PlanningPoint(cos(theta) * rSolved, sin(theta) * rSolved)
            }
            return out
        }
    }

    fun buildTemplate(template: PlotTemplate, plotNumber: Int, offsetX: Double, offsetY: Double): PlanningPlot {
        val label = if (template == PlotTemplate.ROAD) "রাস্তা ${toBengaliDigits(plotNumber)}" else "প্লট ${toBengaliDigits(plotNumber)}"
        val palette = if (template == PlotTemplate.ROAD) {
            ROAD_FILL_COLOR to ROAD_STROKE_COLOR
        } else {
            PLANNING_FILL_PALETTE[(plotNumber - 1) % PLANNING_FILL_PALETTE.size]
        }
        val rawPts = when (template) {
            PlotTemplate.RECTANGLE -> listOf(
                PlanningPoint(-15.0, -20.0), PlanningPoint(15.0, -20.0),
                PlanningPoint(15.0, 20.0), PlanningPoint(-15.0, 20.0),
            )
            PlotTemplate.SQUARE -> listOf(
                PlanningPoint(-15.0, -15.0), PlanningPoint(15.0, -15.0),
                PlanningPoint(15.0, 15.0), PlanningPoint(-15.0, 15.0),
            )
            PlotTemplate.ROAD -> listOf(
                PlanningPoint(-25.0, -5.0), PlanningPoint(25.0, -5.0),
                PlanningPoint(25.0, 5.0), PlanningPoint(-25.0, 5.0),
            )
            PlotTemplate.L_SHAPE -> listOf(
                PlanningPoint(-20.0, -20.0), PlanningPoint(0.0, -20.0),
                PlanningPoint(0.0, 0.0), PlanningPoint(20.0, 0.0),
                PlanningPoint(20.0, 20.0), PlanningPoint(-20.0, 20.0),
            )
            PlotTemplate.TRIANGLE -> listOf(
                PlanningPoint(0.0, -20.0), PlanningPoint(22.0, 16.0), PlanningPoint(-22.0, 16.0),
            )
            PlotTemplate.PENTAGON -> List(5) { i ->
                val a = -PI * 0.5 + i * (2.0 * PI / 5.0)
                PlanningPoint(cos(a) * 20.0, sin(a) * 20.0)
            }
        }
        return PlanningPlot(
            label = label,
            subLabel = template.titleBn,
            colorArgb = palette.first,
            strokeArgb = palette.second,
            points = ensureConsistentWinding(rawPts.map { PlanningPoint(it.x + offsetX, it.y + offsetY) }),
            isRoad = template == PlotTemplate.ROAD,
        )
    }

    /**
     * Constant-width miter-clamped road offset strip: preserves exact [widthFt] across sharp 90° bends
     * instead of pinching narrower!
     */
    fun buildRoadStripFromPolyline(points: List<PlanningPoint>, widthFt: Double = 8.0, label: String): PlanningPlot? {
        if (points.size < 2) return null
        val hw = widthFt * 0.5
        val left = mutableListOf<PlanningPoint>()
        val right = mutableListOf<PlanningPoint>()

        fun segNormal(a: PlanningPoint, b: PlanningPoint): Pair<Double, Double> {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy).coerceAtLeast(1e-6)
            return (-dy / len) to (dx / len)
        }

        for (i in points.indices) {
            val offsetVec = when (i) {
                0 -> {
                    val (nx, ny) = segNormal(points[0], points[1])
                    (nx * hw) to (ny * hw)
                }
                points.lastIndex -> {
                    val (nx, ny) = segNormal(points[i - 1], points[i])
                    (nx * hw) to (ny * hw)
                }
                else -> {
                    val (n1x, n1y) = segNormal(points[i - 1], points[i])
                    val (n2x, n2y) = segNormal(points[i], points[i + 1])
                    val bx = n1x + n2x
                    val by = n1y + n2y
                    val blen = hypot(bx, by)
                    if (blen < 1e-4) {
                        (n1x * hw) to (n1y * hw)
                    } else {
                        val ux = bx / blen
                        val uy = by / blen
                        val denom = (ux * n1x + uy * n1y).coerceAtLeast(0.45) // miter limit ~2.2×
                        val miter = min(hw / denom, hw * 2.2)
                        (ux * miter) to (uy * miter)
                    }
                }
            }
            left.add(PlanningPoint(points[i].x + offsetVec.first, points[i].y + offsetVec.second))
            right.add(PlanningPoint(points[i].x - offsetVec.first, points[i].y - offsetVec.second))
        }

        return PlanningPlot(
            label = label,
            subLabel = "প্রস্তাবিত রাস্তা (${toBengaliDigits("%.0f".format(widthFt))}')",
            colorArgb = ROAD_FILL_COLOR,
            strokeArgb = ROAD_STROKE_COLOR,
            points = ensureConsistentWinding(left + right.reversed()),
            isRoad = true,
        )
    }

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
