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

    fun findPlotContaining(plots: List<AutoDagPlot>, x: Float, y: Float): AutoDagPlot? =
        plots.lastOrNull { plot ->
            val pts = plot.points
            if (pts.size < 3) return@lastOrNull false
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
            inside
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
