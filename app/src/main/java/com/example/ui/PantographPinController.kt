package com.example.ui

import com.example.model.AppStep
import com.example.model.CameraState
import com.example.model.FineTuneAdjust
import com.example.model.PointFData
import com.example.model.TransformMode
import com.example.model.toBengaliDigits
import com.example.processing.PantographTransform
import com.example.processing.SubPixelCornerSnapper
import com.example.ui.components.LiveCameraBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PantographPinController(
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<PantographUiState>,
    private val liveCameraBridge: LiveCameraBridge,
    private val scheduleTileUpdate: (Long) -> Unit,
    private val onSelectStep: (AppStep) -> Unit,
) {
    private var pinJob: Job? = null

    fun cancelPendingPin() {
        pinJob?.cancel()
    }

    fun pinCurrentCrosshairPoint() {
        val initial = uiState.value
        if (initial.step == AppStep.PANTOGRAPH) return
        val isAnchorSide = initial.step == AppStep.MAP_1
        val targetSlot = if (isAnchorSide) initial.activeAnchorLayer.slotNumber else initial.activeTargetLayer.slotNumber
        val layer = initial.layers.firstOrNull { it.slotNumber == targetSlot } ?: return
        if (!layer.isLoaded) {
            uiState.update { it.copy(pendingPickerSlot = targetSlot, showAddMapDialog = true) }
            return
        }
        val activeMode = initial.activeEditMode
        val minPoints = activeMode.pointCount
        val maxPoints = activeMode.maxPoints
        val existingPts = if (isAnchorSide) initial.activeAnchorDisplayPoints else initial.activeTargetLayer.points
        if (existingPts.size >= maxPoints) {
            if (isAnchorSide) onSelectStep(AppStep.MAP_2) else onSelectStep(AppStep.PANTOGRAPH)
            return
        }
        if (pinJob?.isActive == true) return

        val exactCam = liveCameraBridge.settleAndGetCamera()
        val imagePt = PantographTransform.screenCenterToImagePoint(
            imgW = layer.width,
            imgH = layer.height,
            scale = exactCam.scale,
            offsetX = exactCam.offsetX,
            offsetY = exactCam.offsetY,
        )
        val rawClampedPt = PointFData(
            x = imagePt.x.coerceIn(0f, layer.width.toFloat()),
            y = imagePt.y.coerceIn(0f, layer.height.toFloat()),
        )

        val cachedFreshSnap = if (initial.cornerSnapEnabled) {
            liveCameraBridge.getFreshSnapIfMatching(targetSlot, exactCam)
        } else null

        if (!initial.cornerSnapEnabled || layer.tintedBitmap == null || cachedFreshSnap != null) {
            commitPinnedPoint(targetSlot, exactCam, rawClampedPt, cachedFreshSnap, minPoints, maxPoints)
        } else {
            val bmp = layer.tintedBitmap
            val tile = initial.highResTile
            pinJob = scope.launch {
                val computed = withContext(Dispatchers.Default) {
                    SubPixelCornerSnapper.snapToNearestCorner(
                        basePoint = rawClampedPt,
                        baseBitmap = bmp,
                        highResTile = tile,
                        slotNumber = targetSlot,
                        screenScale = exactCam.scale,
                    )
                }
                commitPinnedPoint(targetSlot, exactCam, rawClampedPt, computed, minPoints, maxPoints)
            }
        }
    }

    private fun commitPinnedPoint(
        targetSlot: Int,
        exactCam: CameraState,
        rawClampedPt: PointFData,
        snapResult: SubPixelCornerSnapper.SnapResult?,
        minPoints: Int,
        maxPoints: Int,
    ) {
        val clampedPt = snapResult?.point ?: rawClampedPt
        var cameraMovedOrStepChanged = false

        uiState.update { st ->
            if (st.step == AppStep.PANTOGRAPH) return@update st
            val isEditingAnchorSide = st.step == AppStep.MAP_1
            val pairTarget = st.activeTargetLayer
            val isPairSlot2 = pairTarget.slotNumber == 2
            val prevPts = if (isEditingAnchorSide) st.activeAnchorDisplayPoints else pairTarget.points
            if (prevPts.size >= maxPoints) return@update st
            val newPoints = prevPts + clampedPt

            var updatedLayers = st.layers.map { layer ->
                when {
                    isEditingAnchorSide && isPairSlot2 && layer.slotNumber == 1 ->
                        layer.copy(points = newPoints, camera = exactCam)
                    isEditingAnchorSide && isPairSlot2 && layer.slotNumber == 2 ->
                        layer.copy(anchorPoints = newPoints)
                    isEditingAnchorSide && !isPairSlot2 && layer.slotNumber == pairTarget.slotNumber ->
                        layer.copy(anchorPoints = newPoints)
                    isEditingAnchorSide && !isPairSlot2 && layer.slotNumber == targetSlot ->
                        layer.copy(camera = exactCam)
                    !isEditingAnchorSide && layer.slotNumber == pairTarget.slotNumber ->
                        layer.copy(points = newPoints, camera = exactCam)
                    else -> layer
                }
            }
            val updatedPinZooms = if (isEditingAnchorSide && isPairSlot2) {
                st.map1PinZooms + exactCam.scale
            } else st.map1PinZooms

            val snapSuffix = if (snapResult != null && snapResult.snapped) {
                val kindLabel = when (snapResult.kind) {
                    SubPixelCornerSnapper.SnapKind.JUNCTION_CENTER -> "ক্রসিং/কোণার কেন্দ্র"
                    SubPixelCornerSnapper.SnapKind.PILLAR_CENTER -> "পিলার/বৃত্তের কেন্দ্র"
                    SubPixelCornerSnapper.SnapKind.LINE_CENTER -> "লাইনের মাঝখান"
                    SubPixelCornerSnapper.SnapKind.NONE -> "কেন্দ্র"
                }
                if (snapResult.shiftBasePx >= 0.05f) {
                    " ($kindLabel: ${toBengaliDigits("%.1f".format(snapResult.shiftBasePx))} px)"
                } else {
                    " ($kindLabel)"
                }
            } else ""
            val activeModeNow = st.activeEditMode
            val multiReadySuffix = if (activeModeNow == TransformMode.MULTI_POINT && newPoints.size in minPoints until maxPoints) {
                if (isEditingAnchorSide) " • নকশা ${toBengaliDigits(pairTarget.slotNumber)}-এ যেতে পারেন বা আরও পয়েন্ট দিন"
                else " • প্যান্টাগ্রাফে যেতে পারেন বা আরও পয়েন্ট দিন"
            } else ""
            var msg = "নকশা ${toBengaliDigits(targetSlot)}-এ পয়েন্ট ${toBengaliDigits(newPoints.size)} বসানো হয়েছে$snapSuffix$multiReadySuffix"

            val shouldAdvanceToMap2 = isEditingAnchorSide && newPoints.size == maxPoints && pairTarget.isLoaded
            val anchorPtsNow = if (isEditingAnchorSide) newPoints else st.activeAnchorDisplayPoints
            val shouldAdvanceToOverlay = !isEditingAnchorSide && newPoints.size == maxPoints && anchorPtsNow.size >= minPoints
            val nextStep = when {
                shouldAdvanceToOverlay -> AppStep.PANTOGRAPH
                shouldAdvanceToMap2 -> AppStep.MAP_2
                else -> st.step
            }

            var nextState = st.copy(
                layers = updatedLayers,
                map1PinZooms = updatedPinZooms,
                step = nextStep,
                pantographCamera = if (shouldAdvanceToOverlay) st.map1.camera else st.pantographCamera,
                hasPantographCamera = if (shouldAdvanceToOverlay) true else st.hasPantographCamera,
                highResTile = if (shouldAdvanceToMap2 || shouldAdvanceToOverlay) null else st.highResTile,
                secondaryHighResTile = if (shouldAdvanceToMap2 || shouldAdvanceToOverlay) null else st.secondaryHighResTile,
                fineTune = FineTuneAdjust(),
                autoMatchSummary = null,
                autoMatchConfidence = null,
            )

            if (shouldAdvanceToMap2 && isPairSlot2) {
                cameraMovedOrStepChanged = true
                val focusIdx = nextState.map2.points.size
                if (focusIdx < maxPoints && nextState.map1.points.size > focusIdx) {
                    val smartCam = PantographFocusHelper.computeSmartFocusCameraForMap2(nextState, focusIdx)
                    if (smartCam != null) {
                        updatedLayers = nextState.layers.map {
                            if (it.slotNumber == 2) it.copy(camera = smartCam, hasInitialCamera = true) else it
                        }
                        nextState = nextState.copy(layers = updatedLayers)
                        msg = "নকশা ২: পয়েন্ট ${toBengaliDigits(focusIdx + 1)}-এর আনুমানিক জায়গায় নেওয়া হয়েছে"
                    }
                }
            } else if (!isEditingAnchorSide && isPairSlot2 && !shouldAdvanceToOverlay && newPoints.size < maxPoints && nextState.map1.points.size > newPoints.size) {
                val smartCam = PantographFocusHelper.computeSmartFocusCameraForMap2(nextState, newPoints.size)
                if (smartCam != null) {
                    cameraMovedOrStepChanged = true
                    updatedLayers = nextState.layers.map {
                        if (it.slotNumber == 2) it.copy(camera = smartCam, hasInitialCamera = true) else it
                    }
                    nextState = nextState.copy(layers = updatedLayers)
                    msg = "পয়েন্ট ${toBengaliDigits(newPoints.size + 1)}-এর আনুমানিক জায়গায় নেওয়া হয়েছে$multiReadySuffix"
                }
            } else if (shouldAdvanceToMap2 || shouldAdvanceToOverlay) {
                cameraMovedOrStepChanged = true
            }

            nextState.copy(statusMessage = msg)
        }
        if (cameraMovedOrStepChanged) {
            scheduleTileUpdate(20L)
        }
    }

    fun removeOutlierPoints(indicesToRemove: Set<Int>) {
        if (indicesToRemove.isEmpty()) return
        uiState.update { st ->
            val updatedLayers = st.layers.map { layer ->
                if (layer.slotNumber == 1 || layer.slotNumber == 2) {
                    layer.copy(
                        points = layer.points.filterIndexed { idx, _ -> idx !in indicesToRemove }
                    )
                } else layer
            }
            val updatedZooms = st.map1PinZooms.filterIndexed { idx, _ -> idx !in indicesToRemove }
            val m1Count = updatedLayers.firstOrNull { it.slotNumber == 1 }?.points?.size ?: 0
            val m2Count = updatedLayers.firstOrNull { it.slotNumber == 2 }?.points?.size ?: 0
            val remaining = minOf(m1Count, m2Count)
            val nextMode = when {
                st.mode == TransformMode.MULTI_POINT && remaining == 4 -> TransformMode.FOUR_POINT
                st.mode == TransformMode.MULTI_POINT && remaining < 4 -> TransformMode.TWO_POINT
                else -> st.mode
            }
            val modeMsg = if (nextMode != st.mode) " (${nextMode.labelBn}-এ নামানো হয়েছে)" else ""
            st.copy(
                mode = nextMode,
                layers = updatedLayers,
                map1PinZooms = updatedZooms,
                fineTune = FineTuneAdjust(),
                secondaryHighResTile = null,
                statusMessage = "${toBengaliDigits(indicesToRemove.size)}টি ভুল পয়েন্ট বাদ দেওয়া হয়েছে$modeMsg",
            )
        }
        scheduleTileUpdate(50L)
    }

    fun addMeasureVertexAtCrosshair() {
        val st = uiState.value
        val layer = st.activeMeasureLayer
        if (!layer.isLoaded) return
        val cam = if (st.step == AppStep.PANTOGRAPH) st.pantographCamera else layer.camera
        val rawPt = PantographTransform.screenCenterToImagePoint(
            imgW = layer.width,
            imgH = layer.height,
            scale = cam.scale,
            offsetX = cam.offsetX,
            offsetY = cam.offsetY,
        )
        val clamped = PointFData(
            x = rawPt.x.coerceIn(0f, layer.width.toFloat()),
            y = rawPt.y.coerceIn(0f, layer.height.toFloat()),
        )
        val snapTile = if (st.step == AppStep.PANTOGRAPH) {
            st.highResTile?.takeIf { it.slotNumber == 1 }
        } else {
            st.highResTile
        }
        val snapResult = if (st.cornerSnapEnabled && layer.tintedBitmap != null) {
            SubPixelCornerSnapper.snapToNearestCorner(
                basePoint = clamped,
                baseBitmap = layer.tintedBitmap,
                highResTile = snapTile,
                slotNumber = layer.slotNumber,
                screenScale = cam.scale,
            )
        } else null
        val finalPt = snapResult?.point ?: clamped
        uiState.update {
            it.copy(measureVertices = it.measureVertices + finalPt)
        }
    }
}
