package com.example.ui.mapnoksha

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Manages debounced HD PDF sub-region tile jobs for both the Sheet and Satellite Map viewports.
 */
internal class MapNokshaTileController(
    private val context: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<MapNokshaUiState>,
) {
    private var sheetTileJob: Job? = null
    private var mapTileJob: Job? = null

    fun cancelAll() {
        sheetTileJob?.cancel()
        mapTileJob?.cancel()
    }

    fun requestSheetHdTile(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredWidthPx: Float,
        desiredHeightPx: Float,
    ) {
        val state = uiState.value
        val pdfPath = state.cachedPdfPath ?: return
        val baseBmp = state.sourceBitmap ?: return
        val pageW = state.pdfPageWidthPt
        val pageH = state.pdfPageHeightPt
        if (pageW <= 0f || pageH <= 0f) return

        val clampedLeft = baseLeft.coerceIn(0f, baseBmp.width.toFloat())
        val clampedTop = baseTop.coerceIn(0f, baseBmp.height.toFloat())
        val clampedRight = baseRight.coerceIn(clampedLeft, baseBmp.width.toFloat())
        val clampedBottom = baseBottom.coerceIn(clampedTop, baseBmp.height.toFloat())
        val regW = clampedRight - clampedLeft
        val regH = clampedBottom - clampedTop

        if (regW < 12f || regH < 12f || (regW >= baseBmp.width * 0.88f && regH >= baseBmp.height * 0.88f)) {
            sheetTileJob?.cancel()
            if (state.sheetHdTile != null) uiState.update { it.copy(sheetHdTile = null) }
            return
        }

        if (MapNokshaTileHelper.isSheetTileCovered(
                existing = state.sheetHdTile,
                targetStyle = state.sheetInkStyle,
                clampedLeft = clampedLeft,
                clampedTop = clampedTop,
                clampedRight = clampedRight,
                clampedBottom = clampedBottom,
                regW = regW,
            )
        ) {
            sheetTileJob?.cancel()
            return
        }

        val targetStyle = state.sheetInkStyle
        val refLum = state.referencePaperLum
        sheetTileJob?.cancel()
        sheetTileJob = scope.launch {
            delay(110L)
            val tile = MapNokshaTileHelper.renderAndTintPdfTile(
                context = context,
                pdfPath = pdfPath,
                pageW = pageW,
                pageH = pageH,
                baseW = baseBmp.width,
                baseH = baseBmp.height,
                left = clampedLeft,
                top = clampedTop,
                right = clampedRight,
                bottom = clampedBottom,
                desiredW = desiredWidthPx,
                desiredH = desiredHeightPx,
                inkStyle = targetStyle,
                refLum = refLum,
                dualLayer = false,
                cleanBorder = uiState.value.cleanOuterBorder,
            ) ?: return@launch
            val latest = uiState.value
            if (latest.cachedPdfPath == pdfPath && latest.sheetInkStyle == targetStyle) {
                uiState.update { it.copy(sheetHdTile = tile) }
            }
        }
    }

    fun requestMapHdTile(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredWidthPx: Float,
        desiredHeightPx: Float,
    ) {
        val state = uiState.value
        val pdfPath = state.cachedPdfPath ?: return
        val baseBmp = state.sourceBitmap ?: return
        val pageW = state.pdfPageWidthPt
        val pageH = state.pdfPageHeightPt
        if (pageW <= 0f || pageH <= 0f || !state.isOverlayVisible || !state.isGeoReferenced) return

        val rawW = (baseRight - baseLeft).coerceAtLeast(1f)
        val rawH = (baseBottom - baseTop).coerceAtLeast(1f)
        val padX = rawW * 0.25f
        val padY = rawH * 0.25f
        val clampedLeft = (baseLeft - padX).coerceIn(0f, baseBmp.width.toFloat())
        val clampedTop = (baseTop - padY).coerceIn(0f, baseBmp.height.toFloat())
        val clampedRight = (baseRight + padX).coerceIn(clampedLeft, baseBmp.width.toFloat())
        val clampedBottom = (baseBottom + padY).coerceIn(clampedTop, baseBmp.height.toFloat())
        val regW = clampedRight - clampedLeft
        val regH = clampedBottom - clampedTop

        if (regW < 10f || regH < 10f || (rawW >= baseBmp.width * 0.86f && rawH >= baseBmp.height * 0.86f)) {
            mapTileJob?.cancel()
            if (state.mapHdTile != null) uiState.update { it.copy(mapHdTile = null) }
            return
        }

        if (MapNokshaTileHelper.isMapTileCovered(
                existing = state.mapHdTile,
                targetStyle = state.sheetInkStyle,
                baseLeft = baseLeft,
                baseTop = baseTop,
                baseRight = baseRight,
                baseBottom = baseBottom,
                rawW = rawW,
            )
        ) {
            mapTileJob?.cancel()
            return
        }

        val targetStyle = state.sheetInkStyle
        val refLum = state.referencePaperLum
        mapTileJob?.cancel()
        mapTileJob = scope.launch {
            delay(130L)
            val tile = MapNokshaTileHelper.renderAndTintPdfTile(
                context = context,
                pdfPath = pdfPath,
                pageW = pageW,
                pageH = pageH,
                baseW = baseBmp.width,
                baseH = baseBmp.height,
                left = clampedLeft,
                top = clampedTop,
                right = clampedRight,
                bottom = clampedBottom,
                desiredW = desiredWidthPx * 1.4f,
                desiredH = desiredHeightPx * 1.4f,
                inkStyle = targetStyle,
                refLum = refLum,
                dualLayer = true,
                cleanBorder = uiState.value.cleanOuterBorder,
            ) ?: return@launch
            val latest = uiState.value
            if (latest.cachedPdfPath == pdfPath && latest.sheetInkStyle == targetStyle) {
                uiState.update { it.copy(mapHdTile = tile) }
            }
        }
    }
}
