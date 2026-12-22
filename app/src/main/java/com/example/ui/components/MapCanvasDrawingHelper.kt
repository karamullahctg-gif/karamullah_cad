package com.example.ui.components

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.model.AppStep
import com.example.model.CameraState
import com.example.model.CropRegionData
import com.example.model.FineTuneAdjust
import com.example.model.HighResTile
import com.example.model.MapLayer
import com.example.model.PointFData
import com.example.model.TransformMode
import com.example.model.toBengaliDigits
import com.example.processing.MeasureMode
import com.example.processing.MeasurementResult
import com.example.processing.PantographTransform
import com.example.processing.SubPixelCornerSnapper
import com.example.processing.SurveyMeasurementCalculator
import com.example.processing.ThinPlateSplineWarp
import com.example.ui.theme.CrosshairCoreRed
import com.example.ui.theme.CrosshairGold
import com.example.ui.theme.CrosshairOutline
import com.example.ui.theme.PureWhite
import kotlin.math.hypot

internal fun drawPantographLayers(
    nc: Canvas,
    paints: MapCanvasPaints,
    mode: TransformMode,
    map1: MapLayer,
    map2: MapLayer,
    extraLayers: List<MapLayer>,
    activeCam: CameraState,
    highResTile: HighResTile?,
    secondaryHighResTile: HighResTile?,
    fineTune: FineTuneAdjust,
    rubberSheetEnabled: Boolean,
    ransacProtectionEnabled: Boolean,
    outlierIndices: Set<Int>,
    map2TpsWarp: ThinPlateSplineWarp?,
    cx: Float,
    cy: Float,
    pinRadiusPx: Float,
) {
    // Draw Map 1 as base reference layer (upgraded to razor-sharp High-DPI tile when zoomed)
    val b1 = map1.tintedBitmap
    if (b1 != null && map1.isVisible) {
        paints.overlayPaint.alpha = (map1.opacity * 255f).toInt().coerceIn(0, 255)
        val t1 = highResTile?.takeIf {
            it.slotNumber == map1.slotNumber && it.colorOption == map1.colorOption
        }
        if (t1 != null) {
            // Clear only Map 1 rect on white canvas before crisp tile so no blurry halo remains
            val sLeft = (t1.baseLeft - b1.width / 2f) * activeCam.scale + cx + activeCam.offsetX
            val sTop = (t1.baseTop - b1.height / 2f) * activeCam.scale + cy + activeCam.offsetY
            val sRight = (t1.baseRight - b1.width / 2f) * activeCam.scale + cx + activeCam.offsetX
            val sBottom = (t1.baseBottom - b1.height / 2f) * activeCam.scale + cy + activeCam.offsetY
            paints.drawMatrix.reset()
            paints.drawMatrix.postTranslate(-b1.width / 2f, -b1.height / 2f)
            paints.drawMatrix.postScale(activeCam.scale, activeCam.scale)
            paints.drawMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
            nc.drawBitmap(b1, paints.drawMatrix, paints.bitmapPaint.apply { alpha = paints.overlayPaint.alpha })
            nc.drawRect(sLeft, sTop, sRight, sBottom, paints.whiteMaskPaint)

            paints.tileSrcRect.set(0f, 0f, t1.bitmap.width.toFloat(), t1.bitmap.height.toFloat())
            paints.tileDstRect.set(sLeft, sTop, sRight, sBottom)
            paints.drawMatrix.reset()
            paints.drawMatrix.setRectToRect(paints.tileSrcRect, paints.tileDstRect, Matrix.ScaleToFit.FILL)
            nc.drawBitmap(t1.bitmap, paints.drawMatrix, paints.bitmapPaint.apply { alpha = paints.overlayPaint.alpha })
        } else {
            paints.drawMatrix.reset()
            paints.drawMatrix.postTranslate(-b1.width / 2f, -b1.height / 2f)
            paints.drawMatrix.postScale(activeCam.scale, activeCam.scale)
            paints.drawMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
            nc.drawBitmap(b1, paints.drawMatrix, paints.overlayPaint)
        }
    }

    // Build camera matrix for Map 1 coordinate space (reused per frame)
    paints.worldToScreenMatrix.reset()
    if (b1 != null) {
        paints.worldToScreenMatrix.postTranslate(-b1.width / 2f, -b1.height / 2f)
    }
    paints.worldToScreenMatrix.postScale(activeCam.scale, activeCam.scale)
    paints.worldToScreenMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
    val worldToScreen = paints.worldToScreenMatrix

    // Draw Map 2 warped onto Map 1 (TPS rubber-sheet mesh or matrix, with crisp High-DPI tile)
    val b2 = map2.tintedBitmap
    if (b2 != null && map2.isVisible) {
        paints.overlayPaint.alpha = (map2.opacity * 255f).toInt().coerceIn(0, 255)
        val t2 = secondaryHighResTile?.takeIf {
            it.slotNumber == map2.slotNumber && it.colorOption == map2.colorOption
        }
        if (map2TpsWarp != null) {
            if (t2 != null) {
                map2TpsWarp.drawWarpedBitmap(
                    canvas = nc,
                    bitmap = t2.bitmap,
                    srcLeft = t2.baseLeft,
                    srcTop = t2.baseTop,
                    srcRight = t2.baseRight,
                    srcBottom = t2.baseBottom,
                    worldToCanvas = worldToScreen,
                    paint = paints.overlayPaint,
                    meshCols = 16,
                    meshRows = 16,
                )
            } else {
                map2TpsWarp.drawWarpedBitmap(
                    canvas = nc,
                    bitmap = b2,
                    srcLeft = 0f,
                    srcTop = 0f,
                    srcRight = b2.width.toFloat(),
                    srcBottom = b2.height.toFloat(),
                    worldToCanvas = worldToScreen,
                    paint = paints.overlayPaint,
                    meshCols = 22,
                    meshRows = 22,
                )
            }
        } else {
            val align = PantographTransform.buildAlignmentMatrix(
                srcPoints = map2.points,
                dstPoints = map1.points,
                mode = mode,
                fineTune = fineTune,
                ransacProtectionEnabled = ransacProtectionEnabled,
                refWidthPx = map1.width,
                refHeightPx = map1.height,
            )
            paints.m2ToScreenMatrix.reset()
            val m2ToScreen = paints.m2ToScreenMatrix
            if (align != null) {
                m2ToScreen.set(align)
                m2ToScreen.postConcat(worldToScreen)
            } else {
                m2ToScreen.postTranslate(-b2.width / 2f, -b2.height / 2f)
                m2ToScreen.postScale(activeCam.scale, activeCam.scale)
                m2ToScreen.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
            }

            if (t2 != null) {
                paints.tileSrcRect.set(0f, 0f, t2.bitmap.width.toFloat(), t2.bitmap.height.toFloat())
                paints.tileDstRect.set(t2.baseLeft, t2.baseTop, t2.baseRight, t2.baseBottom)
                paints.drawMatrix.reset()
                paints.drawMatrix.setRectToRect(paints.tileSrcRect, paints.tileDstRect, Matrix.ScaleToFit.FILL)
                paints.drawMatrix.postConcat(m2ToScreen)
                nc.drawBitmap(t2.bitmap, paints.drawMatrix, paints.overlayPaint)
            } else {
                nc.drawBitmap(b2, m2ToScreen, paints.overlayPaint)
            }
        }
    }

    // Draw any extra layers (+ আরও নকশা)
    for (extra in extraLayers) {
        val be = extra.tintedBitmap ?: continue
        if (!extra.isVisible) continue
        paints.overlayPaint.alpha = (extra.opacity * 255f).toInt().coerceIn(0, 255)
        val extraFiltered = PantographTransform.filterInlierPairs(
            srcPoints = extra.points,
            dstPoints = map1.points,
            mode = mode,
            refWidthPx = map1.width,
            refHeightPx = map1.height,
            ransacProtectionEnabled = ransacProtectionEnabled,
        )
        val extraTps = if (
            rubberSheetEnabled &&
            mode == TransformMode.MULTI_POINT &&
            extraFiltered.src.size >= ThinPlateSplineWarp.MIN_POINTS
        ) {
            ThinPlateSplineWarp.fit(extraFiltered.src, extraFiltered.dst)
        } else null
        if (extraTps != null) {
            extraTps.drawWarpedBitmap(
                canvas = nc,
                bitmap = be,
                srcLeft = 0f,
                srcTop = 0f,
                srcRight = be.width.toFloat(),
                srcBottom = be.height.toFloat(),
                worldToCanvas = worldToScreen,
                paint = paints.overlayPaint,
                meshCols = 18,
                meshRows = 18,
            )
        } else {
            val extraAlign = PantographTransform.buildAlignmentMatrix(
                srcPoints = extra.points,
                dstPoints = map1.points,
                mode = mode,
                ransacProtectionEnabled = ransacProtectionEnabled,
                refWidthPx = map1.width,
                refHeightPx = map1.height,
            )
            paints.drawMatrix.reset()
            if (extraAlign != null) {
                paints.drawMatrix.set(extraAlign)
                paints.drawMatrix.postConcat(worldToScreen)
            } else {
                paints.drawMatrix.postTranslate(-be.width / 2f, -be.height / 2f)
                paints.drawMatrix.postScale(activeCam.scale, activeCam.scale)
                paints.drawMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
            }
            nc.drawBitmap(be, paints.drawMatrix, paints.overlayPaint)
        }
    }

    // Draw aligned reference markers in Pantograph mode (flagged outliers appear crimson)
    if (b1 != null) {
        drawPinBadges(
            nativeCanvas = nc,
            points = map1.points,
            imgW = b1.width,
            imgH = b1.height,
            camera = activeCam,
            viewCx = cx,
            viewCy = cy,
            colorArgb = 0xFF0A2447.toInt(),
            fillPaint = paints.badgeFillPaint,
            strokePaint = paints.badgeStrokePaint,
            textPaint = paints.badgeTextPaint,
            radiusPx = pinRadiusPx,
            outlierIndices = outlierIndices,
        )
    }
}

internal fun drawSingleMapLayer(
    nc: Canvas,
    paints: MapCanvasPaints,
    active: MapLayer,
    activeCam: CameraState,
    highResTile: HighResTile?,
    cx: Float,
    cy: Float,
    pinRadiusPx: Float,
) {
    val bmp = active.tintedBitmap ?: return
    paints.drawMatrix.reset()
    paints.drawMatrix.postTranslate(-bmp.width / 2f, -bmp.height / 2f)
    paints.drawMatrix.postScale(activeCam.scale, activeCam.scale)
    paints.drawMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
    paints.bitmapPaint.alpha = (active.opacity * 255f).toInt().coerceIn(0, 255)
    nc.drawBitmap(bmp, paints.drawMatrix, paints.bitmapPaint)

    // Overlay razor-sharp 300-400 DPI sub-region PDF tile seamlessly when zoomed in
    val tile = highResTile
    if (
        tile != null &&
        tile.slotNumber == active.slotNumber &&
        tile.colorOption == active.colorOption
    ) {
        val screenLeft = (tile.baseLeft - bmp.width / 2f) * activeCam.scale + cx + activeCam.offsetX
        val screenTop = (tile.baseTop - bmp.height / 2f) * activeCam.scale + cy + activeCam.offsetY
        val screenRight = (tile.baseRight - bmp.width / 2f) * activeCam.scale + cx + activeCam.offsetX
        val screenBottom = (tile.baseBottom - bmp.height / 2f) * activeCam.scale + cy + activeCam.offsetY
        nc.drawRect(screenLeft, screenTop, screenRight, screenBottom, paints.whiteMaskPaint)

        paints.tileSrcRect.set(0f, 0f, tile.bitmap.width.toFloat(), tile.bitmap.height.toFloat())
        paints.tileDstRect.set(screenLeft, screenTop, screenRight, screenBottom)
        paints.drawMatrix.reset()
        paints.drawMatrix.setRectToRect(paints.tileSrcRect, paints.tileDstRect, Matrix.ScaleToFit.FILL)
        nc.drawBitmap(tile.bitmap, paints.drawMatrix, paints.bitmapPaint)
    }

    drawPinBadges(
        nativeCanvas = nc,
        points = active.points,
        imgW = bmp.width,
        imgH = bmp.height,
        camera = activeCam,
        viewCx = cx,
        viewCy = cy,
        colorArgb = active.colorOption.argb,
        fillPaint = paints.badgeFillPaint,
        strokePaint = paints.badgeStrokePaint,
        textPaint = paints.badgeTextPaint,
        radiusPx = pinRadiusPx,
    )
}

internal fun DrawScope.drawCrosshairReticle(
    viewW: Float,
    viewH: Float,
    cx: Float,
    cy: Float,
    step: AppStep,
    showCrosshair: Boolean,
    cornerSnapEnabled: Boolean,
    activeCam: CameraState,
    activePinLayer: MapLayer,
    activeSlotForPin: Int,
    pinPopPoint: PointFData?,
    pinPopSlot: Int,
    pinPopProgress: Float,
    liveSnapPreview: SubPixelCornerSnapper.SnapResult?,
) {
    val hairlinePx = 2.6.dp.toPx()
    val haloPx = 4.4.dp.toPx()
    // Pin-pop expanding ripple burst when a point is just dropped
    if (
        pinPopPoint != null &&
        pinPopSlot == activeSlotForPin &&
        pinPopProgress < 0.999f &&
        activePinLayer.width > 0 &&
        activePinLayer.height > 0
    ) {
        val px = (pinPopPoint.x - activePinLayer.width / 2f) * activeCam.scale + cx + activeCam.offsetX
        val py = (pinPopPoint.y - activePinLayer.height / 2f) * activeCam.scale + cy + activeCam.offsetY
        val rippleR = (12.dp.toPx() + 26.dp.toPx() * pinPopProgress)
        val rippleAlpha = (1f - pinPopProgress) * 0.85f
        drawCircle(
            color = activePinLayer.colorOption.composeColor.copy(alpha = rippleAlpha),
            radius = rippleR,
            center = Offset(px, py),
            style = Stroke(width = (3.4.dp.toPx() * (1f - pinPopProgress * 0.6f)).coerceAtLeast(1f)),
        )
    }

    // Determine live magnetic snap lock target (only shown when crosshair is active on Map 1 / Map 2)
    val snapTarget = if (cornerSnapEnabled && showCrosshair && step != AppStep.PANTOGRAPH && activePinLayer.width > 0) {
        liveSnapPreview?.takeIf { it.snapped }?.let { res ->
            val sx = (res.point.x - activePinLayer.width / 2f) * activeCam.scale + cx + activeCam.offsetX
            val sy = (res.point.y - activePinLayer.height / 2f) * activeCam.scale + cy + activeCam.offsetY
            val dist = hypot(sx - cx, sy - cy)
            if (dist <= 44.dp.toPx()) Offset(sx, sy) else null
        }
    } else null
    val snapLocked = snapTarget != null
    val ringAccentColor = if (snapLocked) Color(0xFF00C27E) else CrosshairGold

    drawLine(
        color = CrosshairOutline.copy(alpha = 0.42f),
        start = Offset(cx, 0f),
        end = Offset(cx, viewH),
        strokeWidth = haloPx,
    )
    drawLine(
        color = CrosshairOutline.copy(alpha = 0.42f),
        start = Offset(0f, cy),
        end = Offset(viewW, cy),
        strokeWidth = haloPx,
    )
    drawLine(
        color = CrosshairGold,
        start = Offset(cx, 0f),
        end = Offset(cx, viewH),
        strokeWidth = hairlinePx,
    )
    drawLine(
        color = CrosshairGold,
        start = Offset(0f, cy),
        end = Offset(viewW, cy),
        strokeWidth = hairlinePx,
    )

    val ringRadius = 18.dp.toPx()
    drawCircle(
        color = CrosshairOutline.copy(alpha = 0.45f),
        radius = ringRadius,
        center = Offset(cx, cy),
        style = Stroke(width = 5.0.dp.toPx()),
    )
    drawCircle(
        color = ringAccentColor,
        radius = ringRadius,
        center = Offset(cx, cy),
        style = Stroke(width = 3.2.dp.toPx()),
    )
    drawCircle(
        color = if (snapLocked) Color(0xFF00C27E) else CrosshairCoreRed,
        radius = 3.6.dp.toPx(),
        center = Offset(cx, cy),
    )

    if (snapTarget != null) {
        if (hypot(snapTarget.x - cx, snapTarget.y - cy) > 2.dp.toPx()) {
            drawLine(
                color = Color(0xAAFFFFFF),
                start = Offset(cx, cy),
                end = snapTarget,
                strokeWidth = 3.2.dp.toPx(),
            )
            drawLine(
                color = Color(0xFF00C27E),
                start = Offset(cx, cy),
                end = snapTarget,
                strokeWidth = 1.8.dp.toPx(),
            )
        }
        drawCircle(
            color = Color.White,
            radius = 9.5.dp.toPx(),
            center = snapTarget,
            style = Stroke(width = 3.8.dp.toPx()),
        )
        drawCircle(
            color = Color(0xFF00C27E),
            radius = 9.5.dp.toPx(),
            center = snapTarget,
            style = Stroke(width = 2.0.dp.toPx()),
        )
        drawCircle(
            color = Color(0xFF00C27E),
            radius = 3.5.dp.toPx(),
            center = snapTarget,
        )
    }
}

internal fun DrawScope.drawCropSelectionOverlay(
    viewW: Float,
    viewH: Float,
    cx: Float,
    cy: Float,
    activeCam: CameraState,
    activeCrop: CropRegionData,
    cropHideOutside: Boolean,
    baseW: Float,
    baseH: Float,
) {
    val cL = ((activeCrop.left - baseW / 2f) * activeCam.scale + cx + activeCam.offsetX).coerceIn(0f, viewW)
    val cT = ((activeCrop.top - baseH / 2f) * activeCam.scale + cy + activeCam.offsetY).coerceIn(0f, viewH)
    val cR = ((activeCrop.right - baseW / 2f) * activeCam.scale + cx + activeCam.offsetX).coerceIn(0f, viewW)
    val cB = ((activeCrop.bottom - baseH / 2f) * activeCam.scale + cy + activeCam.offsetY).coerceIn(0f, viewH)
    val maskColor = if (cropHideOutside) PureWhite else Color(0x52FFB300)

    if (cT > 0f) drawRect(maskColor, Offset(0f, 0f), Size(viewW, cT))
    if (cB < viewH) drawRect(maskColor, Offset(0f, cB), Size(viewW, viewH - cB))
    val midH = (cB - cT).coerceAtLeast(0f)
    if (midH > 0f && cL > 0f) drawRect(maskColor, Offset(0f, cT), Size(cL, midH))
    if (midH > 0f && cR < viewW) drawRect(maskColor, Offset(cR, cT), Size(viewW - cR, midH))

    val rawL = (activeCrop.left - baseW / 2f) * activeCam.scale + cx + activeCam.offsetX
    val rawT = (activeCrop.top - baseH / 2f) * activeCam.scale + cy + activeCam.offsetY
    val rawR = (activeCrop.right - baseW / 2f) * activeCam.scale + cx + activeCam.offsetX
    val rawB = (activeCrop.bottom - baseH / 2f) * activeCam.scale + cy + activeCam.offsetY
    val boxSize = Size((rawR - rawL).coerceAtLeast(0f), (rawB - rawT).coerceAtLeast(0f))
    drawRect(
        color = Color(0xAA0A2447),
        topLeft = Offset(rawL, rawT),
        size = boxSize,
        style = Stroke(width = 4.6.dp.toPx()),
    )
    drawRect(
        color = Color(0xFFF5A623),
        topLeft = Offset(rawL, rawT),
        size = boxSize,
        style = Stroke(width = 2.6.dp.toPx()),
    )

    val handleR = 10.dp.toPx()
    val corners = listOf(
        Offset(rawL, rawT),
        Offset(rawR, rawT),
        Offset(rawR, rawB),
        Offset(rawL, rawB),
    )
    for (pt in corners) {
        drawCircle(color = Color(0x440A2447), radius = handleR + 2.dp.toPx(), center = pt)
        drawCircle(color = Color(0xFFF5A623), radius = handleR, center = pt)
        drawCircle(color = PureWhite, radius = handleR, center = pt, style = Stroke(width = 2.4.dp.toPx()))
    }
}

internal fun drawPinBadges(
    nativeCanvas: Canvas,
    points: List<PointFData>,
    imgW: Int,
    imgH: Int,
    camera: CameraState,
    viewCx: Float,
    viewCy: Float,
    colorArgb: Int,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint,
    radiusPx: Float,
    outlierIndices: Set<Int> = emptySet(),
) {
    val textBaselineOffset = (textPaint.descent() + textPaint.ascent()) / 2f
    for ((idx, pt) in points.withIndex()) {
        val sx = (pt.x - imgW / 2f) * camera.scale + viewCx + camera.offsetX
        val sy = (pt.y - imgH / 2f) * camera.scale + viewCy + camera.offsetY
        val isOutlier = idx in outlierIndices
        if (isOutlier) {
            fillPaint.color = 0x44DC2626
            nativeCanvas.drawCircle(sx, sy, radiusPx * 1.55f, fillPaint)
            fillPaint.color = 0xFFDC2626.toInt()
        } else {
            fillPaint.color = colorArgb
        }
        nativeCanvas.drawCircle(sx, sy, radiusPx, fillPaint)
        nativeCanvas.drawCircle(sx, sy, radiusPx, strokePaint)
        nativeCanvas.drawText(
            toBengaliDigits(idx + 1),
            sx,
            sy - textBaselineOffset,
            textPaint,
        )
    }
}

internal fun drawMeasurementOverlay(
    nc: Canvas,
    result: MeasurementResult,
    imgW: Int,
    imgH: Int,
    camera: CameraState,
    viewCx: Float,
    viewCy: Float,
    path: Path,
    fillPaint: Paint,
    haloPaint: Paint,
    strokePaint: Paint,
    dashPaint: Paint,
    badgeFillPaint: Paint,
    badgeStrokePaint: Paint,
    badgeTextPaint: Paint,
    labelBgPaint: Paint,
    labelTextPaint: Paint,
    vertexRadiusPx: Float,
    pillPadH: Float,
    pillPadV: Float,
    pillCorner: Float,
) {
    fun toSx(x: Float) = (x - imgW / 2f) * camera.scale + viewCx + camera.offsetX
    fun toSy(y: Float) = (y - imgH / 2f) * camera.scale + viewCy + camera.offsetY

    val verts = result.vertices
    if (verts.isEmpty()) return

    path.reset()
    path.moveTo(toSx(verts[0].x), toSy(verts[0].y))
    for (i in 1 until verts.size) {
        path.lineTo(toSx(verts[i].x), toSy(verts[i].y))
    }
    if (result.mode == MeasureMode.AREA && verts.size >= 3) {
        path.close()
        nc.drawPath(path, fillPaint)
    }
    if (verts.size >= 2) {
        nc.drawPath(path, haloPaint)
        nc.drawPath(path, strokePaint)
    }

    // Dashed preview line from last placed vertex to current crosshair center
    val lastSx = toSx(verts.last().x)
    val lastSy = toSy(verts.last().y)
    nc.drawLine(lastSx, lastSy, viewCx, viewCy, dashPaint)

    // Edge midpoint length badges
    val textBaseOffset = (labelTextPaint.descent() + labelTextPaint.ascent()) / 2f
    val pillRect = RectF()
    labelBgPaint.color = 0xE60A2447.toInt()
    for (seg in result.segments) {
        val x1 = toSx(seg.from.x)
        val y1 = toSy(seg.from.y)
        val x2 = toSx(seg.to.x)
        val y2 = toSy(seg.to.y)
        if (hypot(x2 - x1, y2 - y1) < 34f) continue
        val mx = (x1 + x2) * 0.5f
        val my = (y1 + y2) * 0.5f
        val label = SurveyMeasurementCalculator.formatEdgeLabel(seg.lengthPx, result.feetPerBasePx)
        val tw = labelTextPaint.measureText(label)
        val th = labelTextPaint.descent() - labelTextPaint.ascent()
        pillRect.set(
            mx - tw / 2f - pillPadH,
            my - th / 2f - pillPadV,
            mx + tw / 2f + pillPadH,
            my + th / 2f + pillPadV,
        )
        nc.drawRoundRect(pillRect, pillCorner, pillCorner, labelBgPaint)
        nc.drawText(label, mx, my - textBaseOffset, labelTextPaint)
    }

    // Area centroid badge
    if (result.mode == MeasureMode.AREA && verts.size >= 3) {
        var cxSum = 0f
        var cySum = 0f
        for (v in verts) {
            cxSum += toSx(v.x)
            cySum += toSy(v.y)
        }
        val amx = cxSum / verts.size
        val amy = cySum / verts.size
        val areaLabel = SurveyMeasurementCalculator.formatAreaLabel(result)
        val tw = labelTextPaint.measureText(areaLabel)
        val th = labelTextPaint.descent() - labelTextPaint.ascent()
        labelBgPaint.color = 0xF0008F63.toInt()
        pillRect.set(
            amx - tw / 2f - pillPadH * 1.4f,
            amy - th / 2f - pillPadV * 1.3f,
            amx + tw / 2f + pillPadH * 1.4f,
            amy + th / 2f + pillPadV * 1.3f,
        )
        nc.drawRoundRect(pillRect, pillCorner * 1.4f, pillCorner * 1.4f, labelBgPaint)
        nc.drawText(areaLabel, amx, amy - textBaseOffset, labelTextPaint)
    }

    // Emerald vertex markers
    badgeFillPaint.color = 0xFF008F63.toInt()
    val vTextOffset = (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
    for ((idx, v) in verts.withIndex()) {
        val sx = toSx(v.x)
        val sy = toSy(v.y)
        nc.drawCircle(sx, sy, vertexRadiusPx, badgeFillPaint)
        nc.drawCircle(sx, sy, vertexRadiusPx, badgeStrokePaint)
        nc.drawText(toBengaliDigits(idx + 1), sx, sy - vTextOffset, badgeTextPaint)
    }
}
