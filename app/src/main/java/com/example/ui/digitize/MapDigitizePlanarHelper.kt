package com.example.ui.digitize

import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Planar GIS topology, ink-centerline wall offset, T-junction edge splitting,
 * and nested-enclave hole extraction exclusively for Map Digitize.
 */
internal object MapDigitizePlanarHelper {

    /**
     * Shifts each flood-fill inner-edge vertex outward onto the local ink border centerline.
     * Walks along the outward unit normal through contiguous inked border pixels (up to 5 px)
     * and offsets by half the measured wall thickness (clamped to <= 1.75 px).
     */
    fun shiftToWallCenterline(
        borderMask: BooleanArray,
        w: Int,
        h: Int,
        poly: List<PointFData>,
        maxOffsetPx: Float = 1.75f,
    ): List<PointFData> {
        val n = poly.size
        if (n < 3 || w < 4 || h < 4) return poly
        val signedArea = MapDigitizeStandardsHelper.signedAreaYDown(poly)
        if (abs(signedArea) < 1e-2) return poly
        // If polygon is CW on screen (signedArea > 0), outward normal of edge (dx, dy) is (dy, -dx).
        // If polygon is CCW on screen (signedArea < 0), outward normal of edge (dx, dy) is (-dy, dx).
        val outwardSign = if (signedArea > 0.0) 1.0 else -1.0

        val out = ArrayList<PointFData>(n)
        for (i in 0 until n) {
            val prev = poly[(i - 1 + n) % n]
            val cur = poly[i]
            val next = poly[(i + 1) % n]

            val n1 = edgeOutwardNormal(prev, cur, outwardSign)
            val n2 = edgeOutwardNormal(cur, next, outwardSign)
            val nxSum = n1.first + n2.first
            val nySum = n1.second + n2.second
            val nLen = hypot(nxSum, nySum)
            if (nLen < 1e-4) {
                out.add(cur)
                continue
            }
            val ux = (nxSum / nLen).toFloat()
            val uy = (nySum / nLen).toFloat()

            // Probe outward along the normal to find the inked wall run starting near the contour edge
            var inkStart = -1f
            var inkEnd = -1f
            val step = 0.5f
            var d = 0.5f
            while (d <= 5.0f) {
                val px = (cur.x + ux * d).roundToInt().coerceIn(0, w - 1)
                val py = (cur.y + uy * d).roundToInt().coerceIn(0, h - 1)
                val isInk = borderMask[py * w + px]
                if (isInk) {
                    if (inkStart < 0f) inkStart = d
                    inkEnd = d
                } else if (inkStart >= 0f) {
                    break
                }
                d += step
            }

            if (inkStart >= 0f && inkEnd >= inkStart) {
                val thickness = (inkEnd - inkStart) + step
                if (thickness in 0.5f..5.0f) {
                    val centerDist = ((inkStart + inkEnd) * 0.5f).coerceIn(0.25f, maxOffsetPx)
                    val sx = (cur.x + ux * centerDist).coerceIn(0f, (w - 1).toFloat())
                    val sy = (cur.y + uy * centerDist).coerceIn(0f, (h - 1).toFloat())
                    out.add(PointFData(sx, sy))
                    continue
                }
            }
            out.add(cur)
        }
        return if (MapDigitizeStandardsHelper.hasSelfIntersection(out)) poly else out
    }

    /**
     * Full order-independent planar topology cleanup:
     * 1. Deterministic spatially-sorted vertex-to-vertex shared corner clustering.
     * 2. T-junction edge snapping (inserting shared node onto neighbor edge when vertex hits mid-edge).
     * 3. Duplicate cleanup, CCW outer-ring winding, and OGC self-intersection flagging.
     */
    fun snapPlanarTopology(plots: List<DigitizePlot>, snapTolPx: Float): List<DigitizePlot> {
        if (plots.isEmpty()) return plots
        val afterCorners = if (plots.size >= 2 && snapTolPx > 0.5f) {
            snapCornersDeterministic(plots, snapTolPx)
        } else {
            plots
        }
        val afterTJunc = if (afterCorners.size >= 2 && snapTolPx > 0.5f) {
            snapTJunctions(afterCorners, snapTolPx * 0.92f)
        } else {
            afterCorners
        }
        return afterTJunc.map { MapDigitizeStandardsHelper.normalizeAndValidatePlot(it) }
    }

    private fun snapCornersDeterministic(plots: List<DigitizePlot>, snapTolPx: Float): List<DigitizePlot> {
        val tolSq = snapTolPx * snapTolPx
        val cellSize = snapTolPx.coerceAtLeast(1f)

        data class VertexRef(val plotIdx: Int, val vertIdx: Int, val x: Float, val y: Float)

        val unsorted = ArrayList<VertexRef>(plots.sumOf { it.points.size })
        plots.forEachIndexed { pi, plot ->
            plot.points.forEachIndexed { vi, pt ->
                unsorted.add(VertexRef(pi, vi, pt.x, pt.y))
            }
        }
        // Sort deterministically by spatial position so 3-4 plot junctions never depend on plot order
        val refs = unsorted.sortedWith(
            compareBy<VertexRef>({ floor(it.y * 2f).toInt() }, { floor(it.x * 2f).toInt() }, { it.plotIdx }, { it.vertIdx })
        )

        val buckets = HashMap<Long, MutableList<Int>>(refs.size * 2)
        refs.forEachIndexed { idx, r ->
            val key = cellKey(floor(r.x / cellSize).toInt(), floor(r.y / cellSize).toInt())
            buckets.getOrPut(key) { ArrayList(4) }.add(idx)
        }

        val visited = BooleanArray(refs.size)
        val outPoints = Array(plots.size) { i -> plots[i].points.toMutableList() }

        for (i in refs.indices) {
            if (visited[i]) continue
            visited[i] = true
            val seed = refs[i]
            val cluster = ArrayList<Int>(4).apply { add(i) }
            val seenPlots = HashSet<Int>(4).apply { add(seed.plotIdx) }

            val cx = floor(seed.x / cellSize).toInt()
            val cy = floor(seed.y / cellSize).toInt()
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val list = buckets[cellKey(cx + dx, cy + dy)] ?: continue
                    for (j in list) {
                        if (visited[j]) continue
                        val cand = refs[j]
                        if (cand.plotIdx in seenPlots) continue
                        val ddx = cand.x - seed.x
                        val ddy = cand.y - seed.y
                        if (ddx * ddx + ddy * ddy <= tolSq) {
                            visited[j] = true
                            cluster.add(j)
                            seenPlots.add(cand.plotIdx)
                        }
                    }
                }
            }
            if (cluster.size >= 2) {
                var sx = 0.0
                var sy = 0.0
                for (idx in cluster) {
                    sx += refs[idx].x
                    sy += refs[idx].y
                }
                val snapped = PointFData((sx / cluster.size).toFloat(), (sy / cluster.size).toFloat())
                for (idx in cluster) {
                    val r = refs[idx]
                    outPoints[r.plotIdx][r.vertIdx] = snapped
                }
            }
        }
        return plots.mapIndexed { idx, plot -> plot.copy(points = outPoints[idx]) }
    }

    /**
     * Resolves T-junctions ("Must Not Have Gaps/Overlaps"): when a vertex of Plot B lies within
     * [tolPx] of the interior of an edge of Plot A, snaps B's vertex onto that edge and inserts
     * the exact shared node into A's edge.
     */
    private fun snapTJunctions(plots: List<DigitizePlot>, tolPx: Float): List<DigitizePlot> {
        val tolSq = tolPx * tolPx
        val outPoints = Array(plots.size) { i -> plots[i].points.toMutableList() }
        val bounds = Array(plots.size) { i -> plots[i].bounds() }
        // Per-edge pending insertions: key=(plotIdx, edgeIdx) -> list of (t, PointFData)
        val splits = HashMap<Long, MutableList<Pair<Float, PointFData>>>()

        // Simple spatial grid of plot bounding boxes for fast neighbor lookup
        val cellSize = max(48f, tolPx * 18f)
        val boxGrid = HashMap<Long, MutableList<Int>>()
        bounds.forEachIndexed { pi, b ->
            val x0 = floor((b.left - tolPx) / cellSize).toInt()
            val x1 = floor((b.right + tolPx) / cellSize).toInt()
            val y0 = floor((b.top - tolPx) / cellSize).toInt()
            val y1 = floor((b.bottom + tolPx) / cellSize).toInt()
            for (gy in y0..y1) {
                for (gx in x0..x1) {
                    boxGrid.getOrPut(cellKey(gx, gy)) { ArrayList(6) }.add(pi)
                }
            }
        }

        val maxVertsPerPlot = 96
        for (pi in plots.indices) {
            val pts = outPoints[pi]
            if (pts.size < 3) continue
            for (vi in pts.indices) {
                val v = pts[vi]
                val neighbors = boxGrid[cellKey(floor(v.x / cellSize).toInt(), floor(v.y / cellSize).toInt())]
                    ?: continue

                var bestDistSq = tolSq
                var bestTargetPlot = -1
                var bestEdgeIdx = -1
                var bestT = 0f
                var bestProj: PointFData? = null

                for (oi in neighbors) {
                    if (oi == pi) continue
                    val ob = bounds[oi]
                    if (v.x < ob.left - tolPx || v.x > ob.right + tolPx ||
                        v.y < ob.top - tolPx || v.y > ob.bottom + tolPx
                    ) continue
                    val oPts = outPoints[oi]
                    if (oPts.size < 3 || oPts.size >= maxVertsPerPlot) continue

                    for (ei in oPts.indices) {
                        val a = oPts[ei]
                        val b = oPts[(ei + 1) % oPts.size]
                        val abx = b.x - a.x
                        val aby = b.y - a.y
                        val lenSq = abx * abx + aby * aby
                        if (lenSq < (tolPx * 2.2f) * (tolPx * 2.2f)) continue
                        val t = ((v.x - a.x) * abx + (v.y - a.y) * aby) / lenSq
                        // Strictly interior to the edge (endpoints already handled by corner snap)
                        if (t !in 0.04f..0.96f) continue
                        val px = a.x + t * abx
                        val py = a.y + t * aby
                        val dx = v.x - px
                        val dy = v.y - py
                        val dSq = dx * dx + dy * dy
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq
                            bestTargetPlot = oi
                            bestEdgeIdx = ei
                            bestT = t
                            bestProj = PointFData(px, py)
                        }
                    }
                }

                if (bestTargetPlot >= 0 && bestProj != null && bestDistSq > 0.02f) {
                    outPoints[pi][vi] = bestProj
                    val key = cellKey(bestTargetPlot, bestEdgeIdx)
                    val list = splits.getOrPut(key) { ArrayList(2) }
                    if (list.none { abs(it.first - bestT) < 0.03f }) {
                        list.add(bestT to bestProj)
                    }
                }
            }
        }

        // Apply edge splits back-to-front per plot so indices stay exact
        val splitsByPlot = HashMap<Int, MutableList<Pair<Int, List<Pair<Float, PointFData>>>>>()
        splits.forEach { (key, list) ->
            val pi = (key ushr 32).toInt()
            val ei = key.toInt()
            splitsByPlot.getOrPut(pi) { ArrayList() }.add(ei to list)
        }
        splitsByPlot.forEach { (pi, edgeSplits) ->
            val pts = outPoints[pi]
            edgeSplits.sortedByDescending { it.first }.forEach { (ei, inserts) ->
                if (pts.size + inserts.size <= maxVertsPerPlot && ei in pts.indices) {
                    val sortedPts = inserts.sortedByDescending { it.first }.map { it.second }
                    val insertPos = ei + 1
                    for (pt in sortedPts) {
                        pts.add(insertPos, pt)
                    }
                }
            }
        }

        return plots.mapIndexed { idx, plot -> plot.copy(points = outPoints[idx]) }
    }

    /**
     * Detects enclosed nested plots / ponds (enclaves) and attaches each direct child's CW ring
     * as a hole on its immediate smallest enclosing parent plot so totalDecimal never double-counts.
     */
    fun attachNestedPlotHoles(plots: List<DigitizePlot>): List<DigitizePlot> {
        if (plots.size < 2) return plots
        val grossAreas = DoubleArray(plots.size) { i -> plots[i].grossAreaSqPx() }
        val bounds = Array(plots.size) { i -> plots[i].bounds() }
        val centroids = Array(plots.size) { i -> plots[i].centroid() }
        val directHoles = Array(plots.size) { ArrayList<List<PointFData>>() }

        for (ci in plots.indices) {
            val child = plots[ci]
            if (child.points.size < 3) continue
            val cArea = grossAreas[ci]
            if (cArea < 1.0) continue
            val cb = bounds[ci]
            val cc = centroids[ci]

            var bestParent = -1
            var bestParentArea = Double.MAX_VALUE

            for (pi in plots.indices) {
                if (pi == ci) continue
                val pArea = grossAreas[pi]
                if (pArea <= cArea * 1.18 || pArea >= bestParentArea) continue
                val pb = bounds[pi]
                if (cb.left < pb.left || cb.right > pb.right || cb.top < pb.top || cb.bottom > pb.bottom) continue
                val parent = plots[pi]
                if (!MapDigitizeGeometryHelper.isPointInPolygon(parent.points, cc.x, cc.y)) continue

                // Confirm >= 85% of child vertices are strictly inside parent to avoid tangent neighbors
                val insideCount = child.points.count {
                    MapDigitizeGeometryHelper.isPointInPolygon(parent.points, it.x, it.y)
                }
                if (insideCount.toFloat() / child.points.size.toFloat() >= 0.85f) {
                    bestParent = pi
                    bestParentArea = pArea
                }
            }

            if (bestParent >= 0) {
                directHoles[bestParent].add(
                    MapDigitizeStandardsHelper.ensureCwYUp(child.points)
                )
            }
        }

        return plots.mapIndexed { idx, plot ->
            plot.copy(holes = directHoles[idx])
        }
    }

    private fun edgeOutwardNormal(a: PointFData, b: PointFData, outwardSign: Double): Pair<Double, Double> {
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val len = hypot(dx, dy)
        if (len < 1e-4) return 0.0 to 0.0
        return (dy * outwardSign / len) to (-dx * outwardSign / len)
    }

    private fun cellKey(cx: Int, cy: Int): Long =
        (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFFFFFFL)
}
