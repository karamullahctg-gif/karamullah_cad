package com.example.ui.autodag

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import com.example.processing.MapImageProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Compact high-DPI tile rendered on-demand directly from the untouched original file
 * (PDF via MapImageProcessor.renderPdfSubRegion up to 600 DPI, or large JPG/PNG/WEBP via BitmapRegionDecoder).
 * Keeps RAM tiny (~6–9 MB max) so giant Mouza sheets stay razor-sharp without freezing the phone.
 */
data class AutoDagHdTile(
    val bitmap: Bitmap,
    val baseLeft: Float,
    val baseTop: Float,
    val baseRight: Float,
    val baseBottom: Float,
    val effectiveDpi: Int,
    val sourceKey: String,
    val desiredDensity: Float,
    val rawBitmap: Bitmap? = null,
)

internal class AutoDagHdTileController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<AutoDagUiState>,
) {
    private var tileJob: Job? = null
    private val rasterBoundsCache = HashMap<String, Pair<Int, Int>>()

    private data class LastRequest(
        val baseLeft: Float,
        val baseTop: Float,
        val baseRight: Float,
        val baseBottom: Float,
        val desiredScreenW: Float,
        val desiredScreenH: Float,
        val zoomRatioToFit: Float,
    )

    private var lastRequest: LastRequest? = null

    fun clear() {
        tileJob?.cancel()
        lastRequest = null
        uiState.update { it.copy(hdTile = null, isRenderingHdTile = false) }
    }

    fun refreshLastIfZoomed() {
        val req = lastRequest ?: return
        scheduleUpdate(
            baseLeft = req.baseLeft,
            baseTop = req.baseTop,
            baseRight = req.baseRight,
            baseBottom = req.baseBottom,
            desiredScreenW = req.desiredScreenW,
            desiredScreenH = req.desiredScreenH,
            zoomRatioToFit = req.zoomRatioToFit,
            forceRefresh = true,
        )
    }

    fun scheduleUpdate(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredScreenW: Float,
        desiredScreenH: Float,
        zoomRatioToFit: Float,
        forceRefresh: Boolean = false,
    ) {
        lastRequest = LastRequest(baseLeft, baseTop, baseRight, baseBottom, desiredScreenW, desiredScreenH, zoomRatioToFit)
        tileJob?.cancel()

        val state = uiState.value
        val baseBmp = state.sourceBitmap ?: return
        val sourcePath = state.cachedSourcePath
        if (sourcePath.isBlank()) return

        // On full-sheet overview (< 1.04x fit), show the lightweight base sheet — zero extra RAM/CPU.
        if (zoomRatioToFit < 1.04f) {
            if (state.hdTile != null || state.isRenderingHdTile) {
                uiState.update { it.copy(hdTile = null, isRenderingHdTile = false) }
            }
            return
        }

        val srcKey = buildSourceKey(state)
        val regW = (baseRight - baseLeft).coerceAtLeast(1f)
        val regH = (baseBottom - baseTop).coerceAtLeast(1f)
        val targetDensity = (desiredScreenW / regW).coerceAtLeast(desiredScreenH / regH)

        // Reuse existing HD tile if it already covers this visible box sharply with the same filter/source.
        val curTile = state.hdTile
        if (!forceRefresh && curTile != null && curTile.sourceKey == srcKey) {
            val coversBox = curTile.baseLeft <= baseLeft + 2f &&
                curTile.baseTop <= baseTop + 2f &&
                curTile.baseRight >= baseRight - 2f &&
                curTile.baseBottom >= baseBottom - 2f
            val denseEnough = curTile.desiredDensity >= targetDensity * 0.80f &&
                curTile.desiredDensity <= targetDensity * 2.2f
            if (coversBox && denseEnough) return
        }

        val isPdf = state.isPdfFile && state.pdfPageWidthPt > 1f && state.pdfPageHeightPt > 1f
        val isTiff = state.sourceMimeType.contains("tiff") || state.sourceMimeType.contains("tif") ||
            sourcePath.endsWith(".tif", true) || sourcePath.endsWith(".tiff", true)
        if (!isPdf && isTiff) return // libtiff region decoding not supported natively; keep base sheet smooth

        tileJob = scope.launch {
            delay(120L) // Debounce rapid pinch/pan for buttery 60fps gestures
            val safeTileMax = MapImageProcessor.computeSafeTileMaxDim(app, dualLayer = false)
            val baseW = baseBmp.width.toFloat()
            val baseH = baseBmp.height.toFloat()

            // Add generous 18% over-scan margin so micro-pans & loupe stay sharp instantly
            val padX = regW * 0.18f
            val padY = regH * 0.18f
            val tL = (baseLeft - padX).coerceIn(0f, baseW)
            val tT = (baseTop - padY).coerceIn(0f, baseH)
            val tR = (baseRight + padX).coerceIn(tL + 1f, baseW)
            val tB = (baseBottom + padY).coerceIn(tT + 1f, baseH)
            val tDesiredW = (tR - tL) * (desiredScreenW / regW)
            val tDesiredH = (tB - tT) * (desiredScreenH / regH)

            val filterPreset = state.filterPreset
            val brightness = state.brightness
            val contrast = state.contrast
            val pdfW = state.pdfPageWidthPt
            val pdfH = state.pdfPageHeightPt
            val pageIdx = state.pdfPageIndex

            uiState.update { it.copy(isRenderingHdTile = true) }
            try {
                val rendered = withContext(Dispatchers.Default) {
                    val rawResult = if (isPdf) {
                        MapImageProcessor.renderPdfSubRegion(
                            cachedPdfPath = sourcePath,
                            pdfPageWidthPt = pdfW,
                            pdfPageHeightPt = pdfH,
                            baseWidthPx = baseBmp.width,
                            baseHeightPx = baseBmp.height,
                            baseLeft = tL,
                            baseTop = tT,
                            baseRight = tR,
                            baseBottom = tB,
                            desiredScreenWidthPx = tDesiredW,
                            desiredScreenHeightPx = tDesiredH,
                            maxTileDim = safeTileMax,
                            pageIndex = pageIdx,
                        )?.let { it.bitmap to it.effectiveDpi }
                    } else {
                        renderRasterSubRegion(
                            sourcePath = sourcePath,
                            baseWidthPx = baseBmp.width,
                            baseHeightPx = baseBmp.height,
                            baseLeft = tL,
                            baseTop = tT,
                            baseRight = tR,
                            baseBottom = tB,
                            desiredScreenW = tDesiredW,
                            desiredScreenH = tDesiredH,
                            maxTileDim = safeTileMax,
                        )
                    } ?: return@withContext null

                    val (rawBmp, dpi) = rawResult
                    val isIdentityFilter = AutoDagImageFilter.isIdentity(filterPreset, brightness, contrast)
                    val finalBmp = if (isIdentityFilter) {
                        rawBmp
                    } else {
                        AutoDagImageFilter.applyFilter(rawBmp, filterPreset, brightness, contrast)
                    }
                    AutoDagHdTile(
                        bitmap = finalBmp,
                        baseLeft = tL,
                        baseTop = tT,
                        baseRight = tR,
                        baseBottom = tB,
                        effectiveDpi = dpi,
                        sourceKey = srcKey,
                        desiredDensity = targetDensity,
                        rawBitmap = if (isIdentityFilter) null else rawBmp,
                    )
                }

                uiState.update { st ->
                    if (rendered != null && buildSourceKey(st) == srcKey) {
                        st.copy(hdTile = rendered, isRenderingHdTile = false)
                    } else {
                        st.copy(isRenderingHdTile = false)
                    }
                }
            } catch (_: Throwable) {
                uiState.update { it.copy(isRenderingHdTile = false) }
            }
        }
    }

    private fun renderRasterSubRegion(
        sourcePath: String,
        baseWidthPx: Int,
        baseHeightPx: Int,
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredScreenW: Float,
        desiredScreenH: Float,
        maxTileDim: Int,
    ): Pair<Bitmap, Int>? {
        val file = File(sourcePath)
        if (!file.exists()) return null

        val (origW, origH) = rasterBoundsCache.getOrPut(sourcePath) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourcePath, opts)
            opts.outWidth to opts.outHeight
        }
        // Skip region decoding if original image isn't larger than the base sheet
        if (origW <= baseWidthPx * 1.15f && origH <= baseHeightPx * 1.15f) return null
        if (origW <= 0 || origH <= 0) return null

        val sx = origW.toFloat() / baseWidthPx.toFloat()
        val sy = origH.toFloat() / baseHeightPx.toFloat()
        val rect = Rect(
            (baseLeft * sx).roundToInt().coerceIn(0, origW - 1),
            (baseTop * sy).roundToInt().coerceIn(0, origH - 1),
            (baseRight * sx).roundToInt().coerceIn(1, origW),
            (baseBottom * sy).roundToInt().coerceIn(1, origH),
        )
        if (rect.width() < 16 || rect.height() < 16) return null

        val rawMax = max(rect.width(), rect.height()).toFloat()
        val targetMax = min(maxTileDim.toFloat(), max(desiredScreenW, desiredScreenH).coerceAtLeast(256f))
        var sample = 1
        while ((rawMax / (sample * 2)) >= targetMax) sample *= 2

        val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BitmapRegionDecoder.newInstance(sourcePath)
        } else {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(sourcePath, false)
        } ?: return null

        return try {
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val region = decoder.decodeRegion(rect, decodeOpts) ?: return null
            val out = if (region.hasAlpha()) {
                val white = Bitmap.createBitmap(region.width, region.height, Bitmap.Config.ARGB_8888)
                Canvas(white).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(region, 0f, 0f, null)
                }
                region.recycle()
                white
            } else region
            // Raster images lack physical page inch dimensions; 0 signals crisp original-resolution HD tile
            out to 0
        } finally {
            runCatching { decoder.recycle() }
        }
    }

    private fun buildSourceKey(s: AutoDagUiState): String =
        "${s.cachedSourcePath}|${s.pdfPageIndex}|${s.filterPreset.id}|${s.brightness}|${s.contrast}"
}
