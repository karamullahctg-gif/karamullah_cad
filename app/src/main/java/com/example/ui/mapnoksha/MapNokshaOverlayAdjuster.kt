package com.example.ui.mapnoksha

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs

/**
 * Encapsulates non-destructive overlay nudge, rotate, scale, and undo logic for [MapNokshaViewModel].
 */
internal class MapNokshaOverlayAdjuster(
    private val uiState: MutableStateFlow<MapNokshaUiState>,
    private val onPersistHistory: () -> Unit,
    private val onShowMessage: (String) -> Unit,
) {
    private val adjustUndoStack = ArrayDeque<OverlayAdjustment>()

    fun clearUndo() {
        adjustUndoStack.clear()
    }

    private fun pushAdjustUndo() {
        val current = uiState.value.overlayAdjustment
        if (adjustUndoStack.lastOrNull() == current) return
        adjustUndoStack.addLast(current)
        if (adjustUndoStack.size > 30) adjustUndoStack.removeFirst()
    }

    fun captureAdjustUndo() {
        if (uiState.value.isActiveLayerLocked) return
        pushAdjustUndo()
        uiState.update { it.copy(canUndoAdjust = adjustUndoStack.isNotEmpty()) }
    }

    fun undoOverlayAdjustment() {
        if (adjustUndoStack.isEmpty()) return
        val prev = adjustUndoStack.removeLast()
        uiState.update {
            it.copy(
                overlayAdjustment = prev,
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
            )
        }
    }

    fun toggleAdjustPanel() {
        val current = uiState.value
        if (!current.isGeoReferenced) {
            uiState.update {
                it.copy(statusMessage = "আগে নকশাটি ম্যাপের ওপর বসান, তারপর এডজাস্ট করুন")
            }
            return
        }
        val nextShow = !current.showAdjustPanel
        uiState.update {
            it.copy(
                showAdjustPanel = nextShow,
                isAdjustButtonHidden = if (nextShow) false else it.isAdjustButtonHidden,
                isOverlayVisible = if (nextShow) true else it.isOverlayVisible,
                step = if (nextShow) MapNokshaStep.MAP else it.step,
            )
        }
        if (!nextShow) onPersistHistory()
    }

    fun closeAdjustPanel() {
        val wasOpen = uiState.value.showAdjustPanel
        uiState.update { it.copy(showAdjustPanel = false) }
        if (wasOpen) onPersistHistory()
    }

    fun nudgeOverlay(screenRightMeters: Double, screenUpMeters: Double, mapOrientationDeg: Float = 0f) {
        if (uiState.value.isActiveLayerLocked) {
            onShowMessage("লেয়ারটি লক করা আছে — সরাতে আগে আনলক করুন")
            return
        }
        pushAdjustUndo()
        val (eastDelta, northDelta) = MapNokshaTileHelper.rotateScreenDeltaToGeo(
            screenRightMeters = screenRightMeters,
            screenUpMeters = screenUpMeters,
            mapOrientationDeg = mapOrientationDeg,
        )
        uiState.update { current ->
            val adj = current.overlayAdjustment
            current.copy(
                overlayAdjustment = adj.copy(
                    offsetEastMeters = adj.offsetEastMeters + eastDelta,
                    offsetNorthMeters = adj.offsetNorthMeters + northDelta,
                ),
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
            )
        }
    }

    fun cycleNudgeStep() {
        uiState.update { current ->
            val steps = OverlayAdjustment.NUDGE_STEPS
            val idx = steps.indexOfFirst { abs(it - current.overlayAdjustment.nudgeStepMeters) < 0.05f }
            val next = steps[(idx + 1) % steps.size]
            current.copy(overlayAdjustment = current.overlayAdjustment.copy(nudgeStepMeters = next))
        }
    }

    fun adjustOverlayRotation(deltaDeg: Float) {
        if (uiState.value.isActiveLayerLocked) return
        pushAdjustUndo()
        uiState.update { current ->
            val adj = current.overlayAdjustment
            val next = (adj.rotationDeg + deltaDeg).coerceIn(-45f, 45f)
            current.copy(
                overlayAdjustment = adj.copy(rotationDeg = next),
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
            )
        }
    }

    fun setOverlayRotation(deg: Float) {
        if (uiState.value.isActiveLayerLocked) return
        uiState.update { current ->
            current.copy(
                overlayAdjustment = current.overlayAdjustment.copy(rotationDeg = deg.coerceIn(-45f, 45f))
            )
        }
    }

    fun adjustOverlayScale(delta: Float) {
        if (uiState.value.isActiveLayerLocked) return
        pushAdjustUndo()
        uiState.update { current ->
            val adj = current.overlayAdjustment
            val next = (adj.scaleFactor + delta).coerceIn(0.75f, 1.30f)
            current.copy(
                overlayAdjustment = adj.copy(scaleFactor = next),
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
            )
        }
    }

    fun setOverlayScale(scale: Float) {
        if (uiState.value.isActiveLayerLocked) return
        uiState.update { current ->
            current.copy(
                overlayAdjustment = current.overlayAdjustment.copy(scaleFactor = scale.coerceIn(0.75f, 1.30f))
            )
        }
    }

    fun resetOverlayAdjustment() {
        if (uiState.value.isActiveLayerLocked) {
            onShowMessage("লেয়ারটি লক করা আছে — রিসেট করতে আগে আনলক করুন")
            return
        }
        pushAdjustUndo()
        uiState.update { current ->
            current.copy(
                overlayAdjustment = OverlayAdjustment(nudgeStepMeters = current.overlayAdjustment.nudgeStepMeters),
                canUndoAdjust = adjustUndoStack.isNotEmpty(),
                statusMessage = "নকশার অবস্থান ও রোটেশন মূল অবস্থায় রিসেট হয়েছে",
            )
        }
        onPersistHistory()
    }
}
