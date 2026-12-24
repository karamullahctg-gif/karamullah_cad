package com.example.ui.digitize

import android.graphics.Bitmap
import android.graphics.RectF
import com.example.model.PointFData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dedicated full-sheet automated Mouza map vectorizer for Map Digitize.
 *
 * Pipeline:
 * 1. Per-pixel Sauvola-inspired overlapping tile scan via [MapDigitizeTileScanEngine]
 *    (zero seam lines, smooth real-time 0% -> 62% progress from the very first tile).
 * 2. Morphological closing (dilate + erode) to bridge faded lines without fattening walls.
 * 3. Outer background suppression + connected-component labeling + per-plot interior closing
 *    (removes digit-stroke notches touching walls).
 * 4. 8-connected Moore contour tracing + Douglas-Peucker + spike/collinear pruning.
 * 5. Shared-corner planar topology snapping so adjacent plots share exact vertices.
 */
internal object MapDigitizeVectorEngine {

    private const val MAX_DETECTED_PLOTS = 1200

    data class VectorScanProgress(
        val stageLabelBn: String,
        val progress: Float,
        val completedTiles: Int,
        val totalTiles: Int,
        val tileRectNorm: RectF?,
        val foundPlotCount: Int = 0,
    )

    data class VectorScanOutput(
        val plots: List<DigitizePlot>,
        val tileCount: Int,
        val flaggedCount: Int,
    )

    suspend fun digitizeWholeSheet(
        bitmap: Bitmap,
        borderThreshold: Int,
        sealGapsPasses: Int,
        simplifyStrength: Int = 1,
        onProgress: (VectorScanProgress) -> Unit,
    ): VectorScanOutput = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return@withContext VectorScanOutput(emptyList(), 0, 0)
        }

        // Stage 1: Per-pixel Sauvola adaptive overlapping tile scan (0% -> 62%)
        val tileResult = MapDigitizeTileScanEngine.scanSheet(
            bitmap = bitmap,
            threshold = borderThreshold,
            visualPauseMs = 14L,
        ) { p ->
            onProgress(
                VectorScanProgress(
                    stageLabelBn = "আলো ও কালি বিশ্লেষণ...",
                    progress = (p.progress * 0.62f).coerceIn(0f, 0.62f),
                    completedTiles = p.completedTiles,
                    totalTiles = p.totalTiles,
                    tileRectNorm = p.tileRectNorm,
                    foundPlotCount = 0,
                )
            )
        } ?: return@withContext VectorScanOutput(emptyList(), 0, 0)

        // Single-pass scaling already enforced inside MapDigitizeTileScanEngine (zero asymmetric shift!)
        val ww = tileResult.ww
        val wh = tileResult.wh
        val rawBorder = tileResult.rawBorder
        val invScale = 1f / tileResult.scale.coerceAtLeast(0.01f)

        // Stage 2: True Morphological Closing — dilate + erode bridges breaks without shrinking areas (62% -> 68%)
        onProgress(
            VectorScanProgress(
                stageLabelBn = "ভাঙা আইল জোড়া হচ্ছে...",
                progress = 0.65f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
            )
        )
        val passes = sealGapsPasses.coerceIn(0, 2)
        val activeBorder = MapDigitizeTopologyHelper.closeBorderMask(rawBorder, ww, wh, passes)
        yield()

        // Stage 3: Connected-component labeling + per-plot closing + contour extraction (68% -> 92%)
        onProgress(
            VectorScanProgress(
                stageLabelBn = "প্লট সীমানা তৈরি হচ্ছে...",
                progress = 0.69f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
            )
        )

        val labels = IntArray(ww * wh) // 0 = unvisited, -1 = background/rejected, >0 = plot id
        val queue = IntArray(ww * wh)
        val totalPixels = ww * wh
        val minPlotPx = max(130, (totalPixels * 0.00016).roundToInt())
        val maxPlotPx = (totalPixels * 0.42).roundToInt()

        // Flood-fill outer sheet margins starting along edges as label = -1
        markBorderBackground(activeBorder, labels, queue, ww, wh)
        yield()

        val rawCandidates = ArrayList<TempPlotCandidate>(256)
        var currentLabel = 0

        for (y in 2 until wh - 2) {
            val rowOff = y * ww
            for (x in 2 until ww - 2) {
                val startIdx = rowOff + x
                if (activeBorder[startIdx] || labels[startIdx] != 0) continue

                currentLabel++
                var head = 0
                var tail = 0
                labels[startIdx] = currentLabel
                queue[tail++] = startIdx

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var touchesEdge = false

                while (head < tail) {
                    val idx = queue[head++]
                    val cx = idx % ww
                    val cy = idx / ww
                    if (cx == 0 || cy == 0 || cx == ww - 1 || cy == wh - 1) touchesEdge = true
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    if (cx > 0) {
                        val n = idx - 1
                        if (!activeBorder[n] && labels[n] == 0) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (cx < ww - 1) {
                        val n = idx + 1
                        if (!activeBorder[n] && labels[n] == 0) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (cy > 0) {
                        val n = idx - ww
                        if (!activeBorder[n] && labels[n] == 0) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                    if (cy < wh - 1) {
                        val n = idx + ww
                        if (!activeBorder[n] && labels[n] == 0) { labels[n] = currentLabel; queue[tail++] = n }
                    }
                }

                val areaPx = tail
                if (touchesEdge || areaPx < minPlotPx || areaPx > maxPlotPx) continue
                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                if (bw < 10 || bh < 10) continue

                // Quick solidity rejection for huge hollow sheet frames / text boxes
                val fillRatio = areaPx.toFloat() / (bw * bh).coerceAtLeast(1)
                if (fillRatio < 0.14f && areaPx > minPlotPx * 4) continue

                val tight = MapDigitizeTopologyHelper.closePlotRegion(labels, currentLabel, ww, wh, minX, minY, maxX, maxY)
                val contour = traceOuterContour(labels, currentLabel, ww, wh, tight[0], tight[1], tight[2], tight[3])
                if (contour.size < 6) continue

                val epsScale = when (simplifyStrength.coerceIn(0, 2)) {
                    0 -> 0.65f
                    2 -> 1.45f
                    else -> 1.0f
                }
                val eps = (if (contour.size > 480) 2.6f else 1.9f) * epsScale
                val maxVerts = when (simplifyStrength.coerceIn(0, 2)) {
                    0 -> if (contour.size > 480) 96 else 64
                    2 -> if (contour.size > 480) 36 else 24
                    else -> if (contour.size > 480) 64 else 42
                }
                val simplifiedRaw = douglasPeuckerClosed(contour, eps, maxVerts)
                val simplified = MapDigitizeTopologyHelper.cleanPolygonVertices(simplifiedRaw, eps)
                if (simplified.size < 3) continue

                val snapped = if (passes > 0) {
                    simplified.map { snapToRawBorder(rawBorder, ww, wh, it, radius = passes + 1) }
                } else {
                    simplified
                }

                val mapped = snapped.map { PointFData(it.x * invScale, it.y * invScale) }
                val aspect = max(bw, bh).toFloat() / min(bw, bh).coerceAtLeast(1)
                val needsReview = areaPx < minPlotPx * 2 || aspect > 6.0f || mapped.size > 38
                val reason = when {
                    areaPx < minPlotPx * 2 -> "ছোট প্লট — নম্বর যাচাই করুন"
                    aspect > 6.0f -> "সরু দাগ/রাস্তা — যাচাই করুন"
                    mapped.size > 38 -> "জটিল সীমানা — যাচাই করুন"
                    else -> ""
                }
                rawCandidates.add(
                    TempPlotCandidate(
                        points = mapped,
                        centroidX = mapped.map { it.x }.average().toFloat(),
                        centroidY = mapped.map { it.y }.average().toFloat(),
                        needsReview = needsReview,
                        reasonBn = reason,
                    )
                )

                if (rawCandidates.size >= MAX_DETECTED_PLOTS) break
            }
            if (rawCandidates.size >= MAX_DETECTED_PLOTS) break
            if (y % 32 == 0) {
                yield()
                val frac = y.toFloat() / wh.toFloat()
                onProgress(
                    VectorScanProgress(
                        stageLabelBn = "প্লট বের হচ্ছে...",
                        progress = 0.69f + frac * 0.23f,
                        completedTiles = tileResult.tileCount,
                        totalTiles = tileResult.tileCount,
                        tileRectNorm = null,
                        foundPlotCount = rawCandidates.size,
                    )
                )
            }
        }

        // Stage 4: Sort plots cleanly + shared-corner planar topology snapping (92% -> 99%)
        onProgress(
            VectorScanProgress(
                stageLabelBn = "কোণা ও জোড়া মেলানো হচ্ছে...",
                progress = 0.94f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
                foundPlotCount = rawCandidates.size,
            )
        )
        val stripHeight = (bitmap.height / 18f).coerceAtLeast(48f)
        val sorted = rawCandidates.sortedWith(
            compareBy<TempPlotCandidate> { (it.centroidY / stripHeight).toInt() }
                .thenBy { it.centroidX }
        )

        val initialPlots = sorted.mapIndexed { idx, c ->
            DigitizePlot(
                autoIndex = idx + 1,
                plotNumber = "",
                points = c.points,
                needsReview = c.needsReview,
                reviewReasonBn = c.reasonBn,
            )
        }
        val snapTolPx = (3.4f * invScale).coerceIn(2.6f, 7.5f)
        val plots = MapDigitizeTopologyHelper.snapSharedPlotCorners(initialPlots, snapTolPx)

        onProgress(
            VectorScanProgress(
                stageLabelBn = "ডিজিটাল নকশা প্রস্তুত!",
                progress = 1f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
                foundPlotCount = plots.size,
            )
        )

        VectorScanOutput(
            plots = plots,
            tileCount = tileResult.tileCount,
            flaggedCount = plots.count { it.needsReview },
        )
    }

    /** Extracts a crisp zoomed-in crop of a plot from the original scanned sheet for manual number entry. */
    fun cropPlotThumbnail(source: Bitmap?, plot: DigitizePlot, targetMaxPx: Int = 420): Bitmap? {
        if (source == null || source.isRecycled || plot.points.size < 3) return null
        val b = plot.bounds()
        val pad = max(b.width(), b.height()) * 0.28f + 16f
        val left = (b.left - pad).roundToInt().coerceIn(0, source.width - 1)
        val top = (b.top - pad).roundToInt().coerceIn(0, source.height - 1)
        val right = (b.right + pad).roundToInt().coerceIn(left + 1, source.width)
        val bottom = (b.bottom + pad).roundToInt().coerceIn(top + 1, source.height)
        val cw = (right - left).coerceAtLeast(1)
        val ch = (bottom - top).coerceAtLeast(1)
        return runCatching {
            val rawCrop = Bitmap.createBitmap(source, left, top, cw, ch)
            val scale = min(targetMaxPx.toFloat() / max(cw, ch), 2.5f)
            if (scale in 0.96f..1.04f) {
                rawCrop
            } else {
                val scaled = Bitmap.createScaledBitmap(
                    rawCrop,
                    (cw * scale).roundToInt().coerceAtLeast(1),
                    (ch * scale).roundToInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== rawCrop) rawCrop.recycle()
                scaled
            }
        }.getOrNull()
    }

    private data class TempPlotCandidate(
        val points: List<PointFData>,
        val centroidX: Float,
        val centroidY: Float,
        val needsReview: Boolean,
        val reasonBn: String,
    )

    private fun markBorderBackground(
        border: BooleanArray,
        labels: IntArray,
        queue: IntArray,
        ww: Int,
        wh: Int,
    ) {
        var head = 0
        var tail = 0
        fun seed(x: Int, y: Int) {
            val idx = y * ww + x
            if (!border[idx] && labels[idx] == 0) {
                labels[idx] = -1
                queue[tail++] = idx
            }
        }
        for (x in 0 until ww) {
            seed(x, 0)
            seed(x, wh - 1)
        }
        for (y in 0 until wh) {
            seed(0, y)
            seed(ww - 1, y)
        }
        while (head < tail) {
            val idx = queue[head++]
            val cx = idx % ww
            val cy = idx / ww
            if (cx > 0) {
                val n = idx - 1
                if (!border[n] && labels[n] == 0) { labels[n] = -1; queue[tail++] = n }
            }
            if (cx < ww - 1) {
                val n = idx + 1
                if (!border[n] && labels[n] == 0) { labels[n] = -1; queue[tail++] = n }
            }
            if (cy > 0) {
                val n = idx - ww
                if (!border[n] && labels[n] == 0) { labels[n] = -1; queue[tail++] = n }
            }
            if (cy < wh - 1) {
                val n = idx + ww
                if (!border[n] && labels[n] == 0) { labels[n] = -1; queue[tail++] = n }
            }
        }
    }

    private fun dilateOnce(src: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = src.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!src[i] && (src[i - 1] || src[i + 1] || src[i - w] || src[i + w])) {
                    out[i] = true
                }
            }
        }
        return out
    }

    private fun traceOuterContour(
        labels: IntArray,
        targetLabel: Int,
        w: Int,
        h: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
    ): List<PointFData> {
        var startX = -1
        var startY = -1
        loop@ for (y in minY..maxY) {
            val rowOff = y * w
            for (x in minX..maxX) {
                if (labels[rowOff + x] == targetLabel) {
                    startX = x
                    startY = y
                    break@loop
                }
            }
        }
        if (startX < 0) return emptyList()

        val dx = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)
        val dy = intArrayOf(0, -1, -1, -1, 0, 1, 1, 1)

        val contour = ArrayList<PointFData>(180)
        var cx = startX
        var cy = startY
        var backDir = 0
        val maxSteps = ((maxX - minX + 1) + (maxY - minY + 1)) * 6 + 1500

        repeat(maxSteps) {
            contour.add(PointFData(cx.toFloat(), cy.toFloat()))
            var foundNext = false
            for (i in 1..8) {
                val dir = (backDir + i) and 7
                val nx = cx + dx[dir]
                val ny = cy + dy[dir]
                if (nx in 0 until w && ny in 0 until h && labels[ny * w + nx] == targetLabel) {
                    backDir = (dir + 4) and 7
                    cx = nx
                    cy = ny
                    foundNext = true
                    break
                }
            }
            if (!foundNext || (cx == startX && cy == startY && contour.size > 4)) {
                return contour
            }
        }
        return contour
    }

    private fun snapToRawBorder(raw: BooleanArray, w: Int, h: Int, pt: PointFData, radius: Int): PointFData {
        val cx = pt.x.toInt().coerceIn(0, w - 1)
        val cy = pt.y.toInt().coerceIn(0, h - 1)
        if (raw[cy * w + cx]) return pt
        var bestX = pt.x
        var bestY = pt.y
        var bestD = radius + 1f
        for (dy in -radius..radius) {
            val ny = cy + dy
            if (ny !in 0 until h) continue
            for (dx in -radius..radius) {
                val nx = cx + dx
                if (nx !in 0 until w) continue
                if (raw[ny * w + nx]) {
                    val d = hypot(dx.toFloat(), dy.toFloat())
                    if (d < bestD) {
                        bestD = d
                        bestX = nx.toFloat()
                        bestY = ny.toFloat()
                    }
                }
            }
        }
        return PointFData(bestX, bestY)
    }

    private fun douglasPeuckerClosed(pts: List<PointFData>, epsilon: Float, maxVertices: Int): List<PointFData> {
        if (pts.size <= 6) return pts
        val p0 = pts[0]
        var farIdx = pts.size / 2
        var maxD = -1f
        for (i in 1 until pts.size) {
            val d = hypot(pts[i].x - p0.x, pts[i].y - p0.y)
            if (d > maxD) {
                maxD = d
                farIdx = i
            }
        }
        val firstHalf = douglasPeucker(pts.subList(0, farIdx + 1), epsilon)
        val secondHalf = douglasPeucker(pts.subList(farIdx, pts.size) + listOf(p0), epsilon)
        val merged = (firstHalf.dropLast(1) + secondHalf.dropLast(1)).toMutableList()
        var i = 0
        while (i < merged.size && merged.size > 3) {
            val next = merged[(i + 1) % merged.size]
            if (hypot(next.x - merged[i].x, next.y - merged[i].y) < 4.5f) {
                merged.removeAt((i + 1) % merged.size)
            } else {
                i++
            }
        }
        return if (merged.size > maxVertices) {
            douglasPeuckerClosed(merged, epsilon * 1.35f, maxVertices)
        } else {
            merged
        }
    }

    private fun douglasPeucker(pts: List<PointFData>, epsilon: Float): List<PointFData> {
        if (pts.size < 3) return pts
        val start = pts.first()
        val end = pts.last()
        var maxDist = 0f
        var index = 0
        for (i in 1 until pts.lastIndex) {
            val d = perpendicularDistance(pts[i], start, end)
            if (d > maxDist) {
                index = i
                maxDist = d
            }
        }
        return if (maxDist > epsilon) {
            val left = douglasPeucker(pts.subList(0, index + 1), epsilon)
            val right = douglasPeucker(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun perpendicularDistance(p: PointFData, a: PointFData, b: PointFData): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-4f) return hypot(p.x - a.x, p.y - a.y)
        return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
    }
}
