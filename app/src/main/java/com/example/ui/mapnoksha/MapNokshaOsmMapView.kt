package com.example.ui.mapnoksha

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
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.views.overlay.gestures.RotationGestureOverlay
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Custom frame-synced osmdroid Overlay supporting:
 * 1) Exact 2-point Similarity / 4-point Perspective Homography Mouza sheet warping
 * 2) Multi-plot polygons with side-length labels & center area pill
 * 3) Tape distance polyline with segment labels
 * 4) Interactive tap-to-place & drag-to-adjust corner handles in Measure mode
 */
private class GeoReferencedSheetOverlay(
    private val onTapGeoPoint: (GeoPoint) -> Unit,
    private val onPlotVertexDragged: (plotIndex: Int, vertexIndex: Int, newPoint: GeoPoint) -> Unit,
    private val onTapeVertexDragged: (vertexIndex: Int, newPoint: GeoPoint) -> Unit,
    private val onDragFinished: () -> Unit,
) : Overlay() {

    var sheetBitmap: Bitmap? = null
    var mapHdTile: PdfHdTile? = null
    var sheetInkStyle: NokshaInkStyle = NokshaInkStyle.RED
    var sheetPoints: List<PointFData> = emptyList()
    var mapPoints: List<GeoPoint> = emptyList()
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
    private val headingPath = Path()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val projection = mapView.projection ?: return
        val density = mapView.resources.displayMetrics.density

        // 1a. Additional stacked Mouza layers underneath the active layer (each with its own opacity & adjustment)
        if (extraSheets.isNotEmpty()) {
            extraSheets.forEach { extra ->
                if (!extra.isVisible || extra.opacity <= 0.01f) return@forEach
                val extraMapPts = extra.effectiveMapPoints
                val extraCount = minOf(extra.sheetPoints.size, extraMapPts.size, extra.mode.pointCount)
                if (extraCount == 2 || extraCount == 4) {
                    val src = if (extraCount == 2) srcPts2 else srcPts4
                    val dst = if (extraCount == 2) dstPts2 else dstPts4
                    for (i in 0 until extraCount) {
                        src[i * 2] = extra.sheetPoints[i].x
                        src[i * 2 + 1] = extra.sheetPoints[i].y
                        projection.toPixels(extraMapPts[i], reusedPt)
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

        // 1b. Active warped Mouza sheet overlay (with seamless Pantograph-style HD PDF sub-region tile)
        val bmp = sheetBitmap
        val count = minOf(sheetPoints.size, mapPoints.size, requiredPoints)
        if (showOverlay && bmp != null && (count == 2 || count == 4) && sheetAlpha > 0.01f) {
            val src = if (count == 2) srcPts2 else srcPts4
            val dst = if (count == 2) dstPts2 else dstPts4
            for (i in 0 until count) {
                src[i * 2] = sheetPoints[i].x
                src[i * 2 + 1] = sheetPoints[i].y
                projection.toPixels(mapPoints[i], reusedPt)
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
                    val corners = tileCorners
                    val tileSrc = tileSrcCorners
                    if (tileMatrix.setPolyToPoly(tileSrc, 0, corners, 0, 4)) {
                        tileQuadPath.reset()
                        tileQuadPath.moveTo(corners[0], corners[1])
                        tileQuadPath.lineTo(corners[2], corners[3])
                        tileQuadPath.lineTo(corners[4], corners[5])
                        tileQuadPath.lineTo(corners[6], corners[7])
                        tileQuadPath.close()

                        val targetAlpha = (sheetAlpha * 255f).toInt().coerceIn(0, 255)
                        val elapsed = (android.os.SystemClock.uptimeMillis() - hd.loadedAtUptimeMs).coerceAtLeast(0L)
                        val fadeFraction = (elapsed / 180f).coerceIn(0f, 1f)
                        if (fadeFraction < 1f) {
                            // Crossfade smoothly over base bitmap so sharpening is invisible
                            bitmapPaint.alpha = targetAlpha
                            canvas.drawBitmap(bmp, matrix, bitmapPaint)
                            bitmapPaint.alpha = (targetAlpha * fadeFraction).toInt().coerceIn(0, 255)
                            canvas.drawBitmap(hd.bitmap, tileMatrix, bitmapPaint)
                            mapView.postInvalidateDelayed(32L)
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
                    projection.toPixels(gp, reusedPt)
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

                // Draw internal triangulation diagonals (ear-clipping) when enabled
                if (showTriangulation && isActive && plot.points.size >= 4) {
                    val diagonals = GeoAreaCalculator.triangulateDiagonals(plot.points)
                    diagPaint.strokeWidth = 2.0f * density
                    diagPaint.pathEffect = DashPathEffect(floatArrayOf(9f * density, 6f * density), 0f)
                    diagonals.forEach { (i1, i2) ->
                        val a = plot.points[i1]
                        val bPt = plot.points[i2]
                        projection.toPixels(a, reusedPt)
                        projection.toPixels(bPt, reusedPt2)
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

                // Draw rotated edge-length labels with crisp dark halo outline
                val edgeCount = if (plot.points.size >= 3) plot.points.size else plot.points.size - 1
                for (i in 0 until edgeCount) {
                    val a = plot.points[i]
                    val bPt = plot.points[(i + 1) % plot.points.size]
                    projection.toPixels(a, reusedPt)
                    projection.toPixels(bPt, reusedPt2)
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

            // Center plot name + area label
            if (plot.points.size >= 3) {
                val centroid = GeoAreaCalculator.polygonCentroid(plot.points)
                if (centroid != null) {
                    projection.toPixels(centroid, reusedPt)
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

            // Vertex handles
            val handleRadius = (if (isActive) 8.5f else 6f) * density
            whiteHaloPaint.strokeWidth = 2.2f * density
            plot.points.forEach { gp ->
                projection.toPixels(gp, reusedPt)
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
                    projection.toPixels(gp, reusedPt)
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
                    projection.toPixels(a, reusedPt)
                    projection.toPixels(bPt, reusedPt2)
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
                projection.toPixels(gp, reusedPt)
                fillPaint.color = tapeColor
                canvas.drawCircle(reusedPt.x.toFloat(), reusedPt.y.toFloat(), hr, fillPaint)
                canvas.drawCircle(reusedPt.x.toFloat(), reusedPt.y.toFloat(), hr, whiteHaloPaint)
            }
        }

        // 4. Geo-referencing numbered control pins (shown in OVERLAY mode so they don't clutter MEASURE)
        if (workspaceMode == MapWorkspaceMode.OVERLAY && mapPoints.isNotEmpty()) {
            val radius = 12f * density
            whiteHaloPaint.strokeWidth = 2.2f * density
            textPaint.textSize = 11.5f * density
            val textOffset = (textPaint.descent() + textPaint.ascent()) / 2f

            mapPoints.forEachIndexed { index, gp ->
                projection.toPixels(gp, reusedPt)
                val px = reusedPt.x.toFloat()
                val py = reusedPt.y.toFloat()
                fillPaint.color = pinColorArgb
                canvas.drawCircle(px, py, radius, fillPaint)
                canvas.drawCircle(px, py, radius, whiteHaloPaint)
                canvas.drawText(toBengaliDigits(index + 1), px, py - textOffset, textPaint)
            }
        }

        // 5. Live GPS User Location (accuracy ring + pulsing halo + blue dot + optional heading pointer)
        val livePt = userLocation
        if (livePt != null) {
            projection.toPixels(livePt, reusedPt)
            val ux = reusedPt.x.toFloat()
            val uy = reusedPt.y.toFloat()

            // Real-world accuracy ring in pixels (capped so extreme coarse values stay readable)
            val accPx = if (userLocationAccuracyMeters > 0f) {
                projection.metersToPixels(userLocationAccuracyMeters)
            } else {
                0f
            }
            if (accPx > 14f * density) {
                val clampedAcc = accPx.coerceAtMost(minOf(mapView.width, mapView.height) * 0.45f)
                locationAccuracyStrokePaint.strokeWidth = 1.4f * density
                canvas.drawCircle(ux, uy, clampedAcc, locationAccuracyFillPaint)
                canvas.drawCircle(ux, uy, clampedAcc, locationAccuracyStrokePaint)
            }

            // Live pulsing halo ring (Google Maps style)
            val cycle = (android.os.SystemClock.uptimeMillis() % 1800L) / 1800f
            val pulseRadius = (10f + cycle * 18f) * density
            val pulseAlpha = ((1f - cycle) * 95f).toInt().coerceIn(0, 95)
            locationAccuracyFillPaint.color = Color.argb(pulseAlpha, 26, 115, 232)
            canvas.drawCircle(ux, uy, pulseRadius, locationAccuracyFillPaint)
            locationAccuracyFillPaint.color = Color.argb(46, 26, 115, 232)

            // Soft steady outer halo for visibility over satellite imagery & red mouza lines
            canvas.drawCircle(ux, uy, 14f * density, locationAccuracyFillPaint)

            // Optional heading cone when device is moving with valid bearing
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
                canvas.rotate(bearing - mapView.mapOrientation)
                canvas.drawPath(headingPath, locationHeadingPaint)
                canvas.restore()
            }

            // Shadow + crisp white ring + Google-blue dot
            canvas.drawCircle(ux, uy + 1.2f * density, 10.5f * density, locationShadowPaint)
            fillPaint.color = Color.WHITE
            canvas.drawCircle(ux, uy, 9.6f * density, fillPaint)
            canvas.drawCircle(ux, uy, 7.0f * density, locationCorePaint)

            // Gentle battery-friendly pulse repaint (~7fps) while live dot is visible
            mapView.postInvalidateDelayed(140L)
        }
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

    override fun onTouchEvent(event: MotionEvent, mapView: MapView): Boolean {
        if (workspaceMode != MapWorkspaceMode.MEASURE || measureTool == MeasureTool.PAN_ZOOM) {
            return false
        }
        val projection = mapView.projection ?: return false
        val hitRadiusPx = 26f * mapView.resources.displayMetrics.density

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (measureTool == MeasureTool.PLOT_AREA) {
                    val activePlot = plots.getOrNull(activePlotIndex)
                    activePlot?.points?.forEachIndexed { idx, gp ->
                        projection.toPixels(gp, reusedPt)
                        if (hypot((event.x - reusedPt.x).toDouble(), (event.y - reusedPt.y).toDouble()) <= hitRadiusPx) {
                            draggingPlotIdx = activePlotIndex
                            draggingVertexIdx = idx
                            return true
                        }
                    }
                } else if (measureTool == MeasureTool.TAPE_DISTANCE) {
                    tapePoints.forEachIndexed { idx, gp ->
                        projection.toPixels(gp, reusedPt)
                        if (hypot((event.x - reusedPt.x).toDouble(), (event.y - reusedPt.y).toDouble()) <= hitRadiusPx) {
                            draggingTapeIdx = idx
                            return true
                        }
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingPlotIdx >= 0 && draggingVertexIdx >= 0) {
                    val gp = projection.fromPixels(event.x.toInt(), event.y.toInt())
                    onPlotVertexDragged(draggingPlotIdx, draggingVertexIdx, GeoPoint(gp.latitude, gp.longitude))
                    mapView.invalidate()
                    return true
                }
                if (draggingTapeIdx >= 0) {
                    val gp = projection.fromPixels(event.x.toInt(), event.y.toInt())
                    onTapeVertexDragged(draggingTapeIdx, GeoPoint(gp.latitude, gp.longitude))
                    mapView.invalidate()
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

    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        if (workspaceMode != MapWorkspaceMode.MEASURE || measureTool == MeasureTool.PAN_ZOOM) {
            return false
        }
        val projection = mapView.projection ?: return false
        val gp = projection.fromPixels(e.x.toInt(), e.y.toInt())
        onTapGeoPoint(GeoPoint(gp.latitude, gp.longitude))
        return true
    }
    fun computeVisibleBaseRect(mapView: MapView): FloatArray? {
        val bmp = sheetBitmap ?: return null
        val projection = mapView.projection ?: return null
        val count = minOf(sheetPoints.size, mapPoints.size, requiredPoints)
        if (!showOverlay || (count != 2 && count != 4)) return null
        val src = FloatArray(count * 2)
        val dst = FloatArray(count * 2)
        for (i in 0 until count) {
            src[i * 2] = sheetPoints[i].x
            src[i * 2 + 1] = sheetPoints[i].y
            projection.toPixels(mapPoints[i], reusedPt)
            dst[i * 2] = reusedPt.x.toFloat()
            dst[i * 2 + 1] = reusedPt.y.toFloat()
        }
        if (!matrix.setPolyToPoly(src, 0, dst, 0, count)) return null
        if (!matrix.invert(inverseMatrix)) return null

        val vw = mapView.width.toFloat()
        val vh = mapView.height.toFloat()
        if (vw <= 1f || vh <= 1f) return null

        val screenCorners = floatArrayOf(0f, 0f, vw, 0f, vw, vh, 0f, vh)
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

        // Estimate on-screen pixel dimensions of this crop so DPI matches actual zoom
        val cropCorners = floatArrayOf(l, t, r, t, r, b, l, b)
        matrix.mapPoints(cropCorners)
        val wTop = hypot((cropCorners[2] - cropCorners[0]).toDouble(), (cropCorners[3] - cropCorners[1]).toDouble())
        val hLeft = hypot((cropCorners[6] - cropCorners[0]).toDouble(), (cropCorners[7] - cropCorners[1]).toDouble())
        return floatArrayOf(l, t, r, b, wTop.toFloat(), hLeft.toFloat())
    }
}

@Composable
fun MapNokshaOsmMapView(
    state: MapNokshaUiState,
    onMapViewReady: (MapView) -> Unit,
    onTapGeoPoint: (GeoPoint) -> Unit,
    onPlotVertexDragged: (plotIndex: Int, vertexIndex: Int, newPoint: GeoPoint) -> Unit,
    onTapeVertexDragged: (vertexIndex: Int, newPoint: GeoPoint) -> Unit,
    onDragFinished: () -> Unit,
    onRequestHdTile: ((left: Float, top: Float, right: Float, bottom: Float, desiredW: Float, desiredH: Float) -> Unit)? = null,
    onViewportChanged: ((center: GeoPoint, zoom: Double, metersPerPx: Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentHdTileCallback by rememberUpdatedState(onRequestHdTile)
    val currentViewportCallback by rememberUpdatedState(onViewportChanged)
    var viewportVersion by remember { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var isUiEmitScheduled by remember { mutableStateOf(false) }

    remember(context) {
        OsmTileSources.ensureConfigured(context)
        true
    }

    val sheetOverlay = remember {
        GeoReferencedSheetOverlay(
            onTapGeoPoint = onTapGeoPoint,
            onPlotVertexDragged = onPlotVertexDragged,
            onTapeVertexDragged = onTapeVertexDragged,
            onDragFinished = onDragFinished,
        )
    }
    val hybridRoadOverlay = remember(context) {
        val provider = MapTileProviderBasic(context, OsmTileSources.ESRI_TRANSPORTATION)
        TilesOverlay(provider, context).apply {
            loadingBackgroundColor = Color.TRANSPARENT
            loadingLineColor = Color.TRANSPARENT
        }
    }
    val hybridLabelOverlay = remember(context) {
        val provider = MapTileProviderBasic(context, OsmTileSources.ESRI_BOUNDARIES_AND_PLACES)
        TilesOverlay(provider, context).apply {
            loadingBackgroundColor = Color.TRANSPARENT
            loadingLineColor = Color.TRANSPARENT
        }
    }

    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    LaunchedEffect(
        state.displayBitmap,
        state.mapHdTile,
        state.sheetPoints,
        state.mapPoints,
        state.overlayAdjustment,
        state.extraSheets,
        state.mode,
        state.sheetAlpha,
        state.sheetInkStyle,
        state.isOverlayVisible,
        state.workspaceMode,
        state.measureTool,
        state.plots,
        state.activePlotIndex,
        state.tapePoints,
        state.distanceUnit,
        state.areaUnit,
        state.showTriangulation,
        state.userLocation,
        state.userLocationAccuracyMeters,
        state.userLocationBearing,
    ) {
        sheetOverlay.sheetBitmap = state.displayBitmap
        sheetOverlay.mapHdTile = state.mapHdTile
        sheetOverlay.sheetInkStyle = state.sheetInkStyle
        sheetOverlay.sheetPoints = state.sheetPoints
        sheetOverlay.mapPoints = state.effectiveMapPoints
        sheetOverlay.extraSheets = state.extraSheets
        sheetOverlay.requiredPoints = state.mode.pointCount
        sheetOverlay.sheetAlpha = state.sheetAlpha
        sheetOverlay.pinColorArgb = state.sheetInkStyle.argb
        sheetOverlay.showOverlay = state.isOverlayVisible
        sheetOverlay.workspaceMode = state.workspaceMode
        sheetOverlay.measureTool = state.measureTool
        sheetOverlay.plots = state.plots
        sheetOverlay.activePlotIndex = state.activePlotIndex
        sheetOverlay.tapePoints = state.tapePoints
        sheetOverlay.distanceUnit = state.distanceUnit
        sheetOverlay.areaUnit = state.areaUnit
        sheetOverlay.showTriangulation = state.showTriangulation
        sheetOverlay.userLocation = state.userLocation
        sheetOverlay.userLocationAccuracyMeters = state.userLocationAccuracyMeters
        sheetOverlay.userLocationBearing = state.userLocationBearing
        mapViewRef?.invalidate()
    }

    // Trigger Pantograph-style debounced HD PDF tile update whenever map settles after zoom/pan
    LaunchedEffect(
        viewportVersion,
        state.cachedPdfPath,
        state.sheetPoints,
        state.mapPoints,
        state.overlayAdjustment,
        state.isOverlayVisible,
        state.sheetInkStyle,
        mapViewRef,
    ) {
        val cb = currentHdTileCallback ?: return@LaunchedEffect
        val mv = mapViewRef ?: return@LaunchedEffect
        if (state.cachedPdfPath == null || !state.isGeoReferenced || !state.isOverlayVisible) return@LaunchedEffect
        val rect = sheetOverlay.computeVisibleBaseRect(mv) ?: return@LaunchedEffect
        cb(rect[0], rect[1], rect[2], rect[3], rect[4], rect[5])
    }

    LaunchedEffect(state.mapLayerType, mapViewRef) {
        val mapView = mapViewRef ?: return@LaunchedEffect
        val baseSource = when (state.mapLayerType) {
            NokshaMapLayerType.HYBRID -> OsmTileSources.ESRI_WORLD_IMAGERY
            NokshaMapLayerType.SATELLITE -> OsmTileSources.ESRI_WORLD_IMAGERY
            NokshaMapLayerType.OPEN_STREET_MAP -> OsmTileSources.OPEN_STREET_MAP
            NokshaMapLayerType.TERRAIN -> OsmTileSources.OPEN_TOPO_MAP
        }
        mapView.setTileSource(baseSource)
        mapView.overlays.remove(hybridRoadOverlay)
        mapView.overlays.remove(hybridLabelOverlay)
        if (state.mapLayerType == NokshaMapLayerType.HYBRID) {
            mapView.overlays.add(0, hybridRoadOverlay)
            mapView.overlays.add(1, hybridLabelOverlay)
        }
        mapView.invalidate()
    }

    LaunchedEffect(state.mapMoveVersion, mapViewRef) {
        if (state.mapMoveVersion == 0) return@LaunchedEffect
        val mapView = mapViewRef ?: return@LaunchedEffect
        val target = state.mapCameraTarget
        val zoom = state.mapCameraZoom
        mapView.post {
            mapView.controller.animateTo(target, zoom, 240L)
            mapView.invalidate()
        }
    }

    LaunchedEffect(state.mapResetOrientationVersion) {
        if (state.mapResetOrientationVersion == 0) return@LaunchedEffect
        val mapView = mapViewRef ?: return@LaunchedEffect
        mapView.mapOrientation = 0f
        mapView.invalidate()
    }

    LaunchedEffect(state.fitToOverlayVersion, mapViewRef) {
        if (state.fitToOverlayVersion == 0) return@LaunchedEffect
        val mapView = mapViewRef ?: return@LaunchedEffect
        val pts = state.allMapPointsForBounds
        mapView.post {
            if (pts.size >= 2) {
                val north = pts.maxOf { it.latitude }
                val south = pts.minOf { it.latitude }
                val east = pts.maxOf { it.longitude }
                val west = pts.minOf { it.longitude }
                val box = BoundingBox(north, east, south, west)
                mapView.zoomToBoundingBox(box, true, 120)
            } else if (pts.size == 1) {
                mapView.controller.animateTo(pts.first(), 16.5, 420L)
            }
        }
    }

    val hdTileDebounceRunnable = remember {
        Runnable { viewportVersion++ }
    }
    val viewportUiRunnable = remember {
        Runnable {
            isUiEmitScheduled = false
            val mv = mapViewRef ?: return@Runnable
            val c = mv.mapCenter
            val pxPer100m = mv.projection?.metersToPixels(100f) ?: 0f
            val metersPerPx = if (pxPer100m > 0.01f) 100f / pxPer100m else 0f
            currentViewportCallback?.invoke(
                GeoPoint(c.latitude, c.longitude),
                mv.zoomLevelDouble,
                metersPerPx,
            )
        }
    }

    DisposableEffect(lifecycleOwner, mapViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            mainHandler.removeCallbacks(viewportUiRunnable)
            mainHandler.removeCallbacks(hdTileDebounceRunnable)
            isUiEmitScheduled = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(OsmTileSources.ESRI_WORLD_IMAGERY)
                setMultiTouchControls(true)
                isFlingEnabled = true
                isTilesScaledToDpi = false
                setUseDataConnection(true)
                zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                overlayManager.tilesOverlay.loadingLineColor = Color.TRANSPARENT
                overlayManager.tilesOverlay.loadingBackgroundColor = Color.rgb(22, 32, 46)
                minZoomLevel = 4.0
                maxZoomLevel = 20.0
                controller.setZoom(state.mapCameraZoom)
                controller.setCenter(state.mapCameraTarget)

                val rotationOverlay = RotationGestureOverlay(this).apply { isEnabled = true }
                if (state.mapLayerType == NokshaMapLayerType.HYBRID) {
                    overlays.add(hybridRoadOverlay)
                    overlays.add(hybridLabelOverlay)
                }
                overlays.add(rotationOverlay)
                overlays.add(sheetOverlay)

                addMapListener(object : MapListener {
                    private fun scheduleViewportEmit() {
                        // Throttle UI readout updates (~12 fps) so 60 fps pinch/zoom never stalls
                        if (!isUiEmitScheduled) {
                            isUiEmitScheduled = true
                            mainHandler.postDelayed(viewportUiRunnable, 85L)
                        }
                        // Debounce expensive HD PDF tile updates until gesture settles
                        mainHandler.removeCallbacks(hdTileDebounceRunnable)
                        mainHandler.postDelayed(hdTileDebounceRunnable, 180L)
                    }

                    override fun onScroll(event: ScrollEvent?): Boolean {
                        scheduleViewportEmit()
                        return false
                    }

                    override fun onZoom(event: ZoomEvent?): Boolean {
                        scheduleViewportEmit()
                        return false
                    }
                })

                mapViewRef = this
                onMapViewReady(this)
            }
        },
        update = { view ->
            if (mapViewRef !== view) {
                mapViewRef = view
                onMapViewReady(view)
            }
        },
    )
}
