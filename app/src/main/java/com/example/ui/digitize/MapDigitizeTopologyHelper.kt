package com.example.ui.digitize

import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-Kotlin GIS morphology, digit-safe directional endpoint bridging, corner gap sealing,
 * cleaned text-box rejection, and planar topology helpers exclusively for Map Digitize.
 */
internal object MapDigitizeTopologyHelper {

    /**
     * Clears ONLY strictly isolated single-pixel 0-neighbor noise dots.
     * Preserves ALL 1-neighbor broken line tips so endpoint bridging can reconnect faded walls.
     */
    fun removeZeroNeighborDots(mask: BooleanArray, w: Int, h: Int) {
        if (w < 3 || h < 3) return
        val toClear = ArrayList<Int>(512)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!mask[i]) continue
                if (!mask[i - 1] && !mask[i + 1] && !mask[i - w] && !mask[i + w] &&
                    !mask[i - w - 1] && !mask[i - w + 1] && !mask[i + w - 1] && !mask[i + w + 1]
                ) {
                    toClear.add(i)
                }
            }
        }
        for (k in 0 until toClear.size) mask[toClear[k]] = false
    }

    /**
     * Digit-safe directional endpoint bridging:
     * 1. Ignores short isolated strokes (like plot number digits inside parcels) by requiring
     *    endpoint walk continuity >= 4px before casting a bridge.
     * 2. Connects collinear/near-collinear gaps up to [maxGapPx] along the wall tangent.
     * 3. Adds a tight 2–3px omnidirectional fallback strictly to wall pixels (>= 2 neighbors)
     *    so faded 90° plot corners seal cleanly without stitching handwritten digits.
     */
    fun bridgeLineEndpoints(mask: BooleanArray, w: Int, h: Int, maxGapPx: Int): BooleanArray {
        val gap = maxGapPx.coerceIn(0, 9)
        if (gap < 2 || w < 8 || h < 8) return mask
        val out = mask.copyOf()
        val dx8 = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)
        val dy8 = intArrayOf(0, -1, -1, -1, 0, 1, 1, 1)

        var bridgedCount = 0
        val maxBridges = ((w * h) / 45).coerceIn(600, 32_000)

        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val i = row + x
                if (!mask[i]) continue

                var nbCount = 0
                var firstDir = -1
                var secondDir = -1
                for (d in 0 until 8) {
                    val nx = x + dx8[d]
                    val ny = y + dy8[d]
                    if (mask[ny * w + nx]) {
                        nbCount++
                        if (firstDir < 0) firstDir = d
                        else if (secondDir < 0) secondDir = d
                    }
                }
                if (nbCount == 0 || nbCount > 2) continue
                if (nbCount == 2) {
                    val diff = abs(firstDir - secondDir)
                    if (diff != 1 && diff != 7) continue
                }

                val srcInfo = traceEndpointTangent(mask, w, h, x, y, maxSteps = 6) ?: continue
                if (srcInfo.steps < 3) continue
                val ux = srcInfo.ux
                val uy = srcInfo.uy

                var bestTx = -1
                var bestTy = -1
                var bestScore = Float.MAX_VALUE
                for (dy in -gap..gap) {
                    val ty = y + dy
                    if (ty !in 1 until h - 1) continue
                    for (dx in -gap..gap) {
                        val tx = x + dx
                        if (tx !in 1 until w - 1) continue
                        val dist = hypot(dx.toFloat(), dy.toFloat())
                        if (dist < 1.8f || dist > gap + 0.35f) continue
                        if (!mask[ty * w + tx]) continue

                        val targetNbs = countNeighbors8(mask, w, tx, ty)
                        if (targetNbs == 0) continue

                        val dirX = dx / dist
                        val dirY = dy / dist
                        val dot = dirX * ux + dirY * uy

                        val midX = (x + tx) / 2
                        val midY = (y + ty) / 2
                        if (out[midY * w + midX]) continue

                        val validBridge: Boolean
                        val anglePenalty: Float
                        if (targetNbs >= 2) {
                            val isForwardWall = dot >= 0.72f
                            val isTightCornerGap = dist <= 3.15f && dot >= -0.25f
                            validBridge = isForwardWall || isTightCornerGap
                            anglePenalty = if (isForwardWall) (1.35f - 0.35f * dot) else 1.55f
                        } else {
                            // Facing 1-neighbor broken wall tip (----*   *----):
                            // require BOTH tips to have >= 3px continuity and face each other!
                            if (dot < 0.70f) continue
                            val dstInfo = traceEndpointTangent(mask, w, h, tx, ty, maxSteps = 6) ?: continue
                            if (dstInfo.steps < 3) continue
                            val dstDot = dirX * dstInfo.ux + dirY * dstInfo.uy
                            // Target tangent points away from gap (so dot with gap vector is strongly negative)
                            validBridge = dstDot <= -0.58f
                            anglePenalty = 1.25f - 0.25f * dot
                        }
                        if (!validBridge) continue

                        val score = dist * anglePenalty
                        if (score < bestScore) {
                            bestScore = score
                            bestTx = tx
                            bestTy = ty
                        }
                    }
                }
                if (bestTx >= 0) {
                    drawLineOnMask(out, w, h, x, y, bestTx, bestTy)
                    bridgedCount++
                    if (bridgedCount >= maxBridges) return out
                }
            }
        }
        return out
    }

    private data class EndpointTangent(val ux: Float, val uy: Float, val steps: Int)

    private fun traceEndpointTangent(
        mask: BooleanArray,
        w: Int,
        h: Int,
        x: Int,
        y: Int,
        maxSteps: Int,
    ): EndpointTangent? {
        // Bounded local BFS prevents zigzagging across 2px-thick anti-aliased walls and yields
        // a stable axis vector pointing OUT of the wall tip (from tail centroid toward endpoint).
        val r = maxSteps.coerceIn(3, 8)
        val patchW = r * 2 + 1
        val visited = BooleanArray(patchW * patchW)
        val qx = IntArray(40)
        val qy = IntArray(40)
        val qd = IntArray(40)
        var head = 0
        var tail = 0
        qx[tail] = x; qy[tail] = y; qd[tail] = 0; tail++
        visited[r * patchW + r] = true

        var sumDx = 0.0
        var sumDy = 0.0
        var sumW = 0.0
        var maxDistReached = 0

        val dx8 = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)
        val dy8 = intArrayOf(0, -1, -1, -1, 0, 1, 1, 1)

        while (head < tail && tail < qx.size) {
            val cx = qx[head]
            val cy = qy[head]
            val cd = qd[head]
            head++
            if (cd >= maxSteps) continue

            for (d in 0 until 8) {
                val nx = cx + dx8[d]
                val ny = cy + dy8[d]
                if (nx !in 1 until w - 1 || ny !in 1 until h - 1) continue
                val lx = nx - x + r
                val ly = ny - y + r
                if (lx !in 0 until patchW || ly !in 0 until patchW) continue
                val li = ly * patchW + lx
                if (visited[li] || !mask[ny * w + nx]) continue
                visited[li] = true
                val nd = cd + 1
                if (nd > maxDistReached) maxDistReached = nd
                val wt = nd.toDouble()
                sumDx += (x - nx).toDouble() * wt
                sumDy += (y - ny).toDouble() * wt
                sumW += wt
                if (tail < qx.size) {
                    qx[tail] = nx; qy[tail] = ny; qd[tail] = nd; tail++
                }
            }
        }
        if (maxDistReached == 0 || sumW < 0.5) return null
        val len = hypot(sumDx, sumDy).toFloat()
        if (len < 0.9f) return null
        return EndpointTangent((sumDx / len).toFloat(), (sumDy / len).toFloat(), maxDistReached)
    }

    /** Clears isolated 1px dust speckles with <= 1 inked 8-neighbor. Run AFTER gap bridging. */
    fun removeIsolatedSpecks(mask: BooleanArray, w: Int, h: Int) {
        if (w < 3 || h < 3) return
        val toClear = ArrayList<Int>(512)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!mask[i]) continue
                if (countNeighbors8(mask, w, x, y) <= 1) toClear.add(i)
            }
        }
        for (k in 0 until toClear.size) mask[toClear[k]] = false
    }

    /**
     * Morphological closing:
     * - passes == 0 -> returns src unchanged (crisp "হালকা" setting with zero extra closing!)
     * - passes == 1 -> 1x 8-way close (bridges diagonal 2px gaps cleanly)
     * - passes >= 2 -> 1x 8-way close + (passes - 1) 4-way closes for strong sealing.
     */
    fun closeBorderMask(src: BooleanArray, w: Int, h: Int, passes: Int): BooleanArray {
        val safePasses = passes.coerceIn(0, 3)
        if (safePasses == 0) return src
        var cur = src.copyOf()
        var tmp = BooleanArray(src.size)
        dilate8(cur, tmp, w, h)
        erode8(tmp, cur, w, h)
        if (safePasses >= 2) {
            repeat(safePasses - 1) {
                dilate4(cur, tmp, w, h)
                val swap = cur; cur = tmp; tmp = swap
            }
            repeat(safePasses - 1) {
                erode4(cur, tmp, w, h)
                val swap = cur; cur = tmp; tmp = swap
            }
        }
        return cur
    }

    /**
     * Multi-signal filter for printed legend ("সাংকেতিক"), index ("দাগ নং"), and government
     * certificate boxes. Runs on the un-thickened raw border mask so Bengali letters remain crisp
     * and never blur into solid blobs, while keeping blank-interior real plots (e.g. ponds) safe.
     */
    fun isLikelyTextOrCertificateBox(
        cleanedBorder: BooleanArray,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        areaPx: Int,
        totalPixels: Int,
    ): Boolean {
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        if (bw < 44 || bh < 24) return false
        val bboxArea = (bw * bh).coerceAtLeast(1)
        val rectangularity = areaPx.toFloat() / bboxArea.toFloat()
        if (areaPx < max(1500, (totalPixels * 0.0012).roundToInt())) return false

        val hasRectFrame = rectangularity >= 0.58f || hasRectangularInkFrame(cleanedBorder, w, h, minX, minY, maxX, maxY)
        if (!hasRectFrame) return false

        val padX = (bw * 0.055f).roundToInt().coerceIn(3, 16)
        val padY = (bh * 0.07f).roundToInt().coerceIn(3, 14)
        val ix0 = (minX + padX).coerceIn(1, w - 2)
        val ix1 = (maxX - padX).coerceIn(ix0 + 1, w - 1)
        val iy0 = (minY + padY).coerceIn(1, h - 2)
        val iy1 = (maxY - padY).coerceIn(iy0 + 1, h - 1)
        val iw = (ix1 - ix0).coerceAtLeast(1)
        val ih = (iy1 - iy0).coerceAtLeast(1)

        var inkPx = 0
        var totalTransitions = 0
        var textRowBands = 0
        var wideTextRows = 0
        var inInkRow = false
        var rowsInCurrentBand = 0

        for (y in iy0 until iy1) {
            val rowOff = y * w
            var rowInk = 0
            var transitions = 0
            var firstInkX = -1
            var lastInkX = -1
            var prev = cleanedBorder[rowOff + ix0]
            for (x in ix0 until ix1) {
                val cur = cleanedBorder[rowOff + x]
                if (cur) {
                    rowInk++
                    if (firstInkX < 0) firstInkX = x
                    lastInkX = x
                }
                if (cur != prev) transitions++
                prev = cur
            }
            inkPx += rowInk
            totalTransitions += transitions
            val rowSpan = if (firstInkX >= 0) (lastInkX - firstInkX) else 0
            if (rowSpan >= (iw * 0.48f) && transitions >= 8) {
                wideTextRows++
            }
            val isTextLikeRow = rowInk >= (iw * 0.035f) && transitions >= 6
            if (isTextLikeRow) {
                rowsInCurrentBand++
                if (!inInkRow && rowsInCurrentBand >= 2) {
                    inInkRow = true
                    textRowBands++
                }
            } else {
                inInkRow = false
                rowsInCurrentBand = 0
            }
        }
        val inkDensity = inkPx.toFloat() / (iw * ih).toFloat()
        val avgTransPerRow = totalTransitions.toFloat() / ih.toFloat()
        val aspect = bw.toFloat() / bh.toFloat()

        // Multi-row printed legend / symbol table (e.g. "সাংকেতিক", "দাগ নং") spanning across the box
        val isMultiRowLegend = textRowBands >= 4 && wideTextRows >= 2 &&
            inkDensity in 0.03f..0.52f && avgTransPerRow >= 5.0f
        // Wide government certificate / attestation box ("সরকার কর্তৃক প্রদত্ত...")
        val isWideCertificate = aspect >= 2.15f && rectangularity >= 0.65f &&
            textRowBands >= 2 && wideTextRows >= 2 && inkDensity >= 0.028f && avgTransPerRow >= 5.0f
        // High-frequency symbol/dotted-line table even when text lines merge slightly
        val isDenseSymbolTable = rectangularity >= 0.68f && textRowBands >= 3 &&
            wideTextRows >= 3 && avgTransPerRow >= 8.5f && inkDensity in 0.035f..0.50f
        return isMultiRowLegend || isWideCertificate || isDenseSymbolTable
    }

    /** Checks whether at least 3 sides of a bounding box carry a continuous printed frame line. */
    private fun hasRectangularInkFrame(
        mask: BooleanArray,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
    ): Boolean {
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        if (bw < 24 || bh < 18) return false
        val band = 2

        fun horizCoverage(yEdge: Int): Float {
            var hits = 0
            for (x in minX..maxX) {
                var found = false
                for (dy in -band..band) {
                    val y = (yEdge + dy).coerceIn(0, h - 1)
                    if (mask[y * w + x]) { found = true; break }
                }
                if (found) hits++
            }
            return hits.toFloat() / bw.toFloat()
        }

        fun vertCoverage(xEdge: Int): Float {
            var hits = 0
            for (y in minY..maxY) {
                var found = false
                for (dx in -band..band) {
                    val x = (xEdge + dx).coerceIn(0, w - 1)
                    if (mask[y * w + x]) { found = true; break }
                }
                if (found) hits++
            }
            return hits.toFloat() / bh.toFloat()
        }

        var strongSides = 0
        if (horizCoverage(minY) >= 0.58f) strongSides++
        if (horizCoverage(maxY) >= 0.58f) strongSides++
        if (vertCoverage(minX) >= 0.58f) strongSides++
        if (vertCoverage(maxX) >= 0.58f) strongSides++
        return strongSides >= 3
    }

    /** Smooths out tiny jagged notches caused by hand-drawn plot numbers touching a wall. */
    fun closePlotRegion(
        labels: IntArray,
        targetLabel: Int,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
    ): IntArray {
        val bx0 = (minX - 2).coerceAtLeast(0)
        val by0 = (minY - 2).coerceAtLeast(0)
        val bx1 = (maxX + 2).coerceAtMost(w - 1)
        val by1 = (maxY + 2).coerceAtMost(h - 1)
        val bw = bx1 - bx0 + 1
        val bh = by1 - by0 + 1
        if (bw < 5 || bh < 5 || bw * bh > 280_000) return intArrayOf(minX, minY, maxX, maxY)

        val src = BooleanArray(bw * bh)
        val mid = BooleanArray(bw * bh)
        val dst = BooleanArray(bw * bh)
        for (y in 0 until bh) {
            val rowOff = (by0 + y) * w + bx0
            val dstRow = y * bw
            for (x in 0 until bw) {
                src[dstRow + x] = labels[rowOff + x] == targetLabel
            }
        }
        dilate4(src, mid, bw, bh)
        erode4(mid, dst, bw, bh)

        var nMinX = w - 1
        var nMinY = h - 1
        var nMaxX = 0
        var nMaxY = 0
        var any = false
        for (y in 0 until bh) {
            val rowOff = (by0 + y) * w + bx0
            val sRow = y * bw
            for (x in 0 until bw) {
                val filled = dst[sRow + x]
                if (filled && (labels[rowOff + x] == 0 || labels[rowOff + x] == targetLabel)) {
                    labels[rowOff + x] = targetLabel
                } else if (!filled && labels[rowOff + x] == targetLabel) {
                    labels[rowOff + x] = 0
                }
                if (labels[rowOff + x] == targetLabel) {
                    any = true
                    val gx = bx0 + x
                    val gy = by0 + y
                    if (gx < nMinX) nMinX = gx
                    if (gx > nMaxX) nMaxX = gx
                    if (gy < nMinY) nMinY = gy
                    if (gy > nMaxY) nMaxY = gy
                }
            }
        }
        return if (any) intArrayOf(nMinX, nMinY, nMaxX, nMaxY) else intArrayOf(minX, minY, maxX, maxY)
    }

    /** Drops razor-sharp digit-stroke spikes and nearly collinear mid-edge bumps. */
    fun cleanPolygonVertices(poly: List<PointFData>, epsilon: Float): List<PointFData> {
        if (poly.size <= 4) return poly
        val pts = poly.toMutableList()
        var changed = true
        var guard = 0
        while (changed && pts.size > 4 && guard < 12) {
            changed = false
            guard++
            var i = 0
            while (i < pts.size && pts.size > 4) {
                val prev = pts[(i - 1 + pts.size) % pts.size]
                val curr = pts[i]
                val next = pts[(i + 1) % pts.size]
                val d1 = hypot(curr.x - prev.x, curr.y - prev.y)
                val d2 = hypot(next.x - curr.x, next.y - curr.y)
                val chord = hypot(next.x - prev.x, next.y - prev.y)
                val ratio = if ((d1 + d2) > 1e-3f) chord / (d1 + d2) else 1f
                val maxLeg = max(d1, d2)
                val isSpike = (ratio < 0.52f && maxLeg < 42f) || (ratio < 0.26f && maxLeg < 88f)
                val isTiny = d1 < max(3.2f, epsilon * 1.15f) && d2 < max(3.2f, epsilon * 1.15f)
                if (isSpike || isTiny) {
                    pts.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }
        }
        changed = true
        guard = 0
        while (changed && pts.size > 4 && guard < 10) {
            changed = false
            guard++
            var i = 0
            while (i < pts.size && pts.size > 4) {
                val prev = pts[(i - 1 + pts.size) % pts.size]
                val curr = pts[i]
                val next = pts[(i + 1) % pts.size]
                val segLen = hypot(next.x - prev.x, next.y - prev.y)
                val perp = if (segLen < 1e-3f) 0f else {
                    abs((next.y - prev.y) * curr.x - (next.x - prev.x) * curr.y + next.x * prev.y - next.y * prev.x) / segLen
                }
                val tol = max(epsilon * 1.0f, segLen * 0.02f)
                if (perp <= tol && segLen >= hypot(curr.x - prev.x, curr.y - prev.y) * 0.9f) {
                    pts.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }
        }
        return pts
    }

    /** Spatial-hash planar topology cleanup snapping neighboring corners to exact shared vertices. */
    fun snapSharedPlotCorners(plots: List<DigitizePlot>, snapTolPx: Float): List<DigitizePlot> {
        if (plots.size < 2 || snapTolPx <= 0.5f) return plots
        val tolSq = snapTolPx * snapTolPx
        val cellSize = snapTolPx.coerceAtLeast(1f)

        data class VertexRef(val plotIdx: Int, val vertIdx: Int, val x: Float, val y: Float)

        val buckets = HashMap<Long, MutableList<Int>>()
        val refs = ArrayList<VertexRef>(plots.sumOf { it.points.size })
        plots.forEachIndexed { pi, plot ->
            plot.points.forEachIndexed { vi, pt ->
                val refIdx = refs.size
                refs.add(VertexRef(pi, vi, pt.x, pt.y))
                val key = cellKey(floor(pt.x / cellSize).toInt(), floor(pt.y / cellSize).toInt())
                buckets.getOrPut(key) { ArrayList(4) }.add(refIdx)
            }
        }

        val visited = BooleanArray(refs.size)
        val outPoints = Array(plots.size) { i -> plots[i].points.toMutableList() }

        for (i in refs.indices) {
            if (visited[i]) continue
            visited[i] = true
            val seed = refs[i]
            val cluster = ArrayList<Int>(4)
            cluster.add(i)
            val seenPlots = HashSet<Int>(4)
            seenPlots.add(seed.plotIdx)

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

    private fun countNeighbors8(mask: BooleanArray, w: Int, x: Int, y: Int): Int {
        val i = y * w + x
        var c = 0
        if (mask[i - 1]) c++
        if (mask[i + 1]) c++
        if (mask[i - w]) c++
        if (mask[i + w]) c++
        if (mask[i - w - 1]) c++
        if (mask[i - w + 1]) c++
        if (mask[i + w - 1]) c++
        if (mask[i + w + 1]) c++
        return c
    }

    private fun drawLineOnMask(mask: BooleanArray, w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        var cx = x0
        var cy = y0
        val dx = abs(x1 - x0)
        val dy = abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx - dy
        while (true) {
            if (cx in 0 until w && cy in 0 until h) {
                mask[cy * w + cx] = true
            }
            if (cx == x1 && cy == y1) break
            val e2 = err * 2
            if (e2 > -dy) { err -= dy; cx += sx }
            if (e2 < dx) { err += dx; cy += sy }
        }
    }

    private fun cellKey(cx: Int, cy: Int): Long =
        (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFFFFFFL)

    private fun dilate4(src: BooleanArray, dst: BooleanArray, w: Int, h: Int) {
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                var hit = src[i]
                if (!hit && x > 0 && src[i - 1]) hit = true
                if (!hit && x < w - 1 && src[i + 1]) hit = true
                if (!hit && y > 0 && src[i - w]) hit = true
                if (!hit && y < h - 1 && src[i + w]) hit = true
                dst[i] = hit
            }
        }
    }

    private fun erode4(src: BooleanArray, dst: BooleanArray, w: Int, h: Int) {
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                var keep = src[i]
                if (keep && x > 0 && !src[i - 1]) keep = false
                if (keep && x < w - 1 && !src[i + 1]) keep = false
                if (keep && y > 0 && !src[i - w]) keep = false
                if (keep && y < h - 1 && !src[i + w]) keep = false
                dst[i] = keep
            }
        }
    }

    private fun dilate8(src: BooleanArray, dst: BooleanArray, w: Int, h: Int) {
        for (y in 0 until h) {
            val row = y * w
            val hasUp = y > 0
            val hasDn = y < h - 1
            for (x in 0 until w) {
                val i = row + x
                var hit = src[i]
                val hasL = x > 0
                val hasR = x < w - 1
                if (!hit && hasL && src[i - 1]) hit = true
                if (!hit && hasR && src[i + 1]) hit = true
                if (!hit && hasUp && src[i - w]) hit = true
                if (!hit && hasDn && src[i + w]) hit = true
                if (!hit && hasUp && hasL && src[i - w - 1]) hit = true
                if (!hit && hasUp && hasR && src[i - w + 1]) hit = true
                if (!hit && hasDn && hasL && src[i + w - 1]) hit = true
                if (!hit && hasDn && hasR && src[i + w + 1]) hit = true
                dst[i] = hit
            }
        }
    }

    private fun erode8(src: BooleanArray, dst: BooleanArray, w: Int, h: Int) {
        for (y in 0 until h) {
            val row = y * w
            val hasUp = y > 0
            val hasDn = y < h - 1
            for (x in 0 until w) {
                val i = row + x
                var keep = src[i]
                val hasL = x > 0
                val hasR = x < w - 1
                if (keep && hasL && !src[i - 1]) keep = false
                if (keep && hasR && !src[i + 1]) keep = false
                if (keep && hasUp && !src[i - w]) keep = false
                if (keep && hasDn && !src[i + w]) keep = false
                if (keep && hasUp && hasL && !src[i - w - 1]) keep = false
                if (keep && hasUp && hasR && !src[i - w + 1]) keep = false
                if (keep && hasDn && hasL && !src[i + w - 1]) keep = false
                if (keep && hasDn && hasR && !src[i + w + 1]) keep = false
                dst[i] = keep
            }
        }
    }
}
