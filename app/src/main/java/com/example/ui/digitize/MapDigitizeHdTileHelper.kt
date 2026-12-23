package com.example.ui.digitize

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

data class DigitizeHdTile(
    val bitmap: Bitmap,
    val baseLeft: Float,
    val baseTop: Float,
    val baseRight: Float,
    val baseBottom: Float,
    val effectiveDpi: Int,
    val sourceKey: String,
    val desiredDensity: Float,
)

/**
 * Compact on-demand HD zoom tile renderer for Map Digitize (`মূল স্ক্যান` & Compare Slider).
 * Keeps RAM tiny while keeping zoomed-in PDF & high-res raster Mouza sheets razor sharp.
 */
internal class MapDigitizeHdTileController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<MapDigitizeUiState>,
) {
    private var tileJob: Job? = null
    private val rasterBoundsCache = HashMap<String, Pair<Int, Int>>()

    fun clear() {
        tileJob?.cancel()
        uiState.update { it.copy(hdTile = null) }
    }

    fun scheduleUpdate(
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredScreenW: Float,
        desiredScreenH: Float,
        zoomRatioToFit: Float,
    ) {
        tileJob?.cancel()
        val st = uiState.value
        val baseBmp = st.sourceBitmap ?: return
        val needsRaw = st.display.showRawScan || st.showCompareSlider || st.activeEditMode
        if (!needsRaw || zoomRatioToFit < 1.15f || st.cachedSourcePath.isBlank()) {
            if (st.hdTile != null) uiState.update { it.copy(hdTile = null) }
            return
        }

        val srcKey = "${st.cachedSourcePath}|${st.pdfPageIndex}"
        val regW = (baseRight - baseLeft).coerceAtLeast(1f)
        val regH = (baseBottom - baseTop).coerceAtLeast(1f)
        val targetDensity = (desiredScreenW / regW).coerceAtLeast(desiredScreenH / regH)

        val cur = st.hdTile
        if (cur != null && cur.sourceKey == srcKey) {
            val covers = cur.baseLeft <= baseLeft + 2f &&
                cur.baseTop <= baseTop + 2f &&
                cur.baseRight >= baseRight - 2f &&
                cur.baseBottom >= baseBottom - 2f
            val denseEnough = cur.desiredDensity >= targetDensity * 0.78f &&
                cur.desiredDensity <= targetDensity * 2.4f
            if (covers && denseEnough) return
        }

        val isPdf = st.isPdfFile && st.pdfPageWidthPt > 1f && st.pdfPageHeightPt > 1f
        val isTiff = st.sourceMimeType.contains("tiff") || st.sourceMimeType.contains("tif") ||
            st.cachedSourcePath.endsWith(".tif", true) || st.cachedSourcePath.endsWith(".tiff", true)
        if (!isPdf && isTiff) return

        tileJob = scope.launch {
            delay(130L)
            val safeMax = MapImageProcessor.computeSafeTileMaxDim(app, dualLayer = false)
            val padX = regW * 0.16f
            val padY = regH * 0.16f
            val tL = (baseLeft - padX).coerceIn(0f, baseBmp.width.toFloat())
            val tT = (baseTop - padY).coerceIn(0f, baseBmp.height.toFloat())
            val tR = (baseRight + padX).coerceIn(tL + 1f, baseBmp.width.toFloat())
            val tB = (baseBottom + padY).coerceIn(tT + 1f, baseBmp.height.toFloat())
            val tDesiredW = (tR - tL) * (desiredScreenW / regW)
            val tDesiredH = (tB - tT) * (desiredScreenH / regH)
            val path = st.cachedSourcePath
            val pdfW = st.pdfPageWidthPt
            val pdfH = st.pdfPageHeightPt
            val pageIdx = st.pdfPageIndex

            val rendered = withContext(Dispatchers.Default) {
                runCatching {
                    val raw = if (isPdf) {
                        MapImageProcessor.renderPdfSubRegion(
                            cachedPdfPath = path,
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
                            maxTileDim = safeMax,
                            pageIndex = pageIdx,
                        )?.let { it.bitmap to it.effectiveDpi }
                    } else {
                        decodeRasterRegion(path, baseBmp.width, baseBmp.height, tL, tT, tR, tB, tDesiredW, tDesiredH, safeMax)
                    } ?: return@runCatching null

                    DigitizeHdTile(raw.first, tL, tT, tR, tB, raw.second, srcKey, targetDensity)
                }.getOrNull()
            }

            uiState.update { curState ->
                if (rendered != null && "${curState.cachedSourcePath}|${curState.pdfPageIndex}" == srcKey) {
                    curState.copy(hdTile = rendered)
                } else curState
            }
        }
    }

    private fun decodeRasterRegion(
        sourcePath: String,
        baseW: Int,
        baseH: Int,
        baseL: Float,
        baseT: Float,
        baseR: Float,
        baseB: Float,
        desiredW: Float,
        desiredH: Float,
        maxDim: Int,
    ): Pair<Bitmap, Int>? {
        if (!File(sourcePath).exists()) return null
        val (origW, origH) = rasterBoundsCache.getOrPut(sourcePath) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourcePath, opts)
            opts.outWidth to opts.outHeight
        }
        if (origW <= baseW * 1.15f && origH <= baseH * 1.15f) return null
        val sx = origW.toFloat() / baseW.toFloat()
        val sy = origH.toFloat() / baseH.toFloat()
        val rect = Rect(
            (baseL * sx).roundToInt().coerceIn(0, origW - 1),
            (baseT * sy).roundToInt().coerceIn(0, origH - 1),
            (baseR * sx).roundToInt().coerceIn(1, origW),
            (baseB * sy).roundToInt().coerceIn(1, origH),
        )
        if (rect.width() < 16 || rect.height() < 16) return null
        val rawMax = max(rect.width(), rect.height()).toFloat()
        val targetMax = min(maxDim.toFloat(), max(desiredW, desiredH).coerceAtLeast(256f))
        var sample = 1
        while ((rawMax / (sample * 2)) >= targetMax) sample *= 2

        val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BitmapRegionDecoder.newInstance(sourcePath)
        } else {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(sourcePath, false)
        } ?: return null

        return try {
            val region = decoder.decodeRegion(
                rect,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return null
            val out = if (region.hasAlpha()) {
                val white = Bitmap.createBitmap(region.width, region.height, Bitmap.Config.ARGB_8888)
                Canvas(white).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(region, 0f, 0f, null)
                }
                white
            } else region
            out to 0
        } finally {
            runCatching { decoder.recycle() }
        }
    }
}
