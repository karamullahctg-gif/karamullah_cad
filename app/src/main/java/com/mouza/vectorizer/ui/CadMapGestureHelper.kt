package com.mouza.vectorizer.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.Plot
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
}
