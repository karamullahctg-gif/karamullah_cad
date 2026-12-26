package com.mouza.vectorizer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mouza.vectorizer.MainViewModelPlotOpsHelper
import com.mouza.vectorizer.core.CornerEditor
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.core.PlotOps
import com.mouza.vectorizer.core.PlotTopology
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ui.theme.CadColors
import kotlin.math.abs
import kotlin.math.hypot

/**
 * একাধিক বিন্দু (চেইন: ১ → ২ → ৩…) সিলেক্ট করে একসাথে বাহু যোগ (সোজা বা L-আকৃতির ভাঁজ)
 * অথবা মাঝের সবগুলো বাহু একসাথে মুছে ফেলার সহায়ক ইঞ্জিন ও ওভারলে।
 */
internal object CadVertexChainHelper {

    /** সিলেক্ট করা পরপর বিন্দুগুলোর মাঝে যে আসল প্লট বাহুগুলো বিদ্যমান (ও লুকানো নয়) আছে, সেগুলো খুঁজে বের করে। */
    fun findChainEdges(
        plots: List<Plot>,
        chain: List<Offset>,
        tol: Float = 4.5f,
        hiddenEdges: List<Pair<Offset, Offset>> = emptyList(),
    ): List<Pair<Offset, Offset>> {
        if (chain.size < 2) return emptyList()
        val found = ArrayList<Pair<Offset, Offset>>()
        for (k in 0 until chain.size - 1) {
            val a = chain[k]; val b = chain[k + 1]
            if (hiddenEdges.isNotEmpty() && isEdgeHidden(a, b, hiddenEdges, tol + 1f)) continue
            val hasEdge = plots.any { pl ->
                val n = pl.n
                (0 until n).any { i ->
                    val j = (i + 1) % n
                    val px = pl.pts[2 * i]; val py = pl.pts[2 * i + 1]
                    val qx = pl.pts[2 * j]; val qy = pl.pts[2 * j + 1]
                    val match = (hypot(px - a.x, py - a.y) <= tol && hypot(qx - b.x, qy - b.y) <= tol) ||
                        (hypot(px - b.x, py - b.y) <= tol && hypot(qx - a.x, qy - a.y) <= tol)
                    match && (hiddenEdges.isEmpty() || !isEdgeHidden(Offset(px, py), Offset(qx, qy), hiddenEdges, 3.0f))
                }
            }
            if (hasEdge) found.add(a to b)
        }
        return found
    }

    fun isEdgeHidden(a: Offset, b: Offset, hiddenEdges: List<Pair<Offset, Offset>>, tol: Float = 2.5f): Boolean =
        hiddenEdges.any { sameEdge(it, a to b, tol) }

    data class RestoreHiddenResult(
        val remainingHidden: List<Pair<Offset, Offset>>,
        val remainingPairs: List<Pair<Offset, Offset>>,
        val restoredEdges: List<Pair<Offset, Offset>>,
    )

    fun restoreHiddenEdges(
        hiddenEdges: List<Pair<Offset, Offset>>,
        chain: List<Offset>,
        tol: Float = 8f,
    ): RestoreHiddenResult {
        val pairs = chain.zipWithNext()
        if (hiddenEdges.isEmpty() || pairs.isEmpty()) return RestoreHiddenResult(hiddenEdges, pairs, emptyList())
        val remHidden = ArrayList<Pair<Offset, Offset>>(hiddenEdges)
        val remPairs = ArrayList<Pair<Offset, Offset>>()
        val restored = ArrayList<Pair<Offset, Offset>>()
        for (pair in pairs) {
            val idx = remHidden.indexOfFirst { sameEdge(it, pair, tol) }
            if (idx >= 0) { restored.add(remHidden.removeAt(idx)) } else remPairs.add(pair)
        }
        return RestoreHiddenResult(remHidden, remPairs, restored)
    }

    fun addEdgesForPairs(
        plots: List<Plot>,
        dags: List<DagNumber>,
        pairs: List<Pair<Offset, Offset>>,
        snapTolPx: Float,
        initialNextId: Int,
        ftPerPx: Double,
    ): MainViewModelPlotOpsHelper.BatchUpdateResult {
        var curPlots = plots
        var nextId = initialNextId
        var addedSegs = 0
        var lastErr = "বিন্দুগুলো প্লটের সীমানায় রেখে চেষ্টা করুন"
        for ((a, b) in pairs) {
            val res = MainViewModelPlotOpsHelper.computeDrawEdge(curPlots, dags, a.x, a.y, b.x, b.y, snapTolPx, nextId, ftPerPx, autoWeld = false)
            if (res.updated != null) {
                curPlots = res.updated
                nextId = (curPlots.maxOfOrNull { it.id } ?: nextId) + 1
                addedSegs++
            } else {
                lastErr = res.message
            }
        }
        if (addedSegs == 0) return MainViewModelPlotOpsHelper.BatchUpdateResult(null, lastErr)
        return MainViewModelPlotOpsHelper.BatchUpdateResult(curPlots, "✓ ${BanglaDigits.toBn(addedSegs.toString())}টি নতুন বাহু মিলে গেছে")
    }

    data class AddOrRestoreResult(
        val updatedPlots: List<Plot>?,
        val freePoints: List<Offset>,
        val unmatchedEdges: List<Pair<Offset, Offset>>,
        val hiddenEdges: List<Pair<Offset, Offset>>,
        val message: String,
        val changed: Boolean,
    )

    fun addOrRestoreChain(
        plots: List<Plot>,
        dags: List<DagNumber>,
        chain: List<Offset>,
        snapTolPx: Float,
        ftPerPx: Double,
        existingFree: List<Offset>,
        existingRed: List<Pair<Offset, Offset>>,
        existingHidden: List<Pair<Offset, Offset>>,
    ): AddOrRestoreResult {
        val nextId = (plots.maxOfOrNull { it.id } ?: -1) + 1
        val rest = restoreHiddenEdges(existingHidden, chain, tol = maxOf(snapTolPx, 6f))
        if (rest.restoredEdges.isNotEmpty()) {
            var red = existingRed
            for ((a, b) in rest.restoredEdges) {
                red = clearNearUnmatched(clearNearUnmatched(red, a.x, a.y, 8f), b.x, b.y, 8f)
            }
            val rn = BanglaDigits.toBn(rest.restoredEdges.size.toString())
            if (rest.remainingPairs.isEmpty()) {
                return AddOrRestoreResult(null, existingFree, red, rest.remainingHidden, "✓ ${rn}টি বাহু আবার যুক্ত করা হয়েছে", true)
            }
            val r = addEdgesForPairs(plots, dags, rest.remainingPairs, snapTolPx, nextId, ftPerPx)
            if (r.updated != null) {
                for (pt in chain) red = clearNearUnmatched(red, pt.x, pt.y, 8f)
                return AddOrRestoreResult(r.updated, pruneAttachedPoints(existingFree, r.updated), red, rest.remainingHidden, "✓ ${rn}টি বাহু ফিরে এসেছে · ${r.message}", true)
            }
            return AddOrRestoreResult(null, existingFree, mergeUnmatchedEdges(red, rest.remainingPairs), rest.remainingHidden, "✓ ${rn}টি বাহু ফিরে এসেছে · বাকিটি মেলেনি", true)
        }
        val r = addEdgesAlongChain(plots, dags, chain, snapTolPx, nextId, ftPerPx)
        return if (r.updated != null) {
            var red = existingRed; for (pt in chain) red = clearNearUnmatched(red, pt.x, pt.y, 8f)
            AddOrRestoreResult(r.updated, pruneAttachedPoints(existingFree, r.updated), red, existingHidden, r.message, true)
        } else {
            AddOrRestoreResult(null, existingFree, mergeUnmatchedEdges(existingRed, chain.zipWithNext()), existingHidden, "! বাহু মেলেনি — লাল বাহু দেখে ঠিক করুন", false)
        }
    }

    /**
     * একাধিক বিন্দু বরাবর নতুন বাহু যোগ:
     * ১) যদি ৩+ বিন্দু হয় এবং শুরু ও শেষ বিন্দু একই প্লটের সীমানায় থাকে আর মাঝের বিন্দুগুলো ভেতরে থাকে,
     *    তবে ওই সম্পূর্ণ ভাঁজযুক্ত (bent/L-shape) রেখা বরাবর প্লটটিকে ২ ভাগ করে।
     * ২) নতুবা প্রতিটি পরপর জোড়া বিন্দু বরাবর বাহু যোগ করে ও সবশেষে জালটি (weld) মিলিয়ে দেয়।
     */
    fun addEdgesAlongChain(
        plots: List<Plot>,
        dags: List<DagNumber>,
        chain: List<Offset>,
        snapTolPx: Float,
        initialNextId: Int,
        ftPerPx: Double,
    ): MainViewModelPlotOpsHelper.BatchUpdateResult {
        if (chain.size < 2) return MainViewModelPlotOpsHelper.BatchUpdateResult(null, "কমপক্ষে ২টি বিন্দু বাছাই করুন")

        if (chain.size >= 3) {
            val bentRes = trySplitSinglePlotByPolyline(plots, dags, chain, snapTolPx, initialNextId, ftPerPx)
            if (bentRes != null) return bentRes
        }

        var curPlots = plots
        var nextId = initialNextId
        var addedSegs = 0
        var lastErr = "বিন্দুগুলো প্লটের সীমানায় রেখে চেষ্টা করুন"
        for (k in 0 until chain.size - 1) {
            val a = chain[k]; val b = chain[k + 1]
            val res = MainViewModelPlotOpsHelper.computeDrawEdge(curPlots, dags, a.x, a.y, b.x, b.y, snapTolPx, nextId, ftPerPx, autoWeld = false)
            if (res.updated != null) {
                curPlots = res.updated
                nextId = (curPlots.maxOfOrNull { it.id } ?: nextId) + 1
                addedSegs++
            } else {
                lastErr = res.message
            }
        }
        if (addedSegs == 0) return MainViewModelPlotOpsHelper.BatchUpdateResult(null, lastErr)
        val msg = "✓ ${BanglaDigits.toBn(addedSegs.toString())}টি নতুন বাহু মিলে গেছে"
        return MainViewModelPlotOpsHelper.BatchUpdateResult(curPlots, msg)
    }

    private fun trySplitSinglePlotByPolyline(
        plots: List<Plot>,
        dags: List<DagNumber>,
        chain: List<Offset>,
        snapTolPx: Float,
        nextId: Int,
        ftPerPx: Double,
    ): MainViewModelPlotOpsHelper.BatchUpdateResult? {
        val start = chain.first(); val end = chain.last()
        val mids = chain.subList(1, chain.lastIndex)
        val reach = maxOf(snapTolPx * 1.6f, 10f)
        val candidate = plots.firstOrNull { pl ->
            mids.all { PlotMeasure.contains(pl.pts, it.x, it.y) } &&
                hypot(PlotOps.project(pl.pts, start.x, start.y, reach).x - start.x, PlotOps.project(pl.pts, start.x, start.y, reach).y - start.y) <= reach &&
                hypot(PlotOps.project(pl.pts, end.x, end.y, reach).x - end.x, PlotOps.project(pl.pts, end.x, end.y, reach).y - end.y) <= reach
        } ?: return null

        val pa = PlotOps.project(candidate.pts, start.x, start.y, reach)
        val pb = PlotOps.project(candidate.pts, end.x, end.y, reach)
        val (polyA, polyB) = splitByPolyline(candidate.pts, pa, pb, mids) ?: return null
        var d1 = PlotOps.dagsInside(polyA, dags)
        val d2 = PlotOps.dagsInside(polyB, dags)
        if (d1.isEmpty() && d2.isEmpty()) d1 = candidate.dag
        val p1 = candidate.copy(
            pts = polyA, dag = d1, kind = MainViewModelPlotOpsHelper.kindOf(polyA, d1),
            sideOverrideFt = emptyMap(), diagOverrideFt = emptyMap(), edited = true,
        )
        val p2 = Plot(nextId, polyB, d2, MainViewModelPlotOpsHelper.kindOf(polyB, d2), edited = true)
        val raw = plots.flatMap { if (it.id == candidate.id) listOf(p1, p2) else listOf(it) }
        val msg = "✓ ভাঁজযুক্ত বাহু মিলে গেছে: ${MainViewModelPlotOpsHelper.formatDec(PlotMeasure.measure(p1, ftPerPx).decimal)} + ${MainViewModelPlotOpsHelper.formatDec(PlotMeasure.measure(p2, ftPerPx).decimal)} শতাংশ"
        return MainViewModelPlotOpsHelper.BatchUpdateResult(raw, msg)
    }

    private fun splitByPolyline(
        pts: FloatArray,
        a: PlotOps.EdgePoint,
        b: PlotOps.EdgePoint,
        interior: List<Offset>,
    ): Pair<FloatArray, FloatArray>? {
        val n = pts.size / 2
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        var ia = -1; var ib = -1
        for (e in 0 until n) {
            xs.add(pts[2 * e]); ys.add(pts[2 * e + 1])
            if (a.t == 0f && a.edge == e) ia = xs.size - 1
            if (b.t == 0f && b.edge == e) ib = xs.size - 1
            val onThis = listOfNotNull(
                a.takeIf { it.t > 0f && it.edge == e }?.let { it to true },
                b.takeIf { it.t > 0f && it.edge == e }?.let { it to false },
            ).sortedBy { it.first.t }
            for ((p, isA) in onThis) {
                xs.add(p.x); ys.add(p.y)
                if (isA) ia = xs.size - 1 else ib = xs.size - 1
            }
        }
        if (ia < 0 || ib < 0 || ia == ib) return null
        val m = xs.size
        fun buildRing(from: Int, to: Int, midPts: List<Offset>): FloatArray {
            val out = ArrayList<Float>()
            var k = from
            while (true) { out.add(xs[k]); out.add(ys[k]); if (k == to) break; k = (k + 1) % m }
            for (pt in midPts) { out.add(pt.x); out.add(pt.y) }
            return out.toFloatArray()
        }
        val p1 = buildRing(ia, ib, interior.asReversed())
        val p2 = buildRing(ib, ia, interior)
        if (p1.size < 6 || p2.size < 6) return null
        val origArea = PlotMeasure.shoelacePx(pts)
        val a1 = PlotMeasure.shoelacePx(p1); val a2 = PlotMeasure.shoelacePx(p2)
        if (a1 < 1.0 || a2 < 1.0) return null
        if (abs(a1 + a2 - origArea) > 0.015 * origArea + 2.0) return null
        return p1 to p2
    }

    /** সিলেক্ট করা পরপর বিন্দুগুলোর মাঝের সব বাহু একসাথে মুছে ফেলা এবং শুধু সত্যিই একা হয়ে যাওয়া বিন্দুগুলো বের করা। */
    fun deleteEdgesAlongChain(
        plots: List<Plot>,
        chain: List<Offset>,
        hitTolPx: Float,
        ftPerPx: Double,
    ): MainViewModelPlotOpsHelper.BatchUpdateResult {
        if (chain.size < 2) return MainViewModelPlotOpsHelper.BatchUpdateResult(null, "কমপক্ষে ২টি বিন্দু বাছাই করুন")
        var curPlots = plots
        var removed = 0
        val tol = hitTolPx.coerceIn(6.0f, 22.0f)
        for (k in 0 until chain.size - 1) {
            val a = chain[k]; val b = chain[k + 1]
            val mx = (a.x + b.x) * 0.5f; val my = (a.y + b.y) * 0.5f
            val res = MainViewModelPlotOpsHelper.computeDeleteEdgeAt(curPlots, mx, my, tol, { null }, ftPerPx, autoWeld = false)
            if (res.updated != null) {
                curPlots = res.updated
                removed++
            }
        }
        if (removed == 0) return MainViewModelPlotOpsHelper.BatchUpdateResult(null, "সিলেক্ট করা বিন্দুগুলোর মাঝে মোছার মতো বাহু পাওয়া যায়নি")
        val msg = "${BanglaDigits.toBn(removed.toString())}টি বাহু মুছে ফেলা হয়েছে"
        return MainViewModelPlotOpsHelper.BatchUpdateResult(curPlots, msg)
    }

    data class DeleteOrHideResult(
        val updatedPlots: List<Plot>?,
        val freePoints: List<Offset>,
        val hiddenEdges: List<Pair<Offset, Offset>>,
        val message: String,
        val changed: Boolean,
    )

    private fun findMatchingPlotEdges(
        plots: List<Plot>,
        a: Offset,
        b: Offset,
        tol: Float,
    ): List<Pair<Int, Pair<Offset, Offset>>> {
        val exact = ArrayList<Pair<Int, Pair<Offset, Offset>>>()
        val mx = (a.x + b.x) * 0.5f; val my = (a.y + b.y) * 0.5f
        for (pl in plots) {
            val pts = pl.pts; val n = pl.n
            var bestD = Float.MAX_VALUE
            var bestSeg: Pair<Offset, Offset>? = null
            for (i in 0 until n) {
                val j = (i + 1) % n
                val px = pts[2 * i]; val py = pts[2 * i + 1]
                val qx = pts[2 * j]; val qy = pts[2 * j + 1]
                val d1 = hypot(px - a.x, py - a.y) + hypot(qx - b.x, qy - b.y)
                val d2 = hypot(px - b.x, py - b.y) + hypot(qx - a.x, qy - a.y)
                val endOk = (hypot(px - a.x, py - a.y) <= tol && hypot(qx - b.x, qy - b.y) <= tol) ||
                    (hypot(px - b.x, py - b.y) <= tol && hypot(qx - a.x, qy - a.y) <= tol)
                if (endOk) {
                    val d = minOf(d1, d2)
                    if (d < bestD) { bestD = d; bestSeg = Offset(px, py) to Offset(qx, qy) }
                }
            }
            if (bestSeg != null) exact.add(pl.id to bestSeg)
        }
        if (exact.isNotEmpty()) return exact
        val nearMid = ArrayList<Pair<Int, Pair<Offset, Offset>>>()
        for (pl in plots) {
            val pts = pl.pts; val n = pl.n
            if (n < 2) continue
            val (edgeIdx, dist) = CornerEditor.nearestEdge(pts, mx, my)
            if (dist <= tol && edgeIdx in 0 until n) {
                val j = (edgeIdx + 1) % n
                nearMid.add(pl.id to (Offset(pts[2 * edgeIdx], pts[2 * edgeIdx + 1]) to Offset(pts[2 * j], pts[2 * j + 1])))
            }
        }
        return nearMid
    }

    /**
     * Option 2:
     * - দুইটি প্লটের মাঝের সাধারণ বাহু হলে আগের মতোই দুই প্লট জোড়া লাগিয়ে দেয় (computeDeleteEdgeAt)।
     * - একটি মাত্র প্লটের বাইরের বাহু হলে কোনো বিন্দু না সরিয়ে ও ক্ষেত্রফল অপরিবর্তিত রেখে শুধু রেখাটি লুকিয়ে রাখে।
     */
    fun deleteEdgesOrHide(
        plots: List<Plot>,
        chain: List<Offset>,
        hitTolPx: Float,
        ftPerPx: Double,
        existingFree: List<Offset>,
        existingHidden: List<Pair<Offset, Offset>>,
    ): DeleteOrHideResult {
        if (chain.size < 2) {
            return DeleteOrHideResult(null, existingFree, existingHidden, "কমপক্ষে ২টি বিন্দু বাছাই করুন", false)
        }
        val safeTol = hitTolPx.coerceIn(6.0f, 22.0f)
        var curPlots = plots
        val nextHidden = ArrayList<Pair<Offset, Offset>>(existingHidden)
        val candidates = ArrayList<Offset>(chain.size + 4)
        for (pt in chain) candidates.add(pt)
        var mergedCount = 0
        var hiddenCount = 0
        var alreadyHidden = 0
        for (k in 0 until chain.size - 1) {
            val a = chain[k]; val b = chain[k + 1]
            val matches = findMatchingPlotEdges(curPlots, a, b, safeTol)
            if (matches.isEmpty()) continue
            val uniquePlotIds = matches.map { it.first }.toSet()
            val refEdge = matches[0].second
            if (isEdgeHidden(refEdge.first, refEdge.second, nextHidden, 2.5f)) {
                alreadyHidden++
                continue
            }
            if (uniquePlotIds.size >= 2) {
                val mx = (refEdge.first.x + refEdge.second.x) * 0.5f
                val my = (refEdge.first.y + refEdge.second.y) * 0.5f
                val res = MainViewModelPlotOpsHelper.computeDeleteEdgeAt(curPlots, mx, my, safeTol, { null }, ftPerPx, autoWeld = false)
                if (res.updated != null) {
                    curPlots = res.updated
                    candidates.add(refEdge.first); candidates.add(refEdge.second)
                    nextHidden.removeAll { sameEdge(it, refEdge, 2.5f) }
                    mergedCount++
                }
            } else {
                // বাইরের একক বাহু: কোনো বিন্দু না সরিয়ে ও প্লট বিকৃত না করে শুধু লাইনটি লুকানো
                nextHidden.add(refEdge)
                hiddenCount++
            }
        }
        val changed = mergedCount > 0 || hiddenCount > 0
        if (!changed) {
            val msg = if (alreadyHidden > 0) "এই বাহুটি আগেই মুছে ফেলা হয়েছে" else "সিলেক্ট করা বিন্দুগুলোর মাঝে মোছার মতো বাহু পাওয়া যায়নি"
            return DeleteOrHideResult(null, existingFree, existingHidden, msg, false)
        }
        val updated = if (mergedCount > 0) curPlots else null
        val nextFree = if (updated != null) mergeIsolatedPoints(existingFree, candidates, updated) else existingFree
        val addedFree = if (updated != null) (nextFree.size - pruneAttachedPoints(existingFree, updated).size).coerceAtLeast(0) else 0
        val msg = when {
            mergedCount > 0 && hiddenCount > 0 -> "${BanglaDigits.toBn(mergedCount.toString())}টি জোড়া, ${BanglaDigits.toBn(hiddenCount.toString())}টি বাহু মুছেছে (কোনো বিন্দু সরেনি)"
            hiddenCount > 0 -> "${BanglaDigits.toBn(hiddenCount.toString())}টি বাহু মুছে ফেলা হয়েছে (কোনো বিন্দু সরেনি)"
            addedFree > 0 -> "${BanglaDigits.toBn(mergedCount.toString())}টি জোড়া বাহু মুছে ফেলা হয়েছে · ${BanglaDigits.toBn(addedFree.toString())}টি একা বিন্দু রাখা হয়েছে"
            else -> "${BanglaDigits.toBn(mergedCount.toString())}টি জোড়া বাহু মুছে ফেলা হয়েছে"
        }
        return DeleteOrHideResult(updated, nextFree, nextHidden, msg, true)
    }

    fun mergeIsolatedPoints(existingFree: List<Offset>, candidates: List<Offset>, plots: List<Plot>, tol: Float = 4.0f): List<Offset> {
        val out = ArrayList<Offset>(pruneAttachedPoints(existingFree, plots, tol))
        for (pt in candidates) {
            if (isAttachedToAnyPlot(pt, plots, tol)) continue
            if (out.any { hypot(it.x - pt.x, it.y - pt.y) <= 3.5f }) continue
            out.add(pt)
        }
        return out
    }

    fun pruneAttachedPoints(freePoints: List<Offset>, plots: List<Plot>, tol: Float = 4.0f): List<Offset> {
        if (freePoints.isEmpty()) return emptyList()
        return freePoints.filterNot { isAttachedToAnyPlot(it, plots, tol) }
    }

    private fun isAttachedToAnyPlot(pt: Offset, plots: List<Plot>, tol: Float): Boolean {
        for (pl in plots) {
            val pts = pl.pts; val n = pl.n
            for (i in 0 until n) {
                if (hypot(pts[2 * i] - pt.x, pts[2 * i + 1] - pt.y) <= tol) return true
            }
            if (n >= 2 && CornerEditor.nearestEdge(pts, pt.x, pt.y).second <= (tol - 0.5f).coerceAtLeast(2.0f)) return true
        }
        return false
    }

    fun toggleChainPoint(chain: List<Offset>, pt: Offset, tol: Float = 3.5f): List<Offset> {
        val idx = chain.indexOfFirst { hypot(it.x - pt.x, it.y - pt.y) <= tol }
        return if (idx >= 0) chain.filterIndexed { i, _ -> i != idx } else chain + pt
    }

    fun hitFreePoint(pos: Offset, freePoints: List<Offset>, vp: CadDrawViewport, hitPx: Float): Offset? {
        var best: Offset? = null
        var bestD = hitPx
        for (pt in freePoints) {
            val d = hypot(vp.toScreenX(pt.x) - pos.x, vp.toScreenY(pt.y) - pos.y)
            if (d <= bestD) { bestD = d; best = pt }
        }
        return best
    }

    fun drawFreePoints(scope: DrawScope, vp: CadDrawViewport, freePoints: List<Offset>) {
        if (freePoints.isEmpty()) return
        val accent = CadColors.Amber
        for (pt in freePoints) {
            val sc = Offset(vp.toScreenX(pt.x), vp.toScreenY(pt.y))
            scope.drawCircle(accent.copy(alpha = 0.22f), 17f, sc)
            scope.drawCircle(Color.White, 10f, sc)
            scope.drawCircle(accent, 9f, sc, style = Stroke(width = 3f))
            scope.drawCircle(accent, 4f, sc)
        }
    }

    data class JoinFeedback(val unmatched: List<Pair<Offset, Offset>>, val toast: String)

    private fun nearDistToOtherPlots(px: Float, py: Float, plots: List<Plot>, excludeIds: Set<Int>, maxSearch: Float = 20f): Float {
        var best = Float.MAX_VALUE
        for (pl in plots) {
            if (pl.id in excludeIds) continue
            val pts = pl.pts; val n = pl.n
            for (i in 0 until n) {
                val vx = pts[2 * i]; val vy = pts[2 * i + 1]
                if (abs(vx - px) <= maxSearch && abs(vy - py) <= maxSearch) {
                    val d = hypot(vx - px, vy - py)
                    if (d < best) best = d
                }
            }
            if (n >= 2) {
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    val ax = pts[2 * i]; val ay = pts[2 * i + 1]
                    val bx = pts[2 * j]; val by = pts[2 * j + 1]
                    if (px < minOf(ax, bx) - maxSearch || px > maxOf(ax, bx) + maxSearch ||
                        py < minOf(ay, by) - maxSearch || py > maxOf(ay, by) + maxSearch
                    ) continue
                    val d = CornerEditor.segDist(px, py, ax, ay, bx, by).first
                    if (d < best) best = d
                }
            }
        }
        return best
    }

    private fun sameEdge(e1: Pair<Offset, Offset>, e2: Pair<Offset, Offset>, tol: Float = 2.5f): Boolean =
        (hypot(e1.first.x - e2.first.x, e1.first.y - e2.first.y) <= tol && hypot(e1.second.x - e2.second.x, e1.second.y - e2.second.y) <= tol) ||
            (hypot(e1.first.x - e2.second.x, e1.first.y - e2.second.y) <= tol && hypot(e1.second.x - e2.first.x, e1.second.y - e2.first.y) <= tol)

    fun mergeUnmatchedEdges(existing: List<Pair<Offset, Offset>>, added: List<Pair<Offset, Offset>>): List<Pair<Offset, Offset>> {
        if (added.isEmpty()) return existing
        val out = ArrayList<Pair<Offset, Offset>>(existing)
        for (e in added) {
            if (hypot(e.second.x - e.first.x, e.second.y - e.first.y) < 1f) continue
            if (out.none { sameEdge(it, e) }) out.add(e)
        }
        return out
    }

    /** যে লাল বাহুগুলোর দুপ্রান্ত এখন অন্য প্লটের সাথে মিলে গেছে সেগুলো আপনাআপনি সরিয়ে দেয়। */
    fun clearNearUnmatched(existing: List<Pair<Offset, Offset>>, px: Float, py: Float, tol: Float = 6.0f): List<Pair<Offset, Offset>> {
        if (existing.isEmpty()) return emptyList()
        return existing.filterNot { (a, b) -> hypot(a.x - px, a.y - py) <= tol || hypot(b.x - px, b.y - py) <= tol }
    }

    fun checkCornerJoin(
        plots: List<Plot>,
        cluster: List<Pair<Int, Int>>,
        fx: Float,
        fy: Float,
        wasSnapped: Boolean,
        snapLabel: String,
        existingUnmatched: List<Pair<Offset, Offset>>,
        matchTol: Float = 2.2f,
        warnTol: Float = 18f,
    ): JoinFeedback {
        val excludeIds = cluster.map { it.first }.toSet()
        val bestD = nearDistToOtherPlots(fx, fy, plots, excludeIds, maxSearch = warnTol)
        val joined = wasSnapped || bestD <= matchTol
        val baseCleaned = clearNearUnmatched(existingUnmatched, fx, fy, tol = 8f)
        if (joined) {
            val msg = if (snapLabel.isNotEmpty()) "✓ মিলে গেছে$snapLabel" else "✓ পাশের প্লটের সাথে মিলে গেছে"
            return JoinFeedback(baseCleaned, msg)
        }
        if (bestD in (matchTol + 0.01f)..warnTol) {
            val adj = ArrayList<Pair<Offset, Offset>>()
            val (pid, vi) = cluster[0]
            plots.firstOrNull { it.id == pid }?.let { pl ->
                if (vi in 0 until pl.n && pl.n >= 2) {
                    val c = Offset(pl.pts[2 * vi], pl.pts[2 * vi + 1])
                    val pPrev = (vi - 1 + pl.n) % pl.n
                    val pNext = (vi + 1) % pl.n
                    adj.add(Offset(pl.pts[2 * pPrev], pl.pts[2 * pPrev + 1]) to c)
                    adj.add(c to Offset(pl.pts[2 * pNext], pl.pts[2 * pNext + 1]))
                }
            }
            return JoinFeedback(mergeUnmatchedEdges(baseCleaned, adj), "! সীমানা মেলেনি — লাল বাহু ঠিক করে মিলিয়ে নিন")
        }
        val msg = if (cluster.size > 1) "${BanglaDigits.toBn(cluster.size.toString())}টি প্লটের সাধারণ কোণা সরানো হয়েছে" else "কোণা সরানো হয়েছে"
        return JoinFeedback(baseCleaned, msg)
    }

    fun checkEdgeJoin(
        plots: List<Plot>,
        edgeHit: CadMapGestureHelper.EdgeDragCluster,
        dx: Float,
        dy: Float,
        mapW: Float,
        mapH: Float,
        existingUnmatched: List<Pair<Offset, Offset>>,
        matchTol: Float = 2.2f,
        warnTol: Float = 18f,
    ): JoinFeedback {
        val na = Offset((edgeHit.ax + dx).coerceIn(0f, mapW), (edgeHit.ay + dy).coerceIn(0f, mapH))
        val nb = Offset((edgeHit.bx + dx).coerceIn(0f, mapW), (edgeHit.by + dy).coerceIn(0f, mapH))
        val mid = Offset((na.x + nb.x) * 0.5f, (na.y + nb.y) * 0.5f)
        val excludeIds = (edgeHit.clusterA + edgeHit.clusterB).map { it.first }.toSet()
        val da = nearDistToOtherPlots(na.x, na.y, plots, excludeIds, maxSearch = warnTol)
        val db = nearDistToOtherPlots(nb.x, nb.y, plots, excludeIds, maxSearch = warnTol)
        val dm = nearDistToOtherPlots(mid.x, mid.y, plots, excludeIds, maxSearch = warnTol)
        val minD = minOf(da, db, dm)
        val cleaned = clearNearUnmatched(clearNearUnmatched(existingUnmatched, na.x, na.y, 8f), nb.x, nb.y, 8f)
        return when {
            (da <= matchTol && db <= matchTol) || dm <= matchTol ->
                JoinFeedback(cleaned, "✓ পাশের বাহুর সাথে মিলে গেছে")
            minD in (matchTol + 0.01f)..warnTol ->
                JoinFeedback(mergeUnmatchedEdges(cleaned, listOf(na to nb)), "! বাহু মেলেনি — লাল বাহু ঠিক করে মিলিয়ে নিন")
            else ->
                JoinFeedback(cleaned, "সাধারণ বাহু সরে গেছে (${BanglaDigits.toBn(edgeHit.uniquePlotCount.toString())}টি প্লট)")
        }
    }

    fun drawUnmatchedEdges(scope: DrawScope, vp: CadDrawViewport, edges: List<Pair<Offset, Offset>>) {
        if (edges.isEmpty()) return
        val red = CadColors.MapRed
        for ((a, b) in edges) {
            val sa = Offset(vp.toScreenX(a.x), vp.toScreenY(a.y))
            val sb = Offset(vp.toScreenX(b.x), vp.toScreenY(b.y))
            scope.drawLine(red.copy(alpha = 0.28f), sa, sb, strokeWidth = 12f)
            scope.drawLine(red, sa, sb, strokeWidth = 4.2f)
            scope.drawCircle(red, 5f, sa)
            scope.drawCircle(red, 5f, sb)
        }
    }

    private val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
    private val badgeTextPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 22f
        textAlign = android.graphics.Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun drawChainOverlay(
        scope: DrawScope,
        vp: CadDrawViewport,
        chain: List<Offset>,
        highlightedEdges: List<Pair<Offset, Offset>>,
        isEraseMode: Boolean,
    ) {
        if (chain.isEmpty()) return
        val accent = if (isEraseMode) CadColors.Coral else CadColors.Cyan

        // যে বাহুগুলো বিদ্যমান/মুছবে সেগুলো উজ্জ্বলভাবে হাইলাইট
        for ((a, b) in highlightedEdges) {
            val sa = Offset(vp.toScreenX(a.x), vp.toScreenY(a.y))
            val sb = Offset(vp.toScreenX(b.x), vp.toScreenY(b.y))
            scope.drawLine(accent.copy(alpha = 0.35f), sa, sb, strokeWidth = 14f)
            scope.drawLine(accent, sa, sb, strokeWidth = 4.5f)
        }

        // পরপর বিন্দুগুলোর সংযোগরেখা (ড্যাশড)
        for (k in 0 until chain.size - 1) {
            val sa = Offset(vp.toScreenX(chain[k].x), vp.toScreenY(chain[k].y))
            val sb = Offset(vp.toScreenX(chain[k + 1].x), vp.toScreenY(chain[k + 1].y))
            scope.drawLine(accent, sa, sb, strokeWidth = 3f, pathEffect = dashEffect)
        }

        // নম্বরসহ বিন্দু ব্যাজ (১, ২, ৩…)
        val nc = scope.drawContext.canvas.nativeCanvas
        val yOffset = -(badgeTextPaint.ascent() + badgeTextPaint.descent()) * 0.5f
        for (i in chain.indices) {
            val sc = Offset(vp.toScreenX(chain[i].x), vp.toScreenY(chain[i].y))
            scope.drawCircle(Color.White, 16f, sc)
            scope.drawCircle(accent, 13f, sc)
            scope.drawCircle(accent.copy(alpha = 0.25f), 20f, sc, style = Stroke(width = 2f))
            nc.drawText(BanglaDigits.toBn((i + 1).toString()), sc.x, sc.y + yOffset, badgeTextPaint)
        }
    }
}

@Composable
internal fun BoxScope.CadEraseChainBar(
    pointCount: Int,
    edgeCount: Int,
    onDelete: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        shape = RoundedCornerShape(16.dp),
        color = CadColors.PureWhite.copy(alpha = 0.97f),
        border = BorderStroke(1.2.dp, CadColors.Coral.copy(alpha = 0.65f)),
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${BanglaDigits.toBn(pointCount.toString())}টি বিন্দু বাছা",
                    color = CadColors.Coral,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    if (edgeCount > 0) "${BanglaDigits.toBn(edgeCount.toString())}টি বাহু মুছতে প্রস্তুত" else "পরের কোণায় ট্যাপ করুন",
                    color = CadColors.TextSecondary,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Button(
                onClick = onDelete,
                enabled = pointCount >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = CadColors.Coral, contentColor = CadColors.PureWhite),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("erase_chain_confirm"),
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("মুছুন", fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onClear, modifier = Modifier.testTag("erase_chain_clear")) {
                Icon(Icons.Outlined.Close, contentDescription = "বাতিল", tint = CadColors.TextSecondary)
            }
        }
    }
}
