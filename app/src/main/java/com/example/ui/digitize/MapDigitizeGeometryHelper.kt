package com.example.ui.digitize

import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure polygon hit-testing and vertex/edge lookup helpers extracted from
 * [MapDigitizeViewModel] so every Kotlin file stays comfortably below 800 lines.
 */
internal object MapDigitizeGeometryHelper {

    fun findPlotAt(plots: List<DigitizePlot>, x: Float, y: Float): DigitizePlot? =
        plots.filter { isPointInPolygon(it.points, x, y) }.minByOrNull { it.areaSqPx() }

    fun isPointInPolygon(pts: List<PointFData>, x: Float, y: Float): Boolean {
        if (pts.size < 3) return false
        var inside = false
        var j = pts.lastIndex
        for (i in pts.indices) {
            val pi = pts[i]
            val pj = pts[j]
            val denom = (pj.y - pi.y).takeIf { abs(it) > 1e-5f } ?: 1e-5f
            if (((pi.y > y) != (pj.y > y)) && (x < (pj.x - pi.x) * (y - pi.y) / denom + pi.x)) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    fun nearestVertexIdx(plot: DigitizePlot, tap: PointFData): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        plot.points.forEachIndexed { idx, p ->
            val d = hypot(p.x - tap.x, p.y - tap.y)
            if (d < bestD) { bestD = d; best = idx }
        }
        return best
    }

    fun nearestEdgeInsertIdx(plot: DigitizePlot, tap: PointFData): Int {
        var bestIdx = 0
        var bestD = Float.MAX_VALUE
        for (i in plot.points.indices) {
            val a = plot.points[i]
            val b = plot.points[(i + 1) % plot.points.size]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lenSq = dx * dx + dy * dy
            val d = if (lenSq < 1e-4f) hypot(tap.x - a.x, tap.y - a.y)
            else {
                val t = (((tap.x - a.x) * dx + (tap.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
                hypot(tap.x - (a.x + t * dx), tap.y - (a.y + t * dy))
            }
            if (d < bestD) { bestD = d; bestIdx = i + 1 }
        }
        return bestIdx
    }
}
