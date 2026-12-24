package com.example.ui.mapnoksha

import com.example.ui.common.MeasureTool
import com.example.ui.common.MapWorkspaceMode
import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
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
import com.example.BuildConfig
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import org.osmdroid.util.GeoPoint
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Checks whether the official free Native Google Maps SDK can run safely.
 * Returns false (triggering automatic Esri/OSM fallback) when no real API key
 * is configured or Google Play Services is unavailable.
 */
fun isGoogleMapsAvailable(context: Context): Boolean {
    val key = BuildConfig.MAPS_API_KEY.trim()
    if (key.isEmpty() || key == "MAPS_API_KEY_DEFAULT_VALUE" || key.startsWith("YOUR_")) {
        return false
    }
    return runCatching {
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }.getOrDefault(false)
}

/**
 * Official Google Maps SDK for Android view (classic Native Dynamic Maps — $0 mobile map loads).
 * Uses NO Map ID, NO Places API, NO Geocoding API, NO Directions API, and NO Street View API.
 * Renders our exact Mouza overlay, HD PDF tiles, plots, tape measure, and GPS dot on a
 * frame-synced transparent layer above the Google Satellite/Hybrid map.
 */
@Composable
fun MapNokshaGoogleMapView(
    state: MapNokshaUiState,
    onMapHandleReady: (NokshaMapHandle) -> Unit,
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

    val renderer = remember {
        NokshaMapOverlayRenderer(
            onTapGeoPoint = onTapGeoPoint,
            onPlotVertexDragged = onPlotVertexDragged,
            onTapeVertexDragged = onTapeVertexDragged,
            onDragFinished = onDragFinished,
        )
    }

    var googleMapRef by remember { mutableStateOf<GoogleMap?>(null) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var overlayViewRef by remember { mutableStateOf<View?>(null) }

    val hdTileDebounceRunnable = remember { Runnable { viewportVersion++ } }
    val viewportUiRunnable = remember {
        Runnable {
            isUiEmitScheduled = false
            val gm = googleMapRef ?: return@Runnable
            val target = gm.cameraPosition.target
            val metersPerPx = estimateMetersPerPixel(gm)
            currentViewportCallback?.invoke(
                GeoPoint(target.latitude, target.longitude),
                gm.cameraPosition.zoom.toDouble(),
                metersPerPx,
            )
        }
    }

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
        renderer.applyState(state)
        overlayViewRef?.invalidate()
    }

    // Layer switching (no paid styling or cloud Map ID)
    LaunchedEffect(state.mapLayerType, googleMapRef) {
        val gm = googleMapRef ?: return@LaunchedEffect
        gm.mapType = when (state.mapLayerType) {
            NokshaMapLayerType.HYBRID -> GoogleMap.MAP_TYPE_HYBRID
            NokshaMapLayerType.SATELLITE -> GoogleMap.MAP_TYPE_SATELLITE
            NokshaMapLayerType.OPEN_STREET_MAP -> GoogleMap.MAP_TYPE_NORMAL
            NokshaMapLayerType.TERRAIN -> GoogleMap.MAP_TYPE_TERRAIN
        }
    }

    // Debounced HD PDF tile update after map settles
    LaunchedEffect(
        viewportVersion,
        state.cachedPdfPath,
        state.sheetPoints,
        state.mapPoints,
        state.overlayAdjustment,
        state.isOverlayVisible,
        state.sheetInkStyle,
        googleMapRef,
        overlayViewRef,
    ) {
        val cb = currentHdTileCallback ?: return@LaunchedEffect
        val gm = googleMapRef ?: return@LaunchedEffect
        val ov = overlayViewRef ?: return@LaunchedEffect
        if (state.cachedPdfPath == null || !state.isGeoReferenced || !state.isOverlayVisible) return@LaunchedEffect
        val proj = gm.projection ?: return@LaunchedEffect
        val rect = renderer.computeVisibleBaseRect(
            viewWidth = ov.width.toFloat(),
            viewHeight = ov.height.toFloat(),
            toPixels = { gp, out ->
                val p = proj.toScreenLocation(LatLng(gp.latitude, gp.longitude))
                out.set(p.x, p.y)
            },
        ) ?: return@LaunchedEffect
        cb(rect[0], rect[1], rect[2], rect[3], rect[4], rect[5])
    }

    LaunchedEffect(state.mapMoveVersion, googleMapRef) {
        if (state.mapMoveVersion == 0) return@LaunchedEffect
        val gm = googleMapRef ?: return@LaunchedEffect
        val target = LatLng(state.mapCameraTarget.latitude, state.mapCameraTarget.longitude)
        val zoom = state.mapCameraZoom.toFloat().coerceIn(3f, 21f)
        gm.animateCamera(CameraUpdateFactory.newLatLngZoom(target, zoom), 240, null)
    }

    LaunchedEffect(state.mapResetOrientationVersion, googleMapRef) {
        if (state.mapResetOrientationVersion == 0) return@LaunchedEffect
        val gm = googleMapRef ?: return@LaunchedEffect
        val pos = CameraPosition.Builder(gm.cameraPosition).bearing(0f).tilt(0f).build()
        gm.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 200, null)
    }

    LaunchedEffect(state.fitToOverlayVersion, googleMapRef) {
        if (state.fitToOverlayVersion == 0) return@LaunchedEffect
        val gm = googleMapRef ?: return@LaunchedEffect
        val pts = state.allMapPointsForBounds
        if (pts.size >= 2) {
            val builder = LatLngBounds.builder()
            pts.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
            runCatching {
                gm.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), 120), 260, null)
            }
        } else if (pts.size == 1) {
            val p = pts.first()
            gm.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.latitude, p.longitude), 16.5f), 240, null)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                Lifecycle.Event.ON_START -> mapViewRef?.onStart()
                Lifecycle.Event.ON_STOP -> mapViewRef?.onStop()
                Lifecycle.Event.ON_DESTROY -> mapViewRef?.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            mainHandler.removeCallbacks(viewportUiRunnable)
            mainHandler.removeCallbacks(hdTileDebounceRunnable)
            isUiEmitScheduled = false
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapViewRef?.onPause()
            mapViewRef?.onStop()
            mapViewRef?.onDestroy()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val container = FrameLayout(ctx)
            val mv = MapView(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                onCreate(Bundle())
                onStart()
                onResume()
            }
            val overlayView = object : View(ctx) {
                init {
                    setWillNotDraw(false)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }

                override fun onDraw(canvas: Canvas) {
                    val gm = googleMapRef ?: return
                    val proj = gm.projection ?: return
                    val density = resources.displayMetrics.density
                    renderer.draw(
                        canvas = canvas,
                        viewWidth = width,
                        viewHeight = height,
                        density = density,
                        mapOrientationDeg = -gm.cameraPosition.bearing,
                        toPixels = { gp, out ->
                            val sp = proj.toScreenLocation(LatLng(gp.latitude, gp.longitude))
                            out.set(sp.x, sp.y)
                        },
                        metersToPixels = { meters ->
                            val center = gm.cameraPosition.target
                            val mPerPx = estimateMetersPerPixel(gm)
                            if (mPerPx > 0.001f) meters / mPerPx
                            else {
                                val cosLat = cos(Math.toRadians(center.latitude)).coerceAtLeast(0.05)
                                val dLon = meters / (111320.0 * cosLat)
                                val p1 = proj.toScreenLocation(center)
                                val p2 = proj.toScreenLocation(LatLng(center.latitude, center.longitude + dLon))
                                hypot((p2.x - p1.x).toDouble(), (p2.y - p1.y).toDouble()).toFloat()
                            }
                        },
                        scheduleRepaintDelayed = { delayMs -> postInvalidateDelayed(delayMs) },
                    )
                }

                override fun onTouchEvent(event: MotionEvent): Boolean {
                    val gm = googleMapRef ?: return false
                    val proj = gm.projection ?: return false
                    if (renderer.workspaceMode != MapWorkspaceMode.MEASURE || renderer.measureTool == MeasureTool.PAN_ZOOM) {
                        return false
                    }
                    return renderer.handleTouchEvent(
                        event = event,
                        density = resources.displayMetrics.density,
                        toPixels = { gp, out ->
                            val sp = proj.toScreenLocation(LatLng(gp.latitude, gp.longitude))
                            out.set(sp.x, sp.y)
                        },
                        fromPixels = { sx, sy ->
                            val ll = proj.fromScreenLocation(Point(sx.toInt(), sy.toInt()))
                            GeoPoint(ll.latitude, ll.longitude)
                        },
                        invalidateView = { invalidate() },
                    )
                }
            }

            container.addView(mv)
            container.addView(overlayView)
            mapViewRef = mv
            overlayViewRef = overlayView

            mv.getMapAsync { gm ->
                googleMapRef = gm
                gm.uiSettings.isZoomControlsEnabled = false
                gm.uiSettings.isCompassEnabled = false
                gm.uiSettings.isMyLocationButtonEnabled = false
                gm.uiSettings.isMapToolbarEnabled = false
                gm.uiSettings.isTiltGesturesEnabled = false
                gm.uiSettings.isRotateGesturesEnabled = true
                gm.uiSettings.isZoomGesturesEnabled = true
                gm.uiSettings.isScrollGesturesEnabled = true
                gm.isBuildingsEnabled = false
                gm.isIndoorEnabled = false
                gm.setMinZoomPreference(4f)
                gm.setMaxZoomPreference(21f)
                gm.mapType = when (state.mapLayerType) {
                    NokshaMapLayerType.HYBRID -> GoogleMap.MAP_TYPE_HYBRID
                    NokshaMapLayerType.SATELLITE -> GoogleMap.MAP_TYPE_SATELLITE
                    NokshaMapLayerType.OPEN_STREET_MAP -> GoogleMap.MAP_TYPE_NORMAL
                    NokshaMapLayerType.TERRAIN -> GoogleMap.MAP_TYPE_TERRAIN
                }
                val startTarget = LatLng(state.mapCameraTarget.latitude, state.mapCameraTarget.longitude)
                gm.moveCamera(CameraUpdateFactory.newLatLngZoom(startTarget, state.mapCameraZoom.toFloat().coerceIn(4f, 21f)))

                gm.setOnCameraMoveListener {
                    overlayView.invalidate()
                    if (!isUiEmitScheduled) {
                        isUiEmitScheduled = true
                        mainHandler.postDelayed(viewportUiRunnable, 85L)
                    }
                }
                gm.setOnCameraIdleListener {
                    overlayView.invalidate()
                    mainHandler.removeCallbacks(hdTileDebounceRunnable)
                    mainHandler.postDelayed(hdTileDebounceRunnable, 160L)
                    mainHandler.removeCallbacks(viewportUiRunnable)
                    isUiEmitScheduled = false
                    val target = gm.cameraPosition.target
                    currentViewportCallback?.invoke(
                        GeoPoint(target.latitude, target.longitude),
                        gm.cameraPosition.zoom.toDouble(),
                        estimateMetersPerPixel(gm),
                    )
                }

                // Expose single-tap listener directly on GoogleMap so taps ALWAYS fire cleanly in Measure mode
                gm.setOnMapClickListener { latLng ->
                    if (renderer.workspaceMode == MapWorkspaceMode.MEASURE && renderer.measureTool != MeasureTool.PAN_ZOOM) {
                        onTapGeoPoint(GeoPoint(latLng.latitude, latLng.longitude))
                    }
                }

                val handle = object : NokshaMapHandle {
                    override val mapCenterGeoPoint: GeoPoint
                        get() = gm.cameraPosition.target.let { GeoPoint(it.latitude, it.longitude) }
                    override val mapOrientationDeg: Float
                        get() = -gm.cameraPosition.bearing

                    override fun zoomInFast() {
                        gm.animateCamera(CameraUpdateFactory.zoomIn(), 120, null)
                    }

                    override fun zoomOutFast() {
                        gm.animateCamera(CameraUpdateFactory.zoomOut(), 120, null)
                    }
                }
                onMapHandleReady(handle)
                overlayView.invalidate()
            }
            container
        },
        update = {
            overlayViewRef?.invalidate()
        },
    )
}

private fun estimateMetersPerPixel(gm: GoogleMap): Float {
    val proj = gm.projection ?: return 0f
    val center = gm.cameraPosition.target
    val cosLat = cos(Math.toRadians(center.latitude)).coerceAtLeast(0.05)
    val deltaLon = 100.0 / (111320.0 * cosLat)
    val p1 = proj.toScreenLocation(center)
    val p2 = proj.toScreenLocation(LatLng(center.latitude, center.longitude + deltaLon))
    val px = hypot((p2.x - p1.x).toDouble(), (p2.y - p1.y).toDouble()).toFloat()
    return if (px > 0.01f) 100f / px else 0f
}
