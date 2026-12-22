package com.example.ui.mapnoksha

import android.app.Application
import android.net.Uri
import com.example.processing.MapImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * History serialization, extra-layer archiving, KMZ export assembly, and layer restore helpers
 * extracted from [MapNokshaViewModel].
 */
internal object MapNokshaHistoryHelper {

    fun archiveActiveSheet(
        current: MapNokshaUiState,
        refPaperLum: Float,
        fallbackName: String,
    ): GeoReferencedSheet? {
        val src = current.sourceBitmap ?: return null
        val disp = current.displayBitmap ?: return null
        if (!current.hasSheet || !current.isGeoReferenced) return null
        return GeoReferencedSheet(
            id = current.sessionId,
            fileName = current.sheetFileName.ifBlank { fallbackName },
            uriString = current.sheetUriString,
            isSample = current.isSampleSheet,
            inkStyle = current.sheetInkStyle,
            sourceBitmap = src,
            displayBitmap = disp,
            refPaperLum = refPaperLum,
            mode = current.mode,
            sheetPoints = current.sheetPoints,
            mapPoints = current.mapPoints,
            isVisible = current.isOverlayVisible,
            labelTag = current.activeLayerTag,
            opacity = current.sheetOpacity,
            isLocked = current.isActiveLayerLocked,
            scaleInchesPerMile = current.activeSheetScale,
            adjustment = current.overlayAdjustment,
            cachedPdfPath = current.cachedPdfPath,
            pdfPageWidthPt = current.pdfPageWidthPt,
            pdfPageHeightPt = current.pdfPageHeightPt,
        )
    }

    fun nextContrastingInkStyle(current: NokshaInkStyle): NokshaInkStyle = when (current) {
        NokshaInkStyle.RED -> NokshaInkStyle.BLUE
        NokshaInkStyle.BLUE -> NokshaInkStyle.YELLOW
        NokshaInkStyle.YELLOW -> NokshaInkStyle.BLACK
        else -> NokshaInkStyle.RED
    }

    fun toHistoryEntry(s: MapNokshaUiState): MapNokshaHistoryEntry {
        val extraRecords = s.extraSheets.map { layer ->
            SavedExtraLayerRecord(
                id = layer.id,
                title = layer.fileName,
                labelTag = layer.labelTag,
                modeName = layer.mode.name,
                sheetUri = layer.uriString,
                isSample = layer.isSample,
                colorId = layer.inkStyle.id,
                opacity = layer.opacity,
                isVisible = layer.isVisible,
                isLocked = layer.isLocked,
                scaleInchesPerMile = layer.scaleInchesPerMile,
                sheetPoints = layer.sheetPoints,
                mapPoints = layer.mapPoints,
                adjustOffsetEastM = layer.adjustment.offsetEastMeters,
                adjustOffsetNorthM = layer.adjustment.offsetNorthMeters,
                adjustRotationDeg = layer.adjustment.rotationDeg,
                adjustScaleFactor = layer.adjustment.scaleFactor,
            )
        }
        return MapNokshaHistoryEntry(
            id = s.sessionId,
            title = s.sheetFileName.ifBlank { "মৌজা নকশা" },
            timestampMillis = System.currentTimeMillis(),
            modeName = s.mode.name,
            sheetUri = s.sheetUriString,
            isSample = s.isSampleSheet,
            colorId = s.sheetInkStyle.id,
            mapBlendRatio = s.mapBlendRatio,
            sheetPoints = s.sheetPoints,
            mapPoints = s.mapPoints,
            plots = s.plots,
            adjustOffsetEastM = s.overlayAdjustment.offsetEastMeters,
            adjustOffsetNorthM = s.overlayAdjustment.offsetNorthMeters,
            adjustRotationDeg = s.overlayAdjustment.rotationDeg,
            adjustScaleFactor = s.overlayAdjustment.scaleFactor,
            activeLayerTag = s.activeLayerTag,
            isActiveLayerLocked = s.isActiveLayerLocked,
            activeSheetScale = s.activeSheetScale,
            extraLayers = extraRecords,
        )
    }

    suspend fun loadExtraLayersFromEntry(
        context: Application,
        entry: MapNokshaHistoryEntry,
        cleanBorder: Boolean,
    ): List<GeoReferencedSheet> = buildList {
        entry.extraLayers.forEachIndexed { idx, rec ->
            if (rec.isSample || rec.sheetUri == null) return@forEachIndexed
            runCatching {
                val extraLoaded = withContext(Dispatchers.IO) {
                    MapImageProcessor.loadFromUri(
                        context,
                        Uri.parse(rec.sheetUri),
                        slotNumber = 100 + idx,
                        cacheKey = rec.id.take(12),
                    )
                }
                val extraSrc = withContext(Dispatchers.Default) {
                    MapNokshaTileHelper.downscaleIfNeeded(extraLoaded.bitmap, maxDim = 2000)
                }
                val extraStyle = NokshaInkStyle.fromId(rec.colorId)
                val extraDisp = withContext(Dispatchers.Default) {
                    MapNokshaTileHelper.buildDisplayBitmap(
                        source = extraSrc,
                        style = extraStyle,
                        refLum = extraLoaded.referencePaperLum,
                        cleanBorder = cleanBorder,
                    )
                }
                add(
                    GeoReferencedSheet(
                        id = rec.id,
                        fileName = rec.title,
                        uriString = rec.sheetUri,
                        isSample = rec.isSample,
                        inkStyle = extraStyle,
                        sourceBitmap = extraSrc,
                        displayBitmap = extraDisp,
                        refPaperLum = extraLoaded.referencePaperLum,
                        mode = runCatching { MapNokshaMode.valueOf(rec.modeName) }.getOrDefault(MapNokshaMode.TWO_POINT),
                        sheetPoints = rec.sheetPoints,
                        mapPoints = rec.mapPoints,
                        isVisible = rec.isVisible,
                        labelTag = rec.labelTag,
                        opacity = rec.opacity,
                        isLocked = rec.isLocked,
                        scaleInchesPerMile = rec.scaleInchesPerMile,
                        adjustment = OverlayAdjustment(
                            offsetEastMeters = rec.adjustOffsetEastM,
                            offsetNorthMeters = rec.adjustOffsetNorthM,
                            rotationDeg = rec.adjustRotationDeg,
                            scaleFactor = rec.adjustScaleFactor.coerceIn(0.75f, 1.30f),
                        ),
                        cachedPdfPath = extraLoaded.cachedPdfPath,
                        pdfPageWidthPt = extraLoaded.pdfPageWidthPt,
                        pdfPageHeightPt = extraLoaded.pdfPageHeightPt,
                    )
                )
            }
        }
    }

    fun buildKmzLayers(state: MapNokshaUiState): List<KmzLayerInput> = buildList {
        state.extraSheets.forEach { extra ->
            if (!extra.isVisible || extra.opacity <= 0.01f || extra.displayBitmap.isRecycled) return@forEach
            val (sheetPts, mapPts) = extra.renderAnchorPair
            val targetCount = if (extra.mode == MapNokshaMode.ONE_POINT) 2 else extra.mode.pointCount
            val count = minOf(sheetPts.size, mapPts.size, targetCount)
            if (count == 2 || count == 4) {
                add(
                    KmzLayerInput(
                        name = extra.labelTag.ifBlank { extra.fileName },
                        bitmap = extra.displayBitmap,
                        sheetPoints = sheetPts,
                        mapPoints = mapPts,
                        opacity = extra.opacity,
                        warpPointCount = count,
                    )
                )
            }
        }
        val activeBmp = state.displayBitmap
        if (state.isOverlayVisible && state.sheetOpacity > 0.01f && activeBmp != null && !activeBmp.isRecycled) {
            val (sheetPts, mapPts) = state.renderAnchorPair
            val targetCount = if (state.mode == MapNokshaMode.ONE_POINT) 2 else state.mode.pointCount
            val count = minOf(sheetPts.size, mapPts.size, targetCount)
            if (count == 2 || count == 4) {
                add(
                    KmzLayerInput(
                        name = state.activeLayerTag.ifBlank { state.sheetFileName.ifBlank { "মৌজা নকশা" } },
                        bitmap = activeBmp,
                        sheetPoints = sheetPts,
                        mapPoints = mapPts,
                        opacity = state.sheetOpacity,
                        warpPointCount = count,
                    )
                )
            }
        }
    }

    fun reorderExtraSheets(
        sheets: List<GeoReferencedSheet>,
        sheetId: String,
        moveUp: Boolean,
    ): List<GeoReferencedSheet> {
        val list = sheets.toMutableList()
        val idx = list.indexOfFirst { it.id == sheetId }
        if (idx < 0) return sheets
        val targetIdx = if (moveUp) idx + 1 else idx - 1
        if (targetIdx !in list.indices) return sheets
        val item = list.removeAt(idx)
        list.add(targetIdx, item)
        return list
    }
}
