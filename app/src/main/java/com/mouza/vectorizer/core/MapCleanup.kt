package com.mouza.vectorizer.core

import kotlin.math.*

object MapCleanup {
    /** ভাঙা আইল: খোলা প্রান্তকে নিজ দিকে সর্বোচ্চ maxGap px বাড়িয়ে সামনের রেখায় ঠেকানো */
    fun bridge(lines: List<FloatArray>, maxGap: Float = 14f, minLen: Float = 25f): List<FloatArray> {
        fun key(x: Float, y: Float) = x.roundToInt() to y.roundToInt()
        val deg = HashMap<Pair<Int, Int>, Int>()
        for (l in lines) if (l.size >= 4) for (o in intArrayOf(0, l.size - 2)) deg.merge(key(l[o], l[o + 1]), 1, Int::plus)
        val cell = 64
        val segs = HashMap<Pair<Int, Int>, MutableList<Pair<Int, Int>>>()
        lines.forEachIndexed { li, l ->
            for (s in 0 until l.size / 2 - 1)
                for (cx in (min(l[2*s], l[2*s+2]).toInt() / cell)..(max(l[2*s], l[2*s+2]).toInt() / cell))
                    for (cy in (min(l[2*s+1], l[2*s+3]).toInt() / cell)..(max(l[2*s+1], l[2*s+3]).toInt() / cell))
                        segs.getOrPut(cx to cy) { ArrayList() }.add(li to s)
        }
        /** (ox,oy) থেকে (dx,dy) দিকে প্রথম যে রেখায় ঠেকে, তার দূরত্ব */
        fun cast(self: Int, ox: Float, oy: Float, dx: Float, dy: Float): Float? {
            var best: Float? = null
            val cx = ox.toInt() / cell; val cy = oy.toInt() / cell
            for (i in cx - 1..cx + 1) for (j in cy - 1..cy + 1) segs[i to j]?.forEach { (li, s) ->
                if (li == self) return@forEach
                val l = lines[li]
                val ex = l[2*s+2] - l[2*s]; val ey = l[2*s+3] - l[2*s+1]
                val den = dx * ey - dy * ex
                if (abs(den) < 1e-6f) return@forEach
                val t = ((l[2*s] - ox) * ey - (l[2*s+1] - oy) * ex) / den
                val u = ((l[2*s] - ox) * dy - (l[2*s+1] - oy) * dx) / den
                if (t > 0.5f && t <= maxGap && u in 0f..1f && t < (best ?: Float.MAX_VALUE)) best = t
            }
            return best
        }
        return lines.mapIndexed { li, src ->
            var len = 0f
            for (s in 0 until src.size / 2 - 1) len += hypot(src[2*s+2] - src[2*s], src[2*s+3] - src[2*s+1])
            if (len < minLen) return@mapIndexed src
            val pts = (0 until src.size / 2).map { src[2*it] to src[2*it+1] }.toMutableList()
            for (atStart in booleanArrayOf(true, false)) {
                val e = if (atStart) pts.first() else pts.last()
                if (deg[key(e.first, e.second)] != 1) continue
                val inward = if (atStart) pts.drop(1) else pts.asReversed().drop(1)
                val back = inward.firstOrNull { hypot(it.first - e.first, it.second - e.second) >= 8f } ?: inward.last()
                val d = hypot(e.first - back.first, e.second - back.second)
                if (d < 1e-3f) continue
                val dx = (e.first - back.first) / d; val dy = (e.second - back.second) / d
                val t = cast(li, e.first, e.second, dx, dy) ?: continue
                val q = (e.first + dx * t) to (e.second + dy * t)
                if (atStart) pts.add(0, q) else pts.add(q)
            }
            FloatArray(pts.size * 2) { if (it % 2 == 0) pts[it / 2].first else pts[it / 2].second }
        }
    }

    /** মূল নকশার রেখা-জাল রাখা; আলাদা ছোট জাল (লেজেন্ড, শিরোনাম, স্বাক্ষর) বাদ */
    fun mainNetworks(lines: List<FloatArray>, minShare: Double = 0.03): List<FloatArray> {
        val parent = HashMap<Pair<Int, Int>, Pair<Int, Int>>()
        fun find(a: Pair<Int, Int>): Pair<Int, Int> {
            var x = a
            while (true) { val p = parent[x] ?: return x; val g = parent[p] ?: return p; parent[x] = g; x = g }
        }
        fun end(l: FloatArray, o: Int) = l[o].roundToInt() to l[o + 1].roundToInt()
        for (l in lines) { val a = find(end(l, 0)); val b = find(end(l, l.size - 2)); if (a != b) parent[a] = b }
        val total = HashMap<Pair<Int, Int>, Double>()
        for (l in lines) {
            var len = 0.0
            for (s in 0 until l.size / 2 - 1) len += hypot(l[2*s+2] - l[2*s], l[2*s+3] - l[2*s+1])
            total.merge(find(end(l, 0)), len, Double::plus)
        }
        val limit = (total.values.maxOrNull() ?: 0.0) * minShare
        return lines.filter { (total[find(end(it, 0))] ?: 0.0) >= limit }
    }

    /** রেখার কাছে (প্রায় reach px) থাকা ঘরগুলো; দূরের লেখা দাগ নম্বর নয় */
    fun nearMask(lines: List<Polyline>, reach: Int = 100): (Float, Float) -> Boolean {
        val cells = HashSet<Pair<Int, Int>>()
        for (l in lines) for (s in 0 until l.size - 1) {
            val x0 = l.xy[2*s]; val y0 = l.xy[2*s+1]; val x1 = l.xy[2*s+2]; val y1 = l.xy[2*s+3]
            val n = (hypot(x1 - x0, y1 - y0) / reach).toInt() + 1
            for (k in 0..n) cells.add(((x0 + (x1 - x0) * k / n).toInt() / reach) to ((y0 + (y1 - y0) * k / n).toInt() / reach))
        }
        return { x, y ->
            val cx = x.toInt() / reach; val cy = y.toInt() / reach
            (-1..1).any { i -> (-1..1).any { j -> (cx + i to cy + j) in cells } }
        }
    }
}
