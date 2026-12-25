package com.mouza.vectorizer.core

import kotlin.math.abs
import kotlin.math.hypot

object Geometry {

    /** Douglas–Peucker সরলীকরণ (রিকার্শন ছাড়া, স্ট্যাক দিয়ে)। প্রান্তবিন্দু অপরিবর্তিত থাকে। */
    fun simplify(xy: FloatArray, tol: Double): FloatArray {
        val n = xy.size / 2
        if (n <= 2 || tol <= 0) return xy
        val keep = BooleanArray(n); keep[0] = true; keep[n - 1] = true
        val stack = ArrayDeque<Long>()
        stack.addLast((0L shl 32) or (n - 1).toLong())
        val tol2 = tol * tol
        while (stack.isNotEmpty()) {
            val e = stack.removeLast()
            val a = (e ushr 32).toInt(); val b = (e and 0xffffffffL).toInt()
            if (b - a < 2) continue
            val ax = xy[2 * a].toDouble(); val ay = xy[2 * a + 1].toDouble()
            val bx = xy[2 * b].toDouble(); val by = xy[2 * b + 1].toDouble()
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            var best = -1.0; var bi = -1
            for (i in a + 1 until b) {
                val px = xy[2 * i] - ax; val py = xy[2 * i + 1] - ay
                val d2 = if (len2 == 0.0) px * px + py * py else {
                    val c = px * dy - py * dx; c * c / len2
                }
                if (d2 > best) { best = d2; bi = i }
            }
            if (best > tol2) {
                keep[bi] = true
                stack.addLast((a.toLong() shl 32) or bi.toLong())
                stack.addLast((bi.toLong() shl 32) or b.toLong())
            }
        }
        var m = 0; for (k in keep) if (k) m++
        val out = FloatArray(m * 2); var j = 0
        for (i in 0 until n) if (keep[i]) { out[j++] = xy[2 * i]; out[j++] = xy[2 * i + 1] }
        return out
    }

    fun length(xy: FloatArray): Double {
        var s = 0.0
        for (i in 1 until xy.size / 2)
            s += hypot((xy[2 * i] - xy[2 * i - 2]).toDouble(), (xy[2 * i + 1] - xy[2 * i - 1]).toDouble())
        return s
    }

    /** ROI-এর ভেতরে অন্তত minFrac অংশ বিন্দু থাকলে true। */
    fun insideFraction(xy: FloatArray, w: Int, h: Int, roi: FracRect, minFrac: Double = 0.9): Boolean {
        val n = xy.size / 2; if (n == 0) return false
        var c = 0
        for (i in 0 until n) if (roi.contains(xy[2 * i] / w.toDouble(), xy[2 * i + 1] / h.toDouble())) c++
        return c >= minFrac * n
    }

    private fun key(x: Float, y: Float): Long =
        (Math.round(x).toLong() shl 32) or (Math.round(y).toLong() and 0xffffffffL)

    /**
     * Shapely-র linemerge-এর মতো: যেখানে ঠিক দুটি রেখার প্রান্ত মিলেছে, সেখানে জোড়া দিয়ে
     * একটানা লম্বা পলিলাইন বানায়। এতে CAD-এ রেখা কম ও পরিষ্কার হয়।
     */
    fun mergeLines(lines: List<FloatArray>): List<FloatArray> {
        val ends = HashMap<Long, IntArray>(lines.size * 2)  // key -> [count, e0, e1]
        fun add(k: Long, e: Int) {
            val a = ends.getOrPut(k) { intArrayOf(0, -1, -1) }
            if (a[0] < 2) { a[a[0] + 1] = e }
            a[0]++
        }
        for ((i, l) in lines.withIndex()) {
            val n = l.size / 2
            add(key(l[0], l[1]), i * 2)
            add(key(l[2 * n - 2], l[2 * n - 1]), i * 2 + 1)
        }
        fun endKey(i: Int, end: Int): Long {
            val l = lines[i]; val n = l.size / 2
            return if (end == 0) key(l[0], l[1]) else key(l[2 * n - 2], l[2 * n - 1])
        }
        val used = BooleanArray(lines.size)
        val out = ArrayList<FloatArray>()
        for (i in lines.indices) {
            if (used[i]) continue
            used[i] = true
            // chain: (রেখা, উল্টো কিনা)
            val chain = ArrayDeque<Pair<Int, Boolean>>()
            chain.addLast(i to false)
            // সামনে বাড়ানো
            var curEntry = i * 2 + 1
            while (true) {
                val a = ends[endKey(curEntry / 2, curEntry % 2)] ?: break
                if (a[0] != 2) break
                val o = if (a[1] == curEntry) a[2] else a[1]
                val li = o / 2
                if (li == curEntry / 2 || used[li]) break
                used[li] = true
                val rev = o % 2 == 1
                chain.addLast(li to rev)
                curEntry = li * 2 + (if (rev) 0 else 1)
            }
            // পেছনে বাড়ানো
            curEntry = i * 2
            while (true) {
                val a = ends[endKey(curEntry / 2, curEntry % 2)] ?: break
                if (a[0] != 2) break
                val o = if (a[1] == curEntry) a[2] else a[1]
                val li = o / 2
                if (li == curEntry / 2 || used[li]) break
                used[li] = true
                val rev = o % 2 == 0   // ওর শুরু আমাদের শুরুতে মিলেছে => উল্টো করে আগে বসবে
                chain.addFirst(li to rev)
                curEntry = li * 2 + (if (rev) 1 else 0)
            }
            var total = 0
            for ((li, _) in chain) total += lines[li].size / 2
            val buf = FloatArray(total * 2); var p = 0; var first = true
            for ((li, rev) in chain) {
                val l = lines[li]; val n = l.size / 2
                val start = if (first) 0 else 1
                for (k in start until n) {
                    val s = if (rev) n - 1 - k else k
                    buf[p++] = l[2 * s]; buf[p++] = l[2 * s + 1]
                }
                first = false
            }
            out.add(buf.copyOf(p))
        }
        return out
    }

    fun almostEqual(a: Float, b: Float) = abs(a - b) < 1e-3f
}
