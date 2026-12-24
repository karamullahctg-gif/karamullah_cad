package com.example.ui.mapnoksha

import com.example.ui.common.MeasureTool
import com.example.ui.common.MapWorkspaceMode
import com.example.ui.common.GeoAreaCalculator
import com.example.ui.common.MeasuredPlot
import com.example.ui.common.DistanceUnit
import com.example.ui.common.AreaUnit
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import org.osmdroid.util.GeoPoint
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Engine-agnostic map control handle implemented by both official Google Maps SDK
 * and the free keyless osmdroid (Esri/OSM) fallback.
 */
interface NokshaMapHandle {
    val mapCenterGeoPoint: GeoPoint?
    val mapOrientationDeg: Float
    fun zoomInFast()
    fun zoomOutFast()
}

/**
 * Shared projection-agnostic renderer & gesture hit-tester for:
 * 1) 2-point Similarity / 4-point Perspective Homography Mouza sheet warping
 * 2) Stacked multi-layer sheets & Pantograph-style HD PDF tile crossfade
 * 3) Multi-plot polygons, edge-length labels, area badges, diagonals, tape distance
 * 4) Live GPS dot, accuracy ring, and heading cone
 */
internal class NokshaMapOverlayRenderer(
    private val onTapGeoPoint: (GeoPoint) -> Unit,
    private val onPlotVertexDragged: (plotIndex: Int, vertexIndex: Int, newPoint: GeoPoint) -> Unit,
    private val onTapeVertexDragged: (vertexIndex: Int, newPoint: GeoPoint) -> Unit,
    private val onDragFinished: () -> Unit,
) {

    var sheetBitmap: Bitmap? = null
    var mapHdTile: PdfHdTile? = null
    var sheetInkStyle: NokshaInkStyle = NokshaInkStyle.RED
    var sheetPoints: List<PointFData> = emptyList()
    var mapPoints: List<GeoPoint> = emptyList()
    var renderSheetPoints: List<PointFData> = emptyList()
    var renderMapPoints: List<GeoPoint> = emptyList()
    var requiredPoints: Int = 2
    var extraSheets: List<GeoReferencedSheet> = emptyList()
    var sheetAlpha: Float = 0.65f
    var pinColorArgb: Int = Color.RED
    var showOverlay: Boolean = true

    // Measure mode state
    var workspaceMode: MapWorkspaceMode = MapWorkspaceMode.OVERLAY
    var measureTool: MeasureTool = MeasureTool.PLOT_AREA
    var plots: List<MeasuredPlot> = emptyList()
    var activePlotIndex: Int = 0
    var tapePoints: List<GeoPoint> = emptyList()
    var distanceUnit: DistanceUnit = DistanceUnit.FEET_INCH
    var areaUnit: AreaUnit = AreaUnit.DECIMAL
    var showTriangulation: Boolean = false

    // Live GPS user location state
    var userLocation: GeoPoint? = null
    var userLocationAccuracyMeters: Float = 0f
    var userLocationBearing: Float? = null

    private var draggingPlotIdx: Int = -1
    private var draggingVertexIdx: Int = -1
    private var draggingTapeIdx: Int = -1

    private val matrix = Matrix()
    private val tileMatrix = Matrix()
    private val inverseMatrix = Matrix()
    private val tileQuadPath = Path()
    private val reusedPt = Point()
    private val reusedPt2 = Point()
    private val srcPts2 = FloatArray(4)
    private val dstPts2 = FloatArray(4)
    private val srcPts4 = FloatArray(8)
    private val dstPts4 = FloatArray(8)
    private val tileCorners = FloatArray(8)
    private val tileSrcCorners = FloatArray(8)
    private val path = Path()
    private val rect = RectF()
    private val headingPath = Path()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val whiteHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(215, 10, 36, 71)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val textHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 10, 20, 35)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val diagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#64B5F6")
        strokeCap = Paint.Cap.ROUND
    }
    private val locationAccuracyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(46, 26, 115, 232)
    }
    private val locationAccuracyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(150, 26, 115, 232)
    }
    private val locationShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(72, 13, 45, 92)
    }
    private val locationCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1A73E8")
    }
    private val locationHeadingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(215, 26, 115, 232)
    }

    fun applyState(state: MapNokshaUiState) {
        sheetBitmap = state.displayBitmap
        mapHdTile = state.mapHdTile
        sheetInkStyle = state.sheetInkStyle
        sheetPoints = state.sheetPoints
        mapPoints = state.effectiveMapPoints
        val anchorPair = state.renderAnchorPair
        renderSheetPoints = anchorPair.first
        renderMapPoints = anchorPair.second
        extraSheets = state.extraSheets
        requiredPoints = state.mode.pointCount
        sheetAlpha = state.sheetAlpha
        pinColorArgb = state.sheetInkStyle.argb
        showOverlay = state.isOverlayVisible
        workspaceMode = state.workspaceMode
        measureTool = state.measureTool
        plots = state.plots
        activePlotIndex = state.activePlotIndex
        tapePoints = state.tapePoints
        distanceUnit = state.distanceUnit
        areaUnit = state.areaUnit
        showTriangulation = state.showTriangulation
        userLocation = state.userLocation
        userLocationAccuracyMeters = state.userLocationAccuracyMeters
        userLocationBearing = state.userLocationBearing
    }

    fun draw(
        canvas: Canvas,
        viewWidth: Int,
        viewHeight: Int,
        density: Float,
        mapOrientationDeg: Float,
        toPixels: (GeoPoint, Point) -> Unit,
        metersToPixels: (Float) -> Float,
        scheduleRepaintDelayed: (Long) -> Unit,
    ) {
        // 1a. Additional stacked Mouza layers underneath the active layer
        if (extraSheets.isNotEmpty()) {
            extraSheets.forEach { extra ->
                if (!extra.isVisible || extra.opacity <= 0.01f) return@forEach
                val (extraSheetPts, extraMapPts) = extra.renderAnchorPair
                val extraTargetCount = if (extra.mode == MapNokshaMode.ONE_POINT) 2 else extra.mode.pointCount
                val extraCount = minOf(extraSheetPts.size, extraMapPts.size, extraTargetCount)
                if (extraCount == 2 || extraCount == 4) {
                    val src = if (extraCount == 2) srcPts2 else srcPts4
                    val dst = if (extraCount == 2) dstPts2 else dstPts4
                    for (i in 0 until extraCount) {
                        src[i * 2] = extraSheetPts[i].x
                        src[i * 2 + 1] = extraSheetPts[i].y
                        toPixels(extraMapPts[i], reusedPt)
                        dst[i * 2] = reusedPt.x.toFloat()
                        dst[i * 2 + 1] = reusedPt.y.toFloat()
                    }
                    if (matrix.setPolyToPoly(src, 0, dst, 0, extraCount)) {
                        bitmapPaint.alpha = (extra.opacity * 255f).toInt().coerceIn(0, 255)
                        canvas.drawBitmap(extra.displayBitmap, matrix, bitmapPaint)
                    }
                }
            }
        }

        // 1b. Active warped Mouza sheet overlay (with seamless HD PDF sub-region tile)
        val bmp = sheetBitmap
        val warpTargetCount = if (requiredPoints == 1) 2 else requiredPoints
        val count = minOf(renderSheetPoints.size, renderMapPoints.size, warpTargetCount)
        if (showOverlay && bmp != null && (count == 2 || count == 4) && sheetAlpha > 0.01f) {
            val src = if (count == 2) srcPts2 else srcPts4
            val dst = if (count == 2) dstPts2 else dstPts4
            for (i in 0 until count) {
                src[i * 2] = renderSheetPoints[i].x
                src[i * 2 + 1] = renderSheetPoints[i].y
                toPixels(renderMapPoints[i], reusedPt)
                dst[i * 2] = reusedPt.x.toFloat()
                dst[i * 2 + 1] = reusedPt.y.toFloat()
            }
            if (matrix.setPolyToPoly(src, 0, dst, 0, count)) {
                bitmapPaint.alpha = (sheetAlpha * 255f).toInt().coerceIn(0, 255)
                val hd = mapHdTile?.takeIf { it.inkStyle == sheetInkStyle }
                if (hd != null) {
                    tileCorners[0] = hd.baseLeft; tileCorners[1] = hd.baseTop
                    tileCorners[2] = hd.baseRight; tileCorners[3] = hd.baseTop
                    tileCorners[4] = hd.baseRight; tileCorners[5] = hd.baseBottom
                    tileCorners[6] = hd.baseLeft; tileCorners[7] = hd.baseBottom
                    matrix.mapPoints(tileCorners)
                    val tw = hd.bitmap.width.toFloat()
                    val th = hd.bitmap.height.toFloat()
                    tileSrcCorners[0] = 0f; tileSrcCorners[1] = 0f
                    tileSrcCorners[2] = tw; tileSrcCorners[3] = 0f
                    tileSrcCorners[4] = tw; tileSrcCorners[5] = th
                    tileSrcCorners[6] = 0f; tileSrcCorners[7] = th
                    if (tileMatrix.setPolyToPoly(tileSrcCorners, 0, tileCorners, 0, 4)) {
                        tileQuadPath.reset()
                        tileQuadPath.moveTo(tileCorners[0], tileCorners[1])
                        tileQuadPath.lineTo(tileCorners[2], tileCorners[3])
                        tileQuadPath.lineTo(tileCorners[4], tileCorners[5])
                        tileQuadPath.lineTo(tileCorners[6], tileCorners[7])
                        tileQuadPath.close()

                        val targetAlpha = (sheetAlpha * 255f).toInt().coerceIn(0, 255)
                        val elapsed = (SystemClock.uptimeMillis() - hd.loadedAtUptimeMs).coerceAtLeast(0L)
                        val fadeFraction = (elapsed / 180f).coerceIn(0f, 1f)
                        if (fadeFraction < 1f) {
                            bitmapPaint.alpha = targetAlpha
                            canvas.drawBitmap(bmp, matrix, bitmapPaint)
                            bitmapPaint.alpha = (targetAlpha * fadeFraction).toInt().coerceIn(0, 255)
                            canvas.drawBitmap(hd.bitmap, tileMatrix, bitmapPaint)
                            scheduleRepaintDelayed(32L)
                        } else {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                canvas.save()
                                canvas.clipOutPath(tileQuadPath)
                                canvas.drawBitmap(bmp, matrix, bitmapPaint)
                                canvas.restore()
                            } else {
                                canvas.drawBitmap(bmp, matrix, bitmapPaint)
                            }
                            bitmapPaint.alpha = targetAlpha
                            canvas.drawBitmap(hd.bitmap, tileMatrix, bitmapPaint)
                        }
                    } else {
                        canvas.drawBitmap(bmp, matrix, bitmapPaint)
                    }
                } else {
                    canvas.drawBitmap(bmp, matrix, bitmapPaint)
                }
            }
        }

        // 2. Measured plot polygons + side labels + area badge
        plots.forEachIndexed { plotIdx, plot ->
            if (plot.points.isEmpty()) return@forEachIndexed
            val isActive = plotIdx == activePlotIndex && workspaceMode == MapWorkspaceMode.MEASURE
            val r = Color.red(plot.colorArgb)
            val g = Color.green(plot.colorArgb)
            val b = Color.blue(plot.colorArgb)

            if (plot.points.size >= 2) {
                path.reset()
                plot.points.forEachIndexed { i, gp ->
                    toPixels(gp, reusedPt)
                    if (i == 0) path.moveTo(reusedPt.x.toFloat(), reusedPt.y.toFloat())
                    else path.lineTo(reusedPt.x.toFloat(), reusedPt.y.toFloat())
                }
                if (plot.points.size >= 3) {
                    path.close()
                    fillPaint.color = Color.argb(if (isActive) 68 else 42, r, g, b)
                    canvas.drawPath(path, fillPaint)
                }
                strokePaint.color = plot.colorArgb
                strokePaint.strokeWidth = (if (isActive) 3.0f else 2.2f) * density
                canvas.drawPath(path, strokePaint)

                if (showTriangulation && isActive && plot.points.size >= 4) {
                    val diagonals = GeoAreaCalculator.triangulateDiagonals(plot.points)
                    diagPaint.strokeWidth = 2.0f * density
                    diagPaint.pathEffect = DashPathEffect(floatArrayOf(9f * density, 6f * density), 0f)
                    diagonals.forEach { (i1, i2) ->
                        val a = plot.points[i1]
                        val bPt = plot.points[i2]
                        toPixels(a, reusedPt)
                        toPixels(bPt, reusedPt2)
                        canvas.drawLine(
                            reusedPt.x.toFloat(),
                            reusedPt.y.toFloat(),
                            reusedPt2.x.toFloat(),
                            reusedPt2.y.toFloat(),
                            diagPaint,
                        )
                        val segPx = hypot((reusedPt2.x - reusedPt.x).toDouble(), (reusedPt2.y - reusedPt.y).toDouble())
                        if (segPx > 46f * density) {
                            drawRotatedEdgeLabel(
                                canvas = canvas,
                                text = distanceUnit.format(GeoAreaCalculator.distanceMeters(a, bPt)),
                                x1 = reusedPt.x.toFloat(),
                                y1 = reusedPt.y.toFloat(),
                                x2 = reusedPt2.x.toFloat(),
                                y2 = reusedPt2.y.toFloat(),
                                density = density,
                                spSize = 10.5f,
                                textColor = Color.parseColor("#B3E5FC"),
                            )
                        }
                    }
                }

                val edgeCount = if (plot.points.size >= 3) plot.points.size else plot.points.size - 1
                for (i in 0 until edgeCount) {
                    val a = plot.points[i]
                    val bPt = plot.points[(i + 1) % plot.points.size]
                    toPixels(a, reusedPt)
                    toPixels(bPt, reusedPt2)
                    val segPx = hypot((reusedPt2.x - reusedPt.x).toDouble(), (reusedPt2.y - reusedPt.y).toDouble())
                    if (segPx > 40f * density) {
                        drawRotatedEdgeLabel(
                            canvas = canvas,
                            text = distanceUnit.format(GeoAreaCalculator.distanceMeters(a, bPt)),
                            x1 = reusedPt.x.toFloat(),
                            y1 = reusedPt.y.toFloat(),
                            x2 = reusedPt2.x.toFloat(),
                            y2 = reusedPt2.y.toFloat(),
                            density = density,
                            spSize = 11f,
                            textColor = Color.WHITE,
                        )
                    }
                }
            }

            if (plot.points.size >= 3) {
                val centroid = GeoAreaCalculator.polygonCentroid(plot.points)
                if (centroid != null) {
                    toPixels(centroid, reusedPt)
                    val areaSqM = GeoAreaCalculator.polygonAreaSqMeters(plot.points)
                    drawPillLabel(
                        canvas,
                        "${plot.label} • ${areaUnit.format(areaSqM)}",
                        reusedPt.x.toFloat(),
                        reusedPt.y.toFloat(),
                        density,
                        11f,
                        bgColor = Color.argb(225, 10, 36, 71),
                    )
                }
            }

            val handleRadius = (if (isActive) 8.5f else 6f) * density
            whiteHaloPaint.strokeWidth = 2.2f * density
            plot.points.forEach { gp ->
                toPixels(gp, reusedPt)
                fillPaint.color = plot.colorArgb
                canvas.drawCircle(reusedPt.x.toFloat(), reusedPt.y.toFloat(), handleRadius, fillPaint)
                canvas.drawCircle(reusedPt.x.toFloat(), reusedPt.y.toFloat(), handleRadius, whiteHaloPaint)
            }
        }

        // 3. Tape distance polyline
        if (tapePoints.isNotEmpty()) {
            val tapeColor = Color.parseColor("#FFB300")
            if (tapePoints.size >= 2) {
                path.reset()
                tapePoints.forEachIndexed { i, gp ->
                    toPixels(gp, reusedPt)
                    if (i == 0) path.moveTo(reusedPt.x.toFloat(), reusedPt.y.toFloat())
                    else path.lineTo(reusedPt.x.toFloat(), reusedPt.y.toFloat())
                }
                strokePaint.color = Color.argb(170, 0, 0, 0)
                strokePaint.strokeWidth = 5f * density
                canvas.drawPath(path, strokePaint)
                strokePaint.color = tapeColor
                strokePaint.strokeWidth = 3f * density
                canvas.drawPath(path, strokePaint)

                for (i in 0 until tapePoints.size - 1) {
                    val a = tapePoints[i]
                    val bPt = tapePoints[i + 1]
                    toPixels(a, reusedPt)
                    toPixels(bPt, reusedPt2)
                    drawRotatedEdgeLabel(
                        canvas = canvas,
                        text = distanceUnit.format(GeoAreaCalculator.distanceMeters(a, bPt)),
                        x1 = reusedPt.x.toFloat(),
                        y1 = reusedPt.y.toFloat(),
                        x2 = reusedPt2.x.toFloat(),
                        y2 = reusedPt2.y.toFloat(),
                        density = density,
                        spSize = 11.5f,
                        textColor = Color.parseColor("#FFE082"),
                    )
                }
            }
            val hr = 7.5f * density
            whiteHaloPaint.strokeWidth = 2f * density
            tapePoints.forEach { gp ->
                toPixels(gp, reusedPt)
                fillPaint.color = tapeColor
                canvas.drawCircle(reusedPt.x.toFloat(), reusedPt.y.toFloat(), hr, fillPaint)
                canvas.drawCircle(reusedPt.x.toFloat(), reusedPt.y.toFloat(), hr, whiteHaloPaint)
            }
        }

        // 4. Geo-referencing numbered control pins
        if (workspaceMode == MapWorkspaceMode.OVERLAY && mapPoints.isNotEmpty()) {
            val radius = 12f * density
            whiteHaloPaint.strokeWidth = 2.2f * density
            textPaint.textSize = 11.5f * density
            val textOffset = (textPaint.descent() + textPaint.ascent()) / 2f

            mapPoints.forEachIndexed { index, gp ->
                toPixels(gp, reusedPt)
                val px = reusedPt.x.toFloat()
                val py = reusedPt.y.toFloat()
                fillPaint.color = pinColorArgb
                canvas.drawCircle(px, py, radius, fillPaint)
                canvas.drawCircle(px, py, radius, whiteHaloPaint)
                canvas.drawText(toBengaliDigits(index + 1), px, py - textOffset, textPaint)
            }
        }

        // 5. Live GPS User Location
        val livePt = userLocation
        if (livePt != null) {
            toPixels(livePt, reusedPt)
            val ux = reusedPt.x.toFloat()
            val uy = reusedPt.y.toFloat()

            val accPx = if (userLocationAccuracyMeters > 0f) metersToPixels(userLocationAccuracyMeters) else 0f
            if (accPx > 14f * density) {
                val clampedAcc = accPx.coerceAtMost(minOf(viewWidth, viewHeight) * 0.45f)
                locationAccuracyStrokePaint.strokeWidth = 1.4f * density
                canvas.drawCircle(ux, uy, clampedAcc, locationAccuracyFillPaint)
                canvas.drawCircle(ux, uy, clampedAcc, locationAccuracyStrokePaint)
            }

            val cycle = (SystemClock.uptimeMillis() % 1800L) / 1800f
            val pulseRadius = (10f + cycle * 18f) * density
            val pulseAlpha = ((1f - cycle) * 95f).toInt().coerceIn(0, 95)
            locationAccuracyFillPaint.color = Color.argb(pulseAlpha, 26, 115, 232)
            canvas.drawCircle(ux, uy, pulseRadius, locationAccuracyFillPaint)
            locationAccuracyFillPaint.color = Color.argb(46, 26, 115, 232)

            canvas.drawCircle(ux, uy, 14f * density, locationAccuracyFillPaint)

            val bearing = userLocationBearing
            if (bearing != null && bearing.isFinite()) {
                val coneTip = 19f * density
                val coneBase = 10f * density
                val coneHalfW = 7f * density
                headingPath.reset()
                headingPath.moveTo(0f, -coneTip)
                headingPath.lineTo(-coneHalfW, -coneBase)
                headingPath.lineTo(coneHalfW, -coneBase)
                headingPath.close()
                canvas.save()
                canvas.translate(ux, uy)
                canvas.rotate(bearing - mapOrientationDeg)
                canvas.drawPath(headingPath, locationHeadingPaint)
                canvas.restore()
            }

            canvas.drawCircle(ux, uy + 1.2f * density, 10.5f * density, locationShadowPaint)
            fillPaint.color = Color.WHITE
            canvas.drawCircle(ux, uy, 9.6f * density, fillPaint)
            canvas.drawCircle(ux, uy, 7.0f * density, locationCorePaint)

            scheduleRepaintDelayed(140L)
        }
    }

    fun handleTouchEvent(
        event: MotionEvent,
        density: Float,
        toPixels: (GeoPoint, Point) -> Unit,
        fromPixels: (Float, Float) -> GeoPoint?,
        invalidateView: () -> Unit,
    ): Boolean {
        if (workspaceMode != MapWorkspaceMode.MEASURE || measureTool == MeasureTool.PAN_ZOOM) {
            return false
        }
        val hitRadiusPx = 26f * density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (measureTool == MeasureTool.PLOT_AREA) {
                    val activePlot = plots.getOrNull(activePlotIndex)
                    activePlot?.points?.forEachIndexed { idx, gp ->
                        toPixels(gp, reusedPt)
                        if (hypot((event.x - reusedPt.x).toDouble(), (event.y - reusedPt.y).toDouble()) <= hitRadiusPx) {
                            draggingPlotIdx = activePlotIndex
                            draggingVertexIdx = idx
                            return true
                        }
                    }
                } else if (measureTool == MeasureTool.TAPE_DISTANCE) {
                    tapePoints.forEachIndexed { idx, gp ->
                        toPixels(gp, reusedPt)
                        if (hypot((event.x - reusedPt.x).toDouble(), (event.y - reusedPt.y).toDouble()) <= hitRadiusPx) {
                            draggingTapeIdx = idx
                            return true
                        }
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingPlotIdx >= 0 && draggingVertexIdx >= 0) {
                    val gp = fromPixels(event.x, event.y) ?: return true
                    onPlotVertexDragged(draggingPlotIdx, draggingVertexIdx, gp)
                    invalidateView()
                    return true
                }
                if (draggingTapeIdx >= 0) {
                    val gp = fromPixels(event.x, event.y) ?: return true
                    onTapeVertexDragged(draggingTapeIdx, gp)
                    invalidateView()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasDragging = draggingPlotIdx >= 0 || draggingTapeIdx >= 0
                draggingPlotIdx = -1
                draggingVertexIdx = -1
                draggingTapeIdx = -1
                if (wasDragging) {
                    onDragFinished()
                    return true
                }
            }
        }
        return false
    }

    fun handleSingleTapConfirmed(
        x: Float,
        y: Float,
        fromPixels: (Float, Float) -> GeoPoint?,
    ): Boolean {
        if (workspaceMode != MapWorkspaceMode.MEASURE || measureTool == MeasureTool.PAN_ZOOM) {
            return false
        }
        val gp = fromPixels(x, y) ?: return false
        onTapGeoPoint(gp)
        return true
    }

    fun computeVisibleBaseRect(
        viewWidth: Float,
        viewHeight: Float,
        toPixels: (GeoPoint, Point) -> Unit,
    ): FloatArray? {
        val bmp = sheetBitmap ?: return null
        val warpTargetCount = if (requiredPoints == 1) 2 else requiredPoints
        val count = minOf(renderSheetPoints.size, renderMapPoints.size, warpTargetCount)
        if (!showOverlay || (count != 2 && count != 4)) return null
        if (viewWidth <= 1f || viewHeight <= 1f) return null

        val src = FloatArray(count * 2)
        val dst = FloatArray(count * 2)
        for (i in 0 until count) {
            src[i * 2] = renderSheetPoints[i].x
            src[i * 2 + 1] = renderSheetPoints[i].y
            toPixels(renderMapPoints[i], reusedPt)
            dst[i * 2] = reusedPt.x.toFloat()
            dst[i * 2 + 1] = reusedPt.y.toFloat()
        }
        if (!matrix.setPolyToPoly(src, 0, dst, 0, count)) return null
        if (!matrix.invert(inverseMatrix)) return null

        val screenCorners = floatArrayOf(0f, 0f, viewWidth, 0f, viewWidth, viewHeight, 0f, viewHeight)
        inverseMatrix.mapPoints(screenCorners)
        val minX = minOf(screenCorners[0], screenCorners[2], screenCorners[4], screenCorners[6])
        val maxX = maxOf(screenCorners[0], screenCorners[2], screenCorners[4], screenCorners[6])
        val minY = minOf(screenCorners[1], screenCorners[3], screenCorners[5], screenCorners[7])
        val maxY = maxOf(screenCorners[1], screenCorners[3], screenCorners[5], screenCorners[7])

        val l = minX.coerceIn(0f, bmp.width.toFloat())
        val t = minY.coerceIn(0f, bmp.height.toFloat())
        val r = maxX.coerceIn(l, bmp.width.toFloat())
        val b = maxY.coerceIn(t, bmp.height.toFloat())
        if (r - l < 10f || b - t < 10f) return null

        val cropCorners = floatArrayOf(l, t, r, t, r, b, l, b)
        matrix.mapPoints(cropCorners)
        val wTop = hypot((cropCorners[2] - cropCorners[0]).toDouble(), (cropCorners[3] - cropCorners[1]).toDouble())
        val hLeft = hypot((cropCorners[6] - cropCorners[0]).toDouble(), (cropCorners[7] - cropCorners[1]).toDouble())
        return floatArrayOf(l, t, r, b, wTop.toFloat(), hLeft.toFloat())
    }

    private fun drawRotatedEdgeLabel(
        canvas: Canvas,
        text: String,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        density: Float,
        spSize: Float,
        textColor: Int = Color.WHITE,
    ) {
        val mx = (x1 + x2) / 2f
        val my = (y1 + y2) / 2f
        var angleDeg = Math.toDegrees(atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())).toFloat()
        if (angleDeg > 90f) angleDeg -= 180f
        if (angleDeg < -90f) angleDeg += 180f

        textPaint.textSize = spSize * density
        textPaint.color = textColor
        textHaloPaint.textSize = spSize * density
        textHaloPaint.strokeWidth = 4.2f * density
        val fm = textPaint.fontMetrics
        val baselineOffset = -(fm.descent + fm.ascent) / 2f

        canvas.save()
        canvas.translate(mx, my)
        canvas.rotate(angleDeg)
        canvas.drawText(text, 0f, baselineOffset, textHaloPaint)
        canvas.drawText(text, 0f, baselineOffset, textPaint)
        canvas.restore()
        textPaint.color = Color.WHITE
    }

    private fun drawPillLabel(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        density: Float,
        spSize: Float,
        bgColor: Int = Color.argb(200, 15, 25, 42),
    ) {
        textPaint.textSize = spSize * density
        val textW = textPaint.measureText(text)
        val padH = 6f * density
        val padV = 3f * density
        val fm = textPaint.fontMetrics
        val textH = fm.descent - fm.ascent
        rect.set(
            cx - textW / 2f - padH,
            cy - textH / 2f - padV,
            cx + textW / 2f + padH,
            cy + textH / 2f + padV,
        )
        labelBgPaint.color = bgColor
        canvas.drawRoundRect(rect, 8f * density, 8f * density, labelBgPaint)
        val baseline = cy - (fm.descent + fm.ascent) / 2f
        canvas.drawText(text, cx, baseline, textPaint)
    }
}
