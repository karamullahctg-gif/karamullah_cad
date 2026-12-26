package com.mouza.vectorizer.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotTopology
import com.mouza.vectorizer.ocr.BanglaDigits
import kotlin.math.hypot

internal object CadMapGestureHelper {

    fun worldToScreen(wx: Float, wy: Float, mapW: Float, mapH: Float, z: Float, p: Offset, vs: IntSize): Offset {
        val bs = if (vs.width == 0 || vs.height == 0) 1f else minOf(vs.width / mapW, vs.height / mapH) * 0.96f
        val ox = (vs.width - mapW * bs) * 0.5f
        val oy = (vs.height - mapH * bs) * 0.5f
        return Offset(
            (wx * bs + ox - vs.width * 0.5f) * z + vs.width * 0.5f + p.x,
            (wy * bs + oy - vs.height * 0.5f) * z + vs.height * 0.5f + p.y,
        )
    }

    data class EdgeDragCluster(
        val clusterA: List<Pair<Int, Int>>,
        val clusterB: List<Pair<Int, Int>>,
        val ax: Float,
        val ay: Float,
        val bx: Float,
        val by: Float,
        val primaryPlotId: Int,
        val primaryEdgeIdx: Int,
    ) {
        val uniquePlotCount: Int = (clusterA + clusterB).map { it.first }.distinct().size
    }

    fun hitVertexCluster(
        pos: Offset,
        list: List<Plot>,
        mapW: Float,
        mapH: Float,
        z: Float,
        p: Offset,
        vs: IntSize,
        vertexHitPx: Float,
    ): List<Pair<Int, Int>> {
        val bs = if (vs.width == 0 || vs.height == 0) 1f else minOf(vs.width / mapW, vs.height / mapH) * 0.96f
        val hvw = vs.width * 0.5f
        val hvh = vs.height * 0.5f
        val ox0 = (vs.width - mapW * bs) * 0.5f - hvw
        val oy0 = (vs.height - mapH * bs) * 0.5f - hvh
        val tx = hvw + p.x
        val ty = hvh + p.y
        var bestPid = -1
        var bestVi = -1
        var bestD = vertexHitPx
        for (pl in list) {
            val pts = pl.pts
            val n = pl.n
            for (i in 0 until n) {
                val sx = (pts[2 * i] * bs + ox0) * z + tx
                val sy = (pts[2 * i + 1] * bs + oy0) * z + ty
                val d = hypot(sx - pos.x, sy - pos.y)
                if (d < bestD) {
                    bestD = d
                    bestPid = pl.id
                    bestVi = i
                }
            }
        }
        if (bestPid < 0) return emptyList()
        val targetPlot = list.firstOrNull { it.id == bestPid } ?: return emptyList()
        val ox = targetPlot.pts[2 * bestVi]
        val oy = targetPlot.pts[2 * bestVi + 1]
        val cluster = mutableListOf(bestPid to bestVi)
        for ((spid, svi) in CornerEditor.sharedCorners(list, bestPid, ox, oy, tol = 3.5f)) {
            cluster.add(spid to svi)
        }
        return cluster
    }

    /** বাহুর মাঝখানে ট্যাপ/ড্র্যাগ ধরতে কাছের সাধারণ বাহু ও দুই প্রান্তের সব যুক্ত প্লট বের করে। */
    fun hitEdgeCluster(
        pos: Offset,
        list: List<Plot>,
        mapW: Float,
        mapH: Float,
        z: Float,
        p: Offset,
        vs: IntSize,
        edgeHitPx: Float,
    ): EdgeDragCluster? {
        val bs = if (vs.width == 0 || vs.height == 0) 1f else minOf(vs.width / mapW, vs.height / mapH) * 0.96f
        val hvw = vs.width * 0.5f
        val hvh = vs.height * 0.5f
        val ox0 = (vs.width - mapW * bs) * 0.5f - hvw
        val oy0 = (vs.height - mapH * bs) * 0.5f - hvh
        val tx = hvw + p.x
        val ty = hvh + p.y
        var bestPlot: Plot? = null
        var bestEdge = -1
        var bestD = edgeHitPx
        for (pl in list) {
            val pts = pl.pts
            val n = pl.n
            for (i in 0 until n) {
                val j = (i + 1) % n
                val sAx = (pts[2 * i] * bs + ox0) * z + tx
                val sAy = (pts[2 * i + 1] * bs + oy0) * z + ty
                val sBx = (pts[2 * j] * bs + ox0) * z + tx
                val sBy = (pts[2 * j + 1] * bs + oy0) * z + ty
                val (d, t) = CornerEditor.segDist(pos.x, pos.y, sAx, sAy, sBx, sBy)
                if (d < bestD && t in 0.14f..0.86f) {
                    bestD = d
                    bestPlot = pl
                    bestEdge = i
                }
            }
        }
        val pl = bestPlot ?: return null
        val j = (bestEdge + 1) % pl.n
        val ax = pl.pts[2 * bestEdge]; val ay = pl.pts[2 * bestEdge + 1]
        val bx = pl.pts[2 * j]; val by = pl.pts[2 * j + 1]
        val clusterA = mutableListOf(pl.id to bestEdge)
        for (ref in CornerEditor.sharedCorners(list, pl.id, ax, ay, tol = 3.5f)) clusterA.add(ref)
        val clusterB = mutableListOf(pl.id to j)
        for (ref in CornerEditor.sharedCorners(list, pl.id, bx, by, tol = 3.5f)) clusterB.add(ref)
        return EdgeDragCluster(clusterA.distinct(), clusterB.distinct(), ax, ay, bx, by, pl.id, bestEdge)
    }

    /**
     * প্লটের তথ্য ও এডিট বক্স কেবল প্লটের মাঝখানে ট্যাপ করলে খুলবে—
     * কোণা, বাহু বা সীমানার ধারে ট্যাপ করলে কখনোই নয়।
     */
    fun isPlotCenterTap(
        plot: Plot,
        worldX: Float,
        worldY: Float,
        effectiveScale: Float,
        borderGuardPx: Float,
    ): Boolean {
        val n = plot.n
        if (n < 3) return false
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var sx = 0.0; var sy = 0.0
        for (i in 0 until n) {
            val px = plot.pts[2 * i]; val py = plot.pts[2 * i + 1]
            if (px < minX) minX = px; if (px > maxX) maxX = px
            if (py < minY) minY = py; if (py > maxY) maxY = py
            sx += px; sy += py
        }
        val cx = (sx / n).toFloat()
        val cy = (sy / n).toFloat()
        val eff = effectiveScale.coerceAtLeast(1e-4f)
        val edgeDistPx = CornerEditor.nearestEdge(plot.pts, worldX, worldY).second * eff
        val centerEdgeDistPx = CornerEditor.nearestEdge(plot.pts, cx, cy).second * eff
        val distToCenterPx = hypot(worldX - cx, worldY - cy) * eff
        val minSpanPx = minOf(maxX - minX, maxY - minY) * eff
        val maxSpanPx = maxOf(maxX - minX, maxY - minY) * eff

        // সীমানার একদম ধারে কখনোই নয়
        val requiredBorderPx = minOf(borderGuardPx, maxOf(centerEdgeDistPx * 0.42f, 3f))
        if (edgeDistPx < requiredBorderPx) return false

        // কেবল মাঝের কেন্দ্র-অংশে ট্যাপ করলে true
        return if (minSpanPx >= 56f) {
            distToCenterPx <= maxOf(minOf(maxSpanPx * 0.28f, centerEdgeDistPx * 0.85f), 22f)
        } else {
            distToCenterPx <= maxOf(centerEdgeDistPx * 0.55f, 6f)
        }
    }

    fun moveCluster(base: List<Plot>, cluster: List<Pair<Int, Int>>, nx: Float, ny: Float): List<Plot> {
        val grouped = cluster.groupBy({ it.first }, { it.second })
        return base.map { pl ->
            val vis = grouped[pl.id] ?: return@map pl
            val np = pl.pts.copyOf()
            for (vi in vis) {
                if (vi in 0 until pl.n) {
                    np[2 * vi] = nx
                    np[2 * vi + 1] = ny
                }
            }
            pl.copy(pts = np, edited = true)
        }
    }

    /** একটি সাধারণ বাহুর দুই প্রান্তকে (ও যুক্ত সব পাশের প্লটকে) এক পাসে (dx, dy) সরানো। */
    fun moveEdgeCluster(
        base: List<Plot>,
        edge: EdgeDragCluster,
        dx: Float,
        dy: Float,
        mapW: Float,
        mapH: Float,
    ): List<Plot> {
        val nax = (edge.ax + dx).coerceIn(0f, mapW)
        val nay = (edge.ay + dy).coerceIn(0f, mapH)
        val nbx = (edge.bx + dx).coerceIn(0f, mapW)
        val nby = (edge.by + dy).coerceIn(0f, mapH)
        val aByPlot = HashMap<Int, MutableList<Int>>(edge.clusterA.size)
        for ((pid, vi) in edge.clusterA) aByPlot.getOrPut(pid) { ArrayList(2) }.add(vi)
        val bByPlot = HashMap<Int, MutableList<Int>>(edge.clusterB.size)
        for ((pid, vi) in edge.clusterB) bByPlot.getOrPut(pid) { ArrayList(2) }.add(vi)
        return base.map { pl ->
            val aVis = aByPlot[pl.id]
            val bVis = bByPlot[pl.id]
            if (aVis == null && bVis == null) return@map pl
            val np = pl.pts.copyOf()
            if (aVis != null) for (vi in aVis) if (vi in 0 until pl.n) { np[2 * vi] = nax; np[2 * vi + 1] = nay }
            if (bVis != null) for (vi in bVis) if (vi in 0 until pl.n) { np[2 * vi] = nbx; np[2 * vi + 1] = nby }
            pl.copy(pts = np, edited = true)
        }
    }

    /**
     * নতুন কোণা যোগ (জাল-সচেতন): নির্বাচিত বাহুটি যদি পাশের কোনো প্লটের সাথে ভাগ করা হয়,
     * তাহলে দুই পাশের প্লটেই ঠিক একই মধ্যবিন্দুতে কোণা যুক্ত হয় যাতে টানলে জাল ছিঁড়ে না যায়।
     */
    fun insertCorner(plots: List<Plot>, selPlot: Plot, edge: Int): Triple<List<Plot>, Pair<Int, Int>, Int> {
        val j = (edge + 1) % selPlot.n
        val ax = selPlot.pts[2 * edge]; val ay = selPlot.pts[2 * edge + 1]
        val bx = selPlot.pts[2 * j]; val by = selPlot.pts[2 * j + 1]
        val mx = (ax + bx) * 0.5f
        val my = (ay + by) * 0.5f
        val tol = 3.5f
        var sharedAdded = 0
        val updated = plots.map { pl ->
            if (pl.id == selPlot.id) {
                pl.copy(
                    pts = CornerEditor.insertOnEdge(pl.pts, edge, mx, my),
                    sideOverrideFt = CornerEditor.remapSidesInsert(pl.sideOverrideFt, edge),
                    diagOverrideFt = emptyMap(),
                    edited = true,
                )
            } else {
                val matchEdge = findMatchingEdge(pl.pts, ax, ay, bx, by, tol)
                if (matchEdge >= 0) {
                    sharedAdded++
                    pl.copy(
                        pts = CornerEditor.insertOnEdge(pl.pts, matchEdge, mx, my),
                        sideOverrideFt = CornerEditor.remapSidesInsert(pl.sideOverrideFt, matchEdge),
                        diagOverrideFt = emptyMap(),
                        edited = true,
                    )
                } else pl
            }
        }
        return Triple(updated, selPlot.id to (edge + 1), sharedAdded)
    }

    private fun findMatchingEdge(pts: FloatArray, ax: Float, ay: Float, bx: Float, by: Float, tol: Float): Int {
        val n = pts.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            val px = pts[2 * i]; val py = pts[2 * i + 1]
            val qx = pts[2 * j]; val qy = pts[2 * j + 1]
            val fwd = hypot(px - ax, py - ay) <= tol && hypot(qx - bx, qy - by) <= tol
            val rev = hypot(px - bx, py - by) <= tol && hypot(qx - ax, qy - ay) <= tol
            if (fwd || rev) return i
        }
        return -1
    }

    data class CornerDeleteResult(val plots: List<Plot>, val nextSelection: Pair<Int, Int>?, val message: String)

    fun deleteCorner(plots: List<Plot>, selPlot: Plot, v: Int, selCluster: List<Pair<Int, Int>>): CornerDeleteResult {
        val ox = selPlot.pts[2 * v]
        val oy = selPlot.pts[2 * v + 1]
        val clusterMap = selCluster.groupBy({ it.first }, { it.second })
        val rawUpdated = plots.map { pl ->
            val vids = clusterMap[pl.id]
            if (vids == null || pl.n <= 3) pl
            else {
                var cur = pl
                for (vi in vids.sortedDescending()) {
                    if (cur.n <= 3 || vi !in 0 until cur.n) continue
                    cur = cur.copy(
                        pts = CornerEditor.deleteVertex(cur.pts, vi),
                        sideOverrideFt = CornerEditor.remapSidesDelete(cur.sideOverrideFt, vi, cur.n),
                        diagOverrideFt = emptyMap(),
                        edited = true,
                    )
                }
                cur
            }
        }
        val weldedRes = PlotTopology.weld(rawUpdated, vertexTol = 5.5f, edgeTol = 5.5f, markEdited = false, passes = 2)
        val updatedPlot = weldedRes.plots.firstOrNull { it.id == selPlot.id }
        val nextSel = if (updatedPlot != null && updatedPlot.n > 0) {
            var bestI = 0
            var bestD = Float.MAX_VALUE
            for (k in 0 until updatedPlot.n) {
                val d = hypot(updatedPlot.pts[2 * k] - ox, updatedPlot.pts[2 * k + 1] - oy)
                if (d < bestD) { bestD = d; bestI = k }
            }
            updatedPlot.id to bestI
        } else null
        val juncNote = if (weldedRes.insertedJunctions > 0) " (${BanglaDigits.toBn(weldedRes.insertedJunctions.toString())} T-জংশন)" else ""
        return CornerDeleteResult(weldedRes.plots, nextSel, "কোণা বাদ ও অটো-অ্যাডজাস্ট হয়েছে$juncNote")
    }

    fun nudgeCorner(
        plots: List<Plot>,
        selCluster: List<Pair<Int, Int>>,
        selPlot: Plot,
        vi: Int,
        dx: Float,
        dy: Float,
        mapW: Float,
        mapH: Float,
    ): List<Plot> {
        val nx = (selPlot.pts[2 * vi] + dx).coerceIn(0f, mapW)
        val ny = (selPlot.pts[2 * vi + 1] + dy).coerceIn(0f, mapH)
        return PlotTopology.weld(moveCluster(plots, selCluster, nx, ny), vertexTol = 5.5f, edgeTol = 5.5f, passes = 2).plots
    }
}
