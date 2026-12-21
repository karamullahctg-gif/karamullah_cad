package com.example.processing

import android.graphics.Bitmap
import android.graphics.Rect
import com.example.model.PointFData
import com.example.model.TransformMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin, offline boundary-line matcher for Auto Pantograph.
 *
 * Uses downsampled clean ink alpha maps + Chamfer distance-field correlation
 * to automatically detect both:
 * 1) Same-area OVERLAP (e.g. CS vs RS/BS of the same Mouza sheet)
 * 2) Adjacent-sheet EDGE STITCHING (North / South / East / West shared boundary)
 */
object AutoPantographMatcher {

    enum class MatchRelation(val labelBn: String) {
        OVERLAP("ওভারল্যাপ মিল"),
        ADJACENT_EAST("পূর্ব পাশে জোড়া"),
        ADJACENT_WEST("পশ্চিম পাশে জোড়া"),
        ADJACENT_NORTH("উত্তর পাশে জোড়া"),
        ADJACENT_SOUTH("দক্ষিণ পাশে জোড়া"),
    }

    data class AutoMatchResult(
        val map1Points: List<PointFData>,
        val map2Points: List<PointFData>,
        val confidencePercent: Int,
        val relation: MatchRelation,
        val rotationDeg: Float,
        val scaleRatio: Float,
    )

    private class InkGrid(
        val width: Int,
        val height: Int,
        val data: FloatArray, // 0..1 ink strength
        val origOffsetX: Float, // full bitmap X of grid (0,0)
        val origOffsetY: Float, // full bitmap Y of grid (0,0)
        val origScale: Float,   // grid px -> full bitmap px
    )

    private data class Candidate(
        val scale: Float,      // maps g2 coords -> g1 coords
        val angleRad: Float,
        val tx: Float,         // g1 X of g2 center
        val ty: Float,         // g1 Y of g2 center
        val score: Float,
        val relation: MatchRelation,
    )

    fun matchMaps(
        map1Bitmap: Bitmap,
        map2Bitmap: Bitmap,
        mode: TransformMode,
        expectedScaleRatio: Float? = null,
    ): AutoMatchResult? {
        val g1 = extractInkGrid(map1Bitmap, targetMaxSide = 220) ?: return null
        val g2 = extractInkGrid(map2Bitmap, targetMaxSide = 220) ?: return null

        // Build smooth Chamfer distance field on Map 1 with generous padding for adjacent sheets
        val pad = max(g1.width, g1.height)
        val fieldW = g1.width + pad * 2
        val fieldH = g1.height + pad * 2
        val dist1 = computeChamferDistanceField(g1, fieldW, fieldH, pad, sigma = 3.2f)
        val dist1Fine = computeChamferDistanceField(g1, fieldW, fieldH, pad, sigma = 1.6f)

        // Extract evenly spaced strong boundary pixels from Map 2 (full + per-side outer borders)
        val allEdgePts = sampleStrongEdges(g2, maxSamples = 460)
        if (allEdgePts.size < 20) return null

        val g2Cx = g2.width / 2f
        val g2Cy = g2.height / 2f
        val g1Cx = g1.width / 2f
        val g1Cy = g1.height / 2f

        // Compute normalized scale ratio matching actual physical ink spans (+ optional user scale hint)
        val rawFitScale = min(
            g1.width.toFloat() / g2.width.toFloat(),
            g1.height.toFloat() / g2.height.toFloat(),
        ).coerceIn(0.35f, 2.8f)
        val baseFitScale = if (expectedScaleRatio != null && expectedScaleRatio > 0.05f) {
            (rawFitScale * expectedScaleRatio).coerceIn(0.18f, 5.5f)
        } else {
            rawFitScale
        }

        val candidates = mutableListOf<Candidate>()

        // --- 1. Same-area OVERLAP coarse search ---
        val overlapScales = floatArrayOf(
            baseFitScale * 0.85f,
            baseFitScale * 0.95f,
            baseFitScale * 1.00f,
            baseFitScale * 1.05f,
            baseFitScale * 1.15f,
        )
        val coarseAnglesDeg = floatArrayOf(-9f, -6f, -3f, 0f, 3f, 6f, 9f)
        val coarsePts = if (allEdgePts.size > 260) allEdgePts.filterIndexed { i, _ -> i % 2 == 0 } else allEdgePts

        val shiftRangeX = (g1.width * 0.28f).roundToInt()
        val shiftRangeY = (g1.height * 0.28f).roundToInt()
        val shiftStep = max(6, min(g1.width, g1.height) / 14)

        var bestOverlap: Candidate? = null
        for (sc in overlapScales) {
            for (deg in coarseAnglesDeg) {
                val rad = Math.toRadians(deg.toDouble()).toFloat()
                val cosA = cos(rad) * sc
                val sinA = sin(rad) * sc
                var dy = -shiftRangeY
                while (dy <= shiftRangeY) {
                    var dx = -shiftRangeX
                    while (dx <= shiftRangeX) {
                        val tx = g1Cx + dx
                        val ty = g1Cy + dy
                        val score = scorePoints(coarsePts, g2Cx, g2Cy, cosA, sinA, tx, ty, dist1, fieldW, fieldH, pad)
                        if (bestOverlap == null || score > bestOverlap.score) {
                            bestOverlap = Candidate(sc, rad, tx, ty, score, MatchRelation.OVERLAP)
                        }
                        dx += shiftStep
                    }
                    dy += shiftStep
                }
            }
        }
        if (bestOverlap != null) {
            candidates.add(bestOverlap)
            // Also keep an exact center 0-degree seed for identical/near-identical sheets
            val zeroScore = scorePoints(coarsePts, g2Cx, g2Cy, baseFitScale, 0f, g1Cx, g1Cy, dist1, fieldW, fieldH, pad)
            candidates.add(Candidate(baseFitScale, 0f, g1Cx, g1Cy, zeroScore, MatchRelation.OVERLAP))
        }

        // --- 2. Adjacent-sheet BOUNDARY STITCHING coarse search (E/W/N/S) ---
        val leftPts = sampleBorderEdges(g2, side = 0, maxSamples = 180)
        val rightPts = sampleBorderEdges(g2, side = 1, maxSamples = 180)
        val topPts = sampleBorderEdges(g2, side = 2, maxSamples = 180)
        val bottomPts = sampleBorderEdges(g2, side = 3, maxSamples = 180)

        val adjScales = floatArrayOf(baseFitScale * 0.92f, baseFitScale * 1.0f, baseFitScale * 1.08f)
        val adjAngles = floatArrayOf(-4f, 0f, 4f)

        // Slide Map 2's LEFT edge along Map 1's RIGHT edge -> EAST neighbor
        searchAdjacent(
            pts = leftPts, g2Cx = g2Cx, g2Cy = g2Cy,
            dist = dist1, fieldW = fieldW, fieldH = fieldH, pad = pad,
            scales = adjScales, anglesDeg = adjAngles,
            baseTx = g1.width + g2.width * baseFitScale * 0.45f,
            baseTy = g1Cy,
            rangeX = (g2.width * 0.30f).roundToInt(),
            rangeY = (g1.height * 0.45f).roundToInt(),
            step = max(5, min(g1.width, g1.height) / 16),
            relation = MatchRelation.ADJACENT_EAST,
        )?.let { candidates.add(it) }

        // Slide Map 2's RIGHT edge along Map 1's LEFT edge -> WEST neighbor
        searchAdjacent(
            pts = rightPts, g2Cx = g2Cx, g2Cy = g2Cy,
            dist = dist1, fieldW = fieldW, fieldH = fieldH, pad = pad,
            scales = adjScales, anglesDeg = adjAngles,
            baseTx = -g2.width * baseFitScale * 0.45f,
            baseTy = g1Cy,
            rangeX = (g2.width * 0.30f).roundToInt(),
            rangeY = (g1.height * 0.45f).roundToInt(),
            step = max(5, min(g1.width, g1.height) / 16),
            relation = MatchRelation.ADJACENT_WEST,
        )?.let { candidates.add(it) }

        // Slide Map 2's BOTTOM edge along Map 1's TOP edge -> NORTH neighbor
        searchAdjacent(
            pts = bottomPts, g2Cx = g2Cx, g2Cy = g2Cy,
            dist = dist1, fieldW = fieldW, fieldH = fieldH, pad = pad,
            scales = adjScales, anglesDeg = adjAngles,
            baseTx = g1Cx,
            baseTy = -g2.height * baseFitScale * 0.45f,
            rangeX = (g1.width * 0.45f).roundToInt(),
            rangeY = (g2.height * 0.30f).roundToInt(),
            step = max(5, min(g1.width, g1.height) / 16),
            relation = MatchRelation.ADJACENT_NORTH,
        )?.let { candidates.add(it) }

        // Slide Map 2's TOP edge along Map 1's BOTTOM edge -> SOUTH neighbor
        searchAdjacent(
            pts = topPts, g2Cx = g2Cx, g2Cy = g2Cy,
            dist = dist1, fieldW = fieldW, fieldH = fieldH, pad = pad,
            scales = adjScales, anglesDeg = adjAngles,
            baseTx = g1Cx,
            baseTy = g1.height + g2.height * baseFitScale * 0.45f,
            rangeX = (g1.width * 0.45f).roundToInt(),
            rangeY = (g2.height * 0.30f).roundToInt(),
            step = max(5, min(g1.width, g1.height) / 16),
            relation = MatchRelation.ADJACENT_SOUTH,
        )?.let { candidates.add(it) }

        if (candidates.isEmpty()) return null

        // --- 3. Multi-stage local fine refinement ---
        val refined = candidates.map { cand ->
            val pts = when (cand.relation) {
                MatchRelation.OVERLAP -> allEdgePts
                MatchRelation.ADJACENT_EAST -> leftPts
                MatchRelation.ADJACENT_WEST -> rightPts
                MatchRelation.ADJACENT_NORTH -> bottomPts
                MatchRelation.ADJACENT_SOUTH -> topPts
            }
            var cur = refineCandidate(cand, pts, g2Cx, g2Cy, dist1, fieldW, fieldH, pad, transRange = 8f, transStep = 2f, degRange = 2.4f, degStep = 0.6f, scaleRange = 0.04f, scaleStep = 0.02f)
            cur = refineCandidate(cur, pts, g2Cx, g2Cy, dist1Fine, fieldW, fieldH, pad, transRange = 3.5f, transStep = 1f, degRange = 0.9f, degStep = 0.25f, scaleRange = 0.016f, scaleStep = 0.008f)
            cur = refineCandidate(cur, pts, g2Cx, g2Cy, dist1Fine, fieldW, fieldH, pad, transRange = 1.2f, transStep = 0.4f, degRange = 0.3f, degStep = 0.1f, scaleRange = 0.006f, scaleStep = 0.003f)
            cur
        }

        // Prefer full OVERLAP slightly over single-edge match when scores are close
        val winner = refined.maxByOrNull { c ->
            if (c.relation == MatchRelation.OVERLAP) c.score * 1.06f else c.score * 0.92f
        } ?: return null

        // Re-evaluate final overlap confidence honestly on [0..100]
        val finalOverlapConfidence = (winner.score * 100f).roundToInt().coerceIn(10, 99)

        // Build clean correspondence control points in full-resolution bitmap coordinates
        val srcPts = when (mode) {
            TransformMode.TWO_POINT -> listOf(
                PointFData(
                    g2.origOffsetX + g2.width * 0.22f * g2.origScale,
                    g2.origOffsetY + g2.height * 0.25f * g2.origScale,
                ),
                PointFData(
                    g2.origOffsetX + g2.width * 0.78f * g2.origScale,
                    g2.origOffsetY + g2.height * 0.75f * g2.origScale,
                ),
            )
            TransformMode.FOUR_POINT -> listOf(
                PointFData(
                    g2.origOffsetX + g2.width * 0.15f * g2.origScale,
                    g2.origOffsetY + g2.height * 0.15f * g2.origScale,
                ),
                PointFData(
                    g2.origOffsetX + g2.width * 0.85f * g2.origScale,
                    g2.origOffsetY + g2.height * 0.15f * g2.origScale,
                ),
                PointFData(
                    g2.origOffsetX + g2.width * 0.85f * g2.origScale,
                    g2.origOffsetY + g2.height * 0.85f * g2.origScale,
                ),
                PointFData(
                    g2.origOffsetX + g2.width * 0.15f * g2.origScale,
                    g2.origOffsetY + g2.height * 0.85f * g2.origScale,
                ),
            )
            TransformMode.MULTI_POINT -> listOf(
                PointFData(g2.origOffsetX + g2.width * 0.15f * g2.origScale, g2.origOffsetY + g2.height * 0.15f * g2.origScale),
                PointFData(g2.origOffsetX + g2.width * 0.85f * g2.origScale, g2.origOffsetY + g2.height * 0.15f * g2.origScale),
                PointFData(g2.origOffsetX + g2.width * 0.85f * g2.origScale, g2.origOffsetY + g2.height * 0.85f * g2.origScale),
                PointFData(g2.origOffsetX + g2.width * 0.15f * g2.origScale, g2.origOffsetY + g2.height * 0.85f * g2.origScale),
                PointFData(g2.origOffsetX + g2.width * 0.50f * g2.origScale, g2.origOffsetY + g2.height * 0.15f * g2.origScale),
                PointFData(g2.origOffsetX + g2.width * 0.50f * g2.origScale, g2.origOffsetY + g2.height * 0.85f * g2.origScale),
            )
        }

        val cosA = cos(winner.angleRad) * winner.scale
        val sinA = sin(winner.angleRad) * winner.scale

        val dstPts = srcPts.map { sp ->
            val g2x = (sp.x - g2.origOffsetX) / g2.origScale
            val g2y = (sp.y - g2.origOffsetY) / g2.origScale
            val dx = g2x - g2Cx
            val dy = g2y - g2Cy
            val g1x = cosA * dx - sinA * dy + winner.tx
            val g1y = sinA * dx + cosA * dy + winner.ty
            PointFData(
                x = g1.origOffsetX + g1x * g1.origScale,
                y = g1.origOffsetY + g1y * g1.origScale,
            )
        }

        val trueScaleRatio = winner.scale * (g1.origScale / g2.origScale)
        val rotDeg = Math.toDegrees(winner.angleRad.toDouble()).toFloat()

        return AutoMatchResult(
            map1Points = dstPts,
            map2Points = srcPts,
            confidencePercent = finalOverlapConfidence,
            relation = winner.relation,
            rotationDeg = rotDeg,
            scaleRatio = trueScaleRatio,
        )
    }

    private fun extractInkGrid(bitmap: Bitmap, targetMaxSide: Int): InkGrid? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 16 || h < 16) return null

        // Find tight bounding box of actual ink (ignores huge blank scanned margins)
        val step = max(1, max(w, h) / 360)
        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0
        var found = false
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val a = (bitmap.getPixel(x, y) ushr 24) and 0xFF
                if (a > 60) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    found = true
                }
                x += step
            }
            y += step
        }
        if (!found || maxX <= minX + 10 || maxY <= minY + 10) return null

        val padOrig = (max(maxX - minX, maxY - minY) * 0.02f).roundToInt()
        val rect = Rect(
            max(0, minX - padOrig),
            max(0, minY - padOrig),
            min(w, maxX + padOrig),
            min(h, maxY + padOrig),
        )
        val cropW = rect.width()
        val cropH = rect.height()
        val scaleDown = max(cropW, cropH).toFloat() / targetMaxSide.toFloat()
        val gw = max(16, (cropW / scaleDown).roundToInt())
        val gh = max(16, (cropH / scaleDown).roundToInt())
        val grid = FloatArray(gw * gh)

        // Max-pooling downsampling preserves thin boundary lines cleanly
        for (gy in 0 until gh) {
            val sy0 = rect.top + (gy * cropH) / gh
            val sy1 = min(rect.bottom, rect.top + ((gy + 1) * cropH) / gh).coerceAtLeast(sy0 + 1)
            for (gx in 0 until gw) {
                val sx0 = rect.left + (gx * cropW) / gw
                val sx1 = min(rect.right, rect.left + ((gx + 1) * cropW) / gw).coerceAtLeast(sx0 + 1)
                var maxA = 0
                val innerStep = max(1, max(sx1 - sx0, sy1 - sy0) / 3)
                var py = sy0
                while (py < sy1) {
                    var px = sx0
                    while (px < sx1) {
                        val a = (bitmap.getPixel(px, py) ushr 24) and 0xFF
                        if (a > maxA) maxA = a
                        px += innerStep
                    }
                    py += innerStep
                }
                grid[gy * gw + gx] = maxA / 255f
            }
        }

        return InkGrid(
            width = gw,
            height = gh,
            data = grid,
            origOffsetX = rect.left.toFloat(),
            origOffsetY = rect.top.toFloat(),
            origScale = cropW.toFloat() / gw.toFloat(),
        )
    }

    private fun computeChamferDistanceField(
        g: InkGrid,
        fieldW: Int,
        fieldH: Int,
        pad: Int,
        sigma: Float,
    ): FloatArray {
        val total = fieldW * fieldH
        val inf = 1e6f
        val dist = FloatArray(total) { inf }

        for (y in 0 until g.height) {
            val fy = y + pad
            val gRow = y * g.width
            val fRow = fy * fieldW
            for (x in 0 until g.width) {
                if (g.data[gRow + x] > 0.35f) {
                    dist[fRow + x + pad] = 0f
                }
            }
        }

        // Forward pass
        for (y in 1 until fieldH - 1) {
            val row = y * fieldW
            val prev = (y - 1) * fieldW
            for (x in 1 until fieldW - 1) {
                val i = row + x
                var d = dist[i]
                val dUp = dist[prev + x] + 1f
                if (dUp < d) d = dUp
                val dLeft = dist[i - 1] + 1f
                if (dLeft < d) d = dLeft
                val dUL = dist[prev + x - 1] + 1.414f
                if (dUL < d) d = dUL
                val dUR = dist[prev + x + 1] + 1.414f
                if (dUR < d) d = dUR
                dist[i] = d
            }
        }

        // Backward pass
        for (y in fieldH - 2 downTo 1) {
            val row = y * fieldW
            val next = (y + 1) * fieldW
            for (x in fieldW - 2 downTo 1) {
                val i = row + x
                var d = dist[i]
                val dDn = dist[next + x] + 1f
                if (dDn < d) d = dDn
                val dRight = dist[i + 1] + 1f
                if (dRight < d) d = dRight
                val dDR = dist[next + x + 1] + 1.414f
                if (dDR < d) d = dDR
                val dDL = dist[next + x - 1] + 1.414f
                if (dDL < d) d = dDL
                dist[i] = d
            }
        }

        // Convert distances into smooth [0..1] similarity field
        val invTwoSigmaSq = 1f / (2f * sigma * sigma)
        for (i in 0 until total) {
            val d = dist[i]
            dist[i] = if (d > sigma * 4f) 0f else exp(-d * d * invTwoSigmaSq)
        }
        return dist
    }

    private fun sampleStrongEdges(g: InkGrid, maxSamples: Int): List<PointFData> {
        val all = ArrayList<PointFData>(maxSamples * 2)
        for (y in 0 until g.height) {
            val row = y * g.width
            for (x in 0 until g.width) {
                if (g.data[row + x] > 0.45f) {
                    all.add(PointFData(x.toFloat(), y.toFloat()))
                }
            }
        }
        if (all.size <= maxSamples) return all
        val stride = all.size.toFloat() / maxSamples.toFloat()
        return buildList(maxSamples) {
            var i = 0f
            while (i.toInt() < all.size && size < maxSamples) {
                add(all[i.toInt()])
                i += stride
            }
        }
    }

    /**
     * Collects outer boundary points for adjacent-sheet stitching.
     * side: 0=left, 1=right, 2=top, 3=bottom.
     */
    private fun sampleBorderEdges(g: InkGrid, side: Int, maxSamples: Int): List<PointFData> {
        val band = max(8, (min(g.width, g.height) * 0.14f).roundToInt())
        val pts = ArrayList<PointFData>()
        when (side) {
            0 -> for (y in 0 until g.height) {
                val xMax = min(g.width, band)
                for (x in 0 until xMax) {
                    if (g.data[y * g.width + x] > 0.42f) {
                        pts.add(PointFData(x.toFloat(), y.toFloat()))
                        break // outermost left contour point for this row
                    }
                }
            }
            1 -> for (y in 0 until g.height) {
                val xMin = max(0, g.width - band)
                for (x in g.width - 1 downTo xMin) {
                    if (g.data[y * g.width + x] > 0.42f) {
                        pts.add(PointFData(x.toFloat(), y.toFloat()))
                        break
                    }
                }
            }
            2 -> for (x in 0 until g.width) {
                val yMax = min(g.height, band)
                for (y in 0 until yMax) {
                    if (g.data[y * g.width + x] > 0.42f) {
                        pts.add(PointFData(x.toFloat(), y.toFloat()))
                        break
                    }
                }
            }
            else -> for (x in 0 until g.width) {
                val yMin = max(0, g.height - band)
                for (y in g.height - 1 downTo yMin) {
                    if (g.data[y * g.width + x] > 0.42f) {
                        pts.add(PointFData(x.toFloat(), y.toFloat()))
                        break
                    }
                }
            }
        }
        if (pts.size <= maxSamples) return pts
        val stride = pts.size.toFloat() / maxSamples.toFloat()
        return buildList(maxSamples) {
            var i = 0f
            while (i.toInt() < pts.size && size < maxSamples) {
                add(pts[i.toInt()])
                i += stride
            }
        }
    }

    private fun searchAdjacent(
        pts: List<PointFData>,
        g2Cx: Float,
        g2Cy: Float,
        dist: FloatArray,
        fieldW: Int,
        fieldH: Int,
        pad: Int,
        scales: FloatArray,
        anglesDeg: FloatArray,
        baseTx: Float,
        baseTy: Float,
        rangeX: Int,
        rangeY: Int,
        step: Int,
        relation: MatchRelation,
    ): Candidate? {
        if (pts.size < 12) return null
        var best: Candidate? = null
        for (sc in scales) {
            for (deg in anglesDeg) {
                val rad = Math.toRadians(deg.toDouble()).toFloat()
                val cosA = cos(rad) * sc
                val sinA = sin(rad) * sc
                var dy = -rangeY
                while (dy <= rangeY) {
                    var dx = -rangeX
                    while (dx <= rangeX) {
                        val tx = baseTx + dx
                        val ty = baseTy + dy
                        val score = scorePoints(pts, g2Cx, g2Cy, cosA, sinA, tx, ty, dist, fieldW, fieldH, pad)
                        if (best == null || score > best.score) {
                            best = Candidate(sc, rad, tx, ty, score, relation)
                        }
                        dx += step
                    }
                    dy += step
                }
            }
        }
        return best
    }

    private fun refineCandidate(
        start: Candidate,
        pts: List<PointFData>,
        g2Cx: Float,
        g2Cy: Float,
        dist: FloatArray,
        fieldW: Int,
        fieldH: Int,
        pad: Int,
        transRange: Float,
        transStep: Float,
        degRange: Float,
        degStep: Float,
        scaleRange: Float,
        scaleStep: Float,
    ): Candidate {
        var best = start
        val startDeg = Math.toDegrees(start.angleRad.toDouble()).toFloat()
        var ds = -scaleRange
        while (ds <= scaleRange + 0.0001f) {
            val sc = (start.scale * (1f + ds)).coerceIn(0.3f, 3.2f)
            var dd = -degRange
            while (dd <= degRange + 0.0001f) {
                val rad = Math.toRadians((startDeg + dd).toDouble()).toFloat()
                val cosA = cos(rad) * sc
                val sinA = sin(rad) * sc
                var dy = -transRange
                while (dy <= transRange + 0.0001f) {
                    var dx = -transRange
                    while (dx <= transRange + 0.0001f) {
                        val tx = start.tx + dx
                        val ty = start.ty + dy
                        val score = scorePoints(pts, g2Cx, g2Cy, cosA, sinA, tx, ty, dist, fieldW, fieldH, pad)
                        if (score > best.score) {
                            best = best.copy(scale = sc, angleRad = rad, tx = tx, ty = ty, score = score)
                        }
                        dx += transStep
                    }
                    dy += transStep
                }
                dd += degStep
            }
            ds += scaleStep
        }
        return best
    }

    private fun scorePoints(
        pts: List<PointFData>,
        g2Cx: Float,
        g2Cy: Float,
        cosA: Float,
        sinA: Float,
        tx: Float,
        ty: Float,
        simField: FloatArray,
        fieldW: Int,
        fieldH: Int,
        pad: Int,
    ): Float {
        var sum = 0f
        val count = pts.size
        for (i in 0 until count) {
            val p = pts[i]
            val dx = p.x - g2Cx
            val dy = p.y - g2Cy
            val fx = (cosA * dx - sinA * dy + tx).roundToInt() + pad
            val fy = (sinA * dx + cosA * dy + ty).roundToInt() + pad
            if (fx in 0 until fieldW && fy in 0 until fieldH) {
                sum += simField[fy * fieldW + fx]
            }
        }
        return sum / sqrt(count.toFloat() * count.toFloat()).coerceAtLeast(1f)
    }
}
