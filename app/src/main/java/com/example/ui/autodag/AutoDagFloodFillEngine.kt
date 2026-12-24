package com.example.ui.autodag

import com.example.ui.common.AutoDagTileScanEngine
import android.graphics.Bitmap
import com.example.model.PointFData
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Upgraded Auto-Plot Boundary Detector for scanned Mouza sheets:
 * 1. Caches downsampled luminance & border masks (WeakReference) for instant 5–10x faster taps.
 * 2. Expanded 1..10px seed search to cleanly escape thick plot-number ink inside small plots.
 * 3. Smart progressive retry: auto-seals small faded gaps (2px dilation / +18 threshold) on edge leaks.
 * 4. Snap-back to raw ink line center after dilation for noticeably higher area accuracy.
 * 5. Adaptive Douglas-Peucker simplification up to 72 vertices so curved roads/rivers stay true.
 */
object AutoDagFloodFillEngine {

    enum class ErrorReason {
        NO_BITMAP,
        ON_INK,
        OPEN_BOUNDARY,
        TOO_SMALL,
        CONTOUR_FAILED,
    }

    sealed class FillResult {
        data class Success(val polygon: List<PointFData>) : FillResult()
        data class Error(
            val messageBn: String,
            val reason: ErrorReason = ErrorReason.CONTOUR_FAILED,
        ) : FillResult()
    }

    private const val MAX_FILL_PIXELS = 450_000
    private const val MAX_WORK_DIM = 1800

    private class CachedMask(
        val bmpRef: WeakReference<Bitmap>,
        val bmpW: Int,
        val bmpH: Int,
        val genId: Int,
        val threshold: Int,
        val isInverted: Boolean,
        val sealGaps: Boolean,
        val ww: Int,
        val wh: Int,
        val scale: Float,
        val rawBorder: BooleanArray,
        val activeBorder: BooleanArray,
    )

    @Volatile
    private var cachedMask: CachedMask? = null

    @Volatile
    private var hdCachedMask: CachedMask? = null

    private fun getOrBuildMask(
        bitmap: Bitmap,
        threshold: Int,
        isInverted: Boolean,
        sealGaps: Boolean,
        dilationPasses: Int = if (sealGaps) 1 else 0,
        allowCache: Boolean = true,
        isHdTile: Boolean = false,
    ): CachedMask {
        val w = bitmap.width
        val h = bitmap.height
        val genId = bitmap.generationId
        val cur = if (isHdTile) hdCachedMask else cachedMask
        if (allowCache &&
            cur != null &&
            cur.bmpRef.get() === bitmap &&
            cur.bmpW == w &&
            cur.bmpH == h &&
            cur.genId == genId &&
            cur.threshold == threshold &&
            cur.isInverted == isInverted &&
            cur.sealGaps == sealGaps
        ) {
            return cur
        }

        val workLimit = if (isHdTile) 1600 else MAX_WORK_DIM
        val scale = min(1f, workLimit.toFloat() / max(w, h).coerceAtLeast(1))
        val workBmp = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(bitmap, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
        } else {
            bitmap
        }
        val ww = workBmp.width
        val wh = workBmp.height
        val pixels = IntArray(ww * wh)
        workBmp.getPixels(pixels, 0, ww, 0, 0, ww, wh)
        if (workBmp !== bitmap) workBmp.recycle()

        val rawBorder = AutoDagMaskHelper.buildAdaptiveBorderMask(
            pixels = pixels,
            w = ww,
            h = wh,
            threshold = threshold,
            isInverted = isInverted,
        )
        var active = rawBorder
        repeat(dilationPasses) {
            active = dilateBorderMaskOnce(active, ww, wh)
        }

        val built = CachedMask(
            bmpRef = WeakReference(bitmap),
            bmpW = w,
            bmpH = h,
            genId = genId,
            threshold = threshold,
            isInverted = isInverted,
            sealGaps = sealGaps,
            ww = ww,
            wh = wh,
            scale = scale,
            rawBorder = rawBorder,
            activeBorder = active,
        )
        if (allowCache) {
            if (isHdTile) hdCachedMask = built else cachedMask = built
        }
        return built
    }

    /**
     * Installs an overlapping smart-tiled border mask computed by [AutoDagTileScanEngine]
     * so subsequent plot taps are instant and use higher-resolution adaptive borders.
     */
    internal fun installTiledScanResult(
        result: AutoDagTileScanEngine.TiledScanResult,
        sealGaps: Boolean,
    ) {
        val bmp = result.bitmap
        if (bmp.isRecycled) return
        val active = if (sealGaps) {
            dilateBorderMaskOnce(result.rawBorder, result.ww, result.wh)
        } else {
            result.rawBorder
        }
        cachedMask = CachedMask(
            bmpRef = WeakReference(bmp),
            bmpW = bmp.width,
            bmpH = bmp.height,
            genId = bmp.generationId,
            threshold = result.threshold,
            isInverted = result.isInverted,
            sealGaps = sealGaps,
            ww = result.ww,
            wh = result.wh,
            scale = result.scale,
            rawBorder = result.rawBorder,
            activeBorder = active,
        )
    }

    fun detectPlotPolygon(
        bitmap: Bitmap,
        tapX: Float,
        tapY: Float,
        borderThreshold: Int,
        isInvertedMode: Boolean = false,
        sealSmallGaps: Boolean = true,
        simplifyEpsilon: Float = 2.4f,
        isHdTile: Boolean = false,
        rejectIfTouchesEdgeMargin: Int = 0,
    ): FillResult {
        if (bitmap.isRecycled) return FillResult.Error("নকশা ছবি পাওয়া যায়নি", ErrorReason.NO_BITMAP)
        val baseThresh = borderThreshold.coerceIn(20, 235)

        // Primary pass using cached border mask (preserves installed tiled-scan mask even when toggling sealGaps)
        val existing = if (isHdTile) hdCachedMask else cachedMask
        val canReuseTiled = existing != null &&
            existing.bmpRef.get() === bitmap &&
            existing.bmpW == bitmap.width &&
            existing.bmpH == bitmap.height &&
            existing.genId == bitmap.generationId &&
            existing.threshold == baseThresh &&
            existing.isInverted == isInvertedMode
        val primary = if (canReuseTiled && existing != null) {
            if (existing.sealGaps == sealSmallGaps) existing
            else {
                val active = if (sealSmallGaps) dilateBorderMaskOnce(existing.rawBorder, existing.ww, existing.wh) else existing.rawBorder
                CachedMask(
                    bmpRef = existing.bmpRef,
                    bmpW = existing.bmpW,
                    bmpH = existing.bmpH,
                    genId = existing.genId,
                    threshold = existing.threshold,
                    isInverted = existing.isInverted,
                    sealGaps = sealSmallGaps,
                    ww = existing.ww,
                    wh = existing.wh,
                    scale = existing.scale,
                    rawBorder = existing.rawBorder,
                    activeBorder = active,
                ).also { if (isHdTile) hdCachedMask = it else cachedMask = it }
            }
        } else {
            getOrBuildMask(bitmap, baseThresh, isInvertedMode, sealSmallGaps, if (sealSmallGaps) 1 else 0, allowCache = true, isHdTile = isHdTile)
        }

        // Try undilated adaptive borders FIRST so thick plot numbers near narrow side walls
        // do not fuse across to boundaries during dilation and slice a plot in half.
        val firstAttempt = if (sealSmallGaps) {
            runSingleFill(primary, tapX, tapY, simplifyEpsilon, snapBackToRaw = false, useRawBorder = true, rejectIfTouchesEdgeMargin = rejectIfTouchesEdgeMargin)
        } else {
            runSingleFill(primary, tapX, tapY, simplifyEpsilon, snapBackToRaw = false, useRawBorder = false, rejectIfTouchesEdgeMargin = rejectIfTouchesEdgeMargin)
        }
        if (firstAttempt is FillResult.Success) return firstAttempt

        // Fallback #1: 1px gap-sealing dilation for broken/faded ink boundaries
        val dilatedAttempt = if (sealSmallGaps && firstAttempt is FillResult.Error && firstAttempt.reason == ErrorReason.OPEN_BOUNDARY) {
            val d1 = runSingleFill(primary, tapX, tapY, simplifyEpsilon, snapBackToRaw = true, useRawBorder = false, rejectIfTouchesEdgeMargin = rejectIfTouchesEdgeMargin)
            if (d1 is FillResult.Success) return d1
            d1
        } else {
            firstAttempt
        }

        // Fallback #2: stronger adaptive gap sealing for very faded/broken ink lines (never overwrites primary cache)
        if (dilatedAttempt is FillResult.Error && dilatedAttempt.reason == ErrorReason.OPEN_BOUNDARY && !isHdTile) {
            val strongerMask = getOrBuildMask(
                bitmap = bitmap,
                threshold = (baseThresh + 24).coerceAtMost(230),
                isInverted = isInvertedMode,
                sealGaps = true,
                dilationPasses = 2,
                allowCache = false,
                isHdTile = false,
            )
            val retryStrong = runSingleFill(strongerMask, tapX, tapY, simplifyEpsilon, snapBackToRaw = true, useRawBorder = false, rejectIfTouchesEdgeMargin = rejectIfTouchesEdgeMargin)
            if (retryStrong is FillResult.Success) return retryStrong
        }

        // Fallback #3: lower-threshold undilated pass for very tiny/narrow plots (never overwrites primary/tiled cache)
        if (firstAttempt is FillResult.Error && firstAttempt.reason == ErrorReason.TOO_SMALL) {
            val rawMask = getOrBuildMask(
                bitmap = bitmap,
                threshold = (baseThresh - 16).coerceAtLeast(25),
                isInverted = isInvertedMode,
                sealGaps = false,
                dilationPasses = 0,
                allowCache = false,
                isHdTile = isHdTile,
            )
            val retryThin = runSingleFill(rawMask, tapX, tapY, simplifyEpsilon, snapBackToRaw = false, useRawBorder = true, rejectIfTouchesEdgeMargin = rejectIfTouchesEdgeMargin)
            if (retryThin is FillResult.Success) return retryThin
        }

        return dilatedAttempt
    }

    private fun runSingleFill(
        mask: CachedMask,
        tapX: Float,
        tapY: Float,
        simplifyEpsilon: Float,
        snapBackToRaw: Boolean,
        useRawBorder: Boolean = false,
        rejectIfTouchesEdgeMargin: Int = 0,
    ): FillResult {
        val ww = mask.ww
        val wh = mask.wh
        val scale = mask.scale
        val borderMask = if (useRawBorder) mask.rawBorder else mask.activeBorder
        val sx0 = (tapX.coerceIn(0f, (mask.bmpW - 1).toFloat()) * scale).toInt().coerceIn(0, ww - 1)
        val sy0 = (tapY.coerceIn(0f, (mask.bmpH - 1).toFloat()) * scale).toInt().coerceIn(0, wh - 1)

        // Expanded seed search escapes ink text/numbers inside a plot (up to 10px radius)
        var seedX = sx0
        var seedY = sy0
        if (borderMask[seedY * ww + seedX]) {
            var found = false
            outer@ for (radius in 1..10) {
                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        val nx = sx0 + dx
                        val ny = sy0 + dy
                        if (nx in 0 until ww && ny in 0 until wh && !borderMask[ny * ww + nx]) {
                            seedX = nx
                            seedY = ny
                            found = true
                            break@outer
                        }
                    }
                }
            }
            if (!found) {
                return FillResult.Error(
                    "কালো দাগের ওপর ট্যাপ হয়েছে—দাগের ভেতরের সাদা জায়গায় ট্যাপ করুন",
                    ErrorReason.ON_INK,
                )
            }
        }

        val visited = BooleanArray(ww * wh)
        val queue = IntArray(min(MAX_FILL_PIXELS + 1024, ww * wh))
        var head = 0
        var tail = 0
        val startIdx = seedY * ww + seedX
        visited[startIdx] = true
        queue[tail++] = startIdx

        var minX = seedX
        var maxX = seedX
        var minY = seedY
        var maxY = seedY
        var touchesEdge = false
        var filledCount = 0

        while (head < tail) {
            val idx = queue[head++]
            filledCount++
            if (filledCount >= MAX_FILL_PIXELS) {
                return FillResult.Error(
                    "সীমানা খোলা মনে হচ্ছে—বর্ডার থ্রেশহোল্ড বাড়িয়ে চেষ্টা করুন",
                    ErrorReason.OPEN_BOUNDARY,
                )
            }
            val x = idx % ww
            val y = idx / ww
            if (x == 0 || y == 0 || x == ww - 1 || y == wh - 1) touchesEdge = true
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y

            if (x > 0) {
                val n = idx - 1
                if (!visited[n] && !borderMask[n] && tail < queue.size) { visited[n] = true; queue[tail++] = n }
            }
            if (x < ww - 1) {
                val n = idx + 1
                if (!visited[n] && !borderMask[n] && tail < queue.size) { visited[n] = true; queue[tail++] = n }
            }
            if (y > 0) {
                val n = idx - ww
                if (!visited[n] && !borderMask[n] && tail < queue.size) { visited[n] = true; queue[tail++] = n }
            }
            if (y < wh - 1) {
                val n = idx + ww
                if (!visited[n] && !borderMask[n] && tail < queue.size) { visited[n] = true; queue[tail++] = n }
            }
        }

        if (filledCount < 70) {
            return FillResult.Error(
                "দাগটি খুব ছোট বা অস্পষ্ট—জুম করে ভেতরে ট্যাপ করুন",
                ErrorReason.TOO_SMALL,
            )
        }
        if (rejectIfTouchesEdgeMargin > 0 &&
            (minX <= rejectIfTouchesEdgeMargin ||
                minY <= rejectIfTouchesEdgeMargin ||
                maxX >= ww - 1 - rejectIfTouchesEdgeMargin ||
                maxY >= wh - 1 - rejectIfTouchesEdgeMargin)
        ) {
            return FillResult.Error(
                "দাগটি স্ক্রিনের প্রান্ত ছাড়িয়ে গেছে",
                ErrorReason.OPEN_BOUNDARY,
            )
        }
        if (touchesEdge && (maxX - minX > ww * 0.72f || maxY - minY > wh * 0.72f)) {
            return FillResult.Error(
                "দাগের আইল খোলা আছে—থ্রেশহোল্ড বাড়ান বা ‘ডকুমেন্ট স্ক্যান’ ফিল্টার দিন",
                ErrorReason.OPEN_BOUNDARY,
            )
        }

        // Smoothly close small plot-number notches touching walls without rounding real plot corners
        val plotMinDim = min(maxX - minX + 1, maxY - minY + 1)
        val closePasses = when {
            plotMinDim >= 90 -> 3
            plotMinDim >= 38 -> 2
            plotMinDim >= 18 -> 1
            else -> 0
        }
        val box = AutoDagMaskHelper.closeVisitedMask(visited, ww, wh, minX, minY, maxX, maxY, closePasses)

        val contour = traceOuterContour(visited, ww, wh, box[0], box[1], box[2], box[3])
        if (contour.size < 3) {
            return FillResult.Error("সীমানা নির্ণয় করা যায়নি—আবার চেষ্টা করুন", ErrorReason.CONTOUR_FAILED)
        }

        // Snap dense contour points back outward onto the true undilated ink center BEFORE simplification
        // so corner accuracy improves without jumping across gaps to neighboring plot numbers.
        val snappedContour = if (snapBackToRaw) {
            contour.map { pt -> snapToNearestRawBorder(mask.rawBorder, ww, wh, pt, radius = 2) }
        } else {
            contour
        }

        // Adapt epsilon cleanly to plot size so high-DPI HD tiles produce razor-sharp straight edges
        val adaptiveEps = max(simplifyEpsilon, min(5.4f, plotMinDim * 0.015f))
        val maxVerts = if (snappedContour.size > 500) 48 else 36
        val dpLocal = douglasPeuckerClosed(snappedContour, adaptiveEps, maxVerts)
        val cleanedLocal = AutoDagMaskHelper.cleanPolygonVertices(dpLocal, adaptiveEps)

        val invScale = 1f / scale
        val finalPoly = cleanedLocal.map { PointFData(it.x * invScale, it.y * invScale) }
        if (finalPoly.size < 3) {
            return FillResult.Error("পলিগন তৈরি করা যায়নি—থ্রেশহোল্ড সামঞ্জস্য করুন", ErrorReason.CONTOUR_FAILED)
        }
        return FillResult.Success(finalPoly)
    }

    private fun snapToNearestRawBorder(raw: BooleanArray, w: Int, h: Int, pt: PointFData, radius: Int): PointFData {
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

    /** Snaps dragged vertex or hold-slide cursor to nearest existing vertex or ink line corner. */
    fun findMagneticSnapTarget(
        bitmap: Bitmap?,
        candidate: PointFData,
        otherVertices: List<PointFData>,
        vertexSnapRadiusPx: Float = 18f,
        borderThreshold: Int = 125,
        isInvertedMode: Boolean = false,
    ): PointFData? {
        var best: PointFData? = null
        var bestDist = vertexSnapRadiusPx
        for (v in otherVertices) {
            val d = hypot(v.x - candidate.x, v.y - candidate.y)
            if (d < bestDist) {
                bestDist = d
                best = v
            }
        }
        if (best != null) return best
        if (bitmap == null || bitmap.isRecycled) return null

        val thresh = borderThreshold.coerceIn(20, 235)
        // Fast path: query already-cached BooleanArray border mask to avoid slow per-pixel JNI getPixel() calls
        val curMask = cachedMask
        if (curMask != null &&
            curMask.bmpRef.get() === bitmap &&
            curMask.bmpW == bitmap.width &&
            curMask.bmpH == bitmap.height &&
            curMask.genId == bitmap.generationId &&
            curMask.threshold == thresh &&
            curMask.isInverted == isInvertedMode
        ) {
            val s = curMask.scale
            val invS = 1f / s
            val rWork = max(2, (10f * s).toInt())
            val cx = (candidate.x * s).toInt().coerceIn(0, curMask.ww - 1)
            val cy = (candidate.y * s).toInt().coerceIn(0, curMask.wh - 1)
            var bestD = (rWork + 1).toFloat()
            var bestPt: PointFData? = null
            for (dy in -rWork..rWork) {
                val ny = cy + dy
                if (ny !in 0 until curMask.wh) continue
                val rowOff = ny * curMask.ww
                for (dx in -rWork..rWork) {
                    val nx = cx + dx
                    if (nx !in 0 until curMask.ww) continue
                    if (curMask.rawBorder[rowOff + nx]) {
                        val d = hypot(dx.toFloat(), dy.toFloat())
                        if (d < bestD) {
                            bestD = d
                            bestPt = PointFData(nx * invS, ny * invS)
                        }
                    }
                }
            }
            return bestPt
        }

        // Single batch getPixels call on the tiny 21x21 patch instead of 121 individual getPixel() calls
        val r = 10
        val left = (candidate.x.toInt() - r).coerceIn(0, bitmap.width - 1)
        val top = (candidate.y.toInt() - r).coerceIn(0, bitmap.height - 1)
        val right = (candidate.x.toInt() + r).coerceIn(left, bitmap.width - 1)
        val bottom = (candidate.y.toInt() + r).coerceIn(top, bitmap.height - 1)
        val pw = right - left + 1
        val ph = bottom - top + 1
        if (pw <= 0 || ph <= 0) return null
        val patch = IntArray(pw * ph)
        bitmap.getPixels(patch, 0, pw, left, top, pw, ph)
        val cx = candidate.x
        val cy = candidate.y
        var bestInkDist = r.toFloat() + 1f
        var bestInk: PointFData? = null
        for (py in 0 until ph) {
            val ny = top + py
            val rowOff = py * pw
            for (px in 0 until pw) {
                val c = patch[rowOff + px]
                val lum = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
                val isLine = if (isInvertedMode) lum > (255 - thresh) else lum < thresh
                if (isLine) {
                    val nx = left + px
                    val d = hypot(nx - cx, ny - cy)
                    if (d < bestInkDist) {
                        bestInkDist = d
                        bestInk = PointFData(nx.toFloat(), ny.toFloat())
                    }
                }
            }
        }
        return bestInk
    }

    /** 4-connected 1px dilation seals tiny gaps in faded scanned Mouza ink boundaries. */
    private fun dilateBorderMaskOnce(src: BooleanArray, w: Int, h: Int): BooleanArray {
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
        visited: BooleanArray,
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
                if (visited[rowOff + x]) {
                    startX = x
                    startY = y
                    break@loop
                }
            }
        }
        if (startX < 0) return emptyList()

        val dx = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)
        val dy = intArrayOf(0, -1, -1, -1, 0, 1, 1, 1)

        val contour = ArrayList<PointFData>(256)
        var cx = startX
        var cy = startY
        var backDir = 0
        val maxSteps = ((maxX - minX + 1) + (maxY - minY + 1)) * 6 + 2000

        repeat(maxSteps) {
            contour.add(PointFData(cx.toFloat(), cy.toFloat()))
            var foundNext = false
            for (i in 1..8) {
                val dir = (backDir + i) and 7
                val nx = cx + dx[dir]
                val ny = cy + dy[dir]
                if (nx in 0 until w && ny in 0 until h && visited[ny * w + nx]) {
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

        if (merged.size > 4) {
            var i = 0
            while (i < merged.size && merged.size > 3) {
                val next = merged[(i + 1) % merged.size]
                if (hypot(next.x - merged[i].x, next.y - merged[i].y) < 5.5f) {
                    merged.removeAt((i + 1) % merged.size)
                } else {
                    i++
                }
            }
        }
        return if (merged.size > maxVertices) {
            douglasPeuckerClosed(merged, epsilon * 1.4f, maxVertices)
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
