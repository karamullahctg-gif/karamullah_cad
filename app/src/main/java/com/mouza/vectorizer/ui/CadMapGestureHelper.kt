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
        var bestPid = -1
        var bestVi = -1
        var bestD = vertexHitPx
        for (pl in list) {
            for (i in 0 until pl.n) {
                val s = worldToScreen(pl.pts[2 * i], pl.pts[2 * i + 1], mapW, mapH, z, p, vs)
                val d = hypot(s.x - pos.x, s.y - pos.y)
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
        for ((spid, svi) in CornerEditor.sharedCorners(list, bestPid, ox, oy, tol = 2.5f)) {
            cluster.add(spid to svi)
        }
        return cluster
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

    fun insertCorner(plots: List<Plot>, selPlot: Plot, edge: Int): Pair<List<Plot>, Pair<Int, Int>> {
        val j = (edge + 1) % selPlot.n
        val mx = (selPlot.pts[2 * edge] + selPlot.pts[2 * j]) * 0.5f
        val my = (selPlot.pts[2 * edge + 1] + selPlot.pts[2 * j + 1]) * 0.5f
        val updated = plots.map { pl ->
            if (pl.id == selPlot.id) {
                pl.copy(
                    pts = CornerEditor.insertOnEdge(pl.pts, edge, mx, my),
                    sideOverrideFt = CornerEditor.remapSidesInsert(pl.sideOverrideFt, edge),
                    diagOverrideFt = emptyMap(),
                    edited = true,
                )
            } else pl
        }
        return updated to (selPlot.id to (edge + 1))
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
        val weldedRes = PlotTopology.weld(rawUpdated, vertexTol = 4.5f, edgeTol = 4.5f, markEdited = false)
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
        return PlotTopology.weld(moveCluster(plots, selCluster, nx, ny), vertexTol = 4.0f, edgeTol = 4.0f).plots
    }
}
