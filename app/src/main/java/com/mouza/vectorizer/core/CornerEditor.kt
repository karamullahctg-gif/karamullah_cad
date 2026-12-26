package com.mouza.vectorizer.core

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot

/**
 * কোণা এডিটের সব হিসাব (Android ছাড়া, তাই আলাদা করে পরীক্ষা করা যায়)।
 *
 *  - কোনো বাহুর নির্দিষ্ট বিন্দুতে নতুন কোণা বসানো
 *  - কোণা যোগ/বাদ দিলে হাতে দেওয়া বাহুর মাপ ঠিক জায়গায় সরিয়ে রাখা (সব মুছে না ফেলে)
 *  - সোজা রেখার ওপর বাড়তি কোণা বাদ
 *  - স্ন্যাপ: কাছের রেখার সংযোগস্থল, অন্য প্লটের কোণা, বা রেখার ওপরের বিন্দুতে বসানো
 *  - পাশের প্লটের একই কোণা খুঁজে একসাথে সরানো
 */
object CornerEditor {

    private fun x(p: FloatArray, i: Int) = p[2 * i]
    private fun y(p: FloatArray, i: Int) = p[2 * i + 1]

    /** বিন্দু থেকে AB রেখাংশের দূরত্ব ও t (০..১) */
    fun segDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Pair<Float, Float> {
        val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy
        val t = if (l2 <= 1e-9f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy)) to t
    }

    /** সবচেয়ে কাছের বাহু: (বাহুর নম্বর, দূরত্ব px) */
    fun nearestEdge(pts: FloatArray, px: Float, py: Float): Pair<Int, Float> {
        val n = pts.size / 2; var best = -1; var bd = Float.MAX_VALUE
        for (i in 0 until n) {
            val j = (i + 1) % n
            val d = segDist(px, py, x(pts, i), y(pts, i), x(pts, j), y(pts, j)).first
            if (d < bd) { bd = d; best = i }
        }
        return best to bd
    }

    /** বাহু `edge` (কোণা edge → edge+1)-এর ওপর (px,py) বিন্দুতে নতুন কোণা; নতুন কোণার নম্বর edge+1 */
    fun insertOnEdge(pts: FloatArray, edge: Int, px: Float, py: Float): FloatArray {
        val n = pts.size / 2
        val out = FloatArray(pts.size + 2); var w = 0
        for (k in 0 until n) {
            out[w++] = pts[2 * k]; out[w++] = pts[2 * k + 1]
            if (k == edge) { out[w++] = px; out[w++] = py }
        }
        return out
    }

    fun deleteVertex(pts: FloatArray, v: Int): FloatArray {
        val n = pts.size / 2
        val out = FloatArray(pts.size - 2); var w = 0
        for (k in 0 until n) if (k != v) { out[w++] = pts[2 * k]; out[w++] = pts[2 * k + 1] }
        return out
    }

    /** একই কাজ পাশের অ্যারের জন্য (যেমন কোণাগুলোর আসল অবস্থান) */
    fun <T> insertAt(list: List<T>, edge: Int, value: T): List<T> = list.toMutableList().apply { add(edge + 1, value) }
    fun <T> deleteAt(list: List<T>, v: Int): List<T> = list.toMutableList().apply { removeAt(v) }

    /**
     * বাহু `edge` ভাগ হলে: ওই বাহুর হাতের মাপ আর খাটে না (বাদ), পরের বাহুগুলোর নম্বর এক বাড়ে।
     */
    fun <T> remapSidesInsert(ov: Map<Int, T>, edge: Int): Map<Int, T> =
        ov.filterKeys { it != edge }.mapKeys { (k, _) -> if (k > edge) k + 1 else k }

    /**
     * কোণা v বাদ হলে বাহু v-1 আর v মিলে এক বাহু হয় (দুটোর মাপই বাদ), পরের বাহুর নম্বর এক কমে।
     */
    fun <T> remapSidesDelete(ov: Map<Int, T>, v: Int, n: Int): Map<Int, T> {
        val prev = (v - 1 + n) % n
        val out = HashMap<Int, T>()
        for ((k, value) in ov) {
            if (k == v || k == prev) continue
            out[if (k > v) k - 1 else k] = value
        }
        // v = 0 হলে শেষ বাহুটি (n-1) বাদ পড়েছে এবং বাকিগুলো এক কমেছে, যা ওপরের নিয়মেই হয়
        return out
    }

    /** কোণায় দুই বাহুর বাঁক (ডিগ্রি, ০ = একদম সোজা) */
    fun turnDeg(pts: FloatArray, i: Int): Double {
        val n = pts.size / 2; val a = (i - 1 + n) % n; val c = (i + 1) % n
        val ux = (x(pts, i) - x(pts, a)).toDouble(); val uy = (y(pts, i) - y(pts, a)).toDouble()
        val vx = (x(pts, c) - x(pts, i)).toDouble(); val vy = (y(pts, c) - y(pts, i)).toDouble()
        val lu = hypot(ux, uy); val lv = hypot(vx, vy)
        if (lu < 1e-9 || lv < 1e-9) return 0.0
        return Math.toDegrees(acos(((ux * vx + uy * vy) / (lu * lv)).coerceIn(-1.0, 1.0)))
    }

    /**
     * প্রায় সোজা রেখার ওপরের বাড়তি কোণা বাদ: বাঁক < maxTurnDeg অথবা পাশের দুই কোণার রেখা থেকে
     * দূরত্ব < maxOffPx হলে। সবচেয়ে সোজাটি আগে বাদ, তারপর আবার হিসাব (কমপক্ষে ৩টি থাকে)।
     * ফেরত: নতুন কোণা ও যে আসল নম্বরগুলো রাখা হয়েছে।
     */
    fun removeCollinear(pts: FloatArray, maxTurnDeg: Double = 4.0, maxOffPx: Float = 1.2f): Pair<FloatArray, List<Int>> {
        var p = pts; var keep = (0 until pts.size / 2).toList()
        while (p.size / 2 > 3) {
            val n = p.size / 2; var best = -1; var bs = Double.MAX_VALUE
            for (i in 0 until n) {
                val a = (i - 1 + n) % n; val c = (i + 1) % n
                val off = segDist(x(p, i), y(p, i), x(p, a), y(p, a), x(p, c), y(p, c)).first
                val t = turnDeg(p, i)
                if (t < maxTurnDeg || off < maxOffPx) { val s = t + off; if (s < bs) { bs = s; best = i } }
            }
            if (best < 0) break
            p = deleteVertex(p, best); keep = deleteAt(keep, best)
        }
        return p to keep
    }

    // ------------------------------------------------------------------
    // স্ন্যাপ
    // ------------------------------------------------------------------
    enum class SnapKind(val bn: String) { JUNCTION("রেখার সংযোগ"), CORNER("পাশের প্লটের কোণা"), BEND("রেখার বাঁক"), LINE("রেখার ওপর"), NONE("") }
    data class Snap(val x: Float, val y: Float, val kind: SnapKind, val dist: Float)

    /**
     * স্ন্যাপের লক্ষ্যবস্তু গ্রিডে রাখা হয় যাতে হাজার হাজার রেখাতেও দ্রুত খোঁজা যায়।
     * বিন্দু-লক্ষ্য (সংযোগস্থল, অন্য প্লটের কোণা, রেখার বাঁক) দূরত্ব অনুযায়ী, সংযোগ/কোণা সামান্য বেশি পছন্দ;
 * কোনো বিন্দু না থাকলে রেখার ওপরের নিকটতম বিন্দু।
     */
    class SnapIndex(lines: List<Polyline>, plots: List<Plot>, private val cell: Float = 64f) {
        private class Pt(val x: Float, val y: Float, val kind: SnapKind, val plotId: Int)
        private class Seg(val ax: Float, val ay: Float, val bx: Float, val by: Float)
        private val pts = HashMap<Long, MutableList<Pt>>()
        private val segs = HashMap<Long, MutableList<Seg>>()
        private val longSegs = ArrayList<Seg>()
        private val cellI = maxOf(cell.toInt(), 16)

        private fun key(cx: Int, cy: Int) = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)
        private fun cellOf(v: Float) = Math.floorDiv(v.toInt(), cellI)

        init {
            for (l in lines) {
                val n = l.size; if (n < 2) continue
                for (i in 0 until n) {
                    val end = !l.closed && (i == 0 || i == n - 1)
                    // মাঝের বিন্দু শুধু স্পষ্ট বাঁক (>১৫°) হলে লক্ষ্য
                    if (!end && turnDeg(l.xy, i) < 15.0) continue
                    addPt(Pt(l.xy[2 * i], l.xy[2 * i + 1], if (end) SnapKind.JUNCTION else SnapKind.BEND, -1))
                }
                val m = if (l.closed) n else n - 1
                for (i in 0 until m) {
                    val j = (i + 1) % n
                    addSeg(Seg(l.xy[2 * i], l.xy[2 * i + 1], l.xy[2 * j], l.xy[2 * j + 1]))
                }
            }
            for (p in plots) for (i in 0 until p.n) addPt(Pt(p.pts[2 * i], p.pts[2 * i + 1], SnapKind.CORNER, p.id))
        }

        private fun addPt(p: Pt) { pts.getOrPut(key(cellOf(p.x), cellOf(p.y))) { ArrayList() }.add(p) }
        private fun addSeg(s: Seg) {
            val x0 = cellOf(minOf(s.ax, s.bx)); val x1 = cellOf(maxOf(s.ax, s.bx))
            val y0 = cellOf(minOf(s.ay, s.by)); val y1 = cellOf(maxOf(s.ay, s.by))
            if ((x1 - x0) > 16 || (y1 - y0) > 16 || (x1 - x0 + 1L) * (y1 - y0 + 1L) > 64L) {
                longSegs.add(s)
                return
            }
            for (gx in x0..x1) for (gy in y0..y1) segs.getOrPut(key(gx, gy)) { ArrayList() }.add(s)
        }

        /**
         * (x,y)-এর radius px-এর মধ্যে সেরা স্ন্যাপ। excludePlot-এর নিজের কোণা বাদ।
         * বিন্দু-লক্ষ্য (সংযোগ/কোণা/বাঁক) radius-এর মধ্যে থাকলে সেটি, নইলে রেখার ওপর।
         */
        fun snap(x: Float, y: Float, radius: Float, excludePlot: Int = -1): Snap {
            val r = (radius / cell).toInt() + 1
            val gx = cellOf(x); val gy = cellOf(y)
            var best: Snap? = null
            fun weight(k: SnapKind) = when (k) { SnapKind.JUNCTION -> 0.75f; SnapKind.CORNER -> 0.85f; else -> 1f }
            var bestScore = Float.MAX_VALUE
            for (ix in gx - r..gx + r) for (iy in gy - r..gy + r) {
                pts[key(ix, iy)]?.forEach { p ->
                    if (p.kind == SnapKind.CORNER && p.plotId == excludePlot) return@forEach
                    val d = hypot(p.x - x, p.y - y)
                    if (d > radius) return@forEach
                    val sc = d * weight(p.kind)
                    if (sc < bestScore) { bestScore = sc; best = Snap(p.x, p.y, p.kind, d) }
                }
            }
            best?.let { return it }
            var bd = radius; var sx = x; var sy = y; var found = false
            val seen = HashSet<Seg>()
            for (ix in gx - r..gx + r) for (iy in gy - r..gy + r) {
                segs[key(ix, iy)]?.forEach { s ->
                    if (!seen.add(s)) return@forEach
                    val (d, t) = segDist(x, y, s.ax, s.ay, s.bx, s.by)
                    if (d < bd) { bd = d; sx = s.ax + t * (s.bx - s.ax); sy = s.ay + t * (s.by - s.ay); found = true }
                }
            }
            for (s in longSegs) {
                if (x < minOf(s.ax, s.bx) - bd || x > maxOf(s.ax, s.bx) + bd ||
                    y < minOf(s.ay, s.by) - bd || y > maxOf(s.ay, s.by) + bd
                ) continue
                val (d, t) = segDist(x, y, s.ax, s.ay, s.bx, s.by)
                if (d < bd) { bd = d; sx = s.ax + t * (s.bx - s.ax); sy = s.ay + t * (s.by - s.ay); found = true }
            }
            return if (found) Snap(sx, sy, SnapKind.LINE, bd) else Snap(x, y, SnapKind.NONE, 0f)
        }
    }

    // ------------------------------------------------------------------
    // পাশের প্লটের একই কোণা
    // ------------------------------------------------------------------
    /** অন্য প্লটের যেসব কোণা (ox,oy)-এর tol px-এর মধ্যে: (প্লট id, কোণার নম্বর) */
    fun sharedCorners(plots: List<Plot>, selfId: Int, ox: Float, oy: Float, tol: Float = 2.5f): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        for (p in plots) {
            if (p.id == selfId) continue
            // দ্রুত বাদ: সীমার বাইরে হলে
            var near = false
            for (i in 0 until p.n) if (abs(p.pts[2 * i] - ox) <= tol && abs(p.pts[2 * i + 1] - oy) <= tol) { near = true; break }
            if (!near) continue
            for (i in 0 until p.n) if (hypot(p.pts[2 * i] - ox, p.pts[2 * i + 1] - oy) <= tol) out.add(p.id to i)
        }
        return out
    }

    /**
     * সংরক্ষণের সময়: সরানো প্রতিটি কোণা (আসল অবস্থান → নতুন অবস্থান) পাশের প্লটেও প্রয়োগ।
     * ফেরত: হালনাগাদ প্লট তালিকা ও কতগুলো পাশের প্লট বদলেছে।
     */
    fun propagate(plots: List<Plot>, selfId: Int, moves: List<FloatArray>, tol: Float = 2.5f): Pair<List<Plot>, Int> {
        if (moves.isEmpty()) return plots to 0
        val byId = plots.associateBy { it.id }.toMutableMap()
        val changed = HashSet<Int>()
        for (mv in moves) {
            val (ox, oy, nx, ny) = mv.toList()
            for ((pid, vi) in sharedCorners(plots, selfId, ox, oy, tol)) {
                val p = byId[pid] ?: continue
                val pts = p.pts.copyOf(); pts[2 * vi] = nx; pts[2 * vi + 1] = ny
                // কোণা সরলে ওই দুই বাহুর হাতের মাপ ঠিক থাকে (মাঠের মাপ), তাই রেখে দেওয়া হয়
                byId[pid] = p.copy(pts = pts, edited = true); changed.add(pid)
            }
        }
        return plots.map { byId[it.id] ?: it } to changed.size
    }

    /** দুই কোণার তালিকার মধ্যে কোণা প্রতি গড় সরণ (px), প্রশিক্ষণ-লেবেলের মান বোঝাতে */
    fun meanShift(a: FloatArray, b: FloatArray): Double {
        if (a.size != b.size || a.isEmpty()) return Double.NaN
        var s = 0.0
        for (i in 0 until a.size / 2) s += hypot((a[2 * i] - b[2 * i]).toDouble(), (a[2 * i + 1] - b[2 * i + 1]).toDouble())
        return s / (a.size / 2)
    }
}
