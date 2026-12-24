package com.example.ui.pantograph

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.model.AppStep
import com.example.model.CameraState
import com.example.model.CropRegionData
import com.example.model.FineTuneAdjust
import com.example.model.HighResTile
import com.example.model.MapLayer
import com.example.model.PointFData
import com.example.model.TransformMode
import com.example.processing.MeasurementResult
import com.example.processing.PantographTransform
import com.example.processing.SubPixelCornerSnapper
import com.example.processing.ThinPlateSplineWarp
import com.example.ui.theme.PureWhite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln

/**
 * Lightweight zero-recomposition bridge between [MapCanvasView]'s GPU-fast live camera
 * and [com.example.ui.pantograph.PantographViewModel]. Keeps rapid +/- zoom taps compounding smoothly
 * and guarantees pinned points land at the exact on-screen pixel even mid-glide.
 */
class LiveCameraBridge {
    @Volatile
    var liveCamera: CameraState = CameraState()

    @Volatile
    var cachedSnapCamera: CameraState? = null

    @Volatile
    var cachedSnapSlot: Int = -1

    @Volatile
    var cachedSnapResult: SubPixelCornerSnapper.SnapResult? = null

    internal var settleAndGetCallback: (() -> CameraState)? = null
    internal var zoomByCallback: ((Float) -> Unit)? = null
    internal var animateToCallback: ((CameraState, Int) -> Unit)? = null

    fun settleAndGetCamera(): CameraState = settleAndGetCallback?.invoke() ?: liveCamera

    fun zoomBy(factor: Float): Boolean {
        val cb = zoomByCallback ?: return false
        cb(factor)
        return true
    }

    fun animateTo(target: CameraState, durationMs: Int = 190): Boolean {
        val cb = animateToCallback ?: return false
        cb(target, durationMs)
        return true
    }

    fun getFreshSnapIfMatching(slot: Int, cam: CameraState): SubPixelCornerSnapper.SnapResult? {
        if (cachedSnapSlot != slot) return null
        val snapCam = cachedSnapCamera ?: return null
        val res = cachedSnapResult ?: return null
        val dScale = abs(cam.scale - snapCam.scale) / snapCam.scale.coerceAtLeast(0.01f)
        val dOff = hypot(cam.offsetX - snapCam.offsetX, cam.offsetY - snapCam.offsetY)
        return if (dScale < 0.002f && dOff < 0.8f) res else null
    }
}

/**
 * Interactive high-resolution Mouza map canvas.
 *
 * Strictly clipped via both Modifier.clipToBounds() and Canvas clipRect so zoomed maps
 * NEVER bleed over top headers, tabs, or bottom controls.
 */
@OptIn(FlowPreview::class)
@Composable
fun MapCanvasView(
    step: AppStep,
    mode: TransformMode,
    map1: MapLayer,
    map2: MapLayer,
    extraLayers: List<MapLayer>,
    camera: CameraState,
    highResTile: HighResTile?,
    secondaryHighResTile: HighResTile?,
    extraHighResTiles: Map<Int, HighResTile> = emptyMap(),
    fineTune: FineTuneAdjust,
    showCrosshair: Boolean,
    rubberSheetEnabled: Boolean,
    ransacProtectionEnabled: Boolean,
    outlierIndices: Set<Int> = emptySet(),
    measureModeEnabled: Boolean = false,
    measureResult: MeasurementResult? = null,
    cropModeEnabled: Boolean = false,
    cropHideOutside: Boolean = false,
    cropRegionBase: CropRegionData? = null,
    cornerSnapEnabled: Boolean = true,
    cameraBridge: LiveCameraBridge? = null,
    onCropRegionChanged: (CropRegionData) -> Unit = {},
    onViewportChanged: (Float, Float) -> Unit,
    onCameraChanged: (CameraState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentMap1 by rememberUpdatedState(map1)
    val currentMap2 by rememberUpdatedState(map2)
    val currentStep by rememberUpdatedState(step)
    val currentHighResTile by rememberUpdatedState(highResTile)
    val latestOnCameraChanged by rememberUpdatedState(onCameraChanged)
    val latestCropMode by rememberUpdatedState(cropModeEnabled)
    val latestOnCropChanged by rememberUpdatedState(onCropRegionChanged)

    var liveCrop by remember { mutableStateOf(cropRegionBase) }
    var isDraggingCrop by remember { mutableStateOf(false) }
    LaunchedEffect(cropRegionBase) {
        if (!isDraggingCrop) liveCrop = cropRegionBase
    }
    val latestLiveCrop by rememberUpdatedState(liveCrop)

    // Local GPU-fast camera state so pinch/pan runs directly in Draw phase without ViewModel/UI recomposition jank
    var liveCamera by remember { mutableStateOf(camera) }
    var isGesturing by remember { mutableStateOf(false) }
    var lastSyncedStep by remember { mutableStateOf(step) }
    var lastSyncedSlotKey by remember { mutableIntStateOf(if (step == AppStep.MAP_2) map2.slotNumber else map1.slotNumber) }
    var lastCommittedCamera by remember { mutableStateOf<CameraState?>(null) }
    var viewportW by remember { mutableFloatStateOf(0f) }
    var viewportH by remember { mutableFloatStateOf(0f) }
    var animJob by remember { mutableStateOf<Job?>(null) }
    var activeZoomTarget by remember { mutableStateOf<CameraState?>(null) }
    var liveSnapPreview by remember { mutableStateOf<SubPixelCornerSnapper.SnapResult?>(null) }
    val latestLiveCamera by rememberUpdatedState(liveCamera)

    // Pin-pop expanding ripple animation state (read only in Draw phase)
    val activeSlotForPin = when (step) {
        AppStep.MAP_1 -> map1.slotNumber
        AppStep.MAP_2 -> map2.slotNumber
        AppStep.PANTOGRAPH -> -1
    }
    val activePinLayer = if (step == AppStep.MAP_2) map2 else map1
    var prevPinCount by remember(activeSlotForPin) { mutableIntStateOf(activePinLayer.points.size) }
    var pinPopPoint by remember { mutableStateOf<PointFData?>(null) }
    var pinPopSlot by remember { mutableIntStateOf(-1) }
    var pinPopProgress by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(activeSlotForPin, activePinLayer.points.size) {
        val count = activePinLayer.points.size
        if (activeSlotForPin > 0 && count > prevPinCount && count > 0) {
            pinPopPoint = activePinLayer.points.last()
            pinPopSlot = activeSlotForPin
            pinPopProgress = 0f
            val startNanos = withFrameNanos { it }
            val durationNanos = 320_000_000L
            while (true) {
                val now = withFrameNanos { it }
                val raw = ((now - startNanos).toFloat() / durationNanos.toFloat()).coerceIn(0f, 1f)
                pinPopProgress = FastOutSlowInEasing.transform(raw)
                if (raw >= 1f) break
            }
        }
        prevPinCount = count
    }

    LaunchedEffect(liveCamera, cameraBridge) {
        cameraBridge?.liveCamera = liveCamera
    }

    fun animateLiveCameraTo(target: CameraState, durationMs: Int = 180, commitOnEnd: Boolean = false) {
        animJob?.cancel()
        activeZoomTarget = target
        val start = liveCamera
        val startLnScale = ln(start.scale.coerceAtLeast(0.01f))
        val targetLnScale = ln(target.scale.coerceAtLeast(0.01f))
        val durationNanos = durationMs.toLong() * 1_000_000L
        animJob = scope.launch {
            try {
                val startNanos = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    val raw = ((now - startNanos).toFloat() / durationNanos.toFloat()).coerceIn(0f, 1f)
                    val t = FastOutSlowInEasing.transform(raw)
                    val stepped = CameraState(
                        scale = exp(startLnScale + (targetLnScale - startLnScale) * t),
                        offsetX = start.offsetX + (target.offsetX - start.offsetX) * t,
                        offsetY = start.offsetY + (target.offsetY - start.offsetY) * t,
                    )
                    liveCamera = stepped
                    cameraBridge?.liveCamera = stepped
                    if (raw >= 1f) break
                }
                liveCamera = target
                cameraBridge?.liveCamera = target
                activeZoomTarget = null
                if (commitOnEnd) {
                    lastCommittedCamera = target
                    latestOnCameraChanged(target)
                }
            } catch (_: CancellationException) {
                // Interrupted smoothly by next touch or rapid compounding zoom tap
            }
        }
    }

    DisposableEffect(cameraBridge) {
        if (cameraBridge != null) {
            cameraBridge.settleAndGetCallback = {
                animJob?.cancel()
                activeZoomTarget = null
                isGesturing = false
                val exact = latestLiveCamera
                cameraBridge.liveCamera = exact
                lastCommittedCamera = exact
                exact
            }
            cameraBridge.zoomByCallback = { factor ->
                val ref = if (currentStep == AppStep.MAP_2) currentMap2 else currentMap1
                val base = activeZoomTarget ?: latestLiveCamera
                val fitScale = computeCanvasFitScale(viewportW, viewportH, ref)
                val minScale = (fitScale * 0.45f).coerceAtLeast(0.08f)
                val maxScale = (fitScale * 60f).coerceAtLeast(24f)
                val nextScale = (base.scale * factor).coerceIn(minScale, maxScale)
                val ratio = nextScale / base.scale.coerceAtLeast(0.001f)
                val target = clampCanvasOffsets(
                    CameraState(nextScale, base.offsetX * ratio, base.offsetY * ratio),
                    viewportW, viewportH, ref,
                )
                animateLiveCameraTo(target, durationMs = 155, commitOnEnd = true)
            }
            cameraBridge.animateToCallback = { target, durMs ->
                animateLiveCameraTo(target, durationMs = durMs, commitOnEnd = true)
            }
        }
        onDispose {
            if (cameraBridge != null) {
                cameraBridge.settleAndGetCallback = null
                cameraBridge.zoomByCallback = null
                cameraBridge.animateToCallback = null
            }
        }
    }

    // Background live magnetic snap preview
    val snapEnabledForStep = cornerSnapEnabled && showCrosshair && step != AppStep.PANTOGRAPH && activePinLayer.isLoaded
    LaunchedEffect(snapEnabledForStep, activeSlotForPin, activePinLayer.tintedBitmap, activePinLayer.width, activePinLayer.height) {
        if (!snapEnabledForStep) {
            liveSnapPreview = null
            cameraBridge?.cachedSnapSlot = -1
            cameraBridge?.cachedSnapResult = null
            return@LaunchedEffect
        }
        snapshotFlow { liveCamera }
            .debounce(36L)
            .collectLatest { cam ->
                val bmp = activePinLayer.tintedBitmap ?: return@collectLatest
                val rawPt = PantographTransform.screenCenterToImagePoint(
                    imgW = activePinLayer.width,
                    imgH = activePinLayer.height,
                    scale = cam.scale,
                    offsetX = cam.offsetX,
                    offsetY = cam.offsetY,
                )
                if (rawPt.x !in 0f..activePinLayer.width.toFloat() || rawPt.y !in 0f..activePinLayer.height.toFloat()) {
                    liveSnapPreview = null
                    return@collectLatest
                }
                val result = withContext(Dispatchers.Default) {
                    SubPixelCornerSnapper.snapToNearestCorner(
                        basePoint = rawPt,
                        baseBitmap = bmp,
                        highResTile = currentHighResTile,
                        slotNumber = activeSlotForPin,
                        screenScale = cam.scale,
                    )
                }
                liveSnapPreview = if (result.snapped) result else null
                cameraBridge?.cachedSnapSlot = activeSlotForPin
                cameraBridge?.cachedSnapCamera = cam
                cameraBridge?.cachedSnapResult = result
            }
    }

    // Sync external camera changes (step switch, Fit View, auto-match, smart focus)
    val activeSlotKey = if (step == AppStep.MAP_2) map2.slotNumber else map1.slotNumber
    LaunchedEffect(step, activeSlotKey, camera) {
        if (step != lastSyncedStep || activeSlotKey != lastSyncedSlotKey) {
            animJob?.cancel()
            activeZoomTarget = null
            isGesturing = false
            lastSyncedStep = step
            lastSyncedSlotKey = activeSlotKey
            lastCommittedCamera = null
            liveCamera = camera
            cameraBridge?.liveCamera = camera
            return@LaunchedEffect
        }
        if (isGesturing) return@LaunchedEffect
        val prevCommitted = lastCommittedCamera
        if (prevCommitted != null &&
            abs(camera.scale - prevCommitted.scale) < 1e-4f &&
            abs(camera.offsetX - prevCommitted.offsetX) < 0.25f &&
            abs(camera.offsetY - prevCommitted.offsetY) < 0.25f
        ) {
            return@LaunchedEffect
        }
        val dScale = abs(camera.scale - liveCamera.scale) / liveCamera.scale.coerceAtLeast(0.01f)
        val dOff = hypot(camera.offsetX - liveCamera.offsetX, camera.offsetY - liveCamera.offsetY)
        if (dScale < 0.002f && dOff < 0.5f) {
            liveCamera = camera
            cameraBridge?.liveCamera = camera
            return@LaunchedEffect
        }
        if (liveCamera.scale > 0.02f && dScale < 4.0f) {
            animateLiveCameraTo(camera, durationMs = 175, commitOnEnd = false)
        } else {
            animJob?.cancel()
            activeZoomTarget = null
            liveCamera = camera
            cameraBridge?.liveCamera = camera
        }
    }

    val paints = rememberMapCanvasPaints(density)
    val map2Filtered = remember(mode, ransacProtectionEnabled, map2.points, map1.points, map1.width, map1.height) {
        PantographTransform.filterInlierPairs(
            srcPoints = map2.points,
            dstPoints = map1.points,
            mode = mode,
            refWidthPx = map1.width,
            refHeightPx = map1.height,
            ransacProtectionEnabled = ransacProtectionEnabled,
        )
    }
    val map2TpsWarp = remember(mode, rubberSheetEnabled, map2Filtered, fineTune) {
        if (
            rubberSheetEnabled &&
            mode == TransformMode.MULTI_POINT &&
            map2Filtered.src.size >= ThinPlateSplineWarp.MIN_POINTS
        ) {
            ThinPlateSplineWarp.fit(
                srcPoints = map2Filtered.src,
                dstPoints = map2Filtered.dst,
                fineTune = fineTune,
            )
        } else null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureWhite)
            .clipToBounds()
            .testTag("map_canvas")
            .onSizeChanged { size ->
                viewportW = size.width.toFloat()
                viewportH = size.height.toFloat()
                onViewportChanged(size.width.toFloat(), size.height.toFloat())
            }
            .pointerInput(step) {
                var lastTapTimeMs = 0L
                var lastTapPos = Offset.Zero
                val doubleTapSlopPx = with(density) { 48.dp.toPx() }
                val touchSlopPx = viewConfiguration.touchSlop

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    animJob?.cancel()
                    activeZoomTarget = null

                    val refLayer = if (currentStep == AppStep.MAP_2) currentMap2 else currentMap1
                    val vw = size.width.toFloat()
                    val vh = size.height.toFloat()
                    val fitScale = computeCanvasFitScale(vw, vh, refLayer)
                    val minScale = (fitScale * 0.4f).coerceAtLeast(0.08f)
                    val maxScale = (fitScale * 60f).coerceAtLeast(24f)
                    val viewCenterX = vw / 2f
                    val viewCenterY = vh / 2f

                    val initCrop = latestLiveCrop
                    val activeCropHandle = if (
                        latestCropMode &&
                        currentStep == AppStep.PANTOGRAPH &&
                        initCrop != null &&
                        currentMap1.width > 0 &&
                        currentMap1.height > 0
                    ) {
                        hitTestCropHandle(
                            crop = initCrop,
                            cam = latestLiveCamera,
                            baseW = currentMap1.width.toFloat(),
                            baseH = currentMap1.height.toFloat(),
                            viewCenterX = viewCenterX,
                            viewCenterY = viewCenterY,
                            downX = down.position.x,
                            downY = down.position.y,
                            hitRadiusPx = with(density) { 28.dp.toPx() },
                        )
                    } else -1

                    if (activeCropHandle >= 0 && initCrop != null) {
                        isDraggingCrop = true
                        var prevPos = down.position
                        var switchedToMultiTouch = false
                        var cropWorking: CropRegionData = initCrop
                        val bW = currentMap1.width.toFloat()
                        val bH = currentMap1.height.toFloat()
                        val minPx = with(density) { 42.dp.toPx() }

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size > 1) {
                                switchedToMultiTouch = true
                                break
                            }
                            if (pressed.isNotEmpty()) {
                                val p = pressed.first()
                                cropWorking = applyCropDragDelta(
                                    current = cropWorking,
                                    handle = activeCropHandle,
                                    dScreenX = p.position.x - prevPos.x,
                                    dScreenY = p.position.y - prevPos.y,
                                    scale = latestLiveCamera.scale,
                                    baseW = bW,
                                    baseH = bH,
                                    minPx = minPx,
                                )
                                prevPos = p.position
                                liveCrop = cropWorking
                                p.consume()
                            }
                        } while (event.changes.any { it.pressed })

                        isDraggingCrop = false
                        if (!switchedToMultiTouch) {
                            latestOnCropChanged(cropWorking)
                            return@awaitEachGesture
                        }
                    }

                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    var pastTouchSlop = false
                    var totalZoomChange = 1f
                    var totalPanChange = Offset.Zero
                    var hadMultiTouch = false
                    var prevPressedCount = 1
                    var lastSinglePointerId = down.id
                    var lastUpTimeMs = down.uptimeMillis
                    var lastUpPos = down.position

                    do {
                        val event = awaitPointerEvent()
                        val pressedChanges = event.changes.filter { it.pressed }
                        val pressedCount = pressedChanges.size
                        if (pressedCount > 1) hadMultiTouch = true

                        if (pressedCount > 0) {
                            lastUpTimeMs = pressedChanges.first().uptimeMillis
                            lastUpPos = pressedChanges.first().position
                            if (pressedCount == 1) {
                                val p = pressedChanges.first()
                                if (prevPressedCount != 1 || p.id != lastSinglePointerId) {
                                    velocityTracker.resetTracking()
                                    lastSinglePointerId = p.id
                                }
                                velocityTracker.addPosition(p.uptimeMillis, p.position)
                            } else {
                                velocityTracker.resetTracking()
                            }
                        }
                        prevPressedCount = pressedCount

                        val canceled = event.changes.any { it.isConsumed }
                        if (!canceled) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (!pastTouchSlop) {
                                totalZoomChange *= zoomChange
                                totalPanChange += panChange
                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                val zoomMotion = abs(1f - totalZoomChange) * centroidSize
                                val panMotion = totalPanChange.getDistance()
                                if (zoomMotion > touchSlopPx || panMotion > touchSlopPx || pressedCount > 1) {
                                    pastTouchSlop = true
                                    isGesturing = true
                                }
                            }
                            if (pastTouchSlop && (zoomChange != 1f || panChange != Offset.Zero)) {
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val cam = latestLiveCamera
                                val nextScale = (cam.scale * zoomChange).coerceIn(minScale, maxScale)
                                val scaleRatio = nextScale / cam.scale.coerceAtLeast(0.001f)
                                val dxFromCenter = centroid.x - viewCenterX
                                val dyFromCenter = centroid.y - viewCenterY
                                val updatedCam = clampCanvasOffsets(
                                    CameraState(
                                        scale = nextScale,
                                        offsetX = dxFromCenter + (cam.offsetX - dxFromCenter) * scaleRatio + panChange.x,
                                        offsetY = dyFromCenter + (cam.offsetY - dyFromCenter) * scaleRatio + panChange.y,
                                    ),
                                    vw, vh, refLayer,
                                )
                                liveCamera = updatedCam
                                cameraBridge?.liveCamera = updatedCam
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (pastTouchSlop) {
                        val vel = if (!hadMultiTouch) velocityTracker.calculateVelocity() else Velocity.Zero
                        val speed = hypot(vel.x, vel.y)
                        if (!hadMultiTouch && speed > 200f) {
                            val startCam = latestLiveCamera
                            val decay = exponentialDecay<Offset>(frictionMultiplier = 2.6f)
                            animJob = scope.launch {
                                try {
                                    val offsetAnim = Animatable(
                                        initialValue = Offset(startCam.offsetX, startCam.offsetY),
                                        typeConverter = Offset.VectorConverter,
                                    )
                                    offsetAnim.animateDecay(
                                        initialVelocity = Offset(vel.x, vel.y),
                                        animationSpec = decay,
                                    ) {
                                        val flingCam = clampCanvasOffsets(
                                            startCam.copy(offsetX = value.x, offsetY = value.y),
                                            vw, vh, refLayer,
                                        )
                                        liveCamera = flingCam
                                        cameraBridge?.liveCamera = flingCam
                                    }
                                } catch (_: CancellationException) {
                                    // Interrupted by next touch
                                } finally {
                                    isGesturing = false
                                    val settled = latestLiveCamera
                                    cameraBridge?.liveCamera = settled
                                    lastCommittedCamera = settled
                                    latestOnCameraChanged(settled)
                                }
                            }
                        } else {
                            isGesturing = false
                            val settled = latestLiveCamera
                            cameraBridge?.liveCamera = settled
                            lastCommittedCamera = settled
                            latestOnCameraChanged(settled)
                        }
                    } else if (!hadMultiTouch) {
                        val dt = lastUpTimeMs - lastTapTimeMs
                        val dist = (lastUpPos - lastTapPos).getDistance()
                        if (dt in 40L..310L && dist <= doubleTapSlopPx) {
                            lastTapTimeMs = 0L
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val cam = latestLiveCamera
                            val targetCam = if (cam.scale >= fitScale * 1.9f) {
                                CameraState(scale = fitScale, offsetX = 0f, offsetY = 0f)
                            } else {
                                val nextScale = (cam.scale * 2.8f).coerceIn(minScale, maxScale)
                                val scaleRatio = nextScale / cam.scale.coerceAtLeast(0.001f)
                                val dxFromCenter = lastUpPos.x - viewCenterX
                                val dyFromCenter = lastUpPos.y - viewCenterY
                                clampCanvasOffsets(
                                    CameraState(
                                        scale = nextScale,
                                        offsetX = dxFromCenter + (cam.offsetX - dxFromCenter) * scaleRatio,
                                        offsetY = dyFromCenter + (cam.offsetY - dyFromCenter) * scaleRatio,
                                    ),
                                    vw, vh, refLayer,
                                )
                            }
                            animateLiveCameraTo(targetCam, durationMs = 195, commitOnEnd = true)
                        } else {
                            lastTapTimeMs = lastUpTimeMs
                            lastTapPos = lastUpPos
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val activeCam = liveCamera
            val viewW = size.width
            val viewH = size.height
            val cx = viewW / 2f
            val cy = viewH / 2f

            clipRect(0f, 0f, viewW, viewH) {
                drawRect(color = PureWhite)

                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    if (step == AppStep.PANTOGRAPH) {
                        drawPantographLayers(
                            nc = nc,
                            paints = paints,
                            mode = mode,
                            map1 = map1,
                            map2 = map2,
                            extraLayers = extraLayers,
                            activeCam = activeCam,
                            highResTile = highResTile,
                            secondaryHighResTile = secondaryHighResTile,
                            extraHighResTiles = extraHighResTiles,
                            fineTune = fineTune,
                            rubberSheetEnabled = rubberSheetEnabled,
                            ransacProtectionEnabled = ransacProtectionEnabled,
                            outlierIndices = outlierIndices,
                            map2TpsWarp = map2TpsWarp,
                            cx = cx,
                            cy = cy,
                            pinRadiusPx = 12.dp.toPx(),
                        )
                    } else {
                        drawSingleMapLayer(
                            nc = nc,
                            paints = paints,
                            active = if (step == AppStep.MAP_2) map2 else map1,
                            activeCam = activeCam,
                            highResTile = highResTile,
                            cx = cx,
                            cy = cy,
                            pinRadiusPx = 13.dp.toPx(),
                        )
                    }
                    val mRef = if (step == AppStep.MAP_2) map2 else map1
                    if (measureModeEnabled && measureResult != null && mRef.isLoaded && measureResult.vertices.isNotEmpty()) {
                        drawMeasurementOverlay(
                            nc = nc,
                            result = measureResult,
                            imgW = mRef.width,
                            imgH = mRef.height,
                            camera = activeCam,
                            viewCx = cx,
                            viewCy = cy,
                            path = paints.measurePath,
                            fillPaint = paints.measureFillPaint,
                            haloPaint = paints.measureHaloPaint,
                            strokePaint = paints.measureStrokePaint,
                            dashPaint = paints.measureDashPaint,
                            badgeFillPaint = paints.badgeFillPaint,
                            badgeStrokePaint = paints.badgeStrokePaint,
                            badgeTextPaint = paints.badgeTextPaint,
                            labelBgPaint = paints.measureLabelBgPaint,
                            labelTextPaint = paints.measureLabelTextPaint,
                            vertexRadiusPx = 9.5.dp.toPx(),
                            pillPadH = 7.dp.toPx(),
                            pillPadV = 3.5.dp.toPx(),
                            pillCorner = 8.dp.toPx(),
                        )
                    }
                }

                if ((showCrosshair && step != AppStep.PANTOGRAPH) || measureModeEnabled) {
                    drawCrosshairReticle(
                        viewW = viewW,
                        viewH = viewH,
                        cx = cx,
                        cy = cy,
                        step = step,
                        showCrosshair = showCrosshair,
                        cornerSnapEnabled = cornerSnapEnabled,
                        activeCam = activeCam,
                        activePinLayer = activePinLayer,
                        activeSlotForPin = activeSlotForPin,
                        pinPopPoint = pinPopPoint,
                        pinPopSlot = pinPopSlot,
                        pinPopProgress = pinPopProgress,
                        liveSnapPreview = liveSnapPreview,
                    )
                }

                val activeCrop = liveCrop
                if (cropModeEnabled && activeCrop != null && step == AppStep.PANTOGRAPH && map1.width > 0 && map1.height > 0) {
                    drawCropSelectionOverlay(
                        viewW = viewW,
                        viewH = viewH,
                        cx = cx,
                        cy = cy,
                        activeCam = activeCam,
                        activeCrop = activeCrop,
                        cropHideOutside = cropHideOutside,
                        baseW = map1.width.toFloat(),
                        baseH = map1.height.toFloat(),
                    )
                }
            }
        }
    }
}
