package com.example.ui.autodag

import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure geometry and undo-snapshot helpers kept outside AutoDagViewModel
 * to keep each Kotlin source file concise and well under line limits.
 */
internal data class AutoDagSnapshot(
    val plots: List<AutoDagPlot>,
    val selectedPlotId: String?,
    val nextPlotNumber: Int,
    val tapePoints: List<PointFData>,
)

internal object AutoDagGeometryHelper {

    fun polygonAreaPx(pts: List<PointFData>): Float {
        if (pts.size < 3) return 0f
        var sum = 0.0
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            sum += pts[i].x.toDouble() * pts[j].y.toDouble() -
                pts[j].x.toDouble() * pts[i].y.toDouble()
        }
        return (abs(sum) * 0.5).toFloat()
    }

    private fun polygonCentroid(pts: List<PointFData>): Pair<Float, Float> {
        if (pts.isEmpty()) return 0f to 0f
        var twiceArea = 0.0
        var cx = 0.0
        var cy = 0.0
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            val cross = pts[i].x.toDouble() * pts[j].y.toDouble() -
                pts[j].x.toDouble() * pts[i].y.toDouble()
            twiceArea += cross
            cx += (pts[i].x.toDouble() + pts[j].x.toDouble()) * cross
            cy += (pts[i].y.toDouble() + pts[j].y.toDouble()) * cross
        }
        if (abs(twiceArea) < 1e-4) {
            return pts.map { it.x }.average().toFloat() to pts.map { it.y }.average().toFloat()
        }
        val factor = 1.0 / (3.0 * twiceArea)
        return (cx * factor).toFloat() to (cy * factor).toFloat()
    }

    fun isPointInPolygon(pts: List<PointFData>, x: Float, y: Float): Boolean {
        if (pts.size < 3) return false
        var inside = false
        var j = pts.lastIndex
        for (i in pts.indices) {
            val pi = pts[i]
            val pj = pts[j]
            val denom = (pj.y - pi.y).takeIf { abs(it) > 1e-5f } ?: 1e-5f
            val intersects = ((pi.y > y) != (pj.y > y)) &&
                (x < (pj.x - pi.x) * (y - pi.y) / denom + pi.x)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    /** Picks the smallest containing plot so nested plots inside larger plots select accurately first. */
    fun findPlotContaining(plots: List<AutoDagPlot>, x: Float, y: Float): AutoDagPlot? =
        plots.filter { isPointInPolygon(it.points, x, y) }
            .minByOrNull { polygonAreaPx(it.points) }

    /**
     * Prevents selecting/adding the exact same plot a second time during Auto-Fill.
     * Uses fast bbox rejection + centroid check + 7x7 interior grid overlap ratio.
     */
    fun findOverlappingPlot(
        existingPlots: List<AutoDagPlot>,
        candidatePts: List<PointFData>,
        overlapThreshold: Float = 0.55f,
    ): AutoDagPlot? {
        if (existingPlots.isEmpty() || candidatePts.size < 3) return null
        val candMinX = candidatePts.minOf { it.x }
        val candMaxX = candidatePts.maxOf { it.x }
        val candMinY = candidatePts.minOf { it.y }
        val candMaxY = candidatePts.maxOf { it.y }
        val candArea = polygonAreaPx(candidatePts).coerceAtLeast(1f)
        val (candCx, candCy) = polygonCentroid(candidatePts)

        for (plot in existingPlots) {
            if (plot.points.size < 3) continue
            val exMinX = plot.points.minOf { it.x }
            val exMaxX = plot.points.maxOf { it.x }
            val exMinY = plot.points.minOf { it.y }
            val exMaxY = plot.points.maxOf { it.y }
            if (candMaxX < exMinX || candMinX > exMaxX || candMaxY < exMinY || candMinY > exMaxY) continue

            val exArea = polygonAreaPx(plot.points).coerceAtLeast(1f)
            val areaRatio = minOf(candArea, exArea) / maxOf(candArea, exArea)
            if (isPointInPolygon(plot.points, candCx, candCy) && areaRatio >= 0.5f) {
                return plot
            }

            // Grid sampling inside candidate polygon
            val steps = 7
            var candHits = 0
            var overlapHits = 0
            for (sy in 0 until steps) {
                val y = candMinY + (candMaxY - candMinY) * ((sy + 0.5f) / steps)
                for (sx in 0 until steps) {
                    val x = candMinX + (candMaxX - candMinX) * ((sx + 0.5f) / steps)
                    if (isPointInPolygon(candidatePts, x, y)) {
                        candHits++
                        if (isPointInPolygon(plot.points, x, y)) overlapHits++
                    }
                }
            }
            if (candHits > 0 && overlapHits.toFloat() / candHits.toFloat() >= overlapThreshold) {
                return plot
            }
        }
        return null
    }

    /** Keeps at least a comfortable margin of the map sheet visible on screen while panning. */
    fun clampPanOffset(
        rawOffsetX: Float,
        rawOffsetY: Float,
        imageW: Float,
        imageH: Float,
        scale: Float,
        viewW: Float,
        viewH: Float,
    ): Pair<Float, Float> {
        val scaledW = imageW * scale
        val scaledH = imageH * scale
        val marginX = minOf(viewW * 0.28f, scaledW * 0.35f)
        val marginY = minOf(viewH * 0.28f, scaledH * 0.35f)
        val minX = viewW - marginX - scaledW
        val maxX = marginX
        val minY = viewH - marginY - scaledH
        val maxY = marginY
        val clampedX = if (minX <= maxX) rawOffsetX.coerceIn(minX, maxX) else (viewW - scaledW) * 0.5f
        val clampedY = if (minY <= maxY) rawOffsetY.coerceIn(minY, maxY) else (viewH - scaledH) * 0.5f
        return clampedX to clampedY
    }

    fun pointToSegmentDist(p: PointFData, a: PointFData, b: PointFData): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-4f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    fun nearestVertexIndex(plot: AutoDagPlot, tap: PointFData): Int {
        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        plot.points.forEachIndexed { idx, pt ->
            val d = hypot(pt.x - tap.x, pt.y - tap.y)
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        return bestIdx
    }

    fun nearestEdgeInsertIndex(plot: AutoDagPlot, tap: PointFData): Int {
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in plot.points.indices) {
            val a = plot.points[i]
            val b = plot.points[(i + 1) % plot.points.size]
            val d = pointToSegmentDist(tap, a, b)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i + 1
            }
        }
        return bestIdx
    }
}
