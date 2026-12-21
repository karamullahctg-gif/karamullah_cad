package com.example.ui.components

import android.graphics.BlendMode
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.unit.dp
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

/**
 * Lightweight zero-recomposition bridge between [MapCanvasView]'s GPU-fast live camera
 * and [com.example.ui.PantographViewModel]. Keeps rapid +/- zoom taps compounding smoothly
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
    var lastCommittedCamera by remember { mutableStateOf<CameraState?>(null) }
    var viewportW by remember { mutableFloatStateOf(0f) }
    var viewportH by remember { mutableFloatStateOf(0f) }
    var animJob by remember { mutableStateOf<Job?>(null) }
    var activeZoomTarget by remember { mutableStateOf<CameraState?>(null) }
    var liveSnapPreview by remember { mutableStateOf<SubPixelCornerSnapper.SnapResult?>(null) }
    val latestLiveCamera by rememberUpdatedState(liveCamera)

    // Pin-pop expanding ripple animation state (read only in Draw phase)
    val activeSlotForPin = when (step) {
        AppStep.MAP_1 -> 1
        AppStep.MAP_2 -> 2
        AppStep.PANTOGRAPH -> -1
    }
    val activePinLayer = if (activeSlotForPin == 2) map2 else map1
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

    // Keep bridge in sync with exact live camera
    LaunchedEffect(liveCamera, cameraBridge) {
        cameraBridge?.liveCamera = liveCamera
    }

    fun computeFitScale(vw: Float, vh: Float, ref: MapLayer): Float {
        return if (ref.width > 0 && vw > 1f && vh > 1f) {
            minOf(vw / ref.width.toFloat(), vh / ref.height.toFloat())
        } else 0.5f
    }

    fun clampOffsets(cam: CameraState, vw: Float, vh: Float, ref: MapLayer): CameraState {
        if (vw <= 1f || vh <= 1f || ref.width <= 0 || ref.height <= 0) return cam
        val maxX = ref.width * cam.scale * 0.55f + vw * 0.35f
        val maxY = ref.height * cam.scale * 0.55f + vh * 0.35f
        return cam.copy(
            offsetX = cam.offsetX.coerceIn(-maxX, maxX),
            offsetY = cam.offsetY.coerceIn(-maxY, maxY),
        )
    }

    // Zero-allocation frame-paced log-scale glide (no Animatable object created per tap)
    fun animateLiveCameraTo(target: CameraState, durationMs: Int = 180, commitOnEnd: Boolean = false) {
        animJob?.cancel()
        activeZoomTarget = target
        val start = liveCamera
        val startScale = start.scale.coerceAtLeast(0.01f)
        val targetScale = target.scale.coerceAtLeast(0.01f)
        val startLnScale = ln(startScale)
        val targetLnScale = ln(targetScale)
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
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Interrupted smoothly by next touch or rapid compounding zoom tap
            }
        }
    }

    // Attach bridge callbacks so rapid +/- clicks accumulate smoothly & pinning reads exact on-screen position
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
                val fitScale = computeFitScale(viewportW, viewportH, ref)
                val minScale = (fitScale * 0.45f).coerceAtLeast(0.08f)
                val maxScale = (fitScale * 60f).coerceAtLeast(24f)
                val nextScale = (base.scale * factor).coerceIn(minScale, maxScale)
                val ratio = nextScale / base.scale.coerceAtLeast(0.001f)
                val target = clampOffsets(
                    CameraState(
                        scale = nextScale,
                        offsetX = base.offsetX * ratio,
                        offsetY = base.offsetY * ratio,
                    ),
                    viewportW,
                    viewportH,
                    ref,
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

    // Background live magnetic snap preview — zero main-thread lag, updates right as crosshair approaches a corner/line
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
    LaunchedEffect(step, camera) {
        if (step != lastSyncedStep) {
            animJob?.cancel()
            activeZoomTarget = null
            isGesturing = false
            lastSyncedStep = step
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
        // Smooth log-scale glide for Fit View, smart auto-focus, and external moves; snap for huge step loads
        if (liveCamera.scale > 0.02f && dScale < 4.0f) {
            animateLiveCameraTo(camera, durationMs = 175, commitOnEnd = false)
        } else {
            animJob?.cancel()
            activeZoomTarget = null
            liveCamera = camera
            cameraBridge?.liveCamera = camera
        }
    }

    val bitmapPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    val overlayPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = BlendMode.MULTIPLY
            } else {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
            }
        }
    }
    val badgeTextPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = with(density) { 12.dp.toPx() }
            isFakeBoldText = true
        }
    }
    val badgeFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val badgeStrokePaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = android.graphics.Color.WHITE
            strokeWidth = with(density) { 2.dp.toPx() }
        }
    }
    val drawMatrix = remember { Matrix() }
    val worldToScreenMatrix = remember { Matrix() }
    val m2ToScreenMatrix = remember { Matrix() }
    val tileSrcRect = remember { RectF() }
    val tileDstRect = remember { RectF() }
    val whiteMaskPaint = remember {
        Paint().apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.FILL
        }
    }
    val measureFillPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x2E008F63
            style = Paint.Style.FILL
        }
    }
    val measureStrokePaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF008F63.toInt()
            style = Paint.Style.STROKE
            strokeWidth = with(density) { 2.8.dp.toPx() }
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val measureHaloPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xDDFDFDFD.toInt()
            style = Paint.Style.STROKE
            strokeWidth = with(density) { 5.2.dp.toPx() }
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val measureDashPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0A2447.toInt()
            style = Paint.Style.STROKE
            strokeWidth = with(density) { 2.0.dp.toPx() }
            pathEffect = DashPathEffect(floatArrayOf(with(density) { 6.dp.toPx() }, with(density) { 5.dp.toPx() }), 0f)
        }
    }
    val measureLabelTextPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = with(density) { 11.5.dp.toPx() }
            isFakeBoldText = true
        }
    }
    val measureLabelBgPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE60A2447.toInt()
            style = Paint.Style.FILL
        }
    }
    val measurePath = remember { Path() }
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
                    // Interrupt any running inertia fling or zoom glide instantly on touch down
                    animJob?.cancel()
                    activeZoomTarget = null

                    val refLayer = if (currentStep == AppStep.MAP_2) currentMap2 else currentMap1
                    val vw = size.width.toFloat()
                    val vh = size.height.toFloat()
                    val fitScale = computeFitScale(vw, vh, refLayer)
                    val minScale = (fitScale * 0.4f).coerceAtLeast(0.08f)
                    val maxScale = (fitScale * 60f).coerceAtLeast(24f)
                    val viewCenterX = vw / 2f
                    val viewCenterY = vh / 2f

                    // Crop handle hit-test (corners resize, interior moves; outside pans/zooms map normally)
                    val initCrop = latestLiveCrop
                    var activeCropHandle = -1 // 0=TL, 1=TR, 2=BR, 3=BL, 4=MOVE
                    if (
                        latestCropMode &&
                        currentStep == AppStep.PANTOGRAPH &&
                        initCrop != null &&
                        currentMap1.width > 0 &&
                        currentMap1.height > 0
                    ) {
                        val camNow = latestLiveCamera
                        val bW = currentMap1.width.toFloat()
                        val bH = currentMap1.height.toFloat()
                        val sL = (initCrop.left - bW / 2f) * camNow.scale + viewCenterX + camNow.offsetX
                        val sT = (initCrop.top - bH / 2f) * camNow.scale + viewCenterY + camNow.offsetY
                        val sR = (initCrop.right - bW / 2f) * camNow.scale + viewCenterX + camNow.offsetX
                        val sB = (initCrop.bottom - bH / 2f) * camNow.scale + viewCenterY + camNow.offsetY
                        val hitR = with(density) { 28.dp.toPx() }
                        val dx = down.position.x
                        val dy = down.position.y
                        activeCropHandle = when {
                            hypot(dx - sL, dy - sT) <= hitR -> 0
                            hypot(dx - sR, dy - sT) <= hitR -> 1
                            hypot(dx - sR, dy - sB) <= hitR -> 2
                            hypot(dx - sL, dy - sB) <= hitR -> 3
                            dx in sL..sR && dy in sT..sB -> 4
                            else -> -1
                        }
                    }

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
                                val dScreenX = p.position.x - prevPos.x
                                val dScreenY = p.position.y - prevPos.y
                                prevPos = p.position
                                val s = latestLiveCamera.scale.coerceAtLeast(0.01f)
                                val dxBase = dScreenX / s
                                val dyBase = dScreenY / s
                                val minBase = (minPx / s).coerceIn(12f, minOf(bW, bH) * 0.5f)
                                cropWorking = when (activeCropHandle) {
                                    0 -> cropWorking.copy(
                                        left = (cropWorking.left + dxBase).coerceIn(0f, cropWorking.right - minBase),
                                        top = (cropWorking.top + dyBase).coerceIn(0f, cropWorking.bottom - minBase),
                                    )
                                    1 -> cropWorking.copy(
                                        right = (cropWorking.right + dxBase).coerceIn(cropWorking.left + minBase, bW),
                                        top = (cropWorking.top + dyBase).coerceIn(0f, cropWorking.bottom - minBase),
                                    )
                                    2 -> cropWorking.copy(
                                        right = (cropWorking.right + dxBase).coerceIn(cropWorking.left + minBase, bW),
                                        bottom = (cropWorking.bottom + dyBase).coerceIn(cropWorking.top + minBase, bH),
                                    )
                                    3 -> cropWorking.copy(
                                        left = (cropWorking.left + dxBase).coerceIn(0f, cropWorking.right - minBase),
                                        bottom = (cropWorking.bottom + dyBase).coerceIn(cropWorking.top + minBase, bH),
                                    )
                                    else -> {
                                        val w = cropWorking.right - cropWorking.left
                                        val h = cropWorking.bottom - cropWorking.top
                                        val nLeft = (cropWorking.left + dxBase).coerceIn(0f, (bW - w).coerceAtLeast(0f))
                                        val nTop = (cropWorking.top + dyBase).coerceIn(0f, (bH - h).coerceAtLeast(0f))
                                        CropRegionData(nLeft, nTop, nLeft + w, nTop + h)
                                    }
                                }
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
                                val nextOffsetX = dxFromCenter + (cam.offsetX - dxFromCenter) * scaleRatio + panChange.x
                                val nextOffsetY = dyFromCenter + (cam.offsetY - dyFromCenter) * scaleRatio + panChange.y
                                val updatedCam = clampOffsets(
                                    CameraState(nextScale, nextOffsetX, nextOffsetY),
                                    vw,
                                    vh,
                                    refLayer,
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
                        val vel = if (!hadMultiTouch) velocityTracker.calculateVelocity() else androidx.compose.ui.unit.Velocity.Zero
                        val speed = hypot(vel.x, vel.y)
                        if (!hadMultiTouch && speed > 200f) {
                            // Smooth exponential decay inertia fling after lifting finger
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
                                        val flingCam = clampOffsets(
                                            startCam.copy(offsetX = value.x, offsetY = value.y),
                                            vw,
                                            vh,
                                            refLayer,
                                        )
                                        liveCamera = flingCam
                                        cameraBridge?.liveCamera = flingCam
                                    }
                                } catch (_: kotlinx.coroutines.CancellationException) {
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
                        // Clean single tap -> detect double-tap animated zoom around tap point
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
                                clampOffsets(
                                    CameraState(
                                        scale = nextScale,
                                        offsetX = dxFromCenter + (cam.offsetX - dxFromCenter) * scaleRatio,
                                        offsetY = dyFromCenter + (cam.offsetY - dyFromCenter) * scaleRatio,
                                    ),
                                    vw,
                                    vh,
                                    refLayer,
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
            // Read liveCamera ONLY inside Draw phase so gestures run at full display refresh rate with zero recomposition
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
                        // Draw Map 1 as base reference layer (upgraded to razor-sharp High-DPI tile when zoomed)
                        val b1 = map1.tintedBitmap
                        if (b1 != null && map1.isVisible) {
                            overlayPaint.alpha = (map1.opacity * 255f).toInt().coerceIn(0, 255)
                            val t1 = highResTile?.takeIf {
                                it.slotNumber == map1.slotNumber && it.colorOption == map1.colorOption
                            }
                            if (t1 != null) {
                                // Clear only Map 1 rect on white canvas before crisp tile so no blurry halo remains
                                val sLeft = (t1.baseLeft - b1.width / 2f) * activeCam.scale + cx + activeCam.offsetX
                                val sTop = (t1.baseTop - b1.height / 2f) * activeCam.scale + cy + activeCam.offsetY
                                val sRight = (t1.baseRight - b1.width / 2f) * activeCam.scale + cx + activeCam.offsetX
                                val sBottom = (t1.baseBottom - b1.height / 2f) * activeCam.scale + cy + activeCam.offsetY
                                drawMatrix.reset()
                                drawMatrix.postTranslate(-b1.width / 2f, -b1.height / 2f)
                                drawMatrix.postScale(activeCam.scale, activeCam.scale)
                                drawMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
                                nc.drawBitmap(b1, drawMatrix, bitmapPaint.apply { alpha = overlayPaint.alpha })
                                nc.drawRect(sLeft, sTop, sRight, sBottom, whiteMaskPaint)

                                tileSrcRect.set(0f, 0f, t1.bitmap.width.toFloat(), t1.bitmap.height.toFloat())
                                tileDstRect.set(sLeft, sTop, sRight, sBottom)
                                drawMatrix.reset()
                                drawMatrix.setRectToRect(tileSrcRect, tileDstRect, Matrix.ScaleToFit.FILL)
                                nc.drawBitmap(t1.bitmap, drawMatrix, bitmapPaint.apply { alpha = overlayPaint.alpha })
                            } else {
                                drawMatrix.reset()
                                drawMatrix.postTranslate(-b1.width / 2f, -b1.height / 2f)
                                drawMatrix.postScale(activeCam.scale, activeCam.scale)
                                drawMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
                                nc.drawBitmap(b1, drawMatrix, overlayPaint)
                            }
                        }

                        // Build camera matrix for Map 1 coordinate space (reused per frame)
                        worldToScreenMatrix.reset()
                        if (b1 != null) {
                            worldToScreenMatrix.postTranslate(-b1.width / 2f, -b1.height / 2f)
                        }
                        worldToScreenMatrix.postScale(activeCam.scale, activeCam.scale)
                        worldToScreenMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
                        val worldToScreen = worldToScreenMatrix

                        // Draw Map 2 warped onto Map 1 (TPS rubber-sheet mesh or matrix, with crisp High-DPI tile)
                        val b2 = map2.tintedBitmap
                        if (b2 != null && map2.isVisible) {
                            overlayPaint.alpha = (map2.opacity * 255f).toInt().coerceIn(0, 255)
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
                                        paint = overlayPaint,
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
                                        paint = overlayPaint,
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
                                m2ToScreenMatrix.reset()
                                val m2ToScreen = m2ToScreenMatrix
                                if (align != null) {
                                    m2ToScreen.set(align)
                                    m2ToScreen.postConcat(worldToScreen)
                                } else {
                                    m2ToScreen.postTranslate(-b2.width / 2f, -b2.height / 2f)
                                    m2ToScreen.postScale(activeCam.scale, activeCam.scale)
                                    m2ToScreen.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
                                }

                                if (t2 != null) {
                                    // Map tile bitmap coordinates -> Map 2 base rect -> aligned screen coordinates
                                    tileSrcRect.set(0f, 0f, t2.bitmap.width.toFloat(), t2.bitmap.height.toFloat())
                                    tileDstRect.set(t2.baseLeft, t2.baseTop, t2.baseRight, t2.baseBottom)
                                    drawMatrix.reset()
                                    drawMatrix.setRectToRect(tileSrcRect, tileDstRect, Matrix.ScaleToFit.FILL)
                                    drawMatrix.postConcat(m2ToScreen)
                                    nc.drawBitmap(t2.bitmap, drawMatrix, overlayPaint)
                                } else {
                                    nc.drawBitmap(b2, m2ToScreen, overlayPaint)
                                }
                            }
                        }

                        // Draw any extra layers (+ আরও নকশা)
                        for (extra in extraLayers) {
                            val be = extra.tintedBitmap ?: continue
                            if (!extra.isVisible) continue
                            overlayPaint.alpha = (extra.opacity * 255f).toInt().coerceIn(0, 255)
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
                                    paint = overlayPaint,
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
                                drawMatrix.reset()
                                if (extraAlign != null) {
                                    drawMatrix.set(extraAlign)
                                    drawMatrix.postConcat(worldToScreen)
                                } else {
                                    drawMatrix.postTranslate(-be.width / 2f, -be.height / 2f)
                                    drawMatrix.postScale(activeCam.scale, activeCam.scale)
                                    drawMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
                                }
                                nc.drawBitmap(be, drawMatrix, overlayPaint)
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
                                fillPaint = badgeFillPaint,
                                strokePaint = badgeStrokePaint,
                                textPaint = badgeTextPaint,
                                radiusPx = 12.dp.toPx(),
                                outlierIndices = outlierIndices,
                            )
                        }
                    } else {
                        val active = if (step == AppStep.MAP_2) map2 else map1
                        val bmp = active.tintedBitmap
                        if (bmp != null) {
                            drawMatrix.reset()
                            drawMatrix.postTranslate(-bmp.width / 2f, -bmp.height / 2f)
                            drawMatrix.postScale(activeCam.scale, activeCam.scale)
                            drawMatrix.postTranslate(cx + activeCam.offsetX, cy + activeCam.offsetY)
                            bitmapPaint.alpha = (active.opacity * 255f).toInt().coerceIn(0, 255)
                            nc.drawBitmap(bmp, drawMatrix, bitmapPaint)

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
                                // Clear lower-res base pixels behind tile so no blurry halo shows through
                                nc.drawRect(screenLeft, screenTop, screenRight, screenBottom, whiteMaskPaint)

                                tileSrcRect.set(0f, 0f, tile.bitmap.width.toFloat(), tile.bitmap.height.toFloat())
                                tileDstRect.set(screenLeft, screenTop, screenRight, screenBottom)
                                drawMatrix.reset()
                                drawMatrix.setRectToRect(tileSrcRect, tileDstRect, Matrix.ScaleToFit.FILL)
                                nc.drawBitmap(tile.bitmap, drawMatrix, bitmapPaint)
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
                                fillPaint = badgeFillPaint,
                                strokePaint = badgeStrokePaint,
                                textPaint = badgeTextPaint,
                                radiusPx = 13.dp.toPx(),
                            )
                        }
                    }
                    // Draw live measurement overlay (distance polyline or area polygon + labels)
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
                            path = measurePath,
                            fillPaint = measureFillPaint,
                            haloPaint = measureHaloPaint,
                            strokePaint = measureStrokePaint,
                            dashPaint = measureDashPaint,
                            badgeFillPaint = badgeFillPaint,
                            badgeStrokePaint = badgeStrokePaint,
                            badgeTextPaint = badgeTextPaint,
                            labelBgPaint = measureLabelBgPaint,
                            labelTextPaint = measureLabelTextPaint,
                            vertexRadiusPx = 9.5.dp.toPx(),
                            pillPadH = 7.dp.toPx(),
                            pillPadV = 3.5.dp.toPx(),
                            pillCorner = 8.dp.toPx(),
                        )
                    }
                }

                // Draw bold high-contrast golden crosshair reticle
                if ((showCrosshair && step != AppStep.PANTOGRAPH) || measureModeEnabled) {
                    val hairlinePx = 2.6.dp.toPx()
                    val haloPx = 4.4.dp.toPx()
                    // Pin-pop expanding ripple burst when a point is just dropped
                    val pPt = pinPopPoint
                    if (
                        pPt != null &&
                        pinPopSlot == activeSlotForPin &&
                        pinPopProgress < 0.999f &&
                        activePinLayer.width > 0 &&
                        activePinLayer.height > 0
                    ) {
                        val px = (pPt.x - activePinLayer.width / 2f) * activeCam.scale + cx + activeCam.offsetX
                        val py = (pPt.y - activePinLayer.height / 2f) * activeCam.scale + cy + activeCam.offsetY
                        val p = pinPopProgress
                        val rippleR = (12.dp.toPx() + 26.dp.toPx() * p)
                        val rippleAlpha = (1f - p) * 0.85f
                        drawCircle(
                            color = activePinLayer.colorOption.composeColor.copy(alpha = rippleAlpha),
                            radius = rippleR,
                            center = Offset(px, py),
                            style = Stroke(width = (3.4.dp.toPx() * (1f - p * 0.6f)).coerceAtLeast(1f)),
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

                    // Dark outline backing keeps reticle lines crisp over both white paper and plot ink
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

                    // Live magnetic target preview: glowing guide line + emerald bullseye right on the exact corner/line center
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

                // Draw yellow Crop / Area Selection box locked smoothly to Map 1 base coordinates
                val activeCrop = liveCrop
                if (cropModeEnabled && activeCrop != null && step == AppStep.PANTOGRAPH && map1.width > 0 && map1.height > 0) {
                    val bW = map1.width.toFloat()
                    val bH = map1.height.toFloat()
                    val cL = ((activeCrop.left - bW / 2f) * activeCam.scale + cx + activeCam.offsetX).coerceIn(0f, viewW)
                    val cT = ((activeCrop.top - bH / 2f) * activeCam.scale + cy + activeCam.offsetY).coerceIn(0f, viewH)
                    val cR = ((activeCrop.right - bW / 2f) * activeCam.scale + cx + activeCam.offsetX).coerceIn(0f, viewW)
                    val cB = ((activeCrop.bottom - bH / 2f) * activeCam.scale + cy + activeCam.offsetY).coerceIn(0f, viewH)
                    val maskColor = if (cropHideOutside) PureWhite else Color(0x52FFB300)

                    // Outer mask bands (top, bottom, left, right)
                    if (cT > 0f) drawRect(maskColor, Offset(0f, 0f), androidx.compose.ui.geometry.Size(viewW, cT))
                    if (cB < viewH) drawRect(maskColor, Offset(0f, cB), androidx.compose.ui.geometry.Size(viewW, viewH - cB))
                    val midH = (cB - cT).coerceAtLeast(0f)
                    if (midH > 0f && cL > 0f) drawRect(maskColor, Offset(0f, cT), androidx.compose.ui.geometry.Size(cL, midH))
                    if (midH > 0f && cR < viewW) drawRect(maskColor, Offset(cR, cT), androidx.compose.ui.geometry.Size(viewW - cR, midH))

                    val rawL = (activeCrop.left - bW / 2f) * activeCam.scale + cx + activeCam.offsetX
                    val rawT = (activeCrop.top - bH / 2f) * activeCam.scale + cy + activeCam.offsetY
                    val rawR = (activeCrop.right - bW / 2f) * activeCam.scale + cx + activeCam.offsetX
                    val rawB = (activeCrop.bottom - bH / 2f) * activeCam.scale + cy + activeCam.offsetY
                    val boxSize = androidx.compose.ui.geometry.Size(
                        (rawR - rawL).coerceAtLeast(0f),
                        (rawB - rawT).coerceAtLeast(0f),
                    )
                    // Crisp dark outline + vivid amber frame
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

                    // 4 crisp corner drag handles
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
            }
        }
    }
}

private fun drawPinBadges(
    nativeCanvas: android.graphics.Canvas,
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

private fun drawMeasurementOverlay(
    nc: android.graphics.Canvas,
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
        if (kotlin.math.hypot(x2 - x1, y2 - y1) < 34f) continue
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
