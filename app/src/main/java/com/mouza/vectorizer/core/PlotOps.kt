package com.mouza.vectorizer.core

import kotlin.math.abs
import kotlin.math.hypot

/**
 * প্লট ভাগ করার জ্যামিতি (Android ছাড়া, আলাদা করে পরীক্ষা করা যায়)।
 *
 * ২-বিন্দু ভাগ: সীমানার ওপর দুটি বিন্দু A ও B বেছে নিলে AB সরলরেখা বরাবর প্লট দুই ভাগ হয়।
 * A/B কোনো কোণার কাছে পড়লে সেই কোণাতেই বসে (নতুন কোণা তৈরি হয় না)।
 * যাচাই: দুই অংশের ক্ষেত্রফলের যোগফল আসল ক্ষেত্রফলের সমান হতে হবে; না হলে AB প্লটের বাইরে দিয়ে
 * গেছে (অবতল প্লটে হয়), তখন ভাগ বাতিল।
 */
object PlotOps {

    /** সীমানার ওপর একটি বিন্দু: বাহু edge (কোণা edge → edge+1), t = ০..১; t = ০ মানে ঠিক কোণা edge */
    data class EdgePoint(val edge: Int, val t: Float, val x: Float, val y: Float)

    /** (x,y)-কে সীমানায় নামানো; কোনো কোণা vertexTol px-এর মধ্যে থাকলে সেই কোণা */
    fun project(pts: FloatArray, x: Float, y: Float, vertexTol: Float): EdgePoint {
        val n = pts.size / 2
        var bv = -1; var bvd = vertexTol
        for (i in 0 until n) {
            val d = hypot(pts[2 * i] - x, pts[2 * i + 1] - y)
            if (d <= bvd) { bvd = d; bv = i }
        }
        if (bv >= 0) return EdgePoint(bv, 0f, pts[2 * bv], pts[2 * bv + 1])
        val (e, _) = CornerEditor.nearestEdge(pts, x, y)
        val j = (e + 1) % n
        val (_, t) = CornerEditor.segDist(x, y, pts[2 * e], pts[2 * e + 1], pts[2 * j], pts[2 * j + 1])
        if (t <= 1e-4f) return EdgePoint(e, 0f, pts[2 * e], pts[2 * e + 1])
        if (t >= 1 - 1e-4f) return EdgePoint(j, 0f, pts[2 * j], pts[2 * j + 1])
        return EdgePoint(e, t, pts[2 * e] + t * (pts[2 * j] - pts[2 * e]), pts[2 * e + 1] + t * (pts[2 * j + 1] - pts[2 * e + 1]))
    }

    sealed interface SplitResult {
        data class Ok(val a: FloatArray, val b: FloatArray) : SplitResult
        data class Fail(val reasonBn: String) : SplitResult
    }

    fun split(pts: FloatArray, a: EdgePoint, b: EdgePoint): SplitResult {
        val n = pts.size / 2
        // কোণা ও নতুন বিন্দু মিলিয়ে নতুন তালিকা; A ও B-এর অবস্থান মনে রাখা
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        var ia = -1; var ib = -1
        for (e in 0 until n) {
            xs.add(pts[2 * e]); ys.add(pts[2 * e + 1])
            if (a.t == 0f && a.edge == e) ia = xs.size - 1
            if (b.t == 0f && b.edge == e) ib = xs.size - 1
            val onThis = listOfNotNull(a.takeIf { it.t > 0f && it.edge == e }?.let { it to true },
                b.takeIf { it.t > 0f && it.edge == e }?.let { it to false }).sortedBy { it.first.t }
            for ((p, isA) in onThis) {
                xs.add(p.x); ys.add(p.y)
                if (isA) ia = xs.size - 1 else ib = xs.size - 1
            }
        }
        if (ia < 0 || ib < 0) return SplitResult.Fail("বিন্দু সীমানায় পাওয়া যায়নি")
        if (ia == ib || (hypot(a.x - b.x, a.y - b.y) < 1f)) return SplitResult.Fail("দুটি বিন্দু একই জায়গায়")
        val m = xs.size
        fun chain(from: Int, to: Int): FloatArray {
            val out = ArrayList<Float>(); var k = from
            while (true) { out.add(xs[k]); out.add(ys[k]); if (k == to) break; k = (k + 1) % m }
            return out.toFloatArray()
        }
        val p1 = chain(ia, ib); val p2 = chain(ib, ia)
        if (p1.size < 6 || p2.size < 6) return SplitResult.Fail("দুটি বিন্দু একই বাহুর পাশাপাশি; ভাগ হয় না")
        val area = PlotMeasure.shoelacePx(pts)
        val a1 = PlotMeasure.shoelacePx(p1); val a2 = PlotMeasure.shoelacePx(p2)
        if (a1 < 1.0 || a2 < 1.0) return SplitResult.Fail("একটি অংশ খুব ছোট")
        if (abs(a1 + a2 - area) > 0.005 * area + 0.5)
            return SplitResult.Fail("ভাগের রেখা প্লটের বাইরে দিয়ে যাচ্ছে (অবতল প্লট)। অন্য দুটি বিন্দু বেছে নিন।")
        return SplitResult.Ok(p1, p2)
    }

    /** দুই প্লট ছোঁয়া কিনা: কোনো একটির কোণা অন্যটির সীমানার tol px-এর মধ্যে */
    fun touches(a: FloatArray, b: FloatArray, tol: Float = 2.5f): Boolean {
        fun anyNear(p: FloatArray, q: FloatArray): Boolean {
            for (i in 0 until p.size / 2) if (CornerEditor.nearestEdge(q, p[2 * i], p[2 * i + 1]).second <= tol) return true
            return false
        }
        return anyNear(a, b) || anyNear(b, a)
    }

    /** ফলাফলের কোণাকে আসল কোণায় বসানো (tol px-এর মধ্যে থাকলে), যাতে পাশের প্লটের সাথে মিল থাকে */
    fun snapToVertices(p: FloatArray, sources: List<FloatArray>, tol: Float = 2f): FloatArray {
        val out = p.copyOf()
        for (i in 0 until p.size / 2) {
            var bd = tol; var bx = Float.NaN; var by = Float.NaN
            for (s in sources) for (k in 0 until s.size / 2) {
                val d = hypot(s[2 * k] - p[2 * i], s[2 * k + 1] - p[2 * i + 1])
                if (d <= bd) { bd = d; bx = s[2 * k]; by = s[2 * k + 1] }
            }
            if (!bx.isNaN()) { out[2 * i] = bx; out[2 * i + 1] = by }
        }
        // পরপর একই কোণা হলে একটি রাখা
        val xs = ArrayList<Float>()
        for (i in 0 until out.size / 2) {
            val px = out[2 * i]; val py = out[2 * i + 1]
            if (xs.size >= 2 && xs[xs.size - 2] == px && xs[xs.size - 1] == py) continue
            xs.add(px); xs.add(py)
        }
        if (xs.size >= 4 && xs[0] == xs[xs.size - 2] && xs[1] == xs[xs.size - 1]) { xs.removeAt(xs.size - 1); xs.removeAt(xs.size - 1) }
        return xs.toFloatArray()
    }

    /** দাগ নম্বরের বক্সের কেন্দ্র যে প্লটের ভেতরে, সেই প্লটের দাগ ("/" দিয়ে একাধিক) */
    fun dagsInside(poly: FloatArray, dags: List<DagNumber>): String =
        dags.filter { it.value.isNotEmpty() && PlotMeasure.contains(poly, it.box.cx, it.box.cy) }
            .map { it.value }.distinct().joinToString("/")
}
