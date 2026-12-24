package com.example.ui.pantograph

import android.graphics.Bitmap
import android.graphics.RectF
import com.example.model.CameraState
import com.example.model.MapLayer
import com.example.model.MapPlacementOption
import com.example.model.PointFData
import com.example.model.TransformMode
import com.example.processing.ChainAlignmentHelper

internal data class PlacementApplyResult(
    val updatedLayers: List<MapLayer>,
    val anchorSlot: Int,
    val effectiveMode: TransformMode,
)

/**
 * Computes initial scale-aware placement (5-direction + overlap) and chained camera framing
 * for multi-sheet Pantograph workflows.
 */
internal object PantographPlacementHelper {

    fun applyLayerSetupToList(
        layers: List<MapLayer>,
        slotNumber: Int,
        scale: Float?,
        anchorSlot: Int,
        placement: MapPlacementOption,
        alignMode: TransformMode,
        goToManualPins: Boolean,
        fallbackMap1: MapLayer,
    ): PlacementApplyResult? {
        val targetRaw = layers.firstOrNull { it.slotNumber == slotNumber } ?: return null
        val anchor = layers.firstOrNull { it.slotNumber == anchorSlot && it.slotNumber != slotNumber }
            ?: fallbackMap1
        val bAnchor = anchor.tintedBitmap ?: return null
        val bTarget = targetRaw.tintedBitmap ?: return null

        val rA = estimateInkBounds(bAnchor)
        val rT = estimateInkBounds(bTarget)
        val rAW = rA.width().coerceAtLeast(20f)
        val rAH = rA.height().coerceAtLeast(20f)
        val rTW = rT.width().coerceAtLeast(20f)
        val rTH = rT.height().coerceAtLeast(20f)

        val effectiveMode = if (placement == MapPlacementOption.OVERLAP) {
            if (alignMode == TransformMode.FOUR_POINT) TransformMode.FOUR_POINT else TransformMode.TWO_POINT
        } else {
            TransformMode.TWO_POINT
        }

        val anchorScale = anchor.scaleInchesPerMile
        val pdfRatio = if (
            anchor.isPdf && targetRaw.isPdf &&
            anchorScale != null && anchorScale > 0f &&
            scale != null && scale > 0f &&
            anchor.width > 0 && targetRaw.width > 0
        ) {
            val aInPerPx = (anchor.pdfPageWidthPt / 72f) / anchor.width.toFloat()
            val tInPerPx = (targetRaw.pdfPageWidthPt / 72f) / targetRaw.width.toFloat()
            ((tInPerPx / aInPerPx) * (anchorScale / scale)).coerceIn(0.25f, 4.0f)
        } else null

        val sLocal = pdfRatio ?: when (placement) {
            MapPlacementOption.LEFT, MapPlacementOption.RIGHT -> (rAH / rTH).coerceIn(0.25f, 4.0f)
            MapPlacementOption.TOP, MapPlacementOption.BOTTOM -> (rAW / rTW).coerceIn(0.25f, 4.0f)
            MapPlacementOption.OVERLAP -> minOf(rAW / rTW, rAH / rTH).coerceIn(0.25f, 4.0f)
        }

        val tx: Float
        val ty: Float
        when (placement) {
            MapPlacementOption.TOP -> {
                tx = rA.centerX() - rT.centerX() * sLocal
                ty = rA.top - rT.bottom * sLocal
            }
            MapPlacementOption.BOTTOM -> {
                tx = rA.centerX() - rT.centerX() * sLocal
                ty = rA.bottom - rT.top * sLocal
            }
            MapPlacementOption.RIGHT -> {
                tx = rA.right - rT.left * sLocal
                ty = rA.centerY() - rT.centerY() * sLocal
            }
            MapPlacementOption.LEFT -> {
                tx = rA.left - rT.right * sLocal
                ty = rA.centerY() - rT.centerY() * sLocal
            }
            MapPlacementOption.OVERLAP -> {
                tx = rA.centerX() - rT.centerX() * sLocal
                ty = rA.centerY() - rT.centerY() * sLocal
            }
        }

        val updatedLayers = if (goToManualPins) {
            layers.map { layer ->
                when {
                    slotNumber == 2 && layer.slotNumber == 1 -> layer.copy(points = emptyList())
                    layer.slotNumber == slotNumber -> layer.copy(
                        scaleInchesPerMile = scale,
                        scaleAutoDetected = false,
                        anchorSlot = anchor.slotNumber,
                        placementOption = placement,
                        alignMode = effectiveMode,
                        points = emptyList(),
                        anchorPoints = emptyList(),
                    )
                    else -> layer
                }
            }
        } else {
            val srcPts = buildPlacementControlPoints(rT, effectiveMode, placement)
            val dstPts = srcPts.map { PointFData(it.x * sLocal + tx, it.y * sLocal + ty) }
            layers.map { layer ->
                when {
                    slotNumber == 2 && layer.slotNumber == 1 -> layer.copy(points = dstPts)
                    layer.slotNumber == slotNumber -> layer.copy(
                        scaleInchesPerMile = scale,
                        scaleAutoDetected = false,
                        anchorSlot = anchor.slotNumber,
                        placementOption = placement,
                        alignMode = effectiveMode,
                        points = srcPts,
                        anchorPoints = dstPts,
                    )
                    else -> layer
                }
            }
        }

        return PlacementApplyResult(
            updatedLayers = updatedLayers,
            anchorSlot = anchor.slotNumber,
            effectiveMode = effectiveMode,
        )
    }

    fun computeChainFitCamera(
        allLayers: List<MapLayer>,
        viewW: Float,
        viewH: Float,
        map1: MapLayer,
        fallbackMode: TransformMode,
    ): CameraState {
        var minX = 0f
        var minY = 0f
        var maxX = map1.width.toFloat().coerceAtLeast(10f)
        var maxY = map1.height.toFloat().coerceAtLeast(10f)
        val pts = FloatArray(8)
        for (layer in allLayers) {
            if (!layer.isLoaded || layer.slotNumber == 1) continue
            val m = ChainAlignmentHelper.computeLayerToWorldMatrix(
                layer = layer,
                allLayers = allLayers,
                fallbackMode = fallbackMode,
            ) ?: continue
            val w = layer.width.toFloat()
            val h = layer.height.toFloat()
            pts[0] = 0f; pts[1] = 0f
            pts[2] = w; pts[3] = 0f
            pts[4] = w; pts[5] = h
            pts[6] = 0f; pts[7] = h
            m.mapPoints(pts)
            for (i in 0 until 4) {
                val px = pts[i * 2]
                val py = pts[i * 2 + 1]
                if (px < minX) minX = px
                if (px > maxX) maxX = px
                if (py < minY) minY = py
                if (py > maxY) maxY = py
            }
        }
        val uw = (maxX - minX).coerceAtLeast(10f)
        val uh = (maxY - minY).coerceAtLeast(10f)
        val scale = minOf((viewW * 0.92f) / uw, (viewH * 0.92f) / uh).coerceIn(0.03f, 6f)
        val ucX = (minX + maxX) * 0.5f
        val ucY = (minY + maxY) * 0.5f
        return CameraState(
            scale = scale,
            offsetX = (map1.width / 2f - ucX) * scale,
            offsetY = (map1.height / 2f - ucY) * scale,
        )
    }

    fun buildPlacementControlPoints(
        r: RectF,
        mode: TransformMode,
        option: MapPlacementOption,
    ): List<PointFData> {
        val w = r.width().coerceAtLeast(20f)
        val h = r.height().coerceAtLeast(20f)
        return when (mode) {
            TransformMode.FOUR_POINT -> listOf(
                PointFData(r.left + w * 0.15f, r.top + h * 0.15f),
                PointFData(r.left + w * 0.85f, r.top + h * 0.15f),
                PointFData(r.left + w * 0.85f, r.top + h * 0.85f),
                PointFData(r.left + w * 0.15f, r.top + h * 0.85f),
            )
            else -> when (option) {
                MapPlacementOption.RIGHT -> listOf(
                    PointFData(r.left + w * 0.08f, r.top + h * 0.20f),
                    PointFData(r.left + w * 0.08f, r.top + h * 0.80f),
                )
                MapPlacementOption.LEFT -> listOf(
                    PointFData(r.left + w * 0.92f, r.top + h * 0.20f),
                    PointFData(r.left + w * 0.92f, r.top + h * 0.80f),
                )
                MapPlacementOption.TOP -> listOf(
                    PointFData(r.left + w * 0.20f, r.top + h * 0.92f),
                    PointFData(r.left + w * 0.80f, r.top + h * 0.92f),
                )
                MapPlacementOption.BOTTOM -> listOf(
                    PointFData(r.left + w * 0.20f, r.top + h * 0.08f),
                    PointFData(r.left + w * 0.80f, r.top + h * 0.08f),
                )
                MapPlacementOption.OVERLAP -> listOf(
                    PointFData(r.left + w * 0.20f, r.top + h * 0.22f),
                    PointFData(r.left + w * 0.80f, r.top + h * 0.78f),
                )
            }
        }
    }

    fun estimateInkBounds(bitmap: Bitmap): RectF {
        if (bitmap.isRecycled) return RectF(0f, 0f, 100f, 100f)
        val w = bitmap.width
        val h = bitmap.height
        val step = maxOf(1, maxOf(w, h) / 160)
        val rowBuf = IntArray(w)
        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0
        var found = false
        var y = 0
        while (y < h) {
            bitmap.getPixels(rowBuf, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val a = (rowBuf[x] ushr 24) and 0xFF
                if (a > 45) {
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
        return if (!found || maxX <= minX + 10 || maxY <= minY + 10) {
            RectF(0f, 0f, w.toFloat(), h.toFloat())
        } else {
            RectF(minX.toFloat(), minY.toFloat(), maxX.toFloat(), maxY.toFloat())
        }
    }

    /**
     * Clears manual/auto points for [slotNumber]. For slot 2 it also clears map 1's pair points;
     * for chained layers (3+) it clears both `points` and `anchorPoints`.
     */
    fun resetPointsForSlot(layers: List<MapLayer>, slotNumber: Int): List<MapLayer> =
        layers.map { layer ->
            when {
                slotNumber == 1 && layer.slotNumber == 1 -> layer.copy(points = emptyList())
                slotNumber == 1 && layer.slotNumber == 2 -> layer.copy(anchorPoints = emptyList())
                slotNumber == 2 && layer.slotNumber == 1 -> layer.copy(points = emptyList())
                slotNumber == 2 && layer.slotNumber == 2 -> layer.copy(points = emptyList(), anchorPoints = emptyList())
                layer.slotNumber == slotNumber -> layer.copy(points = emptyList(), anchorPoints = emptyList())
                else -> layer
            }
        }

    /**
     * Removes or resets a loaded layer cleanly while keeping slot 1 and slot 2 present as base slots.
     * Any chained layer anchored to the removed slot is re-anchored safely to slot 1 with cleared pairs.
     */
    fun removeLayerSafely(layers: List<MapLayer>, slotNumber: Int): List<MapLayer> {
        val next = if (slotNumber <= 2) {
            layers.map { layer ->
                if (layer.slotNumber == slotNumber) {
                    MapLayer(
                        id = layer.id,
                        slotNumber = layer.slotNumber,
                        fileName = "",
                        colorOption = layer.colorOption,
                    )
                } else {
                    layer
                }
            }
        } else {
            layers.filterNot { it.slotNumber == slotNumber }
        }
        return next.map { layer ->
            when {
                slotNumber == 1 && layer.slotNumber == 2 -> layer.copy(points = emptyList(), anchorPoints = emptyList())
                layer.slotNumber >= 3 && layer.anchorSlot == slotNumber ->
                    layer.copy(anchorSlot = 1, points = emptyList(), anchorPoints = emptyList())
                else -> layer
            }
        }
    }
}
