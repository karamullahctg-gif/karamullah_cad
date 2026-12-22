package com.example.ui.planning

import com.example.model.toBengaliDigits
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Helper object for PlotPlanning smart auto-subdivision and road placement geometry.
 * Delegated to by [PlotGeometryEngine] so public callers stay unchanged.
 */
internal object PlotSubdivisionHelper {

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
                PlotGeometryEngine.distance(rawPoints[i], rawPoints[(i + 1) % n])
            } ?: 0
        val p1 = rawPoints[edgeIdx]
        val p2 = rawPoints[(edgeIdx + 1) % n]
        val edx = p2.x - p1.x
        val edy = p2.y - p1.y
        val elen = hypot(edx, edy).coerceAtLeast(1e-6)
        var nx = -edy / elen
        var ny = edx / elen
        // Flip normal if original polygon has negative signedArea so it always points inward
        if (PlotGeometryEngine.signedArea(rawPoints) < 0.0) {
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
                    val leftA = PlotGeometryEngine.areaSqFeet(clipRange(cleanPlotPts, axis.nx, axis.ny, axis.minProj, mid))
                    val rightA = PlotGeometryEngine.areaSqFeet(clipRange(cleanPlotPts, axis.nx, axis.ny, mid + clamped, axis.maxProj))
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

    fun estimateSubdivisionAreas(
        plot: PlanningPlot,
        refEdgeIndex: Int?,
        weights: List<Double>,
        roadOption: RoadOption,
        roadWidthFt: Double,
    ): PlotGeometryEngine.SubdivisionPreviewEstimate {
        val total = PlotGeometryEngine.areaSqFeet(plot.points)
        if (plot.points.size < 3 || total < 1.0 || roadOption == RoadOption.NONE) {
            return PlotGeometryEngine.SubdivisionPreviewEstimate(total, 0.0, total, 0.0)
        }
        val cleanPlotPts = PlotGeometryEngine.ensureConsistentWinding(plot.points)
        val safeWeights = if (weights.size >= 2 && weights.sum() > 1e-6) {
            val s = weights.sum()
            weights.map { it.coerceAtLeast(0.0) / s }
        } else {
            listOf(0.5, 0.5)
        }
        val axis = resolveCutAxis(plot.points, refEdgeIndex)
        val placement = computeRoadPlacement(cleanPlotPts, axis, safeWeights, roadOption, roadWidthFt)
        if (!placement.roadApplied) {
            return PlotGeometryEngine.SubdivisionPreviewEstimate(total, 0.0, total, 0.0, placement.warningBn)
        }
        val roadPts = clipRange(cleanPlotPts, axis.nx, axis.ny, placement.rStart, placement.rEnd)
        val roadArea = if (roadPts.size >= 3) PlotGeometryEngine.areaSqFeet(roadPts) else 0.0
        val netArea = (total - roadArea).coerceAtLeast(0.0)
        return PlotGeometryEngine.SubdivisionPreviewEstimate(
            totalAreaSqFt = total,
            roadAreaSqFt = roadArea,
            netPlotAreaSqFt = netArea,
            effectiveRoadWidthFt = placement.effectiveWidthFt,
            warningBn = placement.warningBn,
        )
    }

    fun subdividePlotDetailed(
        plot: PlanningPlot,
        refEdgeIndex: Int?,
        weights: List<Double>,
        customNames: List<String>,
        roadOption: RoadOption,
        roadWidthFt: Double = 8.0,
        keepSerial: Boolean = true,
    ): SubdivisionResult {
        val origArea = PlotGeometryEngine.areaSqFeet(plot.points)
        if (plot.points.size < 3 || weights.size < 2 || origArea < 1.0) {
            return SubdivisionResult(listOf(plot), origArea, origArea, 0.0, 0.0)
        }
        if (PlotGeometryEngine.hasSelfIntersection(plot.points)) {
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
        if (!PlotGeometryEngine.isConvex(plot.points)) {
            warnings.add("প্লটটি বাঁকা/অবতল হওয়ায় কিছু প্রান্তে ‘২-বিন্দু ভাগ’ দিয়ে হাতে যাচাই করুন।")
        }

        val cleanPlotPts = PlotGeometryEngine.ensureConsistentWinding(plot.points)
        val totalWeight = weights.sum().coerceAtLeast(1e-6)
        val normalizedWeights = weights.map { it.coerceAtLeast(0.0) / totalWeight }

        // Compute axis from original plot.points so refEdgeIndex always matches UI edge labels!
        val axis = resolveCutAxis(plot.points, refEdgeIndex)
        val placement = computeRoadPlacement(cleanPlotPts, axis, normalizedWeights, roadOption, roadWidthFt)
        placement.warningBn?.let { warnings.add(it) }

        val roadPolys = mutableListOf<PlanningPlot>()
        if (placement.roadApplied) {
            val roadPts = clipRange(cleanPlotPts, axis.nx, axis.ny, placement.rStart, placement.rEnd)
            if (roadPts.size >= 3 && PlotGeometryEngine.areaSqFeet(roadPts) >= 0.5) {
                val widthLabel = formatRoadWidthBn(placement.effectiveWidthFt)
                val roadSub = if (roadOption == RoadOption.MIDDLE) "মাঝের রাস্তা" else "প্রস্তাবিত রাস্তা"
                roadPolys.add(
                    PlanningPlot(
                        label = "রাস্তা ($widthLabel')",
                        subLabel = roadSub,
                        colorArgb = ROAD_FILL_COLOR,
                        strokeArgb = ROAD_STROKE_COLOR,
                        points = PlotGeometryEngine.ensureConsistentWinding(roadPts),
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
        val sumArea = finalPieces.sumOf { PlotGeometryEngine.areaSqFeet(it.points) }
        val roadArea = finalPieces.filter { it.isRoad }.sumOf { PlotGeometryEngine.areaSqFeet(it.points) }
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
        val afterLo = PlotGeometryEngine.clipPolygonHalfPlane(poly, -nx, -ny, -lo)
        return PlotGeometryEngine.clipPolygonHalfPlane(afterLo, nx, ny, hi)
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
        val regionArea = PlotGeometryEngine.areaSqFeet(region)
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
                    val area = PlotGeometryEngine.areaSqFeet(clipRange(region, nx, ny, lo, mid))
                    if (area < targetArea) a = mid else b = mid
                }
                (a + b) * 0.5
            }
            val subPts = clipRange(region, nx, ny, prevCut, nextCut)
            if (subPts.size >= 3 && PlotGeometryEngine.areaSqFeet(subPts) >= 0.5) {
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
                        points = PlotGeometryEngine.ensureConsistentWinding(subPts),
                    )
                )
            }
            prevCut = nextCut
        }
        return out
    }
}
