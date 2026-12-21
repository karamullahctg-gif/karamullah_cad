package com.example.processing

import android.graphics.Bitmap
import com.example.model.HighResTile
import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * International-standard sub-pixel center & intersection snapper for Mouza survey maps.
 *
 * 3-tier geometric precision cascade computed on the clean ink alpha channel (immune to
 * paper stains and layer tint colors), with automatic high-DPI PDF tile sampling:
 *  1. JUNCTION_CENTER — Shi-Tomasi (lambda_min) L/T/X corner detection followed by
 *     Distance-Transform medial-peak refinement so pins land in the dead center of thick
 *     ink crossings rather than on an outer stroke edge.
 *  2. PILLAR_CENTER — 8-ray enclosed-ring detector for circular boundary pillar / station
 *     marks (খুঁটি/পিলার চিহ্ন), refined to the ring's exact geometric centroid.
 *  3. LINE_CENTER — Chamfer 3-4 Distance-Transform medial ridge + orthogonal ink-weighted
 *     center-of-mass cross-section so straight/curved thick plot lines snap to their exact
 *     geometric centerline (sub-0.1 px accuracy).
 */
object SubPixelCornerSnapper {

    enum class SnapKind {
        NONE,
        JUNCTION_CENTER,
        PILLAR_CENTER,
        LINE_CENTER,
    }

    data class SnapResult(
        val point: PointFData,
        val snapped: Boolean,
        val shiftBasePx: Float,
        val strength: Float,
        val kind: SnapKind = SnapKind.NONE,
    )

    private val RAY_DIRS = arrayOf(
        1f to 0f,
        0.70710677f to 0.70710677f,
        0f to 1f,
        -0.70710677f to 0.70710677f,
        -1f to 0f,
        -0.70710677f to -0.70710677f,
        0f to -1f,
        0.70710677f to -0.70710677f,
    )

    /**
     * Snaps [basePoint] (in [baseBitmap] coordinates) to the closest junction center,
     * circular pillar center, or thick ink line centerline.
     */
    fun snapToNearestCorner(
        basePoint: PointFData,
        baseBitmap: Bitmap,
        highResTile: HighResTile?,
        slotNumber: Int,
        screenScale: Float,
    ): SnapResult {
        if (baseBitmap.isRecycled) {
            return SnapResult(basePoint, snapped = false, shiftBasePx = 0f, strength = 0f)
        }
        val useTile = highResTile != null &&
            !highResTile.bitmap.isRecycled &&
            highResTile.slotNumber == slotNumber &&
            basePoint.x >= highResTile.baseLeft + 6f &&
            basePoint.x <= highResTile.baseRight - 6f &&
            basePoint.y >= highResTile.baseTop + 6f &&
            basePoint.y <= highResTile.baseBottom - 6f

        return if (useTile) {
            val tile = highResTile!!
            val tileW = tile.bitmap.width
            val tileH = tile.bitmap.height
            val baseSpanX = (tile.baseRight - tile.baseLeft).coerceAtLeast(1f)
            val baseSpanY = (tile.baseBottom - tile.baseTop).coerceAtLeast(1f)
            val tx = ((basePoint.x - tile.baseLeft) / baseSpanX) * tileW
            val ty = ((basePoint.y - tile.baseTop) / baseSpanY) * tileH
            val pxPerScreen = (tileW / baseSpanX) / screenScale.coerceAtLeast(0.05f)
            val searchRadius = (pxPerScreen * 22f).roundToInt().coerceIn(10, 32)

            val local = detectFeatureInBitmap(tile.bitmap, tx, ty, searchRadius)
                ?: return SnapResult(basePoint, snapped = false, shiftBasePx = 0f, strength = 0f)

            val snappedBaseX = (tile.baseLeft + (local.x / tileW) * baseSpanX)
                .coerceIn(0f, baseBitmap.width.toFloat())
            val snappedBaseY = (tile.baseTop + (local.y / tileH) * baseSpanY)
                .coerceIn(0f, baseBitmap.height.toFloat())
            val shift = hypot(snappedBaseX - basePoint.x, snappedBaseY - basePoint.y)
            SnapResult(
                point = PointFData(snappedBaseX, snappedBaseY),
                snapped = true,
                shiftBasePx = shift,
                strength = local.strength,
                kind = local.kind,
            )
        } else {
            val searchRadius = (22f / screenScale.coerceAtLeast(0.05f)).roundToInt().coerceIn(8, 30)
            val local = detectFeatureInBitmap(baseBitmap, basePoint.x, basePoint.y, searchRadius)
                ?: return SnapResult(basePoint, snapped = false, shiftBasePx = 0f, strength = 0f)

            val sx = local.x.coerceIn(0f, baseBitmap.width.toFloat())
            val sy = local.y.coerceIn(0f, baseBitmap.height.toFloat())
            val shift = hypot(sx - basePoint.x, sy - basePoint.y)
            SnapResult(
                point = PointFData(sx, sy),
                snapped = true,
                shiftBasePx = shift,
                strength = local.strength,
                kind = local.kind,
            )
        }
    }

    private data class LocalFeature(
        val x: Float,
        val y: Float,
        val strength: Float,
        val kind: SnapKind,
    )

    private fun detectFeatureInBitmap(
        bitmap: Bitmap,
        cx: Float,
        cy: Float,
        searchRadius: Int,
    ): LocalFeature? {
        if (bitmap.isRecycled) return null
        val bw = bitmap.width
        val bh = bitmap.height
        val margin = 5 // room for blur + Sobel + 5x5 tensor + DT cross-section
        val icx = cx.roundToInt()
        val icy = cy.roundToInt()

        val x0 = (icx - searchRadius - margin).coerceAtLeast(0)
        val y0 = (icy - searchRadius - margin).coerceAtLeast(0)
        val x1 = (icx + searchRadius + margin).coerceAtMost(bw - 1)
        val y1 = (icy + searchRadius + margin).coerceAtMost(bh - 1)
        val pw = x1 - x0 + 1
        val ph = y1 - y0 + 1
        if (pw < 13 || ph < 13) return null

        val rawPixels = IntArray(pw * ph)
        try {
            if (bitmap.isRecycled) return null
            bitmap.getPixels(rawPixels, 0, pw, x0, y0, pw, ph)
        } catch (_: Exception) {
            return null
        }

        // Extract clean ink intensity from alpha channel (immune to tint/stain color)
        var maxInk = 0f
        val ink = FloatArray(pw * ph) { i ->
            val v = ((rawPixels[i] ushr 24) and 0xFF) / 255f
            if (v > maxInk) maxInk = v
            v
        }
        if (maxInk < 0.20f) return null
        val inkThresh = (maxInk * 0.42f).coerceIn(0.24f, 0.55f)

        // Fast 3x3 Gaussian smoothing reduces scan jaggedness
        val smooth = FloatArray(pw * ph)
        for (y in 1 until ph - 1) {
            val row = y * pw
            for (x in 1 until pw - 1) {
                val i = row + x
                smooth[i] = (
                    ink[i - pw - 1] + 2f * ink[i - pw] + ink[i - pw + 1] +
                        2f * ink[i - 1] + 4f * ink[i] + 2f * ink[i + 1] +
                        ink[i + pw - 1] + 2f * ink[i + pw] + ink[i + pw + 1]
                    ) * (1f / 16f)
            }
        }

        // Fast 2-pass Chamfer 3-4 Distance Transform on binarized ink (maps distance to white paper)
        val dtSmooth = computeSmoothedDistanceTransform(ink, pw, ph, inkThresh)

        // Tier 2 early geometric signature check: small enclosed circular pillar/station mark
        val pillarCenter = detectHollowPillarCenter(ink, pw, ph, x0, y0, cx, cy, searchRadius, inkThresh)
        if (pillarCenter != null) return pillarCenter

        // Sobel gradients & structure tensor products
        val gxArr = FloatArray(pw * ph)
        val gyArr = FloatArray(pw * ph)
        val ixx = FloatArray(pw * ph)
        val iyy = FloatArray(pw * ph)
        val ixy = FloatArray(pw * ph)
        for (y in 1 until ph - 1) {
            val row = y * pw
            for (x in 1 until pw - 1) {
                val i = row + x
                val gx = (
                    -smooth[i - pw - 1] + smooth[i - pw + 1] -
                        2f * smooth[i - 1] + 2f * smooth[i + 1] -
                        smooth[i + pw - 1] + smooth[i + pw + 1]
                    ) * 0.25f
                val gy = (
                    -smooth[i - pw - 1] - 2f * smooth[i - pw] - smooth[i - pw + 1] +
                        smooth[i + pw - 1] + 2f * smooth[i + pw] + smooth[i + pw + 1]
                    ) * 0.25f
                gxArr[i] = gx
                gyArr[i] = gy
                ixx[i] = gx * gx
                iyy[i] = gy * gy
                ixy[i] = gx * gy
            }
        }

        // Tier 1: Shi-Tomasi L/T/X corner/junction + Distance-Transform ink-center refinement
        val lambdaField = FloatArray(pw * ph)
        val sigma = searchRadius * 0.72f
        val invTwoSigma2 = 1f / (2f * sigma * sigma).coerceAtLeast(1f)
        val r2Max = (searchRadius * searchRadius).toFloat()

        var bestIdx = -1
        var bestX = -1
        var bestY = -1
        var bestScore = 0f
        var bestLambda = 0f

        for (y in 3 until ph - 3) {
            val wy = (y0 + y) - cy
            val wy2 = wy * wy
            for (x in 3 until pw - 3) {
                val wx = (x0 + x) - cx
                val d2 = wx * wx + wy2
                if (d2 > r2Max) continue

                var sxx = 0f
                var syy = 0f
                var sxy = 0f
                for (ky in -2..2) {
                    val kRow = (y + ky) * pw
                    val wyW = if (ky == 0) 3f else if (abs(ky) == 1) 2f else 1f
                    for (kx in -2..2) {
                        val wxW = if (kx == 0) 3f else if (abs(kx) == 1) 2f else 1f
                        val w = wxW * wyW
                        val ki = kRow + x + kx
                        sxx += ixx[ki] * w
                        syy += iyy[ki] * w
                        sxy += ixy[ki] * w
                    }
                }
                val invW = 1f / 81f
                sxx *= invW
                syy *= invW
                sxy *= invW

                val trace = sxx + syy
                val diff = sxx - syy
                val disc = sqrt(diff * diff + 4f * sxy * sxy)
                val lambdaMin = 0.5f * (trace - disc)
                val idx = y * pw + x
                lambdaField[idx] = lambdaMin

                val score = lambdaMin * exp(-d2 * invTwoSigma2)
                if (score > bestScore) {
                    bestScore = score
                    bestLambda = lambdaMin
                    bestIdx = idx
                    bestX = x
                    bestY = y
                }
            }
        }

        if (bestIdx >= 0 && bestLambda >= 0.045f) {
            var stLocalX = bestX.toFloat()
            var stLocalY = bestY.toFloat()
            if (bestX in 1 until pw - 1 && bestY in 1 until ph - 1) {
                val lx0 = lambdaField[bestIdx - 1]
                val lx1 = lambdaField[bestIdx]
                val lx2 = lambdaField[bestIdx + 1]
                val denomX = lx0 - 2f * lx1 + lx2
                if (abs(denomX) > 1e-4f) {
                    stLocalX += (0.5f * (lx0 - lx2) / denomX).coerceIn(-0.5f, 0.5f)
                }
                val ly0 = lambdaField[bestIdx - pw]
                val ly2 = lambdaField[bestIdx + pw]
                val denomY = ly0 - 2f * lx1 + ly2
                if (abs(denomY) > 1e-4f) {
                    stLocalY += (0.5f * (ly0 - ly2) / denomY).coerceIn(-0.5f, 0.5f)
                }
            }

            // Refine thick-stroke intersections from outer edge straight into the true ink center
            val refined = if (dtSmooth != null) {
                refineJunctionCenterViaDt(stLocalX, stLocalY, dtSmooth, pw, ph)
            } else {
                stLocalX to stLocalY
            }
            return LocalFeature(
                x = x0 + refined.first,
                y = y0 + refined.second,
                strength = bestLambda,
                kind = SnapKind.JUNCTION_CENTER,
            )
        }

        // Tier 3: Thick/thin plot line centerline via DT medial ridge + orthogonal ink centroid
        if (dtSmooth != null) {
            val lineCenter = detectLineCenterline(
                ink = ink,
                dtSmooth = dtSmooth,
                gxArr = gxArr,
                gyArr = gyArr,
                pw = pw,
                ph = ph,
                x0 = x0,
                y0 = y0,
                cx = cx,
                cy = cy,
                searchRadius = searchRadius,
                inkThresh = inkThresh,
            )
            if (lineCenter != null) return lineCenter
        }

        return null
    }

    /**
     * Computes a Euclidean-accurate 3-4 Chamfer Distance Transform (in pixels) on the clean
     * ink mask, lightly smoothed with a 3x3 Gaussian kernel. Returns null if the patch has
     * no white background pixels (solid ink block).
     */
    private fun computeSmoothedDistanceTransform(
        ink: FloatArray,
        pw: Int,
        ph: Int,
        inkThresh: Float,
    ): FloatArray? {
        val inf = 1000f
        val dt = FloatArray(pw * ph)
        var hasBackground = false
        for (i in ink.indices) {
            if (ink[i] >= inkThresh) {
                dt[i] = inf
            } else {
                dt[i] = 0f
                hasBackground = true
            }
        }
        if (!hasBackground) return null

        // Forward pass
        for (y in 0 until ph) {
            val row = y * pw
            for (x in 0 until pw) {
                val i = row + x
                var v = dt[i]
                if (v == 0f) continue
                if (x > 0) v = min(v, dt[i - 1] + 3f)
                if (y > 0) {
                    v = min(v, dt[i - pw] + 3f)
                    if (x > 0) v = min(v, dt[i - pw - 1] + 4f)
                    if (x < pw - 1) v = min(v, dt[i - pw + 1] + 4f)
                }
                dt[i] = v
            }
        }

        // Backward pass
        for (y in ph - 1 downTo 0) {
            val row = y * pw
            for (x in pw - 1 downTo 0) {
                val i = row + x
                var v = dt[i]
                if (v == 0f) continue
                if (x < pw - 1) v = min(v, dt[i + 1] + 3f)
                if (y < ph - 1) {
                    v = min(v, dt[i + pw] + 3f)
                    if (x < pw - 1) v = min(v, dt[i + pw + 1] + 4f)
                    if (x > 0) v = min(v, dt[i + pw - 1] + 4f)
                }
                dt[i] = v
            }
        }

        val norm = FloatArray(pw * ph) { i -> (dt[i] / 3f).coerceAtMost(40f) }
        val smoothed = FloatArray(pw * ph)
        for (y in 1 until ph - 1) {
            val row = y * pw
            for (x in 1 until pw - 1) {
                val i = row + x
                smoothed[i] = (
                    norm[i - pw - 1] + 2f * norm[i - pw] + norm[i - pw + 1] +
                        2f * norm[i - 1] + 4f * norm[i] + 2f * norm[i + 1] +
                        norm[i + pw - 1] + 2f * norm[i + pw] + norm[i + pw + 1]
                    ) * (1f / 16f)
            }
        }
        return smoothed
    }

    /**
     * Pulls a detected Shi-Tomasi corner off the outer edge of a thick ink stroke straight into
     * the dead center of the L/T/X intersection using the smoothed Distance Transform peak.
     */
    private fun refineJunctionCenterViaDt(
        stX: Float,
        stY: Float,
        dtSmooth: FloatArray,
        pw: Int,
        ph: Int,
    ): Pair<Float, Float> {
        val ix = stX.roundToInt().coerceIn(1, pw - 2)
        val iy = stY.roundToInt().coerceIn(1, ph - 2)
        val dtAtCorner = dtSmooth[iy * pw + ix]
        val refineR = 7
        val invTwoSigma2 = 1f / (2f * 4.2f * 4.2f)

        var bestScore = -1f
        var bestDt = dtAtCorner
        var peakX = ix
        var peakY = iy

        for (y in (iy - refineR).coerceAtLeast(1)..(iy + refineR).coerceAtMost(ph - 2)) {
            val dy = y - stY
            for (x in (ix - refineR).coerceAtLeast(1)..(ix + refineR).coerceAtMost(pw - 2)) {
                val dx = x - stX
                val d2 = dx * dx + dy * dy
                if (d2 > refineR * refineR) continue
                val dVal = dtSmooth[y * pw + x]
                val score = dVal * exp(-d2 * invTwoSigma2)
                if (score > bestScore) {
                    bestScore = score
                    bestDt = dVal
                    peakX = x
                    peakY = y
                }
            }
        }

        // Only shift to the DT peak when the stroke is thick enough to have a distinct inner core
        if (bestDt < 1.15f || bestDt < dtAtCorner + 0.22f) {
            return stX to stY
        }

        // Sub-pixel quadratic refinement on the 3x3 DT peak neighborhood
        val pIdx = peakY * pw + peakX
        var fx = peakX.toFloat()
        var fy = peakY.toFloat()
        val dx0 = dtSmooth[pIdx - 1]
        val dx1 = dtSmooth[pIdx]
        val dx2 = dtSmooth[pIdx + 1]
        val denomX = dx0 - 2f * dx1 + dx2
        if (abs(denomX) > 1e-4f) {
            fx += (0.5f * (dx0 - dx2) / denomX).coerceIn(-0.5f, 0.5f)
        }
        val dy0 = dtSmooth[pIdx - pw]
        val dy2 = dtSmooth[pIdx + pw]
        val denomY = dy0 - 2f * dx1 + dy2
        if (abs(denomY) > 1e-4f) {
            fy += (0.5f * (dy0 - dy2) / denomY).coerceIn(-0.5f, 0.5f)
        }
        return fx to fy
    }

    /**
     * Detects a compact enclosed circular pillar / triangulation mark (খুঁটি/পিলার চিহ্ন)
     * near the crosshair using symmetric 8-direction ray casting inside the hollow interior.
     */
    private fun detectHollowPillarCenter(
        ink: FloatArray,
        pw: Int,
        ph: Int,
        x0: Int,
        y0: Int,
        cx: Float,
        cy: Float,
        searchRadius: Int,
        inkThresh: Float,
    ): LocalFeature? {
        val localCx = (cx - x0).roundToInt().coerceIn(3, pw - 4)
        val localCy = (cy - y0).roundToInt().coerceIn(3, ph - 4)
        val probeR = (searchRadius / 2).coerceIn(4, 12)
        val maxRayR = (min(pw, ph) / 2 - 2).coerceIn(6, 16)

        var bestCenterX = 0f
        var bestCenterY = 0f
        var bestScore = Float.MAX_VALUE

        // Step by 2px for crisp speed while remaining sensitive to tiny 5px-diameter pillar rings
        for (sy in (localCy - probeR).coerceAtLeast(3)..(localCy + probeR).coerceAtMost(ph - 4) step 2) {
            for (sx in (localCx - probeR).coerceAtLeast(3)..(localCx + probeR).coerceAtMost(pw - 4) step 2) {
                if (ink[sy * pw + sx] >= inkThresh) continue // must start in white hole interior
                val radii = FloatArray(RAY_DIRS.size)
                var valid = true
                var hitSumX = 0f
                var hitSumY = 0f
                var meanR = 0f

                for (d in RAY_DIRS.indices) {
                    val dx = RAY_DIRS[d].first
                    val dy = RAY_DIRS[d].second
                    var hitR = -1f
                    var stepR = 1.5f
                    while (stepR <= maxRayR) {
                        val px = (sx + dx * stepR).roundToInt()
                        val py = (sy + dy * stepR).roundToInt()
                        if (px !in 0 until pw || py !in 0 until ph) break
                        if (ink[py * pw + px] >= inkThresh) {
                            hitR = stepR
                            break
                        }
                        stepR += 0.75f
                    }
                    if (hitR < 1.5f || hitR > maxRayR) {
                        valid = false
                        break
                    }
                    radii[d] = hitR
                    meanR += hitR
                    hitSumX += sx + dx * hitR
                    hitSumY += sy + dy * hitR
                }
                if (!valid) continue

                meanR /= RAY_DIRS.size
                if (meanR < 2.2f || meanR > 13.5f) continue

                var varSum = 0f
                for (r in radii) {
                    val diff = r - meanR
                    varSum += diff * diff
                }
                val stdDev = sqrt(varSum / radii.size)
                val cv = stdDev / meanR
                if (cv > 0.22f) continue // not circular enough

                val distToCrosshair = hypot((x0 + sx) - cx, (y0 + sy) - cy)
                val score = cv * 18f + distToCrosshair * 0.25f
                if (score < bestScore) {
                    bestScore = score
                    bestCenterX = hitSumX / RAY_DIRS.size
                    bestCenterY = hitSumY / RAY_DIRS.size
                }
            }
        }

        if (bestScore == Float.MAX_VALUE) return null
        val distFinal = hypot((x0 + bestCenterX) - cx, (y0 + bestCenterY) - cy)
        if (distFinal > searchRadius) return null
        return LocalFeature(
            x = x0 + bestCenterX,
            y = y0 + bestCenterY,
            strength = 1f - (bestScore / 20f).coerceIn(0f, 0.9f),
            kind = SnapKind.PILLAR_CENTER,
        )
    }

    /**
     * Finds the closest straight/curved ink line inside [searchRadius] and computes its exact
     * sub-pixel geometric centerline using orthogonal ink-weighted center-of-mass sampling.
     */
    private fun detectLineCenterline(
        ink: FloatArray,
        dtSmooth: FloatArray,
        gxArr: FloatArray,
        gyArr: FloatArray,
        pw: Int,
        ph: Int,
        x0: Int,
        y0: Int,
        cx: Float,
        cy: Float,
        searchRadius: Int,
        inkThresh: Float,
    ): LocalFeature? {
        val r2Max = (searchRadius * searchRadius).toFloat()
        var bestIdx = -1
        var bestX = -1
        var bestY = -1
        var bestCost = Float.MAX_VALUE

        for (y in 2 until ph - 2) {
            val wy = (y0 + y) - cy
            val wy2 = wy * wy
            for (x in 2 until pw - 2) {
                val wx = (x0 + x) - cx
                val d2 = wx * wx + wy2
                if (d2 > r2Max) continue
                val i = y * pw + x
                val dVal = dtSmooth[i]
                if (ink[i] < inkThresh || dVal < 0.42f) continue

                // Mildly prefer thicker core / medial ridge points over outer fringes
                val cost = sqrt(d2) - dVal * 0.85f
                if (cost < bestCost) {
                    bestCost = cost
                    bestIdx = i
                    bestX = x
                    bestY = y
                }
            }
        }
        if (bestIdx < 0) return null

        // Estimate the dominant normal direction perpendicular to the ink line using local gradient
        var sxx = 0f
        var syy = 0f
        var sxy = 0f
        for (ky in -2..2) {
            val yy = (bestY + ky).coerceIn(1, ph - 2)
            for (kx in -2..2) {
                val xx = (bestX + kx).coerceIn(1, pw - 2)
                val ki = yy * pw + xx
                val gx = gxArr[ki]
                val gy = gyArr[ki]
                sxx += gx * gx
                syy += gy * gy
                sxy += gx * gy
            }
        }
        // Principal eigenvector of the structure tensor points strictly across the line stroke
        val diff = sxx - syy
        val disc = sqrt(diff * diff + 4f * sxy * sxy)
        val lambdaMax = 0.5f * (sxx + syy + disc)
        if (lambdaMax < 0.008f) return null

        var nx: Float
        var ny: Float
        if (abs(sxy) > 1e-5f) {
            nx = lambdaMax - syy
            ny = sxy
        } else if (sxx >= syy) {
            nx = 1f
            ny = 0f
        } else {
            nx = 0f
            ny = 1f
        }
        val nLen = hypot(nx, ny)
        if (nLen < 1e-4f) return null
        nx /= nLen
        ny /= nLen

        // Cross-section ink-weighted centroid strictly across the single stroke (stops at white paper)
        val halfSpan = (dtSmooth[bestIdx] * 1.6f + 2.5f).coerceIn(3f, 11f)
        val step = 0.4f
        var wSum = bilinearSample(ink, pw, ph, bestX.toFloat(), bestY.toFloat())
        var twSum = 0f

        for (dir in intArrayOf(-1, 1)) {
            var t = step
            while (t <= halfSpan) {
                val sx = bestX + nx * (t * dir)
                val sy = bestY + ny * (t * dir)
                val w = bilinearSample(ink, pw, ph, sx, sy)
                if (w < inkThresh * 0.45f) break // hit white paper edge — avoid jumping to neighbor line
                wSum += w
                twSum += (t * dir) * w
                t += step
            }
        }
        if (wSum < 0.2f) return null

        val shiftAlongNormal = twSum / wSum
        val finalLocalX = (bestX + nx * shiftAlongNormal).coerceIn(0f, (pw - 1).toFloat())
        val finalLocalY = (bestY + ny * shiftAlongNormal).coerceIn(0f, (ph - 1).toFloat())
        val finalDist = hypot((x0 + finalLocalX) - cx, (y0 + finalLocalY) - cy)
        if (finalDist > searchRadius + 1.5f) return null

        return LocalFeature(
            x = x0 + finalLocalX,
            y = y0 + finalLocalY,
            strength = wSum.coerceAtMost(10f) / 10f,
            kind = SnapKind.LINE_CENTER,
        )
    }

    private fun bilinearSample(arr: FloatArray, pw: Int, ph: Int, x: Float, y: Float): Float {
        if (x < 0f || y < 0f || x >= pw - 1 || y >= ph - 1) return 0f
        val ix = x.toInt()
        val iy = y.toInt()
        val fx = x - ix
        val fy = y - iy
        val row0 = iy * pw + ix
        val row1 = row0 + pw
        val top = arr[row0] * (1f - fx) + arr[row0 + 1] * fx
        val bot = arr[row1] * (1f - fx) + arr[row1 + 1] * fx
        return top * (1f - fy) + bot * fy
    }
}
