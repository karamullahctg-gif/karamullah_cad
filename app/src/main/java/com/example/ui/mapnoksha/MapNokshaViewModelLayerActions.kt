package com.example.ui.mapnoksha

import com.example.ui.common.MapWorkspaceMode
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.model.CameraState
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.processing.MapImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Multi-layer manager, sheet loading, and history restoration helpers
 * extracted from [MapNokshaViewModel].
 */
internal fun MapNokshaViewModel.requestAddExtraSheetImpl() {
    val current = uiStateInternal.value
    if (!current.isGeoReferenced) {
        uiStateInternal.update { it.copy(statusMessage = "আগে বর্তমান নকশাটি ম্যাপে বসান, তারপর আরও নকশা যোগ করুন") }
        return
    }
    if (current.extraSheets.size >= MapNokshaUiState.MAX_EXTRA_LAYERS) {
        uiStateInternal.update {
            it.copy(statusMessage = "সর্বোচ্চ ${toBengaliDigits(MapNokshaUiState.MAX_EXTRA_LAYERS + 1)}টি লেয়ার একসাথে রাখা যায় যাতে ফোন হ্যাং না করে")
        }
        return
    }
    uiStateInternal.update {
        it.copy(
            showSourceDialog = true,
            pendingSheetScale = DEFAULT_MOUZA_SCALE_INCHES,
            isAddingExtraSheet = true,
            showOverflowMenu = false,
            showAdjustPanel = false,
        )
    }
}

internal fun MapNokshaViewModel.toggleExtraSheetVisibilityImpl(sheetId: String) {
    uiStateInternal.update { current ->
        current.copy(
            extraSheets = current.extraSheets.map { if (it.id == sheetId) it.copy(isVisible = !it.isVisible) else it }
        )
    }
    saveCurrentToHistoryInternal()
}

internal fun MapNokshaViewModel.updateExtraSheetOpacityImpl(sheetId: String, opacity: Float) {
    val clamped = opacity.coerceIn(0f, 1f)
    uiStateInternal.update { current ->
        current.copy(
            extraSheets = current.extraSheets.map { if (it.id == sheetId) it.copy(opacity = clamped) else it }
        )
    }
}

internal fun MapNokshaViewModel.toggleExtraSheetLockImpl(sheetId: String) {
    uiStateInternal.update { current ->
        current.copy(
            extraSheets = current.extraSheets.map { if (it.id == sheetId) it.copy(isLocked = !it.isLocked) else it }
        )
    }
    saveCurrentToHistoryInternal()
}

internal fun MapNokshaViewModel.setExtraSheetTagImpl(sheetId: String, tag: String) {
    uiStateInternal.update { current ->
        current.copy(
            extraSheets = current.extraSheets.map { if (it.id == sheetId) it.copy(labelTag = tag.trim().take(20)) else it }
        )
    }
    saveCurrentToHistoryInternal()
}

internal fun MapNokshaViewModel.moveExtraSheetImpl(sheetId: String, moveUp: Boolean) {
    uiStateInternal.update { current ->
        current.copy(extraSheets = MapNokshaHistoryHelper.reorderExtraSheets(current.extraSheets, sheetId, moveUp))
    }
    saveCurrentToHistoryInternal()
}

internal fun MapNokshaViewModel.activateExtraSheetImpl(sheetId: String) {
    val current = uiStateInternal.value
    val target = current.extraSheets.find { it.id == sheetId } ?: return
    val remaining = current.extraSheets.filterNot { it.id == sheetId }
    val archived = MapNokshaHistoryHelper.archiveActiveSheet(current, cachedReferencePaperLumInternal, "নকশা")
    val updatedExtras = if (archived != null) remaining + archived else remaining
    tileControllerInternal.cancelAll()
    overlayAdjusterInternal.clearUndo()
    cachedReferencePaperLumInternal = target.refPaperLum
    uiStateInternal.update {
        it.copy(
            sessionId = target.id,
            sheetFileName = target.fileName,
            sheetUriString = target.uriString,
            isSampleSheet = target.isSample,
            sheetInkStyle = target.inkStyle,
            sourceBitmap = target.sourceBitmap,
            displayBitmap = target.displayBitmap,
            cachedPdfPath = target.cachedPdfPath,
            pdfPageWidthPt = target.pdfPageWidthPt,
            pdfPageHeightPt = target.pdfPageHeightPt,
            referencePaperLum = target.refPaperLum,
            sheetHdTile = null,
            mapHdTile = null,
            mode = target.mode,
            sheetPoints = target.sheetPoints,
            mapPoints = target.mapPoints,
            overlayAdjustment = target.adjustment,
            canUndoAdjust = false,
            activeLayerTag = target.labelTag,
            isActiveLayerLocked = target.isLocked,
            activeSheetScale = target.scaleInchesPerMile,
            isOverlayVisible = target.isVisible,
            mapBlendRatio = (1f - target.opacity).coerceIn(0f, 1f),
            extraSheets = updatedExtras,
            showExtraSheetsSheet = false,
            step = MapNokshaStep.MAP,
            statusMessage = "‘${target.labelTag.ifBlank { target.fileName }}’ এখন সক্রিয় লেয়ার",
        )
    }
    saveCurrentToHistoryInternal()
}

internal fun MapNokshaViewModel.setActiveLayerTagImpl(tag: String) {
    uiStateInternal.update { it.copy(activeLayerTag = tag.trim().take(20)) }
    saveCurrentToHistoryInternal()
}

internal fun MapNokshaViewModel.toggleActiveLayerLockImpl() {
    val next = !uiStateInternal.value.isActiveLayerLocked
    uiStateInternal.update {
        it.copy(
            isActiveLayerLocked = next,
            statusMessage = if (next) "লেয়ার লক করা হয়েছে (ভুলে সরবে না)" else "লেয়ার আনলক হয়েছে",
        )
    }
    saveCurrentToHistoryInternal()
}

internal fun MapNokshaViewModel.removeExtraSheetImpl(sheetId: String) {
    val target = uiStateInternal.value.extraSheets.find { it.id == sheetId }
    MapImageProcessor.deleteCachedPdf(target?.cachedPdfPath)
    uiStateInternal.update { current -> current.copy(extraSheets = current.extraSheets.filterNot { it.id == sheetId }) }
    saveCurrentToHistoryInternal()
}

internal fun MapNokshaViewModel.loadSheetFromUriImpl(uri: Uri) {
    val context = getApplication<Application>()
    viewModelScope.launch {
        uiStateInternal.update { it.copy(isLoading = true, showSourceDialog = false, errorMessage = null, statusMessage = null) }
        try {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val fileName = withContext(Dispatchers.IO) { MapImageProcessor.getDisplayName(context, uri) }
            val cacheKey = UUID.randomUUID().toString().take(12)
            val loaded = withContext(Dispatchers.IO) {
                MapImageProcessor.loadFromUri(context, uri, slotNumber = 99, cacheKey = cacheKey)
            }
            applyLoadedSheetImpl(
                fileName = fileName,
                rawBitmap = loaded.bitmap,
                refLum = loaded.referencePaperLum,
                uriString = uri.toString(),
                isSample = false,
                cachedPdfPath = loaded.cachedPdfPath,
                pdfPageWidthPt = loaded.pdfPageWidthPt,
                pdfPageHeightPt = loaded.pdfPageHeightPt,
            )
        } catch (e: Exception) {
            uiStateInternal.update {
                it.copy(isLoading = false, errorMessage = "নকশা লোড করা যায়নি: ${e.message ?: "অজানা ত্রুটি"}")
            }
        }
    }
}

internal fun MapNokshaViewModel.restoreFromHistoryImpl(entry: MapNokshaHistoryEntry) {
    val context = getApplication<Application>()
    if (entry.isSample || entry.sheetUri == null) {
        uiStateInternal.update {
            it.copy(
                isLoading = false,
                showHistorySheet = false,
                errorMessage = "পুরনো নমুনা নকশাটি আর অ্যাপে সংযুক্ত নেই—দয়া করে নিজের PDF বা ছবি নিন।",
            )
        }
        return
    }
    viewModelScope.launch {
        uiStateInternal.update { it.copy(isLoading = true, showHistorySheet = false, errorMessage = null) }
        try {
            val restored = MapNokshaRestoreHelper.loadHistoryEntry(
                context = context,
                entry = entry,
                cleanOuterBorder = uiStateInternal.value.cleanOuterBorder,
            )
            cachedReferencePaperLumInternal = restored.refLum
            measureControllerInternal.clearStacks()
            overlayAdjusterInternal.clearUndo()
            uiStateInternal.update(restored.statePatch)
        } catch (e: Exception) {
            uiStateInternal.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "হিস্ট্রি খোলা যায়নি (ফাইলটি সরানো হতে পারে): ${e.message ?: ""}",
                )
            }
        }
    }
}

private suspend fun MapNokshaViewModel.applyLoadedSheetImpl(
    fileName: String,
    rawBitmap: Bitmap,
    refLum: Float,
    uriString: String?,
    isSample: Boolean,
    cachedPdfPath: String? = null,
    pdfPageWidthPt: Float = 0f,
    pdfPageHeightPt: Float = 0f,
) {
    val current = uiStateInternal.value
    val archived = if (current.isAddingExtraSheet) {
        MapNokshaHistoryHelper.archiveActiveSheet(
            current = current,
            refPaperLum = cachedReferencePaperLumInternal,
            fallbackName = "নকশা ${toBengaliDigits(current.extraSheets.size + 1)}",
        )
    } else null
    val updatedExtras = if (archived != null) current.extraSheets + archived else current.extraSheets
    val nextInkStyle = if (archived != null) {
        MapNokshaHistoryHelper.nextContrastingInkStyle(current.sheetInkStyle)
    } else current.sheetInkStyle

    val scaledSource = withContext(Dispatchers.Default) {
        MapNokshaTileHelper.downscaleIfNeeded(rawBitmap, maxDim = 2200)
    }
    cachedReferencePaperLumInternal = refLum
    val display = withContext(Dispatchers.Default) {
        MapNokshaTileHelper.buildDisplayBitmap(scaledSource, nextInkStyle, refLum, current.cleanOuterBorder)
    }
    if (archived == null) measureControllerInternal.clearStacks()
    overlayAdjusterInternal.clearUndo()
    uiStateInternal.update {
        it.copy(
            sessionId = UUID.randomUUID().toString(),
            sheetFileName = fileName,
            sheetUriString = uriString,
            isSampleSheet = isSample,
            sheetInkStyle = nextInkStyle,
            sourceBitmap = scaledSource,
            displayBitmap = display,
            cachedPdfPath = cachedPdfPath,
            pdfPageWidthPt = pdfPageWidthPt,
            pdfPageHeightPt = pdfPageHeightPt,
            referencePaperLum = refLum,
            sheetHdTile = null,
            mapHdTile = null,
            sheetPoints = emptyList(),
            mapPoints = emptyList(),
            overlayAdjustment = OverlayAdjustment(),
            activeLayerTag = "",
            isActiveLayerLocked = false,
            activeSheetScale = current.pendingSheetScale,
            canUndoAdjust = false,
            showAdjustPanel = false,
            extraSheets = updatedExtras,
            isAddingExtraSheet = false,
            sheetHasInitialCamera = false,
            sheetCamera = CameraState(),
            workspaceMode = MapWorkspaceMode.OVERLAY,
            step = MapNokshaStep.SHEET,
            isOverlayVisible = true,
            isLoading = false,
            statusMessage = if (archived != null) {
                "নতুন নকশা ‘$fileName’ (${formatMouzaScaleShort(current.pendingSheetScale)}) যোগ হয়েছে — আগের নকশাটি সংরক্ষিত"
            } else {
                "‘$fileName’ লোড হয়েছে • স্কেল: ${formatMouzaScaleShort(current.pendingSheetScale)}"
            },
        )
    }
}
