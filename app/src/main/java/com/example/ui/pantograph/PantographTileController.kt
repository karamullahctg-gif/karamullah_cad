package com.example.ui.pantograph

import android.app.Application
import android.graphics.Matrix
import com.example.model.AppStep
import com.example.model.HighResTile
import com.example.model.InkSettings
import com.example.model.MapLayer
import com.example.processing.ChainAlignmentHelper
import com.example.processing.MapImageProcessor
import com.example.processing.PantographTransform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot

internal class PantographTileController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<PantographUiState>,
) {
    private var tileJob: Job? = null

    fun scheduleUpdate(delayMs: Long = 25L) {
        tileJob?.cancel()
        tileJob = scope.launch {
            delay(delayMs)
            val state = uiState.value
            val viewW = state.viewportWidth
            val viewH = state.viewportHeight
            if (viewW <= 1f || viewH <= 1f) return@launch

            val settingsSnapshot = state.inkSettings
            val cx = viewW / 2f
            val cy = viewH / 2f
            // Generous 18% over-scan buffer keeps small pans & nudges razor-sharp immediately
            val padX = viewW * 0.18f
            val padY = viewH * 0.18f

            if (state.step == AppStep.PANTOGRAPH) {
                updateDualPantographTiles(state, viewW, viewH, cx, cy, padX, padY, settingsSnapshot)
            } else {
                updateSingleMapTile(state, viewW, viewH, cx, cy, padX, padY, settingsSnapshot)
            }
        }
    }

    private suspend fun updateDualPantographTiles(
        state: PantographUiState,
        viewW: Float,
        viewH: Float,
        cx: Float,
        cy: Float,
        padX: Float,
        padY: Float,
        settingsSnapshot: InkSettings,
    ) {
        val cam = state.pantographCamera
        if (cam.scale < 0.72f) {
            if (state.highResTile != null || state.secondaryHighResTile != null || state.extraHighResTiles.isNotEmpty()) {
                uiState.update {
                    it.copy(
                        highResTile = null,
                        secondaryHighResTile = null,
                        extraHighResTiles = emptyMap(),
                        isRenderingHdTile = false,
                    )
                }
            }
            return
        }

        val m1 = state.map1
        val m2 = state.map2
        val visiblePdfExtras = state.extraLayers.filter {
            it.isPdf && !it.hasLensCorrection && it.isVisible && it.cachedPdfPath != null && it.width > 0 && it.height > 0
        }
        val visiblePdfCount = (if (m1.isPdf && !m1.hasLensCorrection && m1.isVisible) 1 else 0) +
            (if (m2.isPdf && !m2.hasLensCorrection && m2.isVisible) 1 else 0) +
            visiblePdfExtras.size
        val dualMode = visiblePdfCount >= 2
        val safeTileMax = MapImageProcessor.computeSafeTileMaxDim(app, dualLayer = dualMode)

        uiState.update { it.copy(isRenderingHdTile = true) }
        try {
            val (tile1, tile2, extraTiles) = withContext(Dispatchers.Default) {
                val b1W = m1.width.toFloat()
                val b1H = m1.height.toFloat()

                val t1 = if (m1.isPdf && !m1.hasLensCorrection && m1.isVisible && m1.cachedPdfPath != null && b1W > 0f && b1H > 0f) {
                    val l1 = ((-padX - cx - cam.offsetX) / cam.scale + b1W / 2f).coerceIn(0f, b1W)
                    val tp1 = ((-padY - cy - cam.offsetY) / cam.scale + b1H / 2f).coerceIn(0f, b1H)
                    val r1 = ((viewW + padX - cx - cam.offsetX) / cam.scale + b1W / 2f).coerceIn(0f, b1W)
                    val bt1 = ((viewH + padY - cy - cam.offsetY) / cam.scale + b1H / 2f).coerceIn(0f, b1H)
                    if (r1 - l1 >= 8f && bt1 - tp1 >= 8f) {
                        renderTintedTile(
                            layer = m1,
                            baseLeft = l1, baseTop = tp1, baseRight = r1, baseBottom = bt1,
                            desiredW = (r1 - l1) * cam.scale,
                            desiredH = (bt1 - tp1) * cam.scale,
                            maxTileDim = safeTileMax,
                            settings = settingsSnapshot,
                        )
                    } else null
                } else null

                val t2 = if (m2.isPdf && !m2.hasLensCorrection && m2.isVisible && m2.cachedPdfPath != null && m2.width > 0 && m2.height > 0) {
                    renderSecondaryTile(state, m1, m2, cam.scale, cam.offsetX, cam.offsetY, viewW, viewH, cx, cy, padX, padY, b1W, b1H, safeTileMax, settingsSnapshot)
                } else null

                val extrasMap = buildMap<Int, HighResTile> {
                    for (extra in visiblePdfExtras) {
                        val tile = renderSecondaryTile(
                            state, m1, extra, cam.scale, cam.offsetX, cam.offsetY,
                            viewW, viewH, cx, cy, padX, padY, b1W, b1H, safeTileMax, settingsSnapshot,
                        )
                        if (tile != null) put(extra.slotNumber, tile)
                    }
                }

                Triple(t1, t2, extrasMap)
            }

            uiState.update { st ->
                if (st.step == AppStep.PANTOGRAPH) {
                    st.copy(
                        highResTile = tile1,
                        secondaryHighResTile = tile2,
                        extraHighResTiles = extraTiles,
                        isRenderingHdTile = false,
                    )
                } else {
                    st.copy(isRenderingHdTile = false)
                }
            }
        } catch (_: Exception) {
            uiState.update { it.copy(isRenderingHdTile = false) }
        }
    }

    private fun renderSecondaryTile(
        state: PantographUiState,
        m1: MapLayer,
        m2: MapLayer,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        viewW: Float,
        viewH: Float,
        cx: Float,
        cy: Float,
        padX: Float,
        padY: Float,
        b1W: Float,
        b1H: Float,
        safeTileMax: Int,
        settingsSnapshot: InkSettings,
    ): HighResTile? {
        val worldToScreen = Matrix().apply {
            if (b1W > 0f && b1H > 0f) postTranslate(-b1W / 2f, -b1H / 2f)
            postScale(scale, scale)
            postTranslate(cx + offsetX, cy + offsetY)
        }
        val align = ChainAlignmentHelper.computeLayerToWorldMatrix(
            layer = m2,
            allLayers = state.layers,
            fallbackMode = state.mode,
            fineTuneForSlot2 = state.fineTune,
            ransacProtectionEnabled = state.ransacProtectionEnabled,
        )
        val m2ToScreen = Matrix()
        if (align != null) {
            m2ToScreen.set(align)
            m2ToScreen.postConcat(worldToScreen)
        } else {
            m2ToScreen.postTranslate(-m2.width / 2f, -m2.height / 2f)
            m2ToScreen.postScale(scale, scale)
            m2ToScreen.postTranslate(cx + offsetX, cy + offsetY)
        }
        val screenToM2 = Matrix()
        if (!m2ToScreen.invert(screenToM2)) return null
        val corners = floatArrayOf(
            -padX, -padY,
            viewW + padX, -padY,
            viewW + padX, viewH + padY,
            -padX, viewH + padY,
        )
        screenToM2.mapPoints(corners)
        val b2W = m2.width.toFloat()
        val b2H = m2.height.toFloat()
        val l2 = minOf(corners[0], corners[2], corners[4], corners[6]).coerceIn(0f, b2W)
        val tp2 = minOf(corners[1], corners[3], corners[5], corners[7]).coerceIn(0f, b2H)
        val r2 = maxOf(corners[0], corners[2], corners[4], corners[6]).coerceIn(0f, b2W)
        val bt2 = maxOf(corners[1], corners[3], corners[5], corners[7]).coerceIn(0f, b2H)
        if (r2 - l2 < 8f || bt2 - tp2 < 8f) return null
        val edgePts = floatArrayOf(l2, tp2, r2, tp2, l2, bt2)
        m2ToScreen.mapPoints(edgePts)
        val desiredW = hypot(edgePts[2] - edgePts[0], edgePts[3] - edgePts[1]).coerceAtLeast(64f)
        val desiredH = hypot(edgePts[4] - edgePts[0], edgePts[5] - edgePts[1]).coerceAtLeast(64f)
        return renderTintedTile(
            layer = m2,
            baseLeft = l2, baseTop = tp2, baseRight = r2, baseBottom = bt2,
            desiredW = desiredW,
            desiredH = desiredH,
            maxTileDim = safeTileMax,
            settings = settingsSnapshot,
        )
    }

    private suspend fun updateSingleMapTile(
        state: PantographUiState,
        viewW: Float,
        viewH: Float,
        cx: Float,
        cy: Float,
        padX: Float,
        padY: Float,
        settingsSnapshot: InkSettings,
    ) {
        val active = state.activeLayerForSingleView
        if (!active.isPdf || active.hasLensCorrection || active.cachedPdfPath == null) {
            if (state.highResTile != null || state.secondaryHighResTile != null) {
                uiState.update {
                    it.copy(highResTile = null, secondaryHighResTile = null, isRenderingHdTile = false)
                }
            }
            return
        }
        val cam = active.camera
        if (cam.scale < 0.72f) {
            if (state.highResTile != null || state.secondaryHighResTile != null) {
                uiState.update {
                    it.copy(highResTile = null, secondaryHighResTile = null, isRenderingHdTile = false)
                }
            }
            return
        }

        val baseW = active.width.toFloat()
        val baseH = active.height.toFloat()
        val baseLeft = ((-padX - cx - cam.offsetX) / cam.scale + baseW / 2f).coerceIn(0f, baseW)
        val baseTop = ((-padY - cy - cam.offsetY) / cam.scale + baseH / 2f).coerceIn(0f, baseH)
        val baseRight = ((viewW + padX - cx - cam.offsetX) / cam.scale + baseW / 2f).coerceIn(0f, baseW)
        val baseBottom = ((viewH + padY - cy - cam.offsetY) / cam.scale + baseH / 2f).coerceIn(0f, baseH)
        if (baseRight - baseLeft < 8f || baseBottom - baseTop < 8f) return

        val safeTileMax = MapImageProcessor.computeSafeTileMaxDim(app, dualLayer = false)
        val slotSnapshot = active.slotNumber

        uiState.update { it.copy(isRenderingHdTile = true) }
        try {
            val rendered = withContext(Dispatchers.Default) {
                renderTintedTile(
                    layer = active,
                    baseLeft = baseLeft,
                    baseTop = baseTop,
                    baseRight = baseRight,
                    baseBottom = baseBottom,
                    desiredW = (baseRight - baseLeft) * cam.scale,
                    desiredH = (baseBottom - baseTop) * cam.scale,
                    maxTileDim = safeTileMax,
                    settings = settingsSnapshot,
                )
            }
            uiState.update { st ->
                if (st.step != AppStep.PANTOGRAPH && st.activeLayerForSingleView.slotNumber == slotSnapshot) {
                    st.copy(highResTile = rendered, secondaryHighResTile = null, extraHighResTiles = emptyMap(), isRenderingHdTile = false)
                } else {
                    st.copy(isRenderingHdTile = false)
                }
            }
        } catch (_: Exception) {
            uiState.update { it.copy(isRenderingHdTile = false) }
        }
    }

    private fun renderTintedTile(
        layer: MapLayer,
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredW: Float,
        desiredH: Float,
        maxTileDim: Int,
        settings: InkSettings,
    ): HighResTile? {
        val pdfPath = layer.cachedPdfPath ?: return null
        val raw = MapImageProcessor.renderPdfSubRegion(
            cachedPdfPath = pdfPath,
            pdfPageWidthPt = layer.pdfPageWidthPt,
            pdfPageHeightPt = layer.pdfPageHeightPt,
            baseWidthPx = layer.width,
            baseHeightPx = layer.height,
            baseLeft = baseLeft,
            baseTop = baseTop,
            baseRight = baseRight,
            baseBottom = baseBottom,
            desiredScreenWidthPx = desiredW,
            desiredScreenHeightPx = desiredH,
            maxTileDim = maxTileDim,
        ) ?: return null
        val tinted = MapImageProcessor.extractTintedInkBitmap(
            source = raw.bitmap,
            colorOption = layer.colorOption,
            settings = settings,
            isTile = true,
            referencePaperLum = layer.referencePaperLum,
            fullBaseWidthPx = layer.width,
            fullBaseHeightPx = layer.height,
            tileBaseLeft = baseLeft,
            tileBaseTop = baseTop,
            tileBaseRight = baseRight,
            tileBaseBottom = baseBottom,
        )
        if (tinted !== raw.bitmap) raw.bitmap.recycle()
        return HighResTile(
            slotNumber = layer.slotNumber,
            bitmap = tinted,
            baseLeft = baseLeft,
            baseTop = baseTop,
            baseRight = baseRight,
            baseBottom = baseBottom,
            effectiveDpi = raw.effectiveDpi,
            colorOption = layer.colorOption,
            cleanliness = settings.cleanliness,
            boldStroke = settings.boldStroke,
        )
    }
}
