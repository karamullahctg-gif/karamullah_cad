package com.example.ui.mapnoksha

import com.example.ui.common.OsmTileSources
import android.graphics.Canvas
import android.graphics.Color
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

private class OsmNokshaOverlay(
    val renderer: NokshaMapOverlayRenderer,
) : Overlay() {

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val projection = mapView.projection ?: return
        renderer.draw(
            canvas = canvas,
            viewWidth = mapView.width,
            viewHeight = mapView.height,
            density = mapView.resources.displayMetrics.density,
            mapOrientationDeg = mapView.mapOrientation,
            toPixels = { gp, out -> projection.toPixels(gp, out) },
            metersToPixels = { meters -> projection.metersToPixels(meters) },
            scheduleRepaintDelayed = { delayMs -> mapView.postInvalidateDelayed(delayMs) },
        )
    }

    override fun onTouchEvent(event: MotionEvent, mapView: MapView): Boolean {
        val projection = mapView.projection ?: return false
        return renderer.handleTouchEvent(
            event = event,
            density = mapView.resources.displayMetrics.density,
            toPixels = { gp, out -> projection.toPixels(gp, out) },
            fromPixels = { sx, sy ->
                val gp = projection.fromPixels(sx.toInt(), sy.toInt())
                GeoPoint(gp.latitude, gp.longitude)
            },
            invalidateView = { mapView.invalidate() },
        )
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        val projection = mapView.projection ?: return false
        return renderer.handleSingleTapConfirmed(e.x, e.y) { sx, sy ->
            val gp = projection.fromPixels(sx.toInt(), sy.toInt())
            GeoPoint(gp.latitude, gp.longitude)
        }
    }
}

/**
 * Free, keyless osmdroid fallback view (Esri World Imagery with gray placeholder rejection + OSM).
 * Shares the exact same NokshaMapOverlayRenderer and NokshaMapHandle as MapNokshaGoogleMapView.
 */
@Composable
fun MapNokshaOsmMapView(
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

    remember(context) {
        OsmTileSources.ensureConfigured(context)
        true
    }

    val renderer = remember {
        NokshaMapOverlayRenderer(
            onTapGeoPoint = onTapGeoPoint,
            onPlotVertexDragged = onPlotVertexDragged,
            onTapeVertexDragged = onTapeVertexDragged,
            onDragFinished = onDragFinished,
        )
    }
    val sheetOverlay = remember { OsmNokshaOverlay(renderer) }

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
        renderer.applyState(state)
        mapViewRef?.invalidate()
    }

    // Trigger debounced HD PDF tile update whenever map settles after zoom/pan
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
        val proj = mv.projection ?: return@LaunchedEffect
        if (state.cachedPdfPath == null || !state.isGeoReferenced || !state.isOverlayVisible) return@LaunchedEffect
        val rect = renderer.computeVisibleBaseRect(
            viewWidth = mv.width.toFloat(),
            viewHeight = mv.height.toFloat(),
            toPixels = { gp, out -> proj.toPixels(gp, out) },
        ) ?: return@LaunchedEffect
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

    val hdTileDebounceRunnable = remember { Runnable { viewportVersion++ } }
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

    fun makeHandle(mv: MapView): NokshaMapHandle = object : NokshaMapHandle {
        override val mapCenterGeoPoint: GeoPoint
            get() = mv.mapCenter.let { GeoPoint(it.latitude, it.longitude) }
        override val mapOrientationDeg: Float
            get() = mv.mapOrientation

        override fun zoomInFast() {
            val target = (mv.zoomLevelDouble + 1.0).coerceAtMost(mv.maxZoomLevel)
            mv.controller.zoomTo(target, 120L)
        }

        override fun zoomOutFast() {
            val target = (mv.zoomLevelDouble - 1.0).coerceAtLeast(mv.minZoomLevel)
            mv.controller.zoomTo(target, 120L)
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
                        if (!isUiEmitScheduled) {
                            isUiEmitScheduled = true
                            mainHandler.postDelayed(viewportUiRunnable, 85L)
                        }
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
                onMapHandleReady(makeHandle(this))
            }
        },
        update = { view ->
            if (mapViewRef !== view) {
                mapViewRef = view
                onMapHandleReady(makeHandle(view))
            }
        },
    )
}
