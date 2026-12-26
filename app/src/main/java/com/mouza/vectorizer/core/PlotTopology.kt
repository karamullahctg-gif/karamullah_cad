package com.mouza.vectorizer.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * পাশাপাশি প্লটগুলোর সাধারণ সীমানা ও সংযোগ-বিন্দু (T-junction) মিলিয়ে দেওয়ার টপোলজি ইঞ্জিন।
 *
 * মূল ইমেজ-প্রসেসিং/OCR/স্কেলেটন লজিকে কোনো পরিবর্তন না করে শুধু প্লট বহুভুজের শেষ ধাপে কাজ করে:
 *  1. ভিন্ন ভিন্ন প্লটের খুব কাছের কোণাগুলোকে এক সাধারণ বিন্দুতে (centroid) মিলিয়ে দেয়।
 *  2. কোনো প্লটের কোণা পাশের প্লটের একটি বাহুর মাঝখানে পড়লে (T-junction), ওই বাহুতে ঠিক সেই
 *     বিন্দুতে নতুন কোণা যুক্ত করে দুই প্লটকে হুবহু একই বিন্দুতে জোড়ে।
 *  3. সরু রাস্তা/খাল বা একই প্লটের বিপরীত কোণা যেন কখনো মিলে গিয়ে নষ্ট না হয়, তা নিশ্চিত করে।
 *  4. ডুপ্লিকেট বা ০-দৈর্ঘ্যের বাহু পরিষ্কার করে (কমপক্ষে ৩টি কোণা অক্ষত রেখে)।
 */
object PlotTopology {

    data class WeldResult(
        val plots: List<Plot>,
        val mergedVertices: Int,
        val insertedJunctions: Int,
        val changedPlots: Int,
    )

    private class VRef(val pIdx: Int, val vIdx: Int, val x: Float, val y: Float)
    private class ERef(val pIdx: Int, val eIdx: Int, val ax: Float, val ay: Float, val bx: Float, val by: Float)
    private class SplitPt(val x: Float, val y: Float, val t: Float)

    private fun cellKey(cx: Int, cy: Int): Long = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)

    /**
     * দিক-নিরপেক্ষ (A→B ও B→A একই) বাহুর চাবি।
     * পাশাপাশি দুই প্লটের একই সাধারণ বাহু চিনতে (মাপের লেখা বা রেখা একবার আঁকতে) ব্যবহৃত হয়।
     */
    fun edgeKey(ax: Float, ay: Float, bx: Float, by: Float, q: Float = 0.5f): String {
        val x0 = (ax / q).roundToInt()
        val y0 = (ay / q).roundToInt()
        val x1 = (bx / q).roundToInt()
        val y1 = (by / q).roundToInt()
        return if (x0 < x1 || (x0 == x1 && y0 <= y1)) "$x0,$y0|$x1,$y1" else "$x1,$y1|$x0,$y0"
    }

    /**
     * প্লট তালিকায় সাধারণ কোণা মেলানো (weld) এবং স্বয়ংক্রিয় T-জংশন বিভাজন।
     *
     * @param vertexTol ভিন্ন প্লটের দুই কোণা কত পিক্সেলের মধ্যে হলে এক বিন্দু ধরা হবে।
     * @param edgeTol একটি কোণা পাশের প্লটের বাহু থেকে কত পিক্সেলের মধ্যে হলে T-জংশন বিন্দু যোগ হবে।
     * @param markEdited সংরক্ষিত প্রোজেক্টে ব্যবহারকারীর বাটন থেকে চালালে true; নতুন এক্সট্র্যাক্টে false।
     * @param passes সর্বোচ্চ কতবার মেলানোর ধাপ চলবে (নতুন পরিবর্তন না হলে আগেই থামে)।
     */
    fun weld(
        plots: List<Plot>,
        vertexTol: Float = 3.5f,
        edgeTol: Float = 3.5f,
        markEdited: Boolean = false,
        passes: Int = 2,
    ): WeldResult {
        if (plots.size < 2) return WeldResult(plots, 0, 0, 0)

        val origAreas = DoubleArray(plots.size) { PlotMeasure.shoelacePx(plots[it].pts) }
        val workPts = Array(plots.size) { plots[it].pts.copyOf() }
        val workSides = Array(plots.size) { plots[it].sideOverrideFt }
        val workDiags = Array(plots.size) { plots[it].diagOverrideFt }

        var totalMergedVertices = 0
        var totalInsertedJunctions = 0
        val maxPasses = passes.coerceAtLeast(1)

        for (pass in 0 until maxPasses) {
            var passChanged = false

            // ১) ভিন্ন প্লটের কাছের কোণাগুলো ক্লাস্টার করে এক সাধারণ বিন্দুতে বসানো
            val (mergedVertices, afterVertexPts) = clusterVertices(workPts, vertexTol)
            var clusterApplied = 0
            for (i in plots.indices) {
                if (!afterVertexPts[i].contentEquals(workPts[i]) &&
                    isSafeUpdate(workPts[i], afterVertexPts[i], origAreas[i])
                ) {
                    workPts[i] = afterVertexPts[i]
                    clusterApplied++
                }
            }
            if (clusterApplied > 0) {
                totalMergedVertices += mergedVertices
                passChanged = true
            }

            // ২) স্বয়ংক্রিয় T-জংশন: কোনো প্লটের কোণা পাশের প্লটের বাহুর মাঝখানে পড়লে সেই বিন্দুতে বিভাজন
            val insertedJunctions = insertTJunctions(workPts, workSides, workDiags, origAreas, edgeTol)
            if (insertedJunctions > 0) {
                totalInsertedJunctions += insertedJunctions
                passChanged = true
            }

            // ৩) শূন্য-দৈর্ঘ্যের / পরপর এক কোণা পরিষ্কার করা (পরের পাসে যেন ডুপ্লিকেট না থাকে)
            for (i in plots.indices) {
                val cleaned = dedupConsecutive(workPts[i], workSides[i], workDiags[i], minEdgePx = 0.25f)
                if (cleaned.first !== workPts[i] && isSafeUpdate(plots[i].pts, cleaned.first, origAreas[i])) {
                    workPts[i] = cleaned.first
                    workSides[i] = cleaned.second
                    workDiags[i] = cleaned.third
                    passChanged = true
                }
            }

            if (!passChanged) break
        }

        var changedPlots = 0
        val out = ArrayList<Plot>(plots.size)
        for (i in plots.indices) {
            val changed = !workPts[i].contentEquals(plots[i].pts)
            if (changed) {
                changedPlots++
                out.add(
                    plots[i].copy(
                        pts = workPts[i],
                        sideOverrideFt = workSides[i],
                        diagOverrideFt = workDiags[i],
                        edited = plots[i].edited || markEdited,
                    )
                )
            } else {
                out.add(plots[i])
            }
        }

        return WeldResult(out, totalMergedVertices, totalInsertedJunctions, changedPlots)
    }

    private fun clusterVertices(workPts: Array<FloatArray>, tol: Float): Pair<Int, Array<FloatArray>> {
        val refs = ArrayList<VRef>()
        val cell = maxOf(tol, 4f)
        val grid = HashMap<Long, MutableList<Int>>()

        for (pi in workPts.indices) {
            val p = workPts[pi]
            val n = p.size / 2
            if (n < 3) continue
            for (vi in 0 until n) {
                val idx = refs.size
                val vx = p[2 * vi]
                val vy = p[2 * vi + 1]
                refs.add(VRef(pi, vi, vx, vy))
                val gx = Math.floorDiv(vx.toInt(), cell.toInt())
                val gy = Math.floorDiv(vy.toInt(), cell.toInt())
                grid.getOrPut(cellKey(gx, gy)) { ArrayList() }.add(idx)
            }
        }

        val m = refs.size
        val parent = IntArray(m) { it }
        // প্রতিটি ক্লাস্টারে কোন কোন প্লট আছে (একক প্লটের জন্য কোনো HashSet অ্যালোকেট করা হয় না)
        val compSingle = IntArray(m) { refs[it].pIdx }
        val compSets = arrayOfNulls<HashSet<Int>>(m)

        fun find(a: Int): Int {
            var r = a
            while (parent[r] != r) r = parent[r]
            var c = a
            while (parent[c] != r) {
                val nxt = parent[c]
                parent[c] = r
                c = nxt
            }
            return r
        }

        fun union(a: Int, b: Int): Boolean {
            val ra = find(a)
            val rb = find(b)
            if (ra == rb) return false
            val setA = compSets[ra]
            val setB = compSets[rb]
            if (setA == null && setB == null) {
                if (compSingle[ra] == compSingle[rb]) return false
                parent[rb] = ra
                compSets[ra] = HashSet<Int>(4).apply { add(compSingle[ra]); add(compSingle[rb]) }
                return true
            }
            if (setA != null && setB == null) {
                if (compSingle[rb] in setA) return false
                parent[rb] = ra
                setA.add(compSingle[rb])
                return true
            }
            if (setA == null && setB != null) {
                if (compSingle[ra] in setB) return false
                parent[ra] = rb
                setB.add(compSingle[ra])
                return true
            }
            val small = if (setA!!.size <= setB!!.size) ra else rb
            val large = if (small == ra) rb else ra
            val sSet = compSets[small]!!
            val lSet = compSets[large]!!
            for (pid in sSet) { if (pid in lSet) return false }
            parent[small] = large
            lSet.addAll(sSet)
            compSets[small] = null
            return true
        }

        var unions = 0
        val searchR = 1
        for (i in 0 until m) {
            val a = refs[i]
            val gx = Math.floorDiv(a.x.toInt(), cell.toInt())
            val gy = Math.floorDiv(a.y.toInt(), cell.toInt())
            for (dx in -searchR..searchR) for (dy in -searchR..searchR) {
                val bucket = grid[cellKey(gx + dx, gy + dy)] ?: continue
                for (j in bucket) {
                    if (j <= i) continue
                    val b = refs[j]
                    if (b.pIdx == a.pIdx) continue
                    val dist = hypot(b.x - a.x, b.y - a.y)
                    if (dist <= tol) {
                        if (union(i, j)) unions++
                    }
                }
            }
        }

        val sumX = DoubleArray(m)
        val sumY = DoubleArray(m)
        val cnt = IntArray(m)
        for (i in 0 until m) {
            val r = find(i)
            sumX[r] += refs[i].x.toDouble()
            sumY[r] += refs[i].y.toDouble()
            cnt[r]++
        }

        val outPts = Array(workPts.size) { workPts[it].copyOf() }
        for (i in 0 until m) {
            val r = find(i)
            if (cnt[r] > 1) {
                val nx = (sumX[r] / cnt[r]).toFloat()
                val ny = (sumY[r] / cnt[r]).toFloat()
                outPts[refs[i].pIdx][2 * refs[i].vIdx] = nx
                outPts[refs[i].pIdx][2 * refs[i].vIdx + 1] = ny
            }
        }
        return unions to outPts
    }

    private fun insertTJunctions(
        workPts: Array<FloatArray>,
        workSides: Array<Map<Int, Double>>,
        workDiags: Array<Map<Int, Double>>,
        origAreas: DoubleArray,
        edgeTol: Float,
    ): Int {
        val cell = maxOf(edgeTol * 6f, 48f)
        val cellI = cell.toInt()
        val edgeGrid = HashMap<Long, MutableList<ERef>>()
        val longEdges = ArrayList<ERef>()

        // সব প্লটের বাহু গ্রিডে রাখা (খুব লম্বা বাহু আলাদা তালিকায় যাতে হাজারো বাকেট তৈরি না হয়)
        for (pi in workPts.indices) {
            val p = workPts[pi]
            val n = p.size / 2
            if (n < 3) continue
            for (ei in 0 until n) {
                val j = (ei + 1) % n
                val ax = p[2 * ei]; val ay = p[2 * ei + 1]
                val bx = p[2 * j]; val by = p[2 * j + 1]
                if (hypot(bx - ax, by - ay) < 2.0f) continue
                val ref = ERef(pi, ei, ax, ay, bx, by)
                val x0 = Math.floorDiv((minOf(ax, bx) - edgeTol).toInt(), cellI)
                val x1 = Math.floorDiv((maxOf(ax, bx) + edgeTol).toInt(), cellI)
                val y0 = Math.floorDiv((minOf(ay, by) - edgeTol).toInt(), cellI)
                val y1 = Math.floorDiv((maxOf(ay, by) + edgeTol).toInt(), cellI)
                if ((x1 - x0) > 16 || (y1 - y0) > 16 || (x1 - x0 + 1L) * (y1 - y0 + 1L) > 64L) {
                    longEdges.add(ref)
                } else {
                    for (gx in x0..x1) for (gy in y0..y1) {
                        edgeGrid.getOrPut(cellKey(gx, gy)) { ArrayList() }.add(ref)
                    }
                }
            }
        }

        // অনন্য বিন্দুগুলো (কোন কোন প্লট ব্যবহার করে তা সহ) সংগ্রহ
        val uniquePos = HashMap<Long, Pair<Float, Float>>()
        val uniqueOwners = HashMap<Long, MutableSet<Int>>()
        for (pi in workPts.indices) {
            val p = workPts[pi]
            val n = p.size / 2
            if (n < 3) continue
            for (vi in 0 until n) {
                val vx = p[2 * vi]; val vy = p[2 * vi + 1]
                val k = ((vx / 0.25f).roundToInt().toLong() shl 32) xor ((vy / 0.25f).roundToInt().toLong() and 0xffffffffL)
                uniquePos.putIfAbsent(k, vx to vy)
                uniqueOwners.getOrPut(k) { HashSet(2) }.add(pi)
            }
        }

        val pending = HashMap<Int, HashMap<Int, MutableList<SplitPt>>>()
        val endGuard = minOf(edgeTol * 0.45f, 1.5f)
        fun testEdge(e: ERef, px: Float, py: Float, owners: Set<Int>) {
            if (e.pIdx in owners) return
            if (px < minOf(e.ax, e.bx) - edgeTol || px > maxOf(e.ax, e.bx) + edgeTol ||
                py < minOf(e.ay, e.by) - edgeTol || py > maxOf(e.ay, e.by) + edgeTol
            ) return
            if (hypot(px - e.ax, py - e.ay) <= endGuard || hypot(px - e.bx, py - e.by) <= endGuard) return
            val (dist, t) = CornerEditor.segDist(px, py, e.ax, e.ay, e.bx, e.by)
            if (dist > edgeTol || t <= 0.01f || t >= 0.99f) return
            val edgeMap = pending.getOrPut(e.pIdx) { HashMap() }
            val list = edgeMap.getOrPut(e.eIdx) { ArrayList() }
            if (list.any { hypot(it.x - px, it.y - py) < 1.0f }) return
            list.add(SplitPt(px, py, t))
        }

        for ((uk, pos) in uniquePos) {
            val (px, py) = pos
            val owners = uniqueOwners[uk] ?: continue
            val gx = Math.floorDiv(px.toInt(), cellI)
            val gy = Math.floorDiv(py.toInt(), cellI)
            edgeGrid[cellKey(gx, gy)]?.forEach { testEdge(it, px, py, owners) }
            for (e in longEdges) testEdge(e, px, py, owners)
        }

        var insertedTotal = 0
        for ((pi, edgeMap) in pending) {
            val oldPts = workPts[pi]
            val n = oldPts.size / 2
            val newCoords = ArrayList<Float>((n + edgeMap.values.sumOf { it.size }) * 2)
            var newSides = workSides[pi]
            var insertedHere = 0
            // পুরনো edge ইনডেক্স → নতুন edge ইনডেক্স ম্যাপ (sideOverrideFt ঠিক রাখার জন্য)
            val splitEdges = HashSet<Int>()
            val shiftBefore = IntArray(n)

            for (ei in 0 until n) {
                shiftBefore[ei] = insertedHere
                newCoords.add(oldPts[2 * ei])
                newCoords.add(oldPts[2 * ei + 1])
                val splits = edgeMap[ei]?.sortedBy { it.t }
                if (!splits.isNullOrEmpty()) {
                    splitEdges.add(ei)
                    for (sp in splits) {
                        newCoords.add(sp.x)
                        newCoords.add(sp.y)
                        insertedHere++
                    }
                }
            }

            if (insertedHere == 0) continue
            val candidate = newCoords.toFloatArray()
            if (!isSafeUpdate(oldPts, candidate, origAreas[pi])) continue

            val remappedSides = HashMap<Int, Double>()
            for ((k, v) in newSides) {
                if (k !in 0 until n || k in splitEdges) continue
                remappedSides[k + shiftBefore[k]] = v
            }
            workPts[pi] = candidate
            workSides[pi] = remappedSides
            workDiags[pi] = emptyMap()
            insertedTotal += insertedHere
        }
        return insertedTotal
    }

    private fun dedupConsecutive(
        pts: FloatArray,
        sides: Map<Int, Double>,
        diags: Map<Int, Double>,
        minEdgePx: Float,
    ): Triple<FloatArray, Map<Int, Double>, Map<Int, Double>> {
        val n = pts.size / 2
        if (n <= 3) return Triple(pts, sides, diags)

        val keep = ArrayList<Int>(n)
        for (i in 0 until n) {
            if (keep.isEmpty()) {
                keep.add(i)
            } else {
                val prev = keep.last()
                if (hypot(pts[2 * i] - pts[2 * prev], pts[2 * i + 1] - pts[2 * prev + 1]) >= minEdgePx || (n - i + keep.size) <= 3) {
                    keep.add(i)
                }
            }
        }
        while (keep.size > 3) {
            val first = keep.first()
            val last = keep.last()
            if (hypot(pts[2 * first] - pts[2 * last], pts[2 * first + 1] - pts[2 * last + 1]) < minEdgePx) {
                keep.removeAt(keep.lastIndex)
            } else break
        }
        if (keep.size == n) return Triple(pts, sides, diags)
        val out = FloatArray(keep.size * 2)
        for (k in keep.indices) {
            out[2 * k] = pts[2 * keep[k]]
            out[2 * k + 1] = pts[2 * keep[k] + 1]
        }
        val newSides = HashMap<Int, Double>()
        for (k in keep.indices) {
            val origIdx = keep[k]
            sides[origIdx]?.let { newSides[k] = it }
        }
        return Triple(out, newSides, emptyMap())
    }

    private fun isSafeUpdate(oldPts: FloatArray, newPts: FloatArray, origArea: Double): Boolean {
        if (newPts.size < 6) return false
        val newArea = PlotMeasure.shoelacePx(newPts)
        if (newArea < 1.0) return false
        // ছোট সরণে ক্ষেত্রফল সামান্য বদলাতে পারে; কিন্তু হঠাৎ ধসে পড়া বা অস্বাভাবিক বৃদ্ধি ঠেকানো
        if (origArea > 1.0 && abs(newArea - origArea) > origArea * 0.15 + 25.0) return false
        return true
    }
}
