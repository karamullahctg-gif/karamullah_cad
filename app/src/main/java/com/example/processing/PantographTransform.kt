package com.example.processing

import android.graphics.Matrix
import com.example.model.FineTuneAdjust
import com.example.model.PointFData
import com.example.model.TransformMode
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Exact geometric transform solver for aligning Map 2 onto Map 1.
 * - 2-Point Mode: Similarity transform (uniform scale + rotation + translation).
 * - 4-Point Mode: Full projective homography via Android's Matrix.setPolyToPoly.
 * - 5+ Multi-Point Mode: 6-parameter Least-Squares 2D Affine fit minimizing RMSE across all points.
 */
object PantographTransform {

    data class AlignmentMetrics(
        val scaleRatio: Float,
        val rotationDeg: Float,
        val isHomography: Boolean,
    )

    data class AlignmentQualityReport(
        val pointCount: Int,
        val scaleX: Float,
        val scaleY: Float,
        val meanScale: Float,
        val rotationDeg: Float,
        val shearDeg: Float,
        val distortionPercent: Float,
        val rmsePx: Float,
        val maxErrorPx: Float,
        val worstPointIndex: Int,
        val perPointErrorsPx: List<Float>,
        val rmseFeet: Float?,
        val maxErrorFeet: Float?,
        val isLeastSquares: Boolean,
        val isHomography: Boolean,
        val isTpsActive: Boolean = false,
        val tpsMaxBendPx: Float = 0f,
        val outlierIndices: Set<Int> = emptySet(),
        val outlierThresholdPx: Float = 0f,
        val ransacProtectionActive: Boolean = false,
    )

    data class FilteredPairs(
        val src: List<PointFData>,
        val dst: List<PointFData>,
        val inlierIndices: List<Int>,
        val outlierIndices: Set<Int>,
        val thresholdPx: Float,
    )

    fun filterInlierPairs(
        srcPoints: List<PointFData>,
        dstPoints: List<PointFData>,
        mode: TransformMode,
        refWidthPx: Int = 0,
        refHeightPx: Int = 0,
        ransacProtectionEnabled: Boolean = true,
    ): FilteredPairs {
        val count = if (mode == TransformMode.MULTI_POINT) {
            minOf(srcPoints.size, dstPoints.size)
        } else {
            minOf(mode.pointCount, minOf(srcPoints.size, dstPoints.size))
        }
        val baseSrc = srcPoints.take(count)
        val baseDst = dstPoints.take(count)
        if (!ransacProtectionEnabled || mode != TransformMode.MULTI_POINT || count < 5) {
            return FilteredPairs(
                src = baseSrc,
                dst = baseDst,
                inlierIndices = (0 until count).toList(),
                outlierIndices = emptySet(),
                thresholdPx = 0f,
            )
        }
        val detection = RansacOutlierDetector.detect(
            srcPoints = baseSrc,
            dstPoints = baseDst,
            refWidthPx = refWidthPx,
            refHeightPx = refHeightPx,
        ) ?: return FilteredPairs(
            src = baseSrc,
            dst = baseDst,
            inlierIndices = (0 until count).toList(),
            outlierIndices = emptySet(),
            thresholdPx = 0f,
        )
        if (detection.outlierIndices.isEmpty() || detection.inlierIndices.size < 3) {
            return FilteredPairs(
                src = baseSrc,
                dst = baseDst,
                inlierIndices = (0 until count).toList(),
                outlierIndices = emptySet(),
                thresholdPx = detection.thresholdPx,
            )
        }
        return FilteredPairs(
            src = detection.inlierIndices.map { baseSrc[it] },
            dst = detection.inlierIndices.map { baseDst[it] },
            inlierIndices = detection.inlierIndices,
            outlierIndices = detection.outlierIndices,
            thresholdPx = detection.thresholdPx,
        )
    }

    fun buildAlignmentMatrix(
        srcPoints: List<PointFData>,
        dstPoints: List<PointFData>,
        mode: TransformMode,
        fineTune: FineTuneAdjust = FineTuneAdjust(),
        ransacProtectionEnabled: Boolean = false,
        refWidthPx: Int = 0,
        refHeightPx: Int = 0,
    ): Matrix? {
        val needed = mode.pointCount
        if (srcPoints.size < needed || dstPoints.size < needed) return null

        val filtered = filterInlierPairs(
            srcPoints = srcPoints,
            dstPoints = dstPoints,
            mode = mode,
            refWidthPx = refWidthPx,
            refHeightPx = refHeightPx,
            ransacProtectionEnabled = ransacProtectionEnabled,
        )
        val activeSrc = filtered.src
        val activeDst = filtered.dst
        val count = minOf(activeSrc.size, activeDst.size)

        val matrix = Matrix()
        val ok = when (mode) {
            TransformMode.TWO_POINT -> {
                solveSimilarityMatrix(matrix, srcPoints[0], srcPoints[1], dstPoints[0], dstPoints[1])
            }
            TransformMode.FOUR_POINT -> {
                val src = floatArrayOf(
                    srcPoints[0].x, srcPoints[0].y,
                    srcPoints[1].x, srcPoints[1].y,
                    srcPoints[2].x, srcPoints[2].y,
                    srcPoints[3].x, srcPoints[3].y,
                )
                val dst = floatArrayOf(
                    dstPoints[0].x, dstPoints[0].y,
                    dstPoints[1].x, dstPoints[1].y,
                    dstPoints[2].x, dstPoints[2].y,
                    dstPoints[3].x, dstPoints[3].y,
                )
                matrix.setPolyToPoly(src, 0, dst, 0, 4)
            }
            TransformMode.MULTI_POINT -> {
                solveLeastSquaresAffine(matrix, activeSrc.take(count), activeDst.take(count))
            }
        }
        if (!ok) return null

        // Apply optional fine-tune nudge around centroid of destination points
        if (!fineTune.isIdentity) {
            var cx = 0f
            var cy = 0f
            for (i in 0 until count) {
                cx += activeDst[i].x
                cy += activeDst[i].y
            }
            cx /= count
            cy /= count
            matrix.postScale(fineTune.scaleXMul, fineTune.scaleYMul, cx, cy)
            matrix.postRotate(fineTune.rotationDeg, cx, cy)
            matrix.postTranslate(fineTune.shiftX, fineTune.shiftY)
        }
        return matrix
    }

    private fun solveSimilarityMatrix(
        out: Matrix,
        s1: PointFData,
        s2: PointFData,
        d1: PointFData,
        d2: PointFData,
    ): Boolean {
        val sdX = s2.x - s1.x
        val sdY = s2.y - s1.y
        val ddX = d2.x - d1.x
        val ddY = d2.y - d1.y
        val srcLen = hypot(sdX, sdY)
        val dstLen = hypot(ddX, ddY)
        if (srcLen < 2f || dstLen < 2f) return false

        val scale = dstLen / srcLen
        val srcAngle = atan2(sdY, sdX)
        val dstAngle = atan2(ddY, ddX)
        val deltaAngle = dstAngle - srcAngle
        val cosA = cos(deltaAngle) * scale
        val sinA = sin(deltaAngle) * scale

        val tx = d1.x - (cosA * s1.x - sinA * s1.y)
        val ty = d1.y - (sinA * s1.x + cosA * s1.y)

        out.setValues(
            floatArrayOf(
                cosA, -sinA, tx,
                sinA, cosA, ty,
                0f, 0f, 1f,
            )
        )
        return true
    }

    /**
     * Exact 6-parameter Least-Squares 2D Affine fit solving normal equations (A^T A) * p = A^T b
     * in double precision with centered coordinates for optimal numerical stability.
     */
    internal fun solveLeastSquaresAffine(
        out: Matrix,
        src: List<PointFData>,
        dst: List<PointFData>,
    ): Boolean {
        val n = minOf(src.size, dst.size)
        if (n < 3) return false

        // Center coordinates to prevent ill-conditioning on large pixel values (e.g. 3000-5000px)
        var sMx = 0.0
        var sMy = 0.0
        var dMx = 0.0
        var dMy = 0.0
        for (i in 0 until n) {
            sMx += src[i].x
            sMy += src[i].y
            dMx += dst[i].x
            dMy += dst[i].y
        }
        sMx /= n
        sMy /= n
        dMx /= n
        dMy /= n

        var sXX = 0.0
        var sYY = 0.0
        var sXY = 0.0
        var rhsX0 = 0.0
        var rhsX1 = 0.0
        var rhsY0 = 0.0
        var rhsY1 = 0.0
        for (i in 0 until n) {
            val sx = src[i].x - sMx
            val sy = src[i].y - sMy
            val dx = dst[i].x - dMx
            val dy = dst[i].y - dMy
            sXX += sx * sx
            sYY += sy * sy
            sXY += sx * sy
            rhsX0 += sx * dx
            rhsX1 += sy * dx
            rhsY0 += sx * dy
            rhsY1 += sy * dy
        }
        val det = sXX * sYY - sXY * sXY
        if (abs(det) < 1e-6) return false

        // Solve 2x2 centered normal system cleanly for (a, b) and (c, d)
        val a = (sYY * rhsX0 - sXY * rhsX1) / det
        val b = (-sXY * rhsX0 + sXX * rhsX1) / det
        val c = (sYY * rhsY0 - sXY * rhsY1) / det
        val d = (-sXY * rhsY0 + sXX * rhsY1) / det

        val tx = dMx - (a * sMx + b * sMy)
        val ty = dMy - (c * sMx + d * sMy)

        out.setValues(
            floatArrayOf(
                a.toFloat(), b.toFloat(), tx.toFloat(),
                c.toFloat(), d.toFloat(), ty.toFloat(),
                0f, 0f, 1f,
            )
        )
        return true
    }

    fun computeMetrics(
        srcPoints: List<PointFData>,
        dstPoints: List<PointFData>,
        mode: TransformMode,
    ): AlignmentMetrics? {
        val report = computeQualityReport(
            srcPoints = srcPoints,
            dstPoints = dstPoints,
            mode = mode,
            fineTune = FineTuneAdjust(),
            map1ScaleInchesPerMile = null,
            map1PdfWidthPt = 0f,
            map1WidthPx = 0,
        ) ?: return null
        return AlignmentMetrics(
            scaleRatio = report.meanScale,
            rotationDeg = report.rotationDeg,
            isHomography = report.isHomography,
        )
    }

    fun computeQualityReport(
        srcPoints: List<PointFData>,
        dstPoints: List<PointFData>,
        mode: TransformMode,
        fineTune: FineTuneAdjust,
        map1ScaleInchesPerMile: Float?,
        map1PdfWidthPt: Float,
        map1WidthPx: Int,
        map1HeightPx: Int = 0,
        rubberSheetEnabled: Boolean = false,
        ransacProtectionEnabled: Boolean = false,
    ): AlignmentQualityReport? {
        val count = if (mode == TransformMode.MULTI_POINT) {
            minOf(srcPoints.size, dstPoints.size)
        } else {
            mode.pointCount
        }
        if (srcPoints.size < mode.pointCount || dstPoints.size < mode.pointCount) return null

        // Always detect outliers in MULTI_POINT mode (>= 5 pts) so the user is alerted
        val ransacDetection = if (mode == TransformMode.MULTI_POINT && count >= 5) {
            RansacOutlierDetector.detect(
                srcPoints = srcPoints.take(count),
                dstPoints = dstPoints.take(count),
                refWidthPx = map1WidthPx,
                refHeightPx = map1HeightPx,
            )
        } else null
        val detectedOutliers = ransacDetection?.outlierIndices ?: emptySet()
        val protectNow = ransacProtectionEnabled && detectedOutliers.isNotEmpty() &&
            (ransacDetection?.inlierIndices?.size ?: 0) >= 3

        val filtered = filterInlierPairs(
            srcPoints = srcPoints,
            dstPoints = dstPoints,
            mode = mode,
            refWidthPx = map1WidthPx,
            refHeightPx = map1HeightPx,
            ransacProtectionEnabled = protectNow,
        )
        val matrix = buildAlignmentMatrix(
            srcPoints = srcPoints,
            dstPoints = dstPoints,
            mode = mode,
            fineTune = fineTune,
            ransacProtectionEnabled = protectNow,
            refWidthPx = map1WidthPx,
            refHeightPx = map1HeightPx,
        ) ?: return null

        val tpsWarp = if (
            rubberSheetEnabled &&
            mode == TransformMode.MULTI_POINT &&
            filtered.src.size >= ThinPlateSplineWarp.MIN_POINTS
        ) {
            ThinPlateSplineWarp.fit(
                srcPoints = filtered.src,
                dstPoints = filtered.dst,
                fineTune = fineTune,
            )
        } else null

        val v = FloatArray(9)
        matrix.getValues(v)
        val a = v[0].toDouble()
        val b = v[1].toDouble()
        val c = v[3].toDouble()
        val d = v[4].toDouble()

        val scaleX = hypot(a, c).toFloat().coerceAtLeast(0.001f)
        val scaleY = hypot(b, d).toFloat().coerceAtLeast(0.001f)
        val meanScale = (scaleX + scaleY) * 0.5f
        val rotDeg = Math.toDegrees(atan2(c, a)).toFloat()

        // Orthogonality / shear angle between transformed X and Y basis vectors
        val dot = a * b + c * d
        val cosTheta = (dot / (scaleX * scaleY)).coerceIn(-1.0, 1.0)
        val shearDeg = Math.toDegrees(Math.acos(cosTheta) - Math.PI / 2.0).toFloat()
        val distortionPercent = (abs(scaleX - scaleY) / meanScale) * 100f

        val errors = ArrayList<Float>(count)
        var sumSqActive = 0.0
        var activeCount = 0
        var maxErr = 0f
        var worstIdx = 0
        val ptArr = FloatArray(2)
        for (i in 0 until count) {
            val mappedX: Float
            val mappedY: Float
            if (tpsWarp != null) {
                val mp = tpsWarp.mapPoint(srcPoints[i].x, srcPoints[i].y)
                mappedX = mp.x
                mappedY = mp.y
            } else {
                ptArr[0] = srcPoints[i].x
                ptArr[1] = srcPoints[i].y
                matrix.mapPoints(ptArr)
                mappedX = ptArr[0]
                mappedY = ptArr[1]
            }
            val err = hypot(mappedX - dstPoints[i].x, mappedY - dstPoints[i].y)
            errors.add(err)
            if (!protectNow || i !in detectedOutliers) {
                sumSqActive += (err * err).toDouble()
                activeCount++
            }
            if (err > maxErr) {
                maxErr = err
                worstIdx = i
            }
        }
        val rmsePx = sqrt(sumSqActive / activeCount.coerceAtLeast(1)).toFloat()
        val maxBendPx = tpsWarp?.maxNonLinearDeviationPx(matrix, filtered.src) ?: 0f

        // Real-world ground error in feet when Mouza scale (e.g. 16", 32") & PDF page size are known
        val feetPerBasePx = if (
            map1ScaleInchesPerMile != null && map1ScaleInchesPerMile > 0f &&
            map1PdfWidthPt > 0f && map1WidthPx > 0
        ) {
            val inchesPerPx = (map1PdfWidthPt / 72f) / map1WidthPx.toFloat()
            val feetPerInch = 5280f / map1ScaleInchesPerMile
            inchesPerPx * feetPerInch
        } else null

        return AlignmentQualityReport(
            pointCount = count,
            scaleX = scaleX,
            scaleY = scaleY,
            meanScale = meanScale,
            rotationDeg = rotDeg,
            shearDeg = shearDeg,
            distortionPercent = distortionPercent,
            rmsePx = rmsePx,
            maxErrorPx = maxErr,
            worstPointIndex = worstIdx,
            perPointErrorsPx = errors,
            rmseFeet = feetPerBasePx?.let { rmsePx * it },
            maxErrorFeet = feetPerBasePx?.let { maxErr * it },
            isLeastSquares = mode == TransformMode.MULTI_POINT,
            isHomography = mode == TransformMode.FOUR_POINT,
            isTpsActive = tpsWarp != null,
            tpsMaxBendPx = maxBendPx,
            outlierIndices = detectedOutliers,
            outlierThresholdPx = ransacDetection?.thresholdPx ?: 0f,
            ransacProtectionActive = protectNow,
        )
    }

    /**
     * Converts the center crosshair position of a viewport into original image pixel coordinates.
     *
     * Canvas transform order is:
     * screenX = (imgX - imgW / 2) * scale + viewW / 2 + offsetX
     * screenY = (imgY - imgH / 2) * scale + viewH / 2 + offsetY
     */
    fun screenCenterToImagePoint(
        imgW: Int,
        imgH: Int,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
    ): PointFData {
        val safeScale = scale.coerceAtLeast(0.01f)
        val ix = imgW / 2f - offsetX / safeScale
        val iy = imgH / 2f - offsetY / safeScale
        return PointFData(ix, iy)
    }
}
