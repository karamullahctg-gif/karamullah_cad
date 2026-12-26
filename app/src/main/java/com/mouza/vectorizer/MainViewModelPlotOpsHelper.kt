package com.mouza.vectorizer

import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotFill
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.core.PlotOps
import com.mouza.vectorizer.core.PlotTopology
import com.mouza.vectorizer.core.Polyline
import com.mouza.vectorizer.ocr.BanglaDigits
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

internal object MainViewModelPlotOpsHelper {

    fun plotLabel(p: Plot): String =
        if (p.dag.isNotEmpty()) "দাগ ${BanglaDigits.toBn(p.dag)}" else "প্লট ${BanglaDigits.toBn(p.id.toString())}"

    fun kindOf(poly: FloatArray, dag: String): PlotKind {
        val area = PlotMeasure.shoelacePx(poly)
        var per = 0.0
        for (k in 0 until poly.size / 2) {
            val j = (k + 1) % (poly.size / 2)
            per += hypot((poly[2 * k] - poly[2 * j]).toDouble(), (poly[2 * k + 1] - poly[2 * j + 1]).toDouble())
        }
        return if (dag.isEmpty() && 2 * area / per < 8) PlotKind.STRIP else PlotKind.PLOT
    }

    fun formatDec(areaDecimal: Double): String =
        BanglaDigits.toBn(String.format(Locale.US, "%.2f", areaDecimal))

    fun plotAt(plots: List<Plot>, x: Float, y: Float): Plot? =
        plots.filter { PlotMeasure.contains(it.pts, x, y) }
            .minByOrNull { PlotMeasure.shoelacePx(it.pts) }

    fun touchingPlots(plots: List<Plot>, p: Plot): List<Plot> {
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (i in 0 until p.n) {
            x0 = minOf(x0, p.pts[2 * i]); x1 = maxOf(x1, p.pts[2 * i])
            y0 = minOf(y0, p.pts[2 * i + 1]); y1 = maxOf(y1, p.pts[2 * i + 1])
        }
        return plots.filter { q ->
            q.id != p.id && (0 until q.n).any { i -> q.pts[2 * i] in (x0 - 4)..(x1 + 4) && q.pts[2 * i + 1] in (y0 - 4)..(y1 + 4) } &&
                PlotOps.touches(p.pts, q.pts)
        }
    }

    fun findLineHit(list: List<Polyline>, x: Float, y: Float, tol: Float): Int {
        var bestIdx = -1
        var bestDist = tol
        for (i in list.indices) {
            val xy = list[i].xy
            val n = xy.size / 2
            if (n < 2) continue
            var d = Float.MAX_VALUE
            val segs = if (list[i].closed) n else n - 1
            for (k in 0 until segs) {
                val j = (k + 1) % n
                val segD = CornerEditor.segDist(x, y, xy[2 * k], xy[2 * k + 1], xy[2 * j], xy[2 * j + 1]).first
                if (segD < d) d = segD
            }
            if (d <= bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    data class BatchUpdateResult(val updated: List<Plot>?, val message: String, val metaA: Int = 0, val metaB: Int = 0)

    fun computeWeldSharedBorders(current: List<Plot>): BatchUpdateResult {
        if (current.size < 2) return BatchUpdateResult(null, "মেলানোর মতো পর্যাপ্ত প্লট নেই")
        val res = PlotTopology.weld(current, vertexTol = 6.0f, edgeTol = 6.0f, markEdited = true, passes = 2)
        if (res.changedPlots == 0) return BatchUpdateResult(null, "সব প্লটের সীমানা আগেই একক বিন্দুতে মেলানো আছে")
        val mergedBn = BanglaDigits.toBn(res.mergedVertices.toString())
        val juncBn = BanglaDigits.toBn(res.insertedJunctions.toString())
        val plotBn = BanglaDigits.toBn(res.changedPlots.toString())
        return BatchUpdateResult(res.plots, "$plotBn টি প্লটের সীমানা মেলানো হয়েছে ($mergedBn কোণা, $juncBn T-জংশন)")
    }

    fun computeStraightenPlots(current: List<Plot>, ids: Set<Int>, ftPerPx: Double): BatchUpdateResult {
        if (ids.isEmpty()) return BatchUpdateResult(null, "")
        val maxOffPx = (0.5 / ftPerPx).toFloat().coerceIn(0.8f, 3f)
        var changedPlots = 0
        var removedCorners = 0
        val updated = current.map { p ->
            if (p.id !in ids || p.n <= 3) p
            else {
                val (np, _) = CornerEditor.removeCollinear(p.pts, maxOffPx = maxOffPx)
                val diff = p.n - np.size / 2
                if (diff > 0) {
                    changedPlots++
                    removedCorners += diff
                    p.copy(pts = np, sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
                } else p
            }
        }
        return if (changedPlots > 0) {
            BatchUpdateResult(
                updated,
                "${BanglaDigits.toBn(changedPlots.toString())}টি প্লট থেকে ${BanglaDigits.toBn(removedCorners.toString())}টি বাড়তি কোণা বাদ",
                changedPlots,
                removedCorners,
            )
        } else {
            BatchUpdateResult(null, "নির্বাচিত প্লটগুলোতে বাড়তি কোণা পাওয়া যায়নি")
        }
    }

    fun computeSetPlotsKind(current: List<Plot>, ids: Set<Int>, kind: PlotKind): BatchUpdateResult {
        if (ids.isEmpty()) return BatchUpdateResult(null, "")
        var count = 0
        val updated = current.map { p ->
            if (p.id in ids && p.kind != kind) {
                count++
                p.copy(kind = kind, edited = true)
            } else p
        }
        return if (count > 0) {
            BatchUpdateResult(updated, "${BanglaDigits.toBn(count.toString())}টি প্লট \"${kind.bn}\" করা হয়েছে")
        } else {
            BatchUpdateResult(null, "সবগুলো আগেই \"${kind.bn}\"")
        }
    }

    data class MergeResult(val updated: List<Plot>?, val message: String, val mergedId: Int?)

    fun computeMergeSelectedPlots(current: List<Plot>, ids: Set<Int>, ftPerPx: Double): MergeResult {
        if (ids.size < 2) return MergeResult(null, "কমপক্ষে ২টি প্লট বাছাই করুন", null)
        val selectedList = current.filter { it.id in ids }.toMutableList()
        if (selectedList.size < 2) return MergeResult(null, "প্লটগুলো পাওয়া যায়নি", null)
        val originalIds = selectedList.map { it.id }.toSet()
        var acc = selectedList.removeAt(0)
        var mergedCount = 1
        var progressed = true
        while (progressed && selectedList.isNotEmpty()) {
            progressed = false
            val idx = selectedList.indexOfFirst { PlotOps.touches(acc.pts, it.pts) }
            if (idx >= 0) {
                val other = selectedList[idx]
                val res = PlotFill.merge(acc.pts, other.pts)
                if (res is PlotFill.Result.Ok) {
                    val dag = (acc.dag.split("/") + other.dag.split("/")).filter { it.isNotEmpty() }.distinct().joinToString("/")
                    acc = acc.copy(pts = res.pts, dag = dag, kind = kindOf(res.pts, dag), sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
                    selectedList.removeAt(idx)
                    mergedCount++
                    progressed = true
                }
            }
        }
        if (mergedCount < 2) {
            return MergeResult(null, "নির্বাচিত প্লটগুলো পাশাপাশি ছোঁয়া নয়", null)
        }
        val leftover = selectedList.associateBy { it.id }
        val resultList = ArrayList<Plot>(current.size - mergedCount + 1)
        for (p in current) {
            when {
                p.id == acc.id -> resultList.add(acc)
                p.id in leftover -> resultList.add(p)
                p.id in originalIds -> continue
                else -> resultList.add(p)
            }
        }
        val dec = formatDec(PlotMeasure.measure(acc, ftPerPx).decimal)
        val msg = if (selectedList.isEmpty()) {
            "${BanglaDigits.toBn(mergedCount.toString())}টি প্লট জোড়া: ${plotLabel(acc)} · $dec শতাংশ"
        } else {
            "${BanglaDigits.toBn(mergedCount.toString())}টি জোড়া হলো (${BanglaDigits.toBn(selectedList.size.toString())}টি আলাদা ছিল)"
        }
        return MergeResult(resultList, msg, acc.id)
    }

    fun computeSplitPlot(
        current: List<Plot>,
        dags: List<DagNumber>,
        plot: Plot,
        a: PlotOps.EdgePoint,
        b: PlotOps.EdgePoint,
        nextId: Int,
        ftPerPx: Double,
    ): MergeResult {
        return when (val r = PlotOps.split(plot.pts, a, b)) {
            is PlotOps.SplitResult.Fail -> MergeResult(null, r.reasonBn, null)
            is PlotOps.SplitResult.Ok -> {
                var d1 = PlotOps.dagsInside(r.a, dags)
                val d2 = PlotOps.dagsInside(r.b, dags)
                if (d1.isEmpty() && d2.isEmpty()) d1 = plot.dag
                val p1 = plot.copy(pts = r.a, dag = d1, kind = kindOf(r.a, d1), sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
                val p2 = Plot(nextId, r.b, d2, kindOf(r.b, d2), edited = true)
                val updated = current.flatMap { if (it.id == plot.id) listOf(p1, p2) else listOf(it) }
                val msg = "দুই ভাগ: ${formatDec(PlotMeasure.measure(p1, ftPerPx).decimal)} + ${formatDec(PlotMeasure.measure(p2, ftPerPx).decimal)} শতাংশ"
                MergeResult(updated, msg, p1.id)
            }
        }
    }

    fun computeMergePlots(current: List<Plot>, a: Plot, bId: Int, ftPerPx: Double): MergeResult {
        val b = current.firstOrNull { it.id == bId } ?: return MergeResult(null, "দ্বিতীয় প্লট পাওয়া যায়নি", null)
        return when (val r = PlotFill.merge(a.pts, b.pts)) {
            is PlotFill.Result.Fail -> MergeResult(null, r.reasonBn, null)
            is PlotFill.Result.Ok -> {
                val dag = (a.dag.split("/") + b.dag.split("/")).filter { it.isNotEmpty() }.distinct().joinToString("/")
                val m = a.copy(pts = r.pts, dag = dag, kind = kindOf(r.pts, dag), sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
                val updated = current.filterNot { it.id == bId }.map { if (it.id == a.id) m else it }
                val dec = formatDec(PlotMeasure.measure(m, ftPerPx).decimal)
                MergeResult(updated, "জোড়া লাগানো হলো: ${plotLabel(m)} · $dec শতাংশ", m.id)
            }
        }
    }

    /** A–B রেখাংশের সাথে প্লটের সীমানার সব ছেদবিন্দু: (t, x, y) t অনুযায়ী সাজানো */
    private fun segmentPlotIntersections(
        ax: Float, ay: Float, bx: Float, by: Float, pts: FloatArray, endTol: Float,
    ): List<Triple<Float, Float, Float>> {
        val n = pts.size / 2
        val found = ArrayList<Triple<Float, Float, Float>>()
        val rx = bx - ax
        val ry = by - ay
        for (i in 0 until n) {
            val j = (i + 1) % n
            val cx = pts[2 * i]; val cy = pts[2 * i + 1]
            val sx = pts[2 * j] - cx; val sy = pts[2 * j + 1] - cy
            val denom = rx * sy - ry * sx
            if (abs(denom) < 1e-5f) continue
            val qpx = cx - ax; val qpy = cy - ay
            val t = (qpx * sy - qpy * sx) / denom
            val u = (qpx * ry - qpy * rx) / denom
            if (t in -0.02f..1.02f && u in -0.02f..1.02f) {
                val ix = ax + t.coerceIn(0f, 1f) * rx
                val iy = ay + t.coerceIn(0f, 1f) * ry
                if (found.none { hypot(it.second - ix, it.third - iy) < 2.0f }) {
                    found.add(Triple(t.coerceIn(0f, 1f), ix, iy))
                }
            }
        }
        if (CornerEditor.nearestEdge(pts, ax, ay).second <= endTol && found.none { hypot(it.second - ax, it.third - ay) < 2.0f }) {
            found.add(Triple(0f, ax, ay))
        }
        if (CornerEditor.nearestEdge(pts, bx, by).second <= endTol && found.none { hypot(it.second - bx, it.third - by) < 2.0f }) {
            found.add(Triple(1f, bx, by))
        }
        return found.sortedBy { it.first }
    }

    fun computeDrawEdge(
        current: List<Plot>,
        dags: List<DagNumber>,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
        snapTolPx: Float,
        initialNextId: Int,
        ftPerPx: Double,
        autoWeld: Boolean = true,
    ): BatchUpdateResult {
        if (hypot(bx - ax, by - ay) < 2f) {
            return BatchUpdateResult(null, "দুটি বিন্দু খুব কাছাকাছি; আরেকটু দূরে ট্যাপ করুন")
        }
        val mx = (ax + bx) * 0.5f
        val my = (ay + by) * 0.5f
        val vTol = snapTolPx.coerceIn(6f, 22f)
        val edgeReach = maxOf(snapTolPx * 1.4f, 12f)

        val candidates = ArrayList<Plot>()
        plotAt(current, mx, my)?.let { candidates.add(it) }
        for (pl in current) {
            if (candidates.any { it.id == pl.id }) continue
            val da = CornerEditor.nearestEdge(pl.pts, ax, ay).second
            val db = CornerEditor.nearestEdge(pl.pts, bx, by).second
            if (da <= edgeReach && db <= edgeReach && PlotMeasure.contains(pl.pts, mx, my)) {
                candidates.add(pl)
            }
        }

        // ১) একক প্লটের ভেতরে হলে সরাসরি প্রজেক্ট করে ভাগ
        var lastErr = "দুই বিন্দু একই প্লটের সীমানায় থাকতে হবে"
        for (plot in candidates) {
            val pa = PlotOps.project(plot.pts, ax, ay, vTol)
            val pb = PlotOps.project(plot.pts, bx, by, vTol)
            val da = hypot(pa.x - ax, pa.y - ay)
            val db = hypot(pb.x - bx, pb.y - by)
            if (da > edgeReach || db > edgeReach) {
                lastErr = "দুটি বিন্দু প্লটের কোণা বা বাহুর ওপর ট্যাপ করুন"
                continue
            }
            when (val r = PlotOps.split(plot.pts, pa, pb)) {
                is PlotOps.SplitResult.Fail -> lastErr = r.reasonBn
                is PlotOps.SplitResult.Ok -> {
                    var d1 = PlotOps.dagsInside(r.a, dags)
                    val d2 = PlotOps.dagsInside(r.b, dags)
                    if (d1.isEmpty() && d2.isEmpty()) d1 = plot.dag
                    val p1 = plot.copy(
                        pts = r.a, dag = d1, kind = kindOf(r.a, d1),
                        sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true,
                    )
                    val p2 = Plot(initialNextId, r.b, d2, kindOf(r.b, d2), edited = true)
                    val rawUpdated = current.flatMap { if (it.id == plot.id) listOf(p1, p2) else listOf(it) }
                    val welded = if (autoWeld) PlotTopology.weld(rawUpdated, vertexTol = 2.5f, edgeTol = 2.5f, markEdited = false).plots else rawUpdated
                    val msg = "নতুন বাহু যুক্ত: ${formatDec(PlotMeasure.measure(p1, ftPerPx).decimal)} + ${formatDec(PlotMeasure.measure(p2, ftPerPx).decimal)} শতাংশ"
                    return BatchUpdateResult(welded, msg)
                }
            }
        }

        // ২) একাধিক প্লটের ওপর দিয়ে লম্বা রেখা গেলে প্রতিটি ক্রস-করা প্লট একসাথে ভাগ
        var nextId = initialNextId
        val replacements = HashMap<Int, List<Plot>>()
        var splitCount = 0
        for (plot in current) {
            val hits = segmentPlotIntersections(ax, ay, bx, by, plot.pts, edgeReach)
            if (hits.size < 2) continue
            for (k in 0 until hits.size - 1) {
                val h0 = hits[k]
                val h1 = hits[k + 1]
                if (hypot(h1.second - h0.second, h1.third - h0.third) < 2.5f) continue
                val smx = (h0.second + h1.second) * 0.5f
                val smy = (h0.third + h1.third) * 0.5f
                if (!PlotMeasure.contains(plot.pts, smx, smy)) continue
                val pa = PlotOps.project(plot.pts, h0.second, h0.third, vTol)
                val pb = PlotOps.project(plot.pts, h1.second, h1.third, vTol)
                val r = PlotOps.split(plot.pts, pa, pb)
                if (r is PlotOps.SplitResult.Ok) {
                    var d1 = PlotOps.dagsInside(r.a, dags)
                    val d2 = PlotOps.dagsInside(r.b, dags)
                    if (d1.isEmpty() && d2.isEmpty()) d1 = plot.dag
                    val p1 = plot.copy(
                        pts = r.a, dag = d1, kind = kindOf(r.a, d1),
                        sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true,
                    )
                    val p2 = Plot(nextId++, r.b, d2, kindOf(r.b, d2), edited = true)
                    replacements[plot.id] = listOf(p1, p2)
                    splitCount++
                    break
                }
            }
        }
        if (splitCount > 0) {
            val rawUpdated = current.flatMap { replacements[it.id] ?: listOf(it) }
            val welded = if (autoWeld) PlotTopology.weld(rawUpdated, vertexTol = 3.0f, edgeTol = 3.0f, markEdited = false).plots else rawUpdated
            return BatchUpdateResult(welded, "${BanglaDigits.toBn(splitCount.toString())}টি প্লটে নতুন বাহু যুক্ত হয়েছে")
        }
        return BatchUpdateResult(null, lastErr)
    }

    fun computeDeleteEdgeAt(
        current: List<Plot>,
        x: Float,
        y: Float,
        hitTolPx: Float,
        snapIndexProvider: () -> CornerEditor.SnapIndex?,
        ftPerPx: Double,
        autoWeld: Boolean = true,
    ): BatchUpdateResult {
        val tol = hitTolPx.coerceAtLeast(4f)
        val hits = ArrayList<Pair<Plot, Float>>()
        for (pl in current) {
            val d = CornerEditor.nearestEdge(pl.pts, x, y).second
            if (d <= tol) hits.add(pl to d)
        }
        if (hits.isEmpty()) return BatchUpdateResult(null, "কোনো বাহু পাওয়া যায়নি—বাহুর ওপর ট্যাপ করুন")
        val sorted = hits.sortedBy { it.second }.distinctBy { it.first.id }
        if (sorted.size < 2) {
            val plot = sorted[0].first
            if (plot.n <= 3) return BatchUpdateResult(null, "ত্রিভুজ প্লটের বাইরের বাহু মোছা যায় না (কমপক্ষে ৪টি কোণা দরকার)")
            val e = CornerEditor.nearestEdge(plot.pts, x, y).first
            val j = (e + 1) % plot.n
            var mx = (plot.pts[2 * e] + plot.pts[2 * j]) * 0.5f
            var my = (plot.pts[2 * e + 1] + plot.pts[2 * j + 1]) * 0.5f
            val snapR = maxOf(tol * 2f, 10f)
            val snap = snapIndexProvider()?.snap(mx, my, snapR, excludePlot = plot.id)
            var snapLabel = ""
            if (snap != null && snap.kind != CornerEditor.SnapKind.NONE) {
                mx = snap.x
                my = snap.y
                snapLabel = " · স্ন্যাপ: ${snap.kind.bn}"
            }
            val newPts = FloatArray((plot.n - 1) * 2)
            var w = 0
            for (k in 0 until plot.n) {
                if (k == e) {
                    newPts[w++] = mx
                    newPts[w++] = my
                } else if (k == j) {
                    continue
                } else {
                    newPts[w++] = plot.pts[2 * k]
                    newPts[w++] = plot.pts[2 * k + 1]
                }
            }
            val updatedPlot = plot.copy(pts = newPts, sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true)
            val rawUpdated = current.map { if (it.id == plot.id) updatedPlot else it }
            return if (autoWeld) {
                val welded = PlotTopology.weld(rawUpdated, vertexTol = 6.0f, edgeTol = 6.0f, markEdited = false, passes = 2)
                val juncNote = if (welded.insertedJunctions > 0) " (${BanglaDigits.toBn(welded.insertedJunctions.toString())} T-জংশন)" else ""
                BatchUpdateResult(welded.plots, "বাহু মুছে পাশের বাহু জোড়া হয়েছে$snapLabel$juncNote")
            } else {
                BatchUpdateResult(rawUpdated, "বাহু মুছে পাশের বাহু জোড়া হয়েছে$snapLabel")
            }
        }
        val a = sorted[0].first
        val b = sorted[1].first
        // ডাবল বাহু (দুই প্লটের সমান্তরাল কিন্তু সামান্য ফাঁকা সীমানা) হলে প্লট জোড়া না দিয়ে আগে একক সীমানায় মেলানো
        val gapPx = edgeGapAt(a.pts, b.pts, x, y)
        if (gapPx >= 0.8f) {
            val welded = PlotTopology.weld(current, vertexTol = 7.0f, edgeTol = 7.0f, markEdited = true, passes = 2)
            val wa = welded.plots.firstOrNull { it.id == a.id }
            val wb = welded.plots.firstOrNull { it.id == b.id }
            if (wa != null && wb != null && (!wa.pts.contentEquals(a.pts) || !wb.pts.contentEquals(b.pts))) {
                val newGap = edgeGapAt(wa.pts, wb.pts, x, y)
                if (newGap <= 0.8f || newGap < gapPx - 0.5f) {
                    return BatchUpdateResult(welded.plots, "ডাবল বাহু মিলিয়ে একক সীমানা করা হয়েছে")
                }
            }
        }
        return when (val r = PlotFill.merge(a.pts, b.pts)) {
            is PlotFill.Result.Fail -> BatchUpdateResult(null, "${r.reasonBn} (আগে 'সীমানা মেলান' চেপে দেখুন)")
            is PlotFill.Result.Ok -> {
                val dag = (a.dag.split("/") + b.dag.split("/")).filter { it.isNotEmpty() }.distinct().joinToString("/")
                val merged = a.copy(
                    pts = r.pts, dag = dag, kind = kindOf(r.pts, dag),
                    sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true,
                )
                val rawUpdated = current.filterNot { it.id == b.id }.map { if (it.id == a.id) merged else it }
                val updated = if (autoWeld) PlotTopology.weld(rawUpdated, vertexTol = 5.5f, edgeTol = 5.5f, markEdited = false, passes = 2).plots else rawUpdated
                val finalMerged = updated.firstOrNull { it.id == a.id } ?: merged
                val dec = formatDec(PlotMeasure.measure(finalMerged, ftPerPx).decimal)
                BatchUpdateResult(updated, "বাহু মুছে জোড়া হলো: ${plotLabel(finalMerged)} · $dec শতাংশ")
            }
        }
    }

    private fun edgeGapAt(ptsA: FloatArray, ptsB: FloatArray, x: Float, y: Float): Float {
        val pa = nearestPointOnEdge(ptsA, x, y)
        val pb = nearestPointOnEdge(ptsB, x, y)
        return hypot(pa.first - pb.first, pa.second - pb.second)
    }

    private fun nearestPointOnEdge(pts: FloatArray, x: Float, y: Float): Pair<Float, Float> {
        val n = pts.size / 2
        val ei = CornerEditor.nearestEdge(pts, x, y).first
        val ej = (ei + 1) % n
        val ax = pts[2 * ei]; val ay = pts[2 * ei + 1]
        val bx = pts[2 * ej]; val by = pts[2 * ej + 1]
        val t = CornerEditor.segDist(x, y, ax, ay, bx, by).second
        return (ax + t * (bx - ax)) to (ay + t * (by - ay))
    }

    data class DagSyncResult(val dags: List<DagNumber>, val updatedPlots: List<Plot>?)

    fun computeUpdateDag(dags: List<DagNumber>, plots: List<Plot>, id: Int, input: String): DagSyncResult {
        val v = BanglaDigits.toEn(input)
        val updatedDags = dags.map {
            if (it.id == id) it.copy(value = v, status = com.mouza.vectorizer.core.DagStatus.EDITED, confidence = 1f, issues = emptySet()) else it
        }
        val editedDag = updatedDags.firstOrNull { it.id == id }
        val updatedPlots = if (editedDag != null) {
            val container = plots.filter { PlotMeasure.contains(it.pts, editedDag.box.cx, editedDag.box.cy) }
                .minByOrNull { PlotMeasure.shoelacePx(it.pts) }
            if (container != null) {
                val combined = updatedDags
                    .filter { it.value.isNotEmpty() && PlotMeasure.contains(container.pts, it.box.cx, it.box.cy) }
                    .map { it.value }.distinct().joinToString("/")
                if (combined != container.dag) plots.map { if (it.id == container.id) it.copy(dag = combined, edited = true) else it } else null
            } else null
        } else null
        return DagSyncResult(updatedDags, updatedPlots)
    }

    fun computeUpdatePlotDag(dags: List<DagNumber>, plots: List<Plot>, plotId: Int, input: String): DagSyncResult {
        val parts = input.split("/").map { BanglaDigits.toEn(it) }.filter { it.isNotEmpty() }
        val clean = parts.joinToString("/")
        val targetPlot = plots.firstOrNull { it.id == plotId }
        var updatedDags = dags
        if (targetPlot != null && parts.isNotEmpty()) {
            val insideIds = dags.filter { PlotMeasure.contains(targetPlot.pts, it.box.cx, it.box.cy) }.map { it.id }
            if (insideIds.size == 1 && parts.size == 1) {
                val id = insideIds[0]
                updatedDags = dags.map { d ->
                    if (d.id == id) d.copy(value = parts[0], status = com.mouza.vectorizer.core.DagStatus.EDITED, confidence = 1f, issues = emptySet()) else d
                }
            } else if (insideIds.size == parts.size && insideIds.isNotEmpty()) {
                val map = insideIds.zip(parts).toMap()
                updatedDags = dags.map { d ->
                    val nv = map[d.id]
                    if (nv != null) d.copy(value = nv, status = com.mouza.vectorizer.core.DagStatus.EDITED, confidence = 1f, issues = emptySet()) else d
                }
            }
        }
        return DagSyncResult(updatedDags, plots.map { if (it.id == plotId) it.copy(dag = clean, edited = true) else it })
    }

    fun nearestCorner(plots: List<Plot>, x: Float, y: Float, r: Float): Pair<Float, Float>? =
        plots.asSequence().flatMap { p -> (0 until p.n).asSequence().map { p.pts[2 * it] to p.pts[2 * it + 1] } }
            .map { it to kotlin.math.hypot(it.first - x, it.second - y) }
            .filter { it.second <= r }.minByOrNull { it.second }?.first
}
