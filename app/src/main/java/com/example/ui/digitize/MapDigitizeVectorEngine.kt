package com.example.ui.digitize

import android.graphics.Bitmap
import android.graphics.RectF
import com.example.model.PointFData
import com.example.ui.autodag.AutoDagTileScanEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-sheet automated Mouza map vectorizer.
 *
 * Pipeline:
 * 1. Overlapping smart tile adaptive border scan via [AutoDagTileScanEngine]
 *    (reports live sliding-box progress).
 * 2. Optional 4-connected morphological gap closing for faded/broken ink lines.
 * 3. Outer background suppression + linear connected-component labeling (ignores plot-number islands).
 * 4. 8-connected Moore outer contour tracing + adaptive Douglas-Peucker simplification
 *    + snap-back to true raw ink center for high area accuracy.
 * 5. Reading-order sorting + automatic anomaly flagging for the "দেখে নিন" review queue.
 */
internal object MapDigitizeVectorEngine {

    private const val MAX_DETECTED_PLOTS = 1200

    data class VectorScanProgress(
        val stageLabelBn: String,
        val progress: Float,
        val completedTiles: Int,
        val totalTiles: Int,
        val tileRectNorm: RectF?,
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
        onProgress: (VectorScanProgress) -> Unit,
    ): VectorScanOutput = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return@withContext VectorScanOutput(emptyList(), 0, 0)
        }

        // Stage 1: Overlapping smart tile scan (0% -> 68% of progress bar)
        val tileResult = AutoDagTileScanEngine.scanSheetInOverlappingTiles(
            bitmap = bitmap,
            threshold = borderThreshold,
            isInverted = false,
            visualPauseMs = 18L,
        ) { p ->
            onProgress(
                VectorScanProgress(
                    stageLabelBn = "লাইন খোঁজা হচ্ছে...",
                    progress = (p.progress * 0.68f).coerceIn(0f, 0.68f),
                    completedTiles = p.completedTiles,
                    totalTiles = p.totalTiles,
                    tileRectNorm = p.tileRectNorm,
                )
            )
        } ?: return@withContext VectorScanOutput(emptyList(), 0, 0)

        // Cap RAM usage safely on lower-heap phones before allocating two IntArray buffers
        val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
        val safeMaxLabelDim = if (maxHeapMb >= 256L) 2000 else 1500
        var ww = tileResult.ww
        var wh = tileResult.wh
        var rawBorder = tileResult.rawBorder
        var effectiveScale = tileResult.scale.coerceAtLeast(0.01f)
        if (max(ww, wh) > safeMaxLabelDim) {
            val down = safeMaxLabelDim.toFloat() / max(ww, wh).toFloat()
            val nw = (ww * down).roundToInt().coerceAtLeast(16)
            val nh = (wh * down).roundToInt().coerceAtLeast(16)
            val shrunk = BooleanArray(nw * nh)
            for (ny in 0 until nh) {
                val sy = (ny / down).toInt().coerceIn(0, wh - 1)
                for (nx in 0 until nw) {
                    val sx = (nx / down).toInt().coerceIn(0, ww - 1)
                    // Preserve thin ink lines with 2-pixel OR sample so boundaries stay closed
                    val sx2 = (sx + 1).coerceAtMost(ww - 1)
                    val sy2 = (sy + 1).coerceAtMost(wh - 1)
                    shrunk[ny * nw + nx] = rawBorder[sy * ww + sx] ||
                        rawBorder[sy * ww + sx2] ||
                        rawBorder[sy2 * ww + sx]
                }
            }
            rawBorder = shrunk
            ww = nw
            wh = nh
            effectiveScale *= down
        }
        val invScale = 1f / effectiveScale

        // Stage 2: Gap sealing (68% -> 76%)
        onProgress(
            VectorScanProgress(
                stageLabelBn = "ভাঙা আইল জোড়া হচ্ছে...",
                progress = 0.72f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
            )
        )
        var activeBorder = rawBorder
        val passes = sealGapsPasses.coerceIn(0, 2)
        repeat(passes) {
            activeBorder = dilateOnce(activeBorder, ww, wh)
            yield()
        }

        // Stage 3: Connected-component labeling + contour extraction (76% -> 96%)
        onProgress(
            VectorScanProgress(
                stageLabelBn = "প্লট সীমানা তৈরি হচ্ছে...",
                progress = 0.78f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
            )
        )

        val labels = IntArray(ww * wh) // 0 = unvisited, -1 = background/rejected, >0 = plot id
        val queue = IntArray(ww * wh)
        val totalPixels = ww * wh
        val minPlotPx = max(140, (totalPixels * 0.00018).roundToInt())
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

                val contour = traceOuterContour(labels, currentLabel, ww, wh, minX, minY, maxX, maxY)
                if (contour.size < 6) continue

                val eps = if (contour.size > 480) 2.8f else 2.1f
                val maxVerts = if (contour.size > 480) 64 else 42
                val simplified = douglasPeuckerClosed(contour, eps, maxVerts)
                if (simplified.size < 3) continue

                val snapped = if (passes > 0) {
                    simplified.map { snapToRawBorder(rawBorder, ww, wh, it, radius = passes + 2) }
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
            if (y % 40 == 0) {
                yield()
                val frac = y.toFloat() / wh.toFloat()
                onProgress(
                    VectorScanProgress(
                        stageLabelBn = "প্লট বের হচ্ছে... (${rawCandidates.size}টি)",
                        progress = 0.78f + frac * 0.18f,
                        completedTiles = tileResult.tileCount,
                        totalTiles = tileResult.tileCount,
                        tileRectNorm = null,
                    )
                )
            }
        }

        // Stage 4: Sort plots cleanly top-to-bottom strip order, then left-to-right
        val stripHeight = (bitmap.height / 18f).coerceAtLeast(48f)
        val sorted = rawCandidates.sortedWith(
            compareBy<TempPlotCandidate> { (it.centroidY / stripHeight).toInt() }
                .thenBy { it.centroidX }
        )

        val plots = sorted.mapIndexed { idx, c ->
            DigitizePlot(
                autoIndex = idx + 1,
                plotNumber = "",
                points = c.points,
                needsReview = c.needsReview,
                reviewReasonBn = c.reasonBn,
            )
        }

        onProgress(
            VectorScanProgress(
                stageLabelBn = "ডিজিটাল নকশা প্রস্তুত!",
                progress = 1f,
                completedTiles = tileResult.tileCount,
                totalTiles = tileResult.tileCount,
                tileRectNorm = null,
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
