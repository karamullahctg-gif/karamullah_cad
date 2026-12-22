package com.example.ui.planning

import com.example.model.toBengaliDigits
import kotlin.math.abs

/**
 * Pure plot drawing, vertex editing, and manual two-point line-split helpers extracted from
 * [PlotPlanningViewModel] to keep the ViewModel focused on state transitions.
 */
internal object PlotEditingHelper {

    data class LineSplitOutcome(
        val updatedPlots: List<PlanningPlot>,
        val errorSqFt: Double,
    )

    fun buildDrawnRoad(
        plots: List<PlanningPlot>,
        drawingPoints: List<PlanningPoint>,
        defaultRoadWidthFt: Double,
    ): PlanningPlot? {
        if (drawingPoints.size < 2) return null
        val roadCount = plots.count { it.isRoad } + 1
        return PlotGeometryEngine.buildRoadStripFromPolyline(
            drawingPoints,
            widthFt = defaultRoadWidthFt,
            label = "রাস্তা ${toBengaliDigits(roadCount)}",
        )
    }

    fun buildCustomDrawnPlot(
        nonRoadPlotCount: Int,
        drawingPoints: List<PlanningPoint>,
    ): PlanningPlot {
        val n = nonRoadPlotCount + 1
        val palette = PLANNING_FILL_PALETTE[(n - 1) % PLANNING_FILL_PALETTE.size]
        return PlanningPlot(
            label = "প্লট ${toBengaliDigits(n)}",
            subLabel = "কাস্টম ড্রয়িং",
            colorArgb = palette.first,
            strokeArgb = palette.second,
            points = PlotGeometryEngine.ensureConsistentWinding(drawingPoints),
        )
    }

    fun splitSelectedPlotByLine(
        plots: List<PlanningPlot>,
        plotIndex: Int,
        a: PlanningPoint,
        b: PlanningPoint,
    ): LineSplitOutcome? {
        val target = plots.getOrNull(plotIndex) ?: return null
        val result = PlotGeometryEngine.splitPlotByLine(target, a, b)
        if (result.size < 2) return null
        val newList = plots.toMutableList().apply {
            removeAt(plotIndex)
            addAll(plotIndex, result)
        }
        val origA = PlotGeometryEngine.areaSqFeet(target.points)
        val sumA = result.sumOf { PlotGeometryEngine.areaSqFeet(it.points) }
        return LineSplitOutcome(updatedPlots = newList, errorSqFt = abs(origA - sumA))
    }

    fun insertVertexOnNearestEdge(
        plots: List<PlanningPlot>,
        plotIndex: Int,
        pt: PlanningPoint,
    ): List<PlanningPlot>? {
        val plot = plots.getOrNull(plotIndex) ?: return null
        if (plot.points.size < 3) return null
        var bestEdge = 0
        var bestDist = Double.MAX_VALUE
        for (i in plot.points.indices) {
            val a = plot.points[i]
            val b = plot.points[(i + 1) % plot.points.size]
            val d = PlotGeometryEngine.pointToSegmentDistance(pt, a, b)
            if (d < bestDist) {
                bestDist = d
                bestEdge = i
            }
        }
        val pts = plot.points.toMutableList().apply { add(bestEdge + 1, pt) }
        return plots.toMutableList().apply { set(plotIndex, plot.copy(points = pts)) }
    }

    fun findNearestVertexIndex(plot: PlanningPlot, pt: PlanningPoint): Int? {
        return plot.points.indices.minByOrNull { PlotGeometryEngine.distance(plot.points[it], pt) }
    }

    fun removeVertexAt(
        plots: List<PlanningPlot>,
        plotIndex: Int,
        vertexIndex: Int,
    ): Pair<List<PlanningPlot>, Int>? {
        val plot = plots.getOrNull(plotIndex) ?: return null
        if (vertexIndex !in plot.points.indices || plot.points.size <= 3) return null
        val pts = plot.points.toMutableList().apply { removeAt(vertexIndex) }
        val updated = plots.toMutableList().apply { set(plotIndex, plot.copy(points = pts)) }
        return updated to pts.size
    }
}
