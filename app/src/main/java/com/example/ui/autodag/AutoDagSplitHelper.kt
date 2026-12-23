package com.example.ui.autodag

import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure Kotlin 2-point polygon splitter for splitting a Mouza plot along a user-drawn line.
 * Handles convex and standard concave survey plots cleanly while preserving total area.
 */
internal object AutoDagSplitHelper {

    data class SplitResult(
        val first: List<PointFData>,
        val second: List<PointFData>,
    )

    private data class EdgeHit(
        val edgeIndex: Int,
        val edgeT: Float,
        val lineProj: Float,
        val point: PointFData,
    )

    /**
     * Splits [polygon] using the line passing through [p1] and [p2].
     * Returns null if the line does not cleanly intersect at least 2 distinct boundary points.
     */
    fun splitPolygonByLine(
        polygon: List<PointFData>,
        p1: PointFData,
        p2: PointFData,
    ): SplitResult? {
        if (polygon.size < 3) return null
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val dirLen = hypot(dx, dy)
        if (dirLen < 2f) return null
        val ux = dx / dirLen
        val uy = dy / dirLen
        // Normal vector to line
        val nx = -uy
        val ny = ux

        val hits = mutableListOf<EdgeHit>()
        val n = polygon.size
        for (i in 0 until n) {
            val a = polygon[i]
            val b = polygon[(i + 1) % n]
            val da = (a.x - p1.x) * nx + (a.y - p1.y) * ny
            val db = (b.x - p1.x) * nx + (b.y - p1.y) * ny
            val eps = 1e-3f

            if (abs(da) <= eps && abs(db) <= eps) continue // Edge collinear with split line
            if ((da <= eps && db >= -eps) || (da >= -eps && db <= eps)) {
                val denom = da - db
                if (abs(denom) <= 1e-5f) continue
                val t = (da / denom).coerceIn(0f, 1f)
                val ix = a.x + t * (b.x - a.x)
                val iy = a.y + t * (b.y - a.y)
                val proj = (ix - p1.x) * ux + (iy - p1.y) * uy
                val pt = PointFData(ix, iy)
                val isDuplicate = hits.any { hypot(it.point.x - pt.x, it.point.y - pt.y) < 1.2f }
                if (!isDuplicate) {
                    hits.add(EdgeHit(edgeIndex = i, edgeT = t, lineProj = proj, point = pt))
                }
            }
        }

        if (hits.size < 2) return null

        // Pick the pair of intersections closest to the segment midpoint of p1..p2
        val midProj = dirLen * 0.5f
        val sortedByProj = hits.sortedBy { it.lineProj }
        var h1 = sortedByProj.first()
        var h2 = sortedByProj.last()
        if (sortedByProj.size > 2) {
            val interiorPairs = (0 until sortedByProj.lastIndex)
                .map { idx -> sortedByProj[idx] to sortedByProj[idx + 1] }
                .filter { (aHit, bHit) ->
                    val midX = (aHit.point.x + bHit.point.x) * 0.5f
                    val midY = (aHit.point.y + bHit.point.y) * 0.5f
                    AutoDagGeometryHelper.isPointInPolygon(polygon, midX, midY)
                }
            if (interiorPairs.isEmpty()) return null
            val chosen = interiorPairs.minByOrNull { (aHit, bHit) ->
                val straddlesMid = if (aHit.lineProj <= midProj && bHit.lineProj >= midProj) 0f else 1_000_000f
                val endpointDist = abs(aHit.lineProj - 0f) + abs(bHit.lineProj - dirLen)
                straddlesMid + endpointDist
            } ?: return null
            h1 = chosen.first
            h2 = chosen.second
        } else {
            val midX = (h1.point.x + h2.point.x) * 0.5f
            val midY = (h1.point.y + h2.point.y) * 0.5f
            if (!AutoDagGeometryHelper.isPointInPolygon(polygon, midX, midY)) return null
        }

        // Order hits by boundary traversal position
        val ordered = listOf(h1, h2).sortedWith(compareBy({ it.edgeIndex }, { it.edgeT }))
        val a = ordered[0]
        val b = ordered[1]

        val poly1 = mutableListOf<PointFData>()
        poly1.add(a.point)
        var i = (a.edgeIndex + 1) % n
        var safety = 0
        while (safety++ <= n + 1) {
            val v = polygon[i]
            if (hypot(v.x - a.point.x, v.y - a.point.y) > 0.8f &&
                hypot(v.x - b.point.x, v.y - b.point.y) > 0.8f
            ) {
                poly1.add(v)
            }
            if (i == b.edgeIndex) break
            i = (i + 1) % n
        }
        poly1.add(b.point)

        val poly2 = mutableListOf<PointFData>()
        poly2.add(b.point)
        i = (b.edgeIndex + 1) % n
        safety = 0
        while (safety++ <= n + 1) {
            val v = polygon[i]
            if (hypot(v.x - a.point.x, v.y - a.point.y) > 0.8f &&
                hypot(v.x - b.point.x, v.y - b.point.y) > 0.8f
            ) {
                poly2.add(v)
            }
            if (i == a.edgeIndex) break
            i = (i + 1) % n
        }
        poly2.add(a.point)

        val clean1 = deduplicateAdjacent(poly1)
        val clean2 = deduplicateAdjacent(poly2)
        if (clean1.size < 3 || clean2.size < 3) return null
        if (signedArea(clean1) < 12.0 || signedArea(clean2) < 12.0) return null

        return SplitResult(first = clean1, second = clean2)
    }

    /** Snaps a tap point onto the nearest vertex or edge of [polygon] if within [maxSnapPx]. */
    fun snapToPolygonBoundary(
        polygon: List<PointFData>,
        tap: PointFData,
        maxSnapPx: Float,
    ): PointFData {
        var best = tap
        var bestD = maxSnapPx
        polygon.forEach { v ->
            val d = hypot(v.x - tap.x, v.y - tap.y)
            if (d < bestD) {
                bestD = d
                best = v
            }
        }
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[(i + 1) % polygon.size]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lenSq = dx * dx + dy * dy
            if (lenSq < 1e-4f) continue
            val t = (((tap.x - a.x) * dx + (tap.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
            val proj = PointFData(a.x + t * dx, a.y + t * dy)
            val d = hypot(proj.x - tap.x, proj.y - tap.y)
            if (d < bestD) {
                bestD = d
                best = proj
            }
        }
        return best
    }

    private fun deduplicateAdjacent(pts: List<PointFData>): List<PointFData> {
        val out = mutableListOf<PointFData>()
        pts.forEach { pt ->
            if (out.isEmpty() || hypot(out.last().x - pt.x, out.last().y - pt.y) > 0.6f) {
                out.add(pt)
            }
        }
        if (out.size >= 2 && hypot(out.first().x - out.last().x, out.first().y - out.last().y) < 0.6f) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    private fun signedArea(pts: List<PointFData>): Double {
        var sum = 0.0
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            sum += pts[i].x.toDouble() * pts[j].y.toDouble() - pts[j].x.toDouble() * pts[i].y.toDouble()
        }
        return abs(sum) * 0.5
    }
}
