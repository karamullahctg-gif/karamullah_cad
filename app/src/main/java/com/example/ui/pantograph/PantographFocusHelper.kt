package com.example.ui.pantograph

import com.example.model.AlignRelationHint
import com.example.model.CameraState
import com.example.model.CropRegionData
import com.example.model.FineTuneAdjust
import com.example.model.MapColorOption
import com.example.model.TransformMode
import com.example.processing.PantographTransform
import kotlin.math.cos
import kotlin.math.sin

internal object PantographFocusHelper {

    fun defaultColorForSlot(slot: Int): MapColorOption = when ((slot - 1) % MapColorOption.entries.size) {
        0 -> MapColorOption.RED
        1 -> MapColorOption.BLUE
        2 -> MapColorOption.GREEN
        3 -> MapColorOption.PURPLE
        else -> MapColorOption.ORANGE
    }

    fun computeFitCamera(imgW: Int, imgH: Int, viewW: Float, viewH: Float): CameraState {
        if (imgW <= 0 || imgH <= 0 || viewW <= 1f || viewH <= 1f) return CameraState()
        val fitScale = minOf(viewW / imgW, viewH / imgH) * 0.96f
        return CameraState(scale = fitScale, offsetX = 0f, offsetY = 0f)
    }

    fun computeCameraToTargetImagePoint(
        targetX: Float,
        targetY: Float,
        scale: Float,
        imgW: Int,
        imgH: Int,
    ): CameraState {
        val offsetX = (imgW / 2f - targetX) * scale
        val offsetY = (imgH / 2f - targetY) * scale
        return CameraState(scale = scale, offsetX = offsetX, offsetY = offsetY)
    }

    fun computeSmartFocusCameraForMap2(
        state: PantographUiState,
        nextPointIndex: Int,
    ): CameraState? {
        val m1 = state.map1
        val m2 = state.map2
        val vw = state.viewportWidth
        val vh = state.viewportHeight
        if (!m1.isLoaded || !m2.isLoaded || vw <= 1f || vh <= 1f) return null
        val m1W = m1.width.toFloat()
        val m1H = m1.height.toFloat()
        val m2W = m2.width.toFloat()
        val m2H = m2.height.toFloat()
        if (m1W <= 0f || m1H <= 0f || m2W <= 0f || m2H <= 0f) return null
        if (nextPointIndex < 0 || nextPointIndex >= m1.points.size) return null

        val fit1 = minOf(vw / m1W, vh / m1H)
        val fit2 = minOf(vw / m2W, vh / m2H)
        val recordedZoom = state.map1PinZooms.getOrNull(nextPointIndex)
        val desiredScale = if (recordedZoom != null && fit1 > 0.0001f) {
            fit2 * (recordedZoom / fit1).coerceIn(2.0f, 18.0f)
        } else {
            fit2 * 4.2f
        }
        val minScale = (fit2 * 0.45f).coerceAtLeast(0.08f)
        val maxScale = (fit2 * 60f).coerceAtLeast(24f)
        val targetScale = desiredScale.coerceIn(minScale, maxScale)

        val targetXY: Pair<Float, Float> = if (nextPointIndex == 0) {
            val p1 = m1.points[0]
            val u = (p1.x / m1W).coerceIn(0f, 1f)
            val v = (p1.y / m1H).coerceIn(0f, 1f)
            if (state.alignHint == AlignRelationHint.OVERLAP) {
                (u * m2W) to (v * m2H)
            } else {
                // Mirror across the nearest sheet boundary for adjacent mouza sheets
                val minHoriz = minOf(u, 1f - u)
                val minVert = minOf(v, 1f - v)
                if (minHoriz <= minVert) {
                    ((1f - u) * m2W) to (v * m2H)
                } else {
                    (u * m2W) to ((1f - v) * m2H)
                }
            }
        } else {
            val predictedBySimilarity = if (nextPointIndex >= 2 && m1.points.size >= 2 && m2.points.size >= 2) {
                val matrix = PantographTransform.buildAlignmentMatrix(
                    srcPoints = m1.points.take(2),
                    dstPoints = m2.points.take(2),
                    mode = TransformMode.TWO_POINT,
                )
                if (matrix != null) {
                    val srcPt = m1.points[nextPointIndex]
                    val pts = floatArrayOf(srcPt.x, srcPt.y)
                    matrix.mapPoints(pts)
                    pts[0] to pts[1]
                } else null
            } else null

            predictedBySimilarity ?: run {
                val m1p0 = m1.points[0]
                val m1pN = m1.points[nextPointIndex]
                val m2p0 = m2.points.firstOrNull() ?: return null
                val avgRatio = ((m2W / m1W) + (m2H / m1H)) * 0.5f
                val physicalScaleFactor = if (
                    m1.scaleInchesPerMile != null && m1.scaleInchesPerMile > 0f &&
                    m2.scaleInchesPerMile != null && m2.scaleInchesPerMile > 0f
                ) {
                    (m2.scaleInchesPerMile / m1.scaleInchesPerMile).coerceIn(0.25f, 4.0f)
                } else 1f
                val tx = m2p0.x + (m1pN.x - m1p0.x) * avgRatio * physicalScaleFactor
                val ty = m2p0.y + (m1pN.y - m1p0.y) * avgRatio * physicalScaleFactor
                tx to ty
            }
        }

        val clampedX = targetXY.first.coerceIn(0f, m2W)
        val clampedY = targetXY.second.coerceIn(0f, m2H)
        return computeCameraToTargetImagePoint(clampedX, clampedY, targetScale, m2.width, m2.height)
    }

    fun computeCenteredCropRegion(st: PantographUiState): CropRegionData? {
        val m1 = st.map1
        if (!m1.isLoaded || m1.width <= 0 || m1.height <= 0 || st.viewportWidth <= 1f || st.viewportHeight <= 1f) {
            return null
        }
        val cam = st.pantographCamera
        val halfBoxScreenW = st.viewportWidth * 0.34f
        val halfBoxScreenH = st.viewportHeight * 0.23f
        val cx = st.viewportWidth / 2f
        val cy = st.viewportHeight / 2f
        val baseW = m1.width.toFloat()
        val baseH = m1.height.toFloat()
        val s = cam.scale.coerceAtLeast(0.01f)
        val rawLeft = ((cx - halfBoxScreenW) - cx - cam.offsetX) / s + baseW / 2f
        val rawRight = ((cx + halfBoxScreenW) - cx - cam.offsetX) / s + baseW / 2f
        val rawTop = ((cy - halfBoxScreenH) - cy - cam.offsetY) / s + baseH / 2f
        val rawBottom = ((cy + halfBoxScreenH) - cy - cam.offsetY) / s + baseH / 2f
        val left = rawLeft.coerceIn(0f, baseW - 20f)
        val right = rawRight.coerceIn(left + 20f, baseW)
        val top = rawTop.coerceIn(0f, baseH - 20f)
        val bottom = rawBottom.coerceIn(top + 20f, baseH)
        return CropRegionData(left, top, right, bottom)
    }

    fun computeNudgedFineTune(
        st: PantographUiState,
        dx: Float,
        dy: Float,
        dScaleX: Float,
        dScaleY: Float,
        dRot: Float,
    ): FineTuneAdjust {
        val f = st.fineTune
        var newShiftX = f.shiftX + dx
        var newShiftY = f.shiftY + dy
        val newScaleX = (f.scaleXMul + dScaleX).coerceIn(0.85f, 1.15f)
        val newScaleY = (f.scaleYMul + dScaleY).coerceIn(0.85f, 1.15f)
        val newRot = (f.rotationDeg + dRot).coerceIn(-15f, 15f)

        val actualDRot = newRot - f.rotationDeg
        val fx = if (f.scaleXMul > 0.001f) newScaleX / f.scaleXMul else 1f
        val fy = if (f.scaleYMul > 0.001f) newScaleY / f.scaleYMul else 1f
        val needsPivot = (actualDRot != 0f || fx != 1f || fy != 1f)

        val m1 = st.map1
        val needed = if (st.mode == TransformMode.MULTI_POINT) {
            minOf(m1.points.size, st.map2.points.size)
        } else {
            st.mode.pointCount
        }
        if (needsPivot && m1.isLoaded && needed >= st.mode.pointCount && m1.points.size >= needed) {
            var cx = 0f
            var cy = 0f
            for (i in 0 until needed) {
                cx += m1.points[i].x
                cy += m1.points[i].y
            }
            cx /= needed
            cy /= needed

            val cam = st.pantographCamera
            val pivot = PantographTransform.screenCenterToImagePoint(
                imgW = m1.width,
                imgH = m1.height,
                scale = cam.scale,
                offsetX = cam.offsetX,
                offsetY = cam.offsetY,
            )

            var mcx = cx + newShiftX
            var mcy = cy + newShiftY
            if (actualDRot != 0f) {
                val rad = Math.toRadians(actualDRot.toDouble())
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                val rx = mcx - pivot.x
                val ry = mcy - pivot.y
                mcx = pivot.x + (rx * cosA - ry * sinA)
                mcy = pivot.y + (rx * sinA + ry * cosA)
            }
            if (fx != 1f || fy != 1f) {
                mcx = pivot.x + (mcx - pivot.x) * fx
                mcy = pivot.y + (mcy - pivot.y) * fy
            }
            newShiftX = mcx - cx
            newShiftY = mcy - cy
        }

        return FineTuneAdjust(
            shiftX = newShiftX,
            shiftY = newShiftY,
            scaleXMul = newScaleX,
            scaleYMul = newScaleY,
            rotationDeg = newRot,
        )
    }
}
