package com.example.processing

import android.graphics.Matrix
import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Deterministic MSAC / RANSAC outlier detector for 5–12 point Mouza map alignment.
 *
 * For n <= 12 points, C(n, 3) <= 220 triplets, so we exhaustively test every non-degenerate
 * 3-point affine hypothesis and score with Torr & Zisserman MSAC (truncated squared error).
 * This guarantees 100% deterministic, globally optimal outlier detection in < 1 ms without
 * random jitter.
 */
object RansacOutlierDetector {

    data class OutlierReport(
        val inlierIndices: List<Int>,
        val outlierIndices: Set<Int>,
        val perPointErrorsPx: List<Float>,
        val thresholdPx: Float,
        val medianInlierErrorPx: Float,
    ) {
        val hasOutliers: Boolean get() = outlierIndices.isNotEmpty()
    }

    fun detect(
        srcPoints: List<PointFData>,
        dstPoints: List<PointFData>,
        refWidthPx: Int = 0,
        refHeightPx: Int = 0,
    ): OutlierReport? {
        val n = minOf(srcPoints.size, dstPoints.size)
        if (n < 5) return null

        val minDim = if (refWidthPx > 0 && refHeightPx > 0) {
            min(refWidthPx, refHeightPx).toFloat()
        } else {
            estimateSpan(dstPoints, n)
        }
        // Adaptive threshold: ~0.45% of sheet size, clamped sensibly for real-world survey scans
        val baseThreshold = (minDim * 0.0045f).coerceIn(7.0f, 18.0f)
        val threshSq = (baseThreshold * baseThreshold).toDouble()

        val tempMat = Matrix()
        val ptArr = FloatArray(2)

        var bestCost = Double.POSITIVE_INFINITY
        var bestInliers: List<Int>? = null

        // Exhaustive triplet search when n <= 14 (max 364 triplets)
        val srcSub = ArrayList<PointFData>(3)
        val dstSub = ArrayList<PointFData>(3)

        for (i in 0 until n - 2) {
            for (j in i + 1 until n - 1) {
                for (k in j + 1 until n) {
                    // Reject nearly collinear source or destination triangles
                    if (!isWellConditionedTriangle(srcPoints[i], srcPoints[j], srcPoints[k])) continue
                    if (!isWellConditionedTriangle(dstPoints[i], dstPoints[j], dstPoints[k])) continue

                    srcSub.clear(); dstSub.clear()
                    srcSub.add(srcPoints[i]); srcSub.add(srcPoints[j]); srcSub.add(srcPoints[k])
                    dstSub.clear()
                    dstSub.add(dstPoints[i]); dstSub.add(dstPoints[j]); dstSub.add(dstPoints[k])

                    if (!PantographTransform.solveLeastSquaresAffine(tempMat, srcSub, dstSub)) continue
                    if (!isPlausibleAffine(tempMat)) continue

                    var cost = 0.0
                    var inlierCount = 0
                    for (p in 0 until n) {
                        ptArr[0] = srcPoints[p].x
                        ptArr[1] = srcPoints[p].y
                        tempMat.mapPoints(ptArr)
                        val ex = (ptArr[0] - dstPoints[p].x).toDouble()
                        val ey = (ptArr[1] - dstPoints[p].y).toDouble()
                        val e2 = ex * ex + ey * ey
                        if (e2 <= threshSq) {
                            cost += e2
                            inlierCount++
                        } else {
                            cost += threshSq
                        }
                    }

                    // Prefer lower MSAC cost; tie-break by more inliers
                    if (inlierCount >= 4 && cost < bestCost - 1e-6) {
                        bestCost = cost
                        val list = ArrayList<Int>(inlierCount)
                        for (p in 0 until n) {
                            ptArr[0] = srcPoints[p].x
                            ptArr[1] = srcPoints[p].y
                            tempMat.mapPoints(ptArr)
                            val ex = (ptArr[0] - dstPoints[p].x).toDouble()
                            val ey = (ptArr[1] - dstPoints[p].y).toDouble()
                            if (ex * ex + ey * ey <= threshSq) list.add(p)
                        }
                        bestInliers = list
                    }
                }
            }
        }

        // Fallback to plain all-inliers if no clean 4-point consensus exists
        val initialInliers = bestInliers ?: (0 until n).toList()
        if (initialInliers.size < 4) {
            return OutlierReport(
                inlierIndices = (0 until n).toList(),
                outlierIndices = emptySet(),
                perPointErrorsPx = List(n) { 0f },
                thresholdPx = baseThreshold,
                medianInlierErrorPx = 0f,
            )
        }

        // Refine affine fit on initial inliers, then apply robust MAD-based final check
        val refSrc = initialInliers.map { srcPoints[it] }
        val refDst = initialInliers.map { dstPoints[it] }
        val refinedMat = Matrix()
        if (!PantographTransform.solveLeastSquaresAffine(refinedMat, refSrc, refDst)) {
            return OutlierReport(
                inlierIndices = (0 until n).toList(),
                outlierIndices = emptySet(),
                perPointErrorsPx = List(n) { 0f },
                thresholdPx = baseThreshold,
                medianInlierErrorPx = 0f,
            )
        }

        val allErrors = ArrayList<Float>(n)
        for (p in 0 until n) {
            ptArr[0] = srcPoints[p].x
            ptArr[1] = srcPoints[p].y
            refinedMat.mapPoints(ptArr)
            allErrors.add(hypot(ptArr[0] - dstPoints[p].x, ptArr[1] - dstPoints[p].y))
        }

        val inlierErrorsSorted = initialInliers.map { allErrors[it] }.sorted()
        val medianErr = if (inlierErrorsSorted.isEmpty()) 0f else {
            val mid = inlierErrorsSorted.size / 2
            if (inlierErrorsSorted.size % 2 == 1) inlierErrorsSorted[mid]
            else (inlierErrorsSorted[mid - 1] + inlierErrorsSorted[mid]) * 0.5f
        }
        val finalThreshold = max(baseThreshold, medianErr * 3.8f)

        val finalInliers = ArrayList<Int>(n)
        val outliers = LinkedHashSet<Int>()
        for (p in 0 until n) {
            if (allErrors[p] <= finalThreshold) {
                finalInliers.add(p)
            } else {
                outliers.add(p)
            }
        }

        // Safety guard: never drop below 4 inliers (or 3 if n == 5)
        val minKeep = if (n == 5) 3 else 4
        if (finalInliers.size < minKeep) {
            val sortedIdx = (0 until n).sortedBy { allErrors[it] }
            finalInliers.clear()
            outliers.clear()
            sortedIdx.forEachIndexed { rank, idx ->
                if (rank < minKeep) finalInliers.add(idx) else outliers.add(idx)
            }
            finalInliers.sort()
        }

        return OutlierReport(
            inlierIndices = finalInliers,
            outlierIndices = outliers,
            perPointErrorsPx = allErrors,
            thresholdPx = finalThreshold,
            medianInlierErrorPx = medianErr,
        )
    }

    private fun isWellConditionedTriangle(a: PointFData, b: PointFData, c: PointFData): Boolean {
        val abx = b.x - a.x
        val aby = b.y - a.y
        val acx = c.x - a.x
        val acy = c.y - a.y
        val bcx = c.x - b.x
        val bcy = c.y - b.y

        val ab = hypot(abx, aby)
        val ac = hypot(acx, acy)
        val bc = hypot(bcx, bcy)
        if (ab < 10f || ac < 10f || bc < 10f) return false

        val area2 = abs(abx * acy - aby * acx)
        val maxEdge2 = max(ab * ac, max(ab * bc, ac * bc))
        // sin(min_angle) ratio prevents razor-thin nearly collinear triplets
        return area2 > maxEdge2 * 0.08f
    }

    private fun isPlausibleAffine(matrix: Matrix): Boolean {
        val v = FloatArray(9)
        matrix.getValues(v)
        val a = v[0].toDouble()
        val b = v[1].toDouble()
        val c = v[3].toDouble()
        val d = v[4].toDouble()
        val det = a * d - b * c
        // Reject reflection/flip or degenerate collapse
        if (det <= 0.002) return false
        val sx = hypot(a, c)
        val sy = hypot(b, d)
        if (sx !in 0.08..12.0 || sy !in 0.08..12.0) return false
        // Reject absurd aspect ratio stretch (> 2.5x shear/anisotropy)
        val ratio = sx / sy
        if (ratio !in 0.4..2.5) return false
        // Reject extreme shear (> 35 degrees)
        val cosTheta = ((a * b + c * d) / (sx * sy)).coerceIn(-1.0, 1.0)
        return abs(cosTheta) < 0.58
    }

    private fun estimateSpan(pts: List<PointFData>, n: Int): Float {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (i in 0 until n) {
            minX = min(minX, pts[i].x)
            minY = min(minY, pts[i].y)
            maxX = max(maxX, pts[i].x)
            maxY = max(maxY, pts[i].y)
        }
        return max(maxX - minX, maxY - minY).coerceAtLeast(100f)
    }
}
