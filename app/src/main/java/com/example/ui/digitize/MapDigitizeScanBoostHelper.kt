package com.example.ui.digitize

import android.graphics.Bitmap
import com.example.model.PointFData
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Focused accuracy helpers for Map Digitize auto-scan & plot detection:
 * 1. Sheet-wide global paper baseline & clamped tile white-balance blending (eliminates tile seams).
 * 2. Dual-threshold 8-connected hysteresis linking (keeps faint walls attached to strong walls).
 * 3. Blue-ink crossing gap healing (reconnects walls sliced by blue dag numbers without keeping digits).
 * 4. Compactness + area leak detector (catches both giant and medium concave merged plots).
 */
internal object MapDigitizeScanBoostHelper {

    data class PaperBaseline(
        val r: Float,
        val g: Float,
        val b: Float,
    )

    data class WbScales(
        val r: Float,
        val g: Float,
        val b: Float,
    )

    /**
     * Subsamples the working sheet (~240 px longest side) to compute a stable global paper RGB
     * estimate from the brightest ~30% pixels. Prevents dark stamps/creases in one tile from
     * skewing white-balance relative to neighboring tiles.
     */
    fun computeGlobalPaperBaseline(workBmp: Bitmap): PaperBaseline {
        val fallback = PaperBaseline(205f, 205f, 205f)
        if (workBmp.isRecycled || workBmp.width < 16 || workBmp.height < 16) return fallback

        val longest = max(workBmp.width, workBmp.height).toFloat()
        val scale = (240f / longest).coerceAtMost(1f)
        val sw = (workBmp.width * scale).roundToInt().coerceAtLeast(16)
        val sh = (workBmp.height * scale).roundToInt().coerceAtLeast(16)

        val thumb = runCatching {
            if (sw == workBmp.width && sh == workBmp.height) workBmp
            else Bitmap.createScaledBitmap(workBmp, sw, sh, true)
        }.getOrNull() ?: return fallback

        return try {
            val px = IntArray(sw * sh)
            thumb.getPixels(px, 0, sw, 0, 0, sw, sh)
            val lum = IntArray(px.size)
            val hist = IntArray(256)
            for (i in px.indices) {
                val c = px[i]
                val v = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
                lum[i] = v
                hist[v]++
            }
            val target = (px.size * 0.70).toLong().coerceAtLeast(1L)
            var acc = 0L
            var cutoff = 180
            for (v in 0..255) {
                acc += hist[v]
                if (acc >= target) {
                    cutoff = v
                    break
                }
            }
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var cnt = 0L
            for (i in px.indices) {
                if (lum[i] >= cutoff) {
                    val c = px[i]
                    rSum += (c ushr 16) and 0xFF
                    gSum += (c ushr 8) and 0xFF
                    bSum += c and 0xFF
                    cnt++
                }
            }
            if (cnt <= 0L) return fallback
            val pr = (rSum.toFloat() / cnt).coerceIn(50f, 255f)
            val pg = (gSum.toFloat() / cnt).coerceIn(50f, 255f)
            val rawB = (bSum.toFloat() / cnt).coerceIn(50f, 255f)
            val pb = max(rawB, max(pr, pg) * 0.48f)
            PaperBaseline(pr, pg, pb)
        } finally {
            if (thumb !== workBmp && !thumb.isRecycled) thumb.recycle()
        }
    }

    /**
     * Blends global paper RGB (65%) with local tile paper RGB (35%) and clamps channel gain
     * relative to the mean luminance so yellowed/aged paper never over-amplifies blue noise.
     */
    fun blendWhiteBalanceScale(
        global: PaperBaseline,
        localR: Float,
        localG: Float,
        localB: Float,
    ): WbScales {
        val br = (global.r * 0.65f + localR * 0.35f).coerceIn(48f, 255f)
        val bg = (global.g * 0.65f + localG * 0.35f).coerceIn(48f, 255f)
        val rawBb = (global.b * 0.65f + localB * 0.35f).coerceIn(48f, 255f)
        val bb = max(rawBb, max(br, bg) * 0.48f)

        val baseR = 200f / br
        val baseG = 200f / bg
        val baseB = 200f / bb
        val avgScale = ((baseR + baseG + baseB) / 3f).coerceIn(0.6f, 2.2f)
        return WbScales(
            r = baseR.coerceIn(avgScale * 0.76f, avgScale * 1.32f),
            g = baseG.coerceIn(avgScale * 0.76f, avgScale * 1.32f),
            b = baseB.coerceIn(avgScale * 0.76f, avgScale * 1.38f),
        )
    }

    /**
     * Dual-threshold hysteresis: promotes weak wall pixels ONLY if they are 8-connected
     * (directly or through a chain of weak pixels) to a strong wall seed.
     * Drops isolated weak speckles while restoring faint continuous parcel edges.
     */
    fun applyHysteresis(
        strongMask: BooleanArray,
        weakMask: BooleanArray,
        w: Int,
        h: Int,
    ): BooleanArray {
        val total = w * h
        if (strongMask.size != total || weakMask.size != total || w < 3 || h < 3) return strongMask

        val out = strongMask.copyOf()
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        for (i in 0 until total) {
            if (out[i]) {
                queue[tail++] = i
            }
        }

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w
            val y = idx / w
            val x0 = max(0, x - 1)
            val x1 = min(w - 1, x + 1)
            val y0 = max(0, y - 1)
            val y1 = min(h - 1, y + 1)
            for (ny in y0..y1) {
                val row = ny * w
                for (nx in x0..x1) {
                    val n = row + nx
                    if (!out[n] && weakMask[n]) {
                        out[n] = true
                        queue[tail++] = n
                    }
                }
            }
        }
        return out
    }

    /**
     * Heals short gaps in [border] where a blue plot-number stroke sliced straight across a wall.
     * Uses [blueInkMask] strictly as a permitted bridge corridor — never converts standalone blue
     * digits inside parcels into borders.
     */
    fun healBlueCrossingGaps(
        border: BooleanArray,
        blueInkMask: BooleanArray,
        w: Int,
        h: Int,
        maxGapPx: Int,
    ): BooleanArray {
        val total = w * h
        if (border.size != total || blueInkMask.size != total || w < 10 || h < 10) return border
        val maxRun = (maxGapPx + 3).coerceIn(4, 12)
        val out = border.copyOf()

        // 8 half-axes: walk forward along dir (dx, dy) only through blue-ink pixels to find another wall
        val dirs = arrayOf(
            1 to 0, 0 to 1, 1 to 1, 1 to -1,
            -1 to 0, 0 to -1, -1 to -1, -1 to 1,
        )

        var healed = 0
        val maxHeals = (total / 80).coerceIn(400, 24_000)

        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val idx = row + x
                if (!border[idx]) continue

                for ((dx, dy) in dirs) {
                    val nx1 = x + dx
                    val ny1 = y + dy
                    if (nx1 !in 1 until w - 1 || ny1 !in 1 until h - 1) continue
                    val nIdx1 = ny1 * w + nx1
                    // Must immediately enter a blue-ink crossing (or 1px AA margin followed by blue ink)
                    if (border[nIdx1]) continue
                    val backX = x - dx
                    val backY = y - dy
                    val backX2 = x - dx * 2
                    val backY2 = y - dy * 2
                    val hasBackSupport = (backX in 0 until w && backY in 0 until h && border[backY * w + backX]) ||
                        (backX2 in 0 until w && backY2 in 0 until h && border[backY2 * w + backX2])
                    if (!hasBackSupport) continue

                    var blueHits = 0
                    var endStep = -1
                    for (step in 1..maxRun) {
                        val cx = x + dx * step
                        val cy = y + dy * step
                        if (cx !in 1 until w - 1 || cy !in 1 until h - 1) break
                        val ci = cy * w + cx
                        if (border[ci]) {
                            if (step >= 2 && blueHits >= 1) {
                                // Require opposite wall continuity too so isolated dots never bridge
                                val ax = cx + dx
                                val ay = cy + dy
                                val ax2 = cx + dx * 2
                                val ay2 = cy + dy * 2
                                val hasAhead = (ax in 0 until w && ay in 0 until h && border[ay * w + ax]) ||
                                    (ax2 in 0 until w && ay2 in 0 until h && border[ay2 * w + ax2])
                                if (hasAhead) endStep = step
                            }
                            break
                        }
                        if (blueInkMask[ci] || hasBlueNeighbor4(blueInkMask, w, cx, cy)) {
                            blueHits++
                        } else {
                            // Allow at most 1 non-blue AA transition pixel inside the gap
                            if (step > 1 && blueHits == 0) break
                            if (step - blueHits > 2) break
                        }
                    }

                    if (endStep in 2..maxRun) {
                        for (s in 1 until endStep) {
                            out[(y + dy * s) * w + (x + dx * s)] = true
                        }
                        healed++
                        if (healed >= maxHeals) return out
                    }
                }
            }
        }
        return out
    }

    /**
     * Identifies likely merged/leaked parcels using BOTH area thresholds AND
     * isoperimetric compactness (4πA / P²), catching medium-sized dumbbell or L-merged plots
     * that aren't huge enough to trigger a pure area threshold.
     */
    fun isSuspectedLeakPolygon(
        areaSqSrc: Double,
        medianAreaSrc: Double,
        cropAreaSrc: Double,
        points: List<PointFData>,
    ): Boolean {
        val safeCrop = cropAreaSrc.coerceAtLeast(1.0)
        if (areaSqSrc > max(medianAreaSrc * 6.0, safeCrop * 0.028)) return true
        if (areaSqSrc > safeCrop * 0.012 && points.size >= 16) return true
        if (points.size >= 12 && areaSqSrc > max(medianAreaSrc * 2.2, safeCrop * 0.004)) {
            var perimeter = 0.0
            for (i in points.indices) {
                val a = points[i]
                val b = points[(i + 1) % points.size]
                perimeter += hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
            }
            if (perimeter > 1e-3) {
                val compactness = (4.0 * PI * areaSqSrc) / (perimeter * perimeter)
                // Very concave / pinched merged plots drop sharply below 0.24 compactness
                if (compactness < 0.24) return true
            }
        }
        return false
    }

    /**
     * Computes a clean Bengali summary message after scan completion.
     */
    fun formatCleanScanSummary(
        plotCount: Int,
        recoveredBlobCount: Int,
        reviewCount: Int,
    ): String {
        val parts = ArrayList<String>(3)
        parts.add("${com.example.model.toBengaliDigits(plotCount)}টি প্লট শনাক্ত হয়েছে")
        if (recoveredBlobCount > 0) {
            parts.add("${com.example.model.toBengaliDigits(recoveredBlobCount)}টি মিশ্রিত অংশ আলাদা")
        }
        if (reviewCount > 0) {
            parts.add("${com.example.model.toBengaliDigits(reviewCount)}টি যাচাই করুন")
        }
        return parts.joinToString(" • ")
    }

    private fun hasBlueNeighbor4(blue: BooleanArray, w: Int, x: Int, y: Int): Boolean {
        val i = y * w + x
        return blue[i - 1] || blue[i + 1] || blue[i - w] || blue[i + w]
    }
}
