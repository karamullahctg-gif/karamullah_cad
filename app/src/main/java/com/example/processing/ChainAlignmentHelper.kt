package com.example.processing

import android.graphics.Matrix
import com.example.model.FineTuneAdjust
import com.example.model.MapLayer
import com.example.model.TransformMode

/**
 * Resolves chained multi-sheet alignment transforms (e.g. Map 1 <- Map 2 <- Map 3 <- Map 4)
 * with cycle protection so every sheet can anchor cleanly to any earlier loaded sheet.
 */
object ChainAlignmentHelper {

    fun computeLayerToWorldMatrix(
        layer: MapLayer,
        allLayers: List<MapLayer>,
        fallbackMode: TransformMode,
        fineTuneForSlot2: FineTuneAdjust = FineTuneAdjust(),
        ransacProtectionEnabled: Boolean = true,
        visited: MutableSet<Int> = mutableSetOf(),
    ): Matrix? {
        if (layer.slotNumber == 1) return Matrix()
        if (!visited.add(layer.slotNumber)) return null

        val anchorSlot = if (layer.slotNumber == 2) 1 else layer.anchorSlot
        val anchor = allLayers.firstOrNull {
            it.slotNumber == anchorSlot && it.slotNumber != layer.slotNumber
        } ?: allLayers.firstOrNull { it.slotNumber == 1 } ?: return null

        val dstPoints = if (layer.slotNumber == 2) anchor.points else layer.anchorPoints
        val effectiveMode = if (layer.slotNumber == 2) fallbackMode else layer.alignMode
        val fineTune = if (layer.slotNumber == 2) fineTuneForSlot2 else FineTuneAdjust()

        val local = PantographTransform.buildAlignmentMatrix(
            srcPoints = layer.points,
            dstPoints = dstPoints,
            mode = effectiveMode,
            fineTune = fineTune,
            ransacProtectionEnabled = ransacProtectionEnabled,
            refWidthPx = anchor.width,
            refHeightPx = anchor.height,
        ) ?: return null

        if (anchor.slotNumber == 1) return local

        val parentToWorld = computeLayerToWorldMatrix(
            layer = anchor,
            allLayers = allLayers,
            fallbackMode = fallbackMode,
            fineTuneForSlot2 = fineTuneForSlot2,
            ransacProtectionEnabled = ransacProtectionEnabled,
            visited = visited,
        ) ?: return null

        val combined = Matrix(local)
        combined.postConcat(parentToWorld)
        return combined
    }

    fun getValidAnchorCandidates(
        targetSlot: Int,
        allLayers: List<MapLayer>,
    ): List<MapLayer> {
        if (targetSlot <= 2) {
            return allLayers.filter { it.slotNumber == 1 && it.isLoaded }
        }
        return allLayers.filter { candidate ->
            candidate.isLoaded &&
                candidate.slotNumber != targetSlot &&
                !wouldCreateCycle(targetSlot, candidate.slotNumber, allLayers)
        }
    }

    private fun wouldCreateCycle(
        targetSlot: Int,
        candidateAnchorSlot: Int,
        allLayers: List<MapLayer>,
    ): Boolean {
        val seen = mutableSetOf<Int>()
        var cursor = candidateAnchorSlot
        while (cursor != 1) {
            if (cursor == targetSlot) return true
            if (!seen.add(cursor)) return true
            val layer = allLayers.firstOrNull { it.slotNumber == cursor } ?: return false
            cursor = if (layer.slotNumber == 2) 1 else layer.anchorSlot
        }
        return false
    }
}
