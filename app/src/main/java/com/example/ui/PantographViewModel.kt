package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ReportViewScope
import com.example.data.SessionHistoryRepository
import com.example.data.SurveyReportMetadata
import com.example.model.AlignRelationHint
import com.example.model.AppStep
import com.example.model.CameraState
import com.example.model.CropRegionData
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.FineTuneAdjust
import com.example.model.FineTunePrecision
import com.example.model.InkSettings
import com.example.model.MapColorOption
import com.example.model.MapLayer
import com.example.model.MapPlacementOption
import com.example.model.SavedSession
import com.example.model.TransformMode
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.processing.MeasureMode
import com.example.ui.components.LiveCameraBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class PantographViewModel(application: Application) : AndroidViewModel(application) {

    private val historyRepo = SessionHistoryRepository(application)
    private val _uiState = MutableStateFlow(
        PantographUiState(history = historyRepo.loadAll())
    )
    val uiState: StateFlow<PantographUiState> = _uiState.asStateFlow()

    private var reprocessJob: Job? = null
    private var lensJob: Job? = null
    val liveCameraBridge = LiveCameraBridge()

    private val tileController = PantographTileController(
        app = application,
        scope = viewModelScope,
        uiState = _uiState,
    )
    private val exportController = PantographExportController(
        app = application,
        scope = viewModelScope,
        uiState = _uiState,
    )
    private val layerProcessor = PantographLayerProcessor(
        app = application,
        scope = viewModelScope,
        uiState = _uiState,
        scheduleTileUpdate = { tileController.scheduleUpdate(it) },
    )
    private val pinController = PantographPinController(
        scope = viewModelScope,
        uiState = _uiState,
        liveCameraBridge = liveCameraBridge,
        scheduleTileUpdate = { tileController.scheduleUpdate(it) },
        onSelectStep = { selectStep(it) },
    )
    private val layerActions = PantographLayerActions(
        uiState = _uiState,
        scheduleTileUpdate = { tileController.scheduleUpdate(it) },
    )

    fun onViewportChanged(width: Float, height: Float) {
        if (width <= 1f || height <= 1f) return
        val prev = _uiState.value
        if (prev.viewportWidth == width && prev.viewportHeight == height) return
        _uiState.update { state ->
            state.copy(viewportWidth = width, viewportHeight = height)
        }
        tileController.scheduleUpdate(delayMs = 80)
    }

    fun toggleAlignHint() {
        var shouldRefreshTile = false
        _uiState.update { state ->
            val nextHint = if (state.alignHint == AlignRelationHint.OVERLAP) {
                AlignRelationHint.ADJACENT
            } else {
                AlignRelationHint.OVERLAP
            }
            var updated = state.copy(alignHint = nextHint)
            val shouldRefocus = updated.step == AppStep.MAP_2 &&
                updated.map2.isLoaded &&
                updated.map2.points.isEmpty() &&
                updated.map1.points.isNotEmpty()
            val statusMsg = if (shouldRefocus) {
                val cam = PantographFocusHelper.computeSmartFocusCameraForMap2(updated, 0)
                if (cam != null) {
                    updated = updated.copy(
                        layers = updated.layers.map {
                            if (it.slotNumber == 2) it.copy(camera = cam, hasInitialCamera = true) else it
                        },
                        highResTile = null,
                    )
                    shouldRefreshTile = true
                }
                if (nextHint == AlignRelationHint.OVERLAP) {
                    "ওভারল্যাপ মোড: একই জায়গায় নেওয়া হয়েছে"
                } else {
                    "পাশের সিট মোড: বিপরীত সীমানায় নেওয়া হয়েছে"
                }
            } else {
                if (nextHint == AlignRelationHint.OVERLAP) {
                    "স্মার্ট ফোকাস: ওভারল্যাপ (একই এলাকা)"
                } else {
                    "স্মার্ট ফোকাস: পাশের সিট (সীমানা জোড়া)"
                }
            }
            updated.copy(statusMessage = statusMsg)
        }
        if (shouldRefreshTile) {
            tileController.scheduleUpdate(delayMs = 35)
        }
    }

    fun toggleCornerSnap() {
        _uiState.update { state ->
            val next = !state.cornerSnapEnabled
            state.copy(
                cornerSnapEnabled = next,
                statusMessage = if (next) {
                    "সেন্টার/কর্নার স্ন্যাপ চালু (ক্রসিং, পিলার ও লাইনের মাঝখান)"
                } else {
                    "সেন্টার স্ন্যাপ বন্ধ (হুবহু ক্রসহেয়ারে বসবে)"
                },
            )
        }
    }

    fun loadUriIntoSlot(slotNumber: Int, uri: Uri) = layerProcessor.loadUriIntoSlot(slotNumber, uri)

    fun selectMode(mode: TransformMode) {
        _uiState.update { state ->
            val targetSlot = state.activeTargetLayer.slotNumber
            if (targetSlot >= 3) {
                val updatedLayers = state.layers.map { layer ->
                    if (layer.slotNumber == targetSlot) {
                        layer.copy(
                            alignMode = mode,
                            points = layer.points.take(mode.maxPoints),
                            anchorPoints = layer.anchorPoints.take(mode.maxPoints),
                        )
                    } else layer
                }
                state.copy(layers = updatedLayers, fineTune = FineTuneAdjust(), autoMatchSummary = null, autoMatchConfidence = null)
            } else {
                val trimmedLayers = state.layers.map { layer ->
                    if (layer.slotNumber <= 2) layer.copy(points = layer.points.take(mode.maxPoints)) else layer
                }
                state.copy(
                    mode = mode,
                    layers = trimmedLayers,
                    map1PinZooms = state.map1PinZooms.take(mode.maxPoints),
                    fineTune = FineTuneAdjust(),
                    autoMatchSummary = null,
                    autoMatchConfidence = null,
                )
            }
        }
    }

    fun selectStep(step: AppStep) {
        pinController.cancelPendingPin()
        _uiState.update { state ->
            val clearMeasure = (state.step == AppStep.MAP_2) != (step == AppStep.MAP_2)
            val clearedVertices = if (clearMeasure) emptyList() else state.measureVertices
            when (step) {
                AppStep.PANTOGRAPH -> {
                    if (!state.hasPantographCamera && state.map1.isLoaded) {
                        state.copy(
                            step = step,
                            pantographCamera = state.map1.camera,
                            hasPantographCamera = true,
                            measureVertices = clearedVertices,
                            highResTile = null,
                            secondaryHighResTile = null,
                            extraHighResTiles = emptyMap(),
                        )
                    } else {
                        state.copy(
                            step = step,
                            measureVertices = clearedVertices,
                            highResTile = null,
                            secondaryHighResTile = null,
                            extraHighResTiles = emptyMap(),
                        )
                    }
                }
                AppStep.MAP_2 -> {
                    val base = state.copy(
                        step = step,
                        measureVertices = clearedVertices,
                        highResTile = null,
                        secondaryHighResTile = null,
                        extraHighResTiles = emptyMap(),
                    )
                    val isPrimaryPair = base.activeTargetLayer.slotNumber == 2
                    val nextIdx = base.map2.points.size
                    val smartCam = if (
                        isPrimaryPair &&
                        base.map2.isLoaded &&
                        nextIdx < base.mode.maxPoints &&
                        base.map1.points.size > nextIdx
                    ) {
                        PantographFocusHelper.computeSmartFocusCameraForMap2(base, nextIdx)
                    } else null
                    if (smartCam != null) {
                        base.copy(
                            layers = base.layers.map {
                                if (it.slotNumber == 2) it.copy(camera = smartCam, hasInitialCamera = true) else it
                            },
                            statusMessage = "পয়েন্ট ${toBengaliDigits(nextIdx + 1)}-এর আনুমানিক জায়গায় নেওয়া হয়েছে",
                        )
                    } else base
                }
                AppStep.MAP_1 -> state.copy(step = step, highResTile = null, secondaryHighResTile = null, extraHighResTiles = emptyMap())
            }
        }
        tileController.scheduleUpdate(delayMs = 35)
    }

    fun selectLayerTab(slotNumber: Int) {
        val st = _uiState.value
        val targetLayer = st.activeTargetLayer
        val anchorLayer = st.activeAnchorLayer
        when {
            targetLayer.slotNumber >= 3 && slotNumber == targetLayer.slotNumber -> {
                selectStep(AppStep.MAP_2)
            }
            targetLayer.slotNumber >= 3 && slotNumber == anchorLayer.slotNumber -> {
                selectStep(AppStep.MAP_1)
            }
            slotNumber <= 1 -> {
                if (st.activeEditTargetSlot != 2) {
                    _uiState.update { it.copy(activeEditTargetSlot = 2) }
                }
                selectStep(AppStep.MAP_1)
            }
            slotNumber == 2 -> {
                if (st.activeEditTargetSlot != 2) {
                    _uiState.update { it.copy(activeEditTargetSlot = 2) }
                }
                selectStep(AppStep.MAP_2)
            }
            else -> {
                _uiState.update { it.copy(activeEditTargetSlot = slotNumber) }
                selectStep(AppStep.MAP_2)
            }
        }
    }

    fun swapMaps() {
        pinController.cancelPendingPin()
        _uiState.update { state ->
            if (state.layers.size < 2) return@update state
            val m1 = state.layers[0]
            val m2 = state.layers[1]
            val updated = state.layers.toMutableList().apply {
                this[0] = m2.copy(id = "map_1", slotNumber = 1, colorOption = m1.colorOption)
                this[1] = m1.copy(id = "map_2", slotNumber = 2, colorOption = m2.colorOption)
            }
            state.copy(
                layers = updated,
                map1PinZooms = emptyList(),
                highResTile = null,
                secondaryHighResTile = null,
                autoMatchSummary = null,
                autoMatchConfidence = null,
                fineTune = FineTuneAdjust(),
                statusMessage = "নকশা ১ ও নকশা ২ অদলবদল হয়েছে",
            )
        }
        layerProcessor.reprocessLayerColor(1)
        layerProcessor.reprocessLayerColor(2)
    }

    fun runAutoPantograph() = layerProcessor.runAutoPantograph()

    fun updateCamera(newCamera: CameraState) {
        _uiState.update { state ->
            when (state.step) {
                AppStep.PANTOGRAPH -> state.copy(
                    pantographCamera = newCamera,
                    hasPantographCamera = true,
                )
                AppStep.MAP_1, AppStep.MAP_2 -> {
                    val activeSlot = state.activeLayerForSingleView.slotNumber
                    state.copy(
                        layers = state.layers.map {
                            if (it.slotNumber == activeSlot) it.copy(camera = newCamera, hasInitialCamera = true) else it
                        }
                    )
                }
            }
        }
        tileController.scheduleUpdate(delayMs = 25)
    }

    fun zoomBy(factor: Float) {
        if (liveCameraBridge.zoomBy(factor)) return
        val state = _uiState.value
        val activeLayer = state.activeLayerForSingleView
        val current = if (state.step == AppStep.PANTOGRAPH) state.pantographCamera else activeLayer.camera
        val baseFit = if (activeLayer.width > 0 && state.viewportWidth > 1f) {
            minOf(state.viewportWidth / activeLayer.width, state.viewportHeight / activeLayer.height)
        } else 0.5f
        val minScale = (baseFit * 0.45f).coerceAtLeast(0.08f)
        val maxScale = (baseFit * 60f).coerceAtLeast(24f)
        val newScale = (current.scale * factor).coerceIn(minScale, maxScale)
        val ratio = newScale / current.scale.coerceAtLeast(0.001f)
        updateCamera(
            CameraState(
                scale = newScale,
                offsetX = current.offsetX * ratio,
                offsetY = current.offsetY * ratio,
            )
        )
    }

    fun fitCurrentView() {
        val state = _uiState.value
        val target = if (state.step == AppStep.PANTOGRAPH) state.map1 else state.activeLayerForSingleView
        if (!target.isLoaded) return
        val cam = PantographFocusHelper.computeFitCamera(target.width, target.height, state.viewportWidth, state.viewportHeight)
        if (!liveCameraBridge.animateTo(cam, 200)) {
            updateCamera(cam)
        }
    }

    fun pinCurrentCrosshairPoint() = pinController.pinCurrentCrosshairPoint()

    fun undoLastPoint() {
        val state = _uiState.value
        val targetSlot = state.activeTargetLayer.slotNumber
        val isChained = targetSlot >= 3
        _uiState.update { st ->
            when (st.step) {
                AppStep.PANTOGRAPH -> st
                AppStep.MAP_1 -> if (isChained) {
                    st.copy(
                        layers = st.layers.map {
                            if (it.slotNumber == targetSlot && it.anchorPoints.isNotEmpty()) {
                                it.copy(anchorPoints = it.anchorPoints.dropLast(1))
                            } else it
                        },
                        autoMatchSummary = null,
                        autoMatchConfidence = null,
                    )
                } else {
                    st.copy(
                        layers = st.layers.map {
                            if (it.slotNumber == 1 && it.points.isNotEmpty()) it.copy(points = it.points.dropLast(1)) else it
                        },
                        map1PinZooms = if (st.map1PinZooms.isNotEmpty()) st.map1PinZooms.dropLast(1) else st.map1PinZooms,
                        autoMatchSummary = null,
                        autoMatchConfidence = null,
                    )
                }
                AppStep.MAP_2 -> st.copy(
                    layers = st.layers.map {
                        if (it.slotNumber == targetSlot && it.points.isNotEmpty()) {
                            it.copy(points = it.points.dropLast(1))
                        } else it
                    },
                    autoMatchSummary = null,
                    autoMatchConfidence = null,
                )
            }
        }
    }

    fun resetCurrentPins() {
        _uiState.update { st ->
            val targetSlot = st.activeTargetLayer.slotNumber
            val isChained = targetSlot >= 3
            val updated = when (st.step) {
                AppStep.MAP_1 -> if (isChained) {
                    st.layers.map { if (it.slotNumber == targetSlot) it.copy(anchorPoints = emptyList()) else it }
                } else {
                    st.layers.map {
                        when (it.slotNumber) {
                            1 -> it.copy(points = emptyList())
                            2 -> it.copy(anchorPoints = emptyList())
                            else -> it
                        }
                    }
                }
                AppStep.MAP_2 -> st.layers.map {
                    if (it.slotNumber == targetSlot) it.copy(points = emptyList()) else it
                }
                AppStep.PANTOGRAPH -> PantographPlacementHelper.resetPointsForSlot(st.layers, targetSlot)
            }
            st.copy(
                layers = updated,
                map1PinZooms = if (!isChained && (st.step == AppStep.MAP_1 || st.step == AppStep.PANTOGRAPH)) emptyList() else st.map1PinZooms,
                fineTune = FineTuneAdjust(),
                autoMatchSummary = null,
                autoMatchConfidence = null,
                step = if (st.step == AppStep.PANTOGRAPH) AppStep.MAP_1 else st.step,
                statusMessage = "পয়েন্ট রিসেট করা হয়েছে",
            )
        }
    }

    fun changeLayerColor(slotNumber: Int, color: MapColorOption) {
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == slotNumber) it.copy(colorOption = color) else it
                },
                activeColorSheetSlot = null,
            )
        }
        layerProcessor.reprocessLayerColor(slotNumber)
    }

    fun toggleLayerVisibility(slotNumber: Int) {
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == slotNumber) it.copy(isVisible = !it.isVisible) else it
                }
            )
        }
    }

    fun updateLayerOpacity(slotNumber: Int, opacity: Float) {
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == slotNumber) it.copy(opacity = opacity.coerceIn(0.1f, 1f)) else it
                }
            )
        }
    }

    fun setCrossfadeBalance(balance: Float) {
        val clamped = balance.coerceIn(0f, 1f)
        val opacity1 = if (clamped <= 0.5f) 1f else ((1f - clamped) * 2f).coerceIn(0f, 1f)
        val opacity2 = if (clamped >= 0.5f) 1f else (clamped * 2f).coerceIn(0f, 1f)
        _uiState.update { st ->
            st.copy(
                crossfadeBalance = clamped,
                layers = st.layers.map { layer ->
                    when (layer.slotNumber) {
                        1 -> layer.copy(opacity = opacity1, isVisible = true)
                        2 -> layer.copy(opacity = opacity2, isVisible = true)
                        else -> layer
                    }
                },
            )
        }
    }

    fun updateInkSettings(newSettings: InkSettings, reprocess: Boolean) {
        _uiState.update { it.copy(inkSettings = newSettings) }
        if (!reprocess) return
        reprocessJob?.cancel()
        reprocessJob = viewModelScope.launch {
            delay(180)
            layerProcessor.reprocessAllLoadedLayers()
        }
    }

    fun updateLayerLensDistortion(slotNumber: Int, k1: Float, k2: Float) {
        val clampedK1 = k1.coerceIn(-0.45f, 0.45f)
        val clampedK2 = k2.coerceIn(-0.25f, 0.25f)
        _uiState.update { st ->
            st.copy(
                layers = st.layers.map {
                    if (it.slotNumber == slotNumber) it.copy(lensK1 = clampedK1, lensK2 = clampedK2) else it
                }
            )
        }
        lensJob?.cancel()
        lensJob = viewModelScope.launch {
            delay(140)
            layerProcessor.reprocessLayerColor(slotNumber)
        }
    }

    fun setFineTunePrecision(precision: FineTunePrecision) = _uiState.update { it.copy(fineTunePrecision = precision) }
    fun toggleSplitFineTuneScale() = _uiState.update { it.copy(splitFineTuneScale = !it.splitFineTuneScale) }

    fun nudgeFineTune(
        dx: Float = 0f,
        dy: Float = 0f,
        dScaleX: Float = 0f,
        dScaleY: Float = 0f,
        dRot: Float = 0f,
    ) {
        _uiState.update { st ->
            val updated = PantographFocusHelper.computeNudgedFineTune(st, dx, dy, dScaleX, dScaleY, dRot)
            st.copy(
                fineTune = updated,
                autoMatchSummary = null,
                autoMatchConfidence = null,
            )
        }
        tileController.scheduleUpdate(delayMs = 95)
    }

    fun resetFineTune() {
        _uiState.update { it.copy(fineTune = FineTuneAdjust(), secondaryHighResTile = null) }
        tileController.scheduleUpdate(delayMs = 80)
    }

    fun saveCurrentSession() {
        val st = _uiState.value
        if (!st.map1.isLoaded) return
        val session = SavedSession(
            id = UUID.randomUUID().toString(),
            timestampMillis = System.currentTimeMillis(),
            map1Name = st.map1.fileName.ifBlank { "নকশা ১" },
            map2Name = st.map2.fileName.ifBlank { "নকশা ২" },
            mode = st.mode,
            map1ColorId = st.map1.colorOption.id,
            map2ColorId = st.map2.colorOption.id,
            map1Points = st.map1.points,
            map2Points = st.map2.points,
            map1Uri = st.map1.sourceUri?.toString(),
            map2Uri = st.map2.sourceUri?.toString(),
            map1Asset = st.map1.bundledAssetName,
            map2Asset = st.map2.bundledAssetName,
        )
        viewModelScope.launch(Dispatchers.IO) {
            historyRepo.save(session)
            val all = historyRepo.loadAll()
            _uiState.update { it.copy(history = all, statusMessage = "সেশন ইতিহাসে সংরক্ষণ হয়েছে") }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            historyRepo.delete(sessionId)
            _uiState.update { it.copy(history = historyRepo.loadAll()) }
        }
    }

    fun exportPng() = exportController.exportPng()
    fun exportHybridPdf() = exportController.exportHybridPdf()
    fun dismissPdfExportDialog() = _uiState.update { it.copy(lastPdfExport = null) }
    fun setShowScaleDialog(show: Boolean) = _uiState.update { it.copy(showScaleDialog = show) }
    fun setShowQualityReportDialog(show: Boolean) = _uiState.update { it.copy(showQualityReportDialog = show) }

    fun toggleRubberSheet() {
        _uiState.update { st ->
            val next = !st.rubberSheetEnabled
            val count = minOf(st.map1.points.size, st.map2.points.size)
            val msg = when {
                !next -> "রাবার-শিটিং (TPS) বন্ধ করা হয়েছে"
                st.mode != TransformMode.MULTI_POINT || count < 5 ->
                    "রাবার-শিটিং চালু — কার্যকর করতে '৫+ পয়েন্ট' মোডে অন্তত ৫টি পয়েন্ট দিন"
                else -> "রাবার-শিটিং (TPS) চালু — কাগজের ভাঁজ অনুযায়ী দাগ সোজা করা হয়েছে"
            }
            st.copy(rubberSheetEnabled = next, statusMessage = msg)
        }
    }

    fun toggleRansacProtection() {
        _uiState.update { st ->
            val next = !st.ransacProtectionEnabled
            val msg = if (next) {
                "RANSAC অটো-সুরক্ষা চালু — ভুল পয়েন্ট স্বয়ংক্রিয়ভাবে বাদ রাখা হবে"
            } else {
                "RANSAC অটো-সুরক্ষা বন্ধ — সব পয়েন্ট ধরে মেলানো হবে"
            }
            st.copy(ransacProtectionEnabled = next, secondaryHighResTile = null, statusMessage = msg)
        }
        tileController.scheduleUpdate(delayMs = 50)
    }

    fun removeOutlierPoints(indicesToRemove: Set<Int>) = pinController.removeOutlierPoints(indicesToRemove)

    fun toggleMeasureMode() {
        _uiState.update { st ->
            val next = !st.measureModeEnabled
            st.copy(
                measureModeEnabled = next,
                showFineTuneSheet = if (next) false else st.showFineTuneSheet,
                statusMessage = if (next) "মাপ মোড চালু — ক্রসহেয়ার কোণায় রেখে পয়েন্ট বসান" else null,
            )
        }
    }

    fun setMeasureMode(mode: MeasureMode) = _uiState.update { it.copy(measureMode = mode) }
    fun addMeasureVertexAtCrosshair() = pinController.addMeasureVertexAtCrosshair()
    fun undoMeasureVertex() = _uiState.update { st ->
        if (st.measureVertices.isEmpty()) st else st.copy(measureVertices = st.measureVertices.dropLast(1))
    }
    fun clearMeasureVertices() = _uiState.update { it.copy(measureVertices = emptyList()) }

    fun saveMapScales(scale1: Float?, scale2: Float?) {
        _uiState.update { st ->
            val updatedLayers = st.layers.map { layer ->
                when (layer.slotNumber) {
                    1 -> layer.copy(scaleInchesPerMile = scale1, scaleAutoDetected = false)
                    2 -> layer.copy(scaleInchesPerMile = scale2, scaleAutoDetected = false)
                    else -> layer
                }
            }
            val msg = "স্কেল সংরক্ষিত: নকশা ১ = ${formatMouzaScaleShort(scale1)}, নকশা ২ = ${formatMouzaScaleShort(scale2)}"
            st.copy(layers = updatedLayers, statusMessage = msg)
        }
    }

    fun openAddMapDialog(slotNumber: Int? = null) {
        val target = slotNumber ?: when {
            !_uiState.value.map2.isLoaded -> 2
            else -> (_uiState.value.layers.maxOfOrNull { it.slotNumber } ?: 2) + 1
        }
        val currentScale = _uiState.value.layers
            .firstOrNull { it.slotNumber == target }
            ?.scaleInchesPerMile
            ?: DEFAULT_MOUZA_SCALE_INCHES
        _uiState.update {
            it.copy(pendingPickerSlot = target, pendingPickerScale = currentScale, showAddMapDialog = true)
        }
    }

    fun openSetupDialog(slotNumber: Int? = null) = layerActions.openSetupDialog(slotNumber)
    fun dismissSetupDialog() = layerActions.dismissSetupDialog()
    fun applyMap1Scale(scale: Float?) = layerActions.applyMap1Scale(scale)
    fun applyLayerSetup(
        slotNumber: Int,
        scale: Float?,
        anchorSlot: Int,
        placement: MapPlacementOption,
        alignMode: TransformMode,
        goToManualPins: Boolean,
    ) = layerActions.applyLayerSetup(slotNumber, scale, anchorSlot, placement, alignMode, goToManualPins)
    fun editLayerPoints(slotNumber: Int) = layerActions.editLayerPoints(slotNumber)
    fun resetLayerPoints(slotNumber: Int) = layerActions.resetLayerPoints(slotNumber)
    fun removeLayer(slotNumber: Int) = layerActions.removeLayer(slotNumber)

    fun setPendingPickerScale(scale: Float) = _uiState.update { it.copy(pendingPickerScale = scale) }
    fun dismissAddMapDialog() = _uiState.update { it.copy(showAddMapDialog = false) }
    fun openColorSheet(slotNumber: Int) = _uiState.update { it.copy(activeColorSheetSlot = slotNumber) }
    fun dismissColorSheet() = _uiState.update { it.copy(activeColorSheetSlot = null) }
    fun setShowHistory(show: Boolean) = _uiState.update { it.copy(showHistoryDialog = show) }
    fun setShowHelp(show: Boolean) = _uiState.update { it.copy(showHelpDialog = show) }
    fun setShowInkSheet(show: Boolean) = _uiState.update { it.copy(showInkSheet = show) }
    fun setShowFineTuneSheet(show: Boolean) = _uiState.update { it.copy(showFineTuneSheet = show) }
    fun toggleFullScreenCanvas() = _uiState.update { it.copy(isFullScreenCanvas = !it.isFullScreenCanvas) }

    fun toggleCropMode() {
        _uiState.update { st ->
            if (!st.cropModeEnabled) {
                val region = st.cropRegionBase ?: PantographFocusHelper.computeCenteredCropRegion(st)
                st.copy(
                    cropModeEnabled = true,
                    cropRegionBase = region,
                    measureModeEnabled = false,
                    statusMessage = "হলুদ বক্সটি টেনে নির্দিষ্ট দাগের ওপর রাখুন ও সাইজ ঠিক করুন",
                )
            } else {
                st.copy(cropModeEnabled = false, cropHideOutside = false)
            }
        }
    }

    fun bringCropBoxHere() {
        _uiState.update { st ->
            val centered = PantographFocusHelper.computeCenteredCropRegion(st) ?: return@update st
            st.copy(cropModeEnabled = true, cropRegionBase = centered, statusMessage = "ক্রপ বক্স বর্তমান জুম অংশে আনা হয়েছে")
        }
    }

    fun toggleCropHideOutside() {
        _uiState.update { st ->
            val next = !st.cropHideOutside
            st.copy(
                cropHideOutside = next,
                statusMessage = if (next) "বক্সের বাইরের অংশ লুকানো হয়েছে" else "বক্সের বাইরের অংশ হালকা দেখানো হচ্ছে",
            )
        }
    }

    fun updateCropRegionBase(region: CropRegionData) = _uiState.update { it.copy(cropRegionBase = region) }
    fun clearCropRegion() = _uiState.update {
        it.copy(cropModeEnabled = false, cropHideOutside = false, cropRegionBase = null)
    }

    fun openReportDialog(preferredScope: ReportViewScope? = null) {
        val st = _uiState.value
        if (!st.map1.isLoaded) return
        val chosen = preferredScope ?: when {
            st.cropModeEnabled && st.cropRegionBase != null -> ReportViewScope.CROPPED
            st.pantographCamera.scale > 1.15f -> ReportViewScope.VISIBLE_ZOOM
            else -> ReportViewScope.FULL_MAP
        }
        _uiState.update {
            it.copy(showReportDialog = true, reportScope = chosen, reportResult = null, isGeneratingReport = true)
        }
        exportController.regenerateReport(chosen, st.reportMetadata)
    }

    fun setReportScope(scope: ReportViewScope) {
        val st = _uiState.value
        _uiState.update { it.copy(reportScope = scope, isGeneratingReport = true) }
        exportController.regenerateReport(scope, st.reportMetadata)
    }

    fun updateReportMetadata(metadata: SurveyReportMetadata) {
        val st = _uiState.value
        _uiState.update { it.copy(reportMetadata = metadata, isGeneratingReport = true) }
        exportController.regenerateReport(st.reportScope, metadata)
    }

    fun dismissReportDialog() = _uiState.update { it.copy(showReportDialog = false) }
    fun downloadCurrentReport() = exportController.downloadCurrentReport()
    fun setShowExportSheet(show: Boolean) = _uiState.update { it.copy(showExportSheet = show) }
    fun exportSingleLayerOriginal(layer: MapLayer, shareToWhatsApp: Boolean) =
        exportController.exportSingleLayerOriginal(layer, shareToWhatsApp)
    fun exportFullBundle(shareToWhatsApp: Boolean) = exportController.exportFullBundle(shareToWhatsApp)
    fun exportHybridPdfDirectWhatsApp() = exportController.exportHybridPdfDirectWhatsApp()
    fun clearMessages() = _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
}
