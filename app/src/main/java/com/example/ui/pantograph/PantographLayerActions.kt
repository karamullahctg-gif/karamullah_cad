package com.example.ui.pantograph

import com.example.model.AppStep
import com.example.model.FineTuneAdjust
import com.example.model.MapPlacementOption
import com.example.model.TransformMode
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Handles unified layer setup popup actions, chained pair edits, point resets,
 * and safe layer removal for [PantographViewModel].
 */
internal class PantographLayerActions(
    private val uiState: MutableStateFlow<PantographUiState>,
    private val scheduleTileUpdate: (Long) -> Unit,
) {
    fun openSetupDialog(slotNumber: Int? = null) {
        val st = uiState.value
        val desired = slotNumber ?: when {
            st.activeTargetLayer.isLoaded -> st.activeTargetLayer.slotNumber
            st.map2.isLoaded -> 2
            st.map1.isLoaded -> 1
            else -> null
        }
        val target = desired?.let { slot -> st.layers.firstOrNull { it.slotNumber == slot && it.isLoaded } }
        if (target == null) {
            uiState.update { it.copy(statusMessage = "প্রথমে অন্তত একটি নকশা লোড করুন") }
            return
        }
        uiState.update { it.copy(setupDialogSlot = target.slotNumber) }
    }

    fun dismissSetupDialog() = uiState.update { it.copy(setupDialogSlot = null) }

    fun applyMap1Scale(scale: Float?) {
        uiState.update { st ->
            val updated = st.layers.map { layer ->
                if (layer.slotNumber == 1) layer.copy(scaleInchesPerMile = scale, scaleAutoDetected = false) else layer
            }
            st.copy(
                layers = updated,
                setupDialogSlot = null,
                statusMessage = "নকশা ১-এর স্কেল সংরক্ষিত: ${formatMouzaScaleShort(scale)}",
            )
        }
    }

    fun applyLayerSetup(
        slotNumber: Int,
        scale: Float?,
        anchorSlot: Int,
        placement: MapPlacementOption,
        alignMode: TransformMode,
        goToManualPins: Boolean,
    ) {
        uiState.update { st ->
            val res = PantographPlacementHelper.applyLayerSetupToList(
                layers = st.layers,
                slotNumber = slotNumber,
                scale = scale,
                anchorSlot = anchorSlot,
                placement = placement,
                alignMode = alignMode,
                goToManualPins = goToManualPins,
                fallbackMap1 = st.map1,
            ) ?: return@update st.copy(setupDialogSlot = null)
            val updatedMode = if (slotNumber == 2) res.effectiveMode else st.mode
            val nextCam = if (!goToManualPins && st.viewportWidth > 1f && st.viewportHeight > 1f) {
                PantographPlacementHelper.computeChainFitCamera(
                    allLayers = res.updatedLayers,
                    viewW = st.viewportWidth,
                    viewH = st.viewportHeight,
                    map1 = res.updatedLayers.first(),
                    fallbackMode = updatedMode,
                )
            } else st.pantographCamera
            st.copy(
                layers = res.updatedLayers,
                mode = updatedMode,
                activeEditTargetSlot = slotNumber,
                setupDialogSlot = null,
                step = if (goToManualPins) AppStep.MAP_1 else AppStep.PANTOGRAPH,
                pantographCamera = nextCam,
                hasPantographCamera = !goToManualPins || st.hasPantographCamera,
                fineTune = FineTuneAdjust(),
                autoMatchSummary = if (goToManualPins) null else "বসানো হয়েছে: ${placement.labelBn}",
                highResTile = null,
                secondaryHighResTile = null,
                statusMessage = if (goToManualPins) {
                    "নকশা ${toBengaliDigits(res.anchorSlot)} → নকশা ${toBengaliDigits(slotNumber)} এর জন্য ম্যানুয়াল পয়েন্ট বসান"
                } else {
                    "নকশা ${toBengaliDigits(slotNumber)} বসিয়ে দেওয়া হয়েছে (${placement.labelBn})"
                },
            )
        }
        scheduleTileUpdate(45L)
    }

    fun editLayerPoints(slotNumber: Int) {
        uiState.update { st ->
            if (slotNumber <= 1) {
                st.copy(step = AppStep.MAP_1, highResTile = null, secondaryHighResTile = null)
            } else {
                st.copy(
                    activeEditTargetSlot = slotNumber,
                    step = AppStep.MAP_1,
                    highResTile = null,
                    secondaryHighResTile = null,
                    statusMessage = "নকশা ${toBengaliDigits(slotNumber)} এর পয়েন্ট সম্পাদনা করুন",
                )
            }
        }
        scheduleTileUpdate(35L)
    }

    fun resetLayerPoints(slotNumber: Int) {
        uiState.update { st ->
            val updated = PantographPlacementHelper.resetPointsForSlot(st.layers, slotNumber)
            st.copy(
                layers = updated,
                activeEditTargetSlot = if (slotNumber >= 2) slotNumber else st.activeEditTargetSlot,
                map1PinZooms = if (slotNumber <= 2) emptyList() else st.map1PinZooms,
                fineTune = if (slotNumber <= 2) FineTuneAdjust() else st.fineTune,
                autoMatchSummary = null,
                autoMatchConfidence = null,
                step = AppStep.MAP_1,
                highResTile = null,
                secondaryHighResTile = null,
                statusMessage = "নকশা ${toBengaliDigits(slotNumber)} এর পয়েন্ট রিসেট করা হয়েছে",
            )
        }
    }

    fun removeLayer(slotNumber: Int) {
        uiState.update { st ->
            val updated = PantographPlacementHelper.removeLayerSafely(st.layers, slotNumber)
            val fallbackTarget = updated.lastOrNull { it.slotNumber >= 2 && it.isLoaded }?.slotNumber ?: 2
            st.copy(
                layers = updated,
                activeEditTargetSlot = fallbackTarget,
                setupDialogSlot = if (st.setupDialogSlot == slotNumber) null else st.setupDialogSlot,
                fineTune = if (slotNumber <= 2) FineTuneAdjust() else st.fineTune,
                autoMatchSummary = null,
                autoMatchConfidence = null,
                highResTile = null,
                secondaryHighResTile = null,
                step = if (slotNumber == 1) AppStep.MAP_1 else st.step,
                statusMessage = "নকশা ${toBengaliDigits(slotNumber)} মুছে ফেলা হয়েছে",
            )
        }
        scheduleTileUpdate(45L)
    }
}
