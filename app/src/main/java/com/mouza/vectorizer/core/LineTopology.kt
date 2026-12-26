package com.mouza.vectorizer.core

import kotlin.math.*

/** যৌথ রেখা-জাল: কাছের প্রান্ত এক করা, T-সংযোগে রেখা ভাগ, ছোট ঝুলন্ত শাখা বাদ। */
object LineTopology {
    private const val CELL = 32
    private fun key(x: Int, y: Int) = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)
    private fun cell(v: Float) = floor(v / CELL).toInt()

    fun clean(input: List<FloatArray>, tol: Float = 3.5f, spurLen: Double = 8.0): List<FloatArray> {
        val lines = input.filter { it.size >= 4 }.map { it.copyOf() }
        // ১. কাছের প্রান্তবিন্দু এক নোডে
        val nodes = ArrayList<FloatArray>(); val grid = HashMap<Long, MutableList<Int>>()
        val ends = lines.map { IntArray(2) }
        lines.forEachIndexed { li, l ->
            for (e in 0..1) {
                val o = if (e == 0) 0 else l.size - 2
                val x = l[o]; val y = l[o + 1]
                var found = -1; var best = tol
                for (cx in cell(x - tol)..cell(x + tol)) for (cy in cell(y - tol)..cell(y + tol))
                    grid[key(cx, cy)]?.forEach { i ->
                        val d = hypot(nodes[i][0] - x, nodes[i][1] - y)
                        if (d <= best) { best = d; found = i }
                    }
                if (found < 0) {
                    found = nodes.size; nodes.add(floatArrayOf(x, y))
                    grid.getOrPut(key(cell(x), cell(y))) { ArrayList() }.add(found)
                }
                ends[li][e] = found
            }
        }
        val degree = IntArray(nodes.size); ends.forEach { degree[it[0]]++; degree[it[1]]++ }

        // ২. খোলা প্রান্ত অন্য রেখার গায়ে ঠেকলে সেখানে নোড (T-সংযোগ)
        val segs = HashMap<Long, MutableList<Pair<Int, Int>>>()
        lines.forEachIndexed { li, l ->
            for (s in 0 until l.size / 2 - 1) {
                val x0 = min(l[2*s], l[2*s+2]) - tol; val x1 = max(l[2*s], l[2*s+2]) + tol
                val y0 = min(l[2*s+1], l[2*s+3]) - tol; val y1 = max(l[2*s+1], l[2*s+3]) + tol
                for (cx in cell(x0)..cell(x1)) for (cy in cell(y0)..cell(y1))
                    segs.getOrPut(key(cx, cy)) { ArrayList() }.add(li to s)
            }
        }
        val splits = HashMap<Int, MutableList<Triple<Int, Float, Int>>>()
        for (li in lines.indices) for (e in 0..1) {
            val node = ends[li][e]
            if (degree[node] != 1) continue
            val p = nodes[node]
            var best = tol; var hit: Triple<Int, Int, Float>? = null
            val pcx = cell(p[0]); val pcy = cell(p[1])
            for (cx in pcx - 1..pcx + 1) for (cy in pcy - 1..pcy + 1) {
                segs[key(cx, cy)]?.forEach { (oi, s) ->
                    if (oi != li) {
                        val l = lines[oi]
                        val (d, t) = segDist(p[0], p[1], l[2*s], l[2*s+1], l[2*s+2], l[2*s+3])
                        if (d <= best) { best = d; hit = Triple(oi, s, t) }
                    }
                }
            }
            hit?.let { (oi, s, t) ->
                val l = lines[oi]
                p[0] = l[2*s] + t * (l[2*s+2] - l[2*s]); p[1] = l[2*s+1] + t * (l[2*s+3] - l[2*s+1])
                splits.getOrPut(oi) { ArrayList() }.add(Triple(s, t, node))
                degree[node] += 2
            }
        }

        // ৩. রেখাগুলো নোডে ভাগ করে আবার গড়া
        class Edge(val pts: FloatArray, val a: Int, val b: Int)
        val edges = ArrayList<Edge>()
        lines.forEachIndexed { li, l ->
            val cuts = splits[li]?.sortedWith(compareBy<Triple<Int, Float, Int>> { it.first }.thenBy { it.second }) ?: emptyList()
            var cur = ArrayList<Float>(); var from = ends[li][0]; var c = 0
            cur.add(nodes[from][0]); cur.add(nodes[from][1])
            for (s in 0 until l.size / 2 - 1) {
                while (c < cuts.size && cuts[c].first == s) {
                    val n = cuts[c++].third
                    cur.add(nodes[n][0]); cur.add(nodes[n][1])
                    edges.add(Edge(cur.toFloatArray(), from, n))
                    from = n; cur = arrayListOf(nodes[n][0], nodes[n][1])
                }
                if (s < l.size / 2 - 2) { cur.add(l[2*s+2]); cur.add(l[2*s+3]) }
            }
            val last = ends[li][1]
            cur.add(nodes[last][0]); cur.add(nodes[last][1])
            edges.add(Edge(cur.toFloatArray(), from, last))
        }

        // ৪. ছোট ঝুলন্ত শাখা ও শূন্য-দৈর্ঘ্যের রেখা বাদ
        fun length(p: FloatArray) = (0 until p.size / 2 - 1).sumOf { hypot(p[2*it+2] - p[2*it], p[2*it+3] - p[2*it+1]).toDouble() }
        val deg = IntArray(nodes.size); edges.forEach { deg[it.a]++; deg[it.b]++ }
        return edges.filter {
            val len = length(it.pts)
            !(len < 0.5 || (it.a == it.b && len < 3 * tol) || (len < spurLen && (deg[it.a] == 1) != (deg[it.b] == 1)))
        }.map { it.pts }
    }

    private fun segDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Pair<Float, Float> {
        val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy
        val t = if (l2 <= 1e-9f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy)) to t
    }
}
