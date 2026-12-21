package com.example.processing

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Bitmap
import com.example.model.FineTuneAdjust
import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Numerically stable 2D Thin-Plate Spline (TPS / Bookstein 1989) rubber-sheeting solver.
 *
 * Fits a minimum-bending-energy smooth non-linear surface through 5–12 control points so
 * folded, shrunk, or unevenly scanned Mouza paper maps align tightly at every pinned corner
 * while smoothly interpolating interior plot boundaries.
 *
 * Coordinates are centered and normalized by the mean control-point radius before solving
 * the (n + 3) x (n + 3) system with partial-pivoted Gaussian elimination in Double precision.
 */
class ThinPlateSplineWarp private constructor(
    private val n: Int,
    private val srcMeanX: Double,
    private val srcMeanY: Double,
    private val srcScale: Double,
    private val dstMeanX: Double,
    private val dstMeanY: Double,
    private val dstScale: Double,
    private val normSrcX: DoubleArray,
    private val normSrcY: DoubleArray,
    private val weightsX: DoubleArray, // length n + 3: [w_0..w_{n-1}, a0, ax, ay]
    private val weightsY: DoubleArray, // length n + 3: [w_0..w_{n-1}, a0, ax, ay]
    private val fineTune: FineTuneAdjust,
    private val fineTunePivotX: Float,
    private val fineTunePivotY: Float,
    val sourcePointCount: Int,
) {
    /**
     * Maps a point in Map 2 / source layer base pixel coordinates into Map 1 base pixel coordinates.
     */
    fun mapPoint(sx: Float, sy: Float): PointFData {
        val nx = (sx - srcMeanX) / srcScale
        val ny = (sy - srcMeanY) / srcScale

        var outNx = weightsX[n] + weightsX[n + 1] * nx + weightsX[n + 2] * ny
        var outNy = weightsY[n] + weightsY[n + 1] * nx + weightsY[n + 2] * ny

        for (i in 0 until n) {
            val dx = nx - normSrcX[i]
            val dy = ny - normSrcY[i]
            val r2 = dx * dx + dy * dy
            if (r2 > 1e-18) {
                val u = r2 * ln(r2)
                outNx += weightsX[i] * u
                outNy += weightsY[i] * u
            }
        }

        var dx = (outNx * dstScale + dstMeanX).toFloat()
        var dy = (outNy * dstScale + dstMeanY).toFloat()

        if (!fineTune.isIdentity) {
            val rx = (dx - fineTunePivotX) * fineTune.scaleXMul
            val ry = (dy - fineTunePivotY) * fineTune.scaleYMul
            if (fineTune.rotationDeg != 0f) {
                val rad = Math.toRadians(fineTune.rotationDeg.toDouble())
                val cosA = kotlin.math.cos(rad).toFloat()
                val sinA = kotlin.math.sin(rad).toFloat()
                dx = fineTunePivotX + (rx * cosA - ry * sinA) + fineTune.shiftX
                dy = fineTunePivotY + (rx * sinA + ry * cosA) + fineTune.shiftY
            } else {
                dx = fineTunePivotX + rx + fineTune.shiftX
                dy = fineTunePivotY + ry + fineTune.shiftY
            }
        }

        return PointFData(dx, dy)
    }

    /**
     * Generates a flattened [x0, y0, x1, y1, ...] vertex array for Android's Canvas.drawBitmapMesh.
     * Each mesh vertex corresponds to a uniform grid inside [srcLeft..srcRight] x [srcTop..srcBottom]
     * in source layer base coordinates, warped via TPS and then transformed by [worldToCanvas].
     */
    fun buildMeshVertices(
        srcLeft: Float,
        srcTop: Float,
        srcRight: Float,
        srcBottom: Float,
        cols: Int,
        rows: Int,
        worldToCanvas: Matrix?,
    ): FloatArray {
        val verts = FloatArray((cols + 1) * (rows + 1) * 2)
        val w = srcRight - srcLeft
        val h = srcBottom - srcTop
        var ptr = 0
        for (r in 0..rows) {
            val sy = srcTop + (r.toFloat() / rows) * h
            for (c in 0..cols) {
                val sx = srcLeft + (c.toFloat() / cols) * w
                val p = mapPoint(sx, sy)
                verts[ptr++] = p.x
                verts[ptr++] = p.y
            }
        }
        worldToCanvas?.mapPoints(verts)
        return verts
    }

    /**
     * Computes the axis-aligned bounding box of the warped source image in Map 1 base space
     * by sampling a coarse grid across the entire image (prevents clipping on curved edges).
     */
    fun computeWarpedBounds(srcW: Float, srcH: Float, samples: Int = 8): FloatArray {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (r in 0..samples) {
            val sy = (r.toFloat() / samples) * srcH
            for (c in 0..samples) {
                val sx = (c.toFloat() / samples) * srcW
                val p = mapPoint(sx, sy)
                minX = min(minX, p.x)
                minY = min(minY, p.y)
                maxX = max(maxX, p.x)
                maxY = max(maxY, p.y)
            }
        }
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    /**
     * Draws [bitmap] warped onto [canvas] using Canvas.drawBitmapMesh over its base coordinate rect.
     */
    fun drawWarpedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        srcLeft: Float,
        srcTop: Float,
        srcRight: Float,
        srcBottom: Float,
        worldToCanvas: Matrix?,
        paint: Paint,
        meshCols: Int = 20,
        meshRows: Int = 20,
    ) {
        val verts = buildMeshVertices(
            srcLeft = srcLeft,
            srcTop = srcTop,
            srcRight = srcRight,
            srcBottom = srcBottom,
            cols = meshCols,
            rows = meshRows,
            worldToCanvas = worldToCanvas,
        )
        canvas.drawBitmapMesh(
            bitmap,
            meshCols,
            meshRows,
            verts,
            0,
            null,
            0,
            paint,
        )
    }

    /**
     * Estimates how strongly this TPS warp bends relative to the global linear Affine matrix
     * (in Map 1 base pixels) across the control points and bounding box interior.
     */
    fun maxNonLinearDeviationPx(
        affineMatrix: Matrix,
        srcPoints: List<PointFData>,
    ): Float {
        var maxDev = 0f
        val pt = FloatArray(2)
        for (s in srcPoints) {
            pt[0] = s.x
            pt[1] = s.y
            affineMatrix.mapPoints(pt)
            val tpsPt = mapPoint(s.x, s.y)
            val d = hypot(tpsPt.x - pt[0], tpsPt.y - pt[1])
            if (d > maxDev) maxDev = d
        }
        return maxDev
    }

    companion object {
        const val MIN_POINTS = 5

        /**
         * Fits a Thin-Plate Spline warp from [srcPoints] -> [dstPoints].
         * Returns null if fewer than [MIN_POINTS] pairs exist or points are degenerate/collinear.
         */
        fun fit(
            srcPoints: List<PointFData>,
            dstPoints: List<PointFData>,
            fineTune: FineTuneAdjust = FineTuneAdjust(),
            regularization: Double = 0.0015,
        ): ThinPlateSplineWarp? {
            val n = minOf(srcPoints.size, dstPoints.size)
            if (n < MIN_POINTS) return null

            var sMx = 0.0
            var sMy = 0.0
            var dMx = 0.0
            var dMy = 0.0
            for (i in 0 until n) {
                sMx += srcPoints[i].x
                sMy += srcPoints[i].y
                dMx += dstPoints[i].x
                dMy += dstPoints[i].y
            }
            sMx /= n
            sMy /= n
            dMx /= n
            dMy /= n

            var sRadius = 0.0
            var dRadius = 0.0
            for (i in 0 until n) {
                sRadius += hypot(srcPoints[i].x - sMx, srcPoints[i].y - sMy)
                dRadius += hypot(dstPoints[i].x - dMx, dstPoints[i].y - dMy)
            }
            sRadius /= n
            dRadius /= n
            if (sRadius < 1e-3 || dRadius < 1e-3) return null

            val nx = DoubleArray(n) { (srcPoints[it].x - sMx) / sRadius }
            val ny = DoubleArray(n) { (srcPoints[it].y - sMy) / sRadius }
            val mx = DoubleArray(n) { (dstPoints[it].x - dMx) / dRadius }
            val my = DoubleArray(n) { (dstPoints[it].y - dMy) / dRadius }

            val dim = n + 3
            val mat = Array(dim) { DoubleArray(dim) }
            val rhsX = DoubleArray(dim)
            val rhsY = DoubleArray(dim)

            for (i in 0 until n) {
                for (j in 0 until n) {
                    if (i == j) {
                        mat[i][j] = regularization
                    } else {
                        val dx = nx[i] - nx[j]
                        val dy = ny[i] - ny[j]
                        val r2 = dx * dx + dy * dy
                        mat[i][j] = if (r2 > 1e-18) r2 * ln(r2) else 0.0
                    }
                }
                mat[i][n] = 1.0
                mat[i][n + 1] = nx[i]
                mat[i][n + 2] = ny[i]

                mat[n][i] = 1.0
                mat[n + 1][i] = nx[i]
                mat[n + 2][i] = ny[i]

                rhsX[i] = mx[i]
                rhsY[i] = my[i]
            }

            // Tiny diagonal regularization for numerical safety on nearly collinear configurations
            mat[n][n] = 1e-9
            mat[n + 1][n + 1] = 1e-9
            mat[n + 2][n + 2] = 1e-9

            val sol = solveLinearSystemTwoRhs(mat, rhsX, rhsY) ?: return null
            val wx = sol.first
            val wy = sol.second

            // Guard against NaN/Inf explosion
            for (v in wx) if (!v.isFinite()) return null
            for (v in wy) if (!v.isFinite()) return null

            return ThinPlateSplineWarp(
                n = n,
                srcMeanX = sMx,
                srcMeanY = sMy,
                srcScale = sRadius,
                dstMeanX = dMx,
                dstMeanY = dMy,
                dstScale = dRadius,
                normSrcX = nx,
                normSrcY = ny,
                weightsX = wx,
                weightsY = wy,
                fineTune = fineTune,
                fineTunePivotX = dMx.toFloat(),
                fineTunePivotY = dMy.toFloat(),
                sourcePointCount = n,
            )
        }

        /**
         * Solves A*x = b1 and A*y = b2 simultaneously via Gaussian elimination with partial pivoting.
         */
        private fun solveLinearSystemTwoRhs(
            aIn: Array<DoubleArray>,
            b1In: DoubleArray,
            b2In: DoubleArray,
        ): Pair<DoubleArray, DoubleArray>? {
            val dim = b1In.size
            val a = Array(dim) { i -> aIn[i].copyOf() }
            val b1 = b1In.copyOf()
            val b2 = b2In.copyOf()

            for (col in 0 until dim) {
                var pivotRow = col
                var maxAbs = abs(a[col][col])
                for (r in col + 1 until dim) {
                    val v = abs(a[r][col])
                    if (v > maxAbs) {
                        maxAbs = v
                        pivotRow = r
                    }
                }
                if (maxAbs < 1e-12) return null

                if (pivotRow != col) {
                    val tmpRow = a[col]
                    a[col] = a[pivotRow]
                    a[pivotRow] = tmpRow
                    val t1 = b1[col]; b1[col] = b1[pivotRow]; b1[pivotRow] = t1
                    val t2 = b2[col]; b2[col] = b2[pivotRow]; b2[pivotRow] = t2
                }

                val diag = a[col][col]
                for (r in col + 1 until dim) {
                    val factor = a[r][col] / diag
                    if (factor == 0.0) continue
                    for (c in col until dim) {
                        a[r][c] -= factor * a[col][c]
                    }
                    b1[r] -= factor * b1[col]
                    b2[r] -= factor * b2[col]
                }
            }

            val x = DoubleArray(dim)
            val y = DoubleArray(dim)
            for (r in dim - 1 downTo 0) {
                var sum1 = b1[r]
                var sum2 = b2[r]
                for (c in r + 1 until dim) {
                    sum1 -= a[r][c] * x[c]
                    sum2 -= a[r][c] * y[c]
                }
                val diag = a[r][r]
                if (abs(diag) < 1e-12) return null
                x[r] = sum1 / diag
                y[r] = sum2 / diag
            }
            return x to y
        }
    }
}
