package com.example.ui.mapnoksha

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.HybridExportKind
import com.example.data.HybridPdfExportResult
import com.example.model.InkSettings
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import com.example.processing.MapImageProcessor
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.latToMercatorY
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.lonToMercatorX
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.mercatorXToLon
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.mercatorXToPx
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.mercatorYToLat
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.mercatorYToPx
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class NokshaPdfExportScope(val labelBn: String, val descBn: String) {
    AUTO("অটো", "নকশা বসানো থাকলে পুরো নকশা, না থাকলে বর্তমান স্ক্রিন"),
    FULL_OVERLAY("পুরো নকশা", "সব দৃশ্যমান নকশা ও মাপ করা দাগ একসাথে"),
    CURRENT_VIEW("বর্তমান স্ক্রিন", "এখন ম্যাপে যতটুকু দেখা যাচ্ছে ঠিক ততটুকু"),
}

/**
 * Pantograph-grade tiled lossless high-DPI PDF exporter for Satellite Map Overlay (ম্যাপে নকশা ওভারলে).
 * - Renders up to 300 DPI (up to 5,760 px long side on normal RAM devices, 3,840 px on low-RAM).
 * - Streams output tile-by-tile via PDFBox LosslessFactory (Flate compression, zero JPEG blur, tiny peak RAM).
 * - Re-renders every Mouza PDF layer directly from its untouched original PDF sub-region (up to 600 DPI)
 *   with boldStroke = false so tiny Bengali plot numbers stay razor-sharp without double-resampling.
 * - Downloads satellite/map tiles once into a compact compressed byte cache (~2-3 MB) shared across all tiles.
 */
object MapNokshaPdfExporter {

    private const val TILE_SIZE = 256
    private const val MAX_TILES_NORMAL_RAM = 121 // up to 11x11 satellite tiles for sharper imagery
    private const val MAX_TILES_LOW_RAM = 64

    @Volatile
    private var pdfBoxInitialized = false

    private fun ensurePdfBoxInitialized(context: Context) {
        if (!pdfBoxInitialized) {
            synchronized(this) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    pdfBoxInitialized = true
                }
            }
        }
    }

    fun launchExport(
        context: Context,
        scope: CoroutineScope,
        uiState: MutableStateFlow<MapNokshaUiState>,
        exportScope: NokshaPdfExportScope,
    ) {
        val state = uiState.value
        if (state.isExportingPdf) return
        scope.launch {
            uiState.update {
                it.copy(
                    showExportSheet = false,
                    pdfExportScope = exportScope,
                    isExportingPdf = true,
                    statusMessage = "উচ্চ-ডিপিআই PDF তৈরি হচ্ছে...",
                )
            }
            runCatching {
                exportPdfAsync(
                    context = context,
                    state = state,
                    scope = exportScope,
                    onProgress = { msg -> uiState.update { cur -> cur.copy(statusMessage = msg) } },
                )
            }
                .onSuccess { res ->
                    uiState.update {
                        it.copy(
                            isExportingPdf = false,
                            lastPdfExport = res,
                            statusMessage = "${toBengaliDigits(res.effectiveDpi)} DPI HD PDF প্রস্তুত: ${res.fileName}",
                        )
                    }
                }
                .onFailure { err ->
                    uiState.update {
                        it.copy(isExportingPdf = false, errorMessage = "PDF তৈরি করা যায়নি: ${err.message ?: ""}")
                    }
                }
        }
    }

    private data class LayerSnapshot(
        val name: String,
        val displayBitmap: Bitmap,
        val sourceBitmap: Bitmap,
        val cachedPdfPath: String?,
        val pdfPageWidthPt: Float,
        val pdfPageHeightPt: Float,
        val inkStyle: NokshaInkStyle,
        val refLum: Float,
        val cleanBorder: Boolean,
        val sheetPoints: List<PointFData>,
        val mapPoints: List<GeoPoint>,
        val warpCount: Int,
        val opacity: Float,
    ) {
        val hasValidPdf: Boolean
            get() = !cachedPdfPath.isNullOrBlank() &&
                pdfPageWidthPt > 0f &&
                pdfPageHeightPt > 0f &&
                File(cachedPdfPath).let { it.exists() && it.canRead() }
    }

    private data class CachedMapTile(
        val layerIdx: Int,
        val tx: Int,
        val ty: Int,
        val bytes: ByteArray,
    )

    suspend fun exportPdfAsync(
        context: Context,
        state: MapNokshaUiState,
        scope: NokshaPdfExportScope,
        onProgress: (String) -> Unit = {},
    ): HybridPdfExportResult = withContext(Dispatchers.Default) {
        val appContext = context.applicationContext
        ensurePdfBoxInitialized(appContext)

        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val memClass = am?.memoryClass ?: 128
        val targetDpi = if (isLowRam) 220 else 300
        val maxMapDim = when {
            isLowRam -> 3840
            memClass >= 256 -> 5760
            else -> 4800
        }
        val outTileSize = if (isLowRam || memClass < 160) 1024 else 1280
        val maxSatTiles = if (isLowRam) MAX_TILES_LOW_RAM else MAX_TILES_NORMAL_RAM

        val layers = buildLayerSnapshots(state)
        val resolvedScope = when (scope) {
            NokshaPdfExportScope.AUTO -> if (layers.isNotEmpty() || state.plots.any { it.points.size >= 3 } || state.tapePoints.size >= 2) {
                NokshaPdfExportScope.FULL_OVERLAY
            } else {
                NokshaPdfExportScope.CURRENT_VIEW
            }
            else -> scope
        }

        val bounds = if (resolvedScope == NokshaPdfExportScope.FULL_OVERLAY) {
            computeOverlayBounds(layers, state.plots, state.tapePoints) ?: computeViewportBounds(state)
        } else {
            computeViewportBounds(state)
        }

        val aspect = (bounds.width / bounds.height).coerceIn(0.42, 2.35)
        val (mapW, mapH) = if (aspect >= 1.0) {
            maxMapDim to (maxMapDim / aspect).roundToInt().coerceAtLeast(900)
        } else {
            (maxMapDim * aspect).roundToInt().coerceAtLeast(900) to maxMapDim
        }

        val footerH = (mapH * 0.082f).roundToInt().coerceIn(140, 340)
        val totalW = mapW
        val totalH = mapH + footerH

        val centerLat = mercatorYToLat((bounds.northY + bounds.southY) * 0.5)
        val centerLon = mercatorXToLon((bounds.westX + bounds.eastX) * 0.5)
        val mapSpanMetersW = (bounds.eastX - bounds.westX) * 2.0 * PI * 6_378_137.0 * cos(Math.toRadians(centerLat)).coerceAtLeast(0.05)

        // 1. Download satellite/map background tiles ONCE into a tiny compressed ByteArray cache
        onProgress("স্যাটেলাইট ম্যাপ টাইলস সংগ্রহ হচ্ছে...")
        val zoom = chooseBestTileZoom(bounds, mapW, state.mapLayerType, maxSatTiles)
        val userAgent = "${appContext.packageName}/1.0 (SurveyMapOverlay)"
        val cachedSatTiles = fetchMapTileCache(state.mapLayerType, bounds, zoom, userAgent)
        val hasBaseTiles = cachedSatTiles.any { it.layerIdx == 0 }

        // 2. Pre-prepare crisp boldStroke=false fallback bitmaps ONLY for non-PDF photo layers
        val photoFallbackMap = HashMap<Int, Bitmap>()
        val createdFallbackBitmaps = mutableListOf<Bitmap>()
        try {
            layers.forEachIndexed { idx, layer ->
                if (!layer.hasValidPdf && !layer.sourceBitmap.isRecycled) {
                    val crisp = buildCrispBitmap(
                        source = layer.sourceBitmap,
                        style = layer.inkStyle,
                        refLum = layer.refLum,
                        cleanBorder = layer.cleanBorder,
                    )
                    photoFallbackMap[idx] = crisp
                    if (crisp !== layer.sourceBitmap && crisp !== layer.displayBitmap) {
                        createdFallbackBitmaps.add(crisp)
                    }
                }
            }

            // 3. Stream lossless Flate PNG tiles directly into PDFBox document (peak RAM ~ 1 tile!)
            val pageW = (totalW * 72f) / targetDpi.toFloat()
            val pageH = (totalH * 72f) / targetDpi.toFloat()
            val outDoc = PDDocument()
            try {
                val page = PDPage(PDRectangle(pageW, pageH))
                outDoc.addPage(page)

                val cols = ceil(mapW.toFloat() / outTileSize).toInt().coerceAtLeast(1)
                val rows = ceil(mapH.toFloat() / outTileSize).toInt().coerceAtLeast(1)
                val totalTiles = cols * rows

                PDPageContentStream(outDoc, page, PDPageContentStream.AppendMode.OVERWRITE, true, true).use { cs ->
                    var done = 0
                    for (r in 0 until rows) {
                        val tTopPx = r * outTileSize
                        val tH = min(outTileSize, mapH - tTopPx)
                        for (c in 0 until cols) {
                            val tLeftPx = c * outTileSize
                            val tW = min(outTileSize, mapW - tLeftPx)
                            done++
                            onProgress("লসলেস ${toBengaliDigits(targetDpi)} DPI PDF তৈরি হচ্ছে ($done/$totalTiles)...")

                            val tileBmp = Bitmap.createBitmap(tW, tH, Bitmap.Config.ARGB_8888)
                            try {
                                val tileCanvas = Canvas(tileBmp)
                                tileCanvas.drawColor(Color.parseColor("#E6ECF2"))

                                // (a) Satellite/map background tiles intersecting this output tile
                                drawCachedMapTilesIntoRegion(
                                    canvas = tileCanvas,
                                    cachedTiles = cachedSatTiles,
                                    bounds = bounds,
                                    zoom = zoom,
                                    fullMapW = mapW,
                                    fullMapH = mapH,
                                    regionLeft = tLeftPx,
                                    regionTop = tTopPx,
                                    regionW = tW,
                                    regionH = tH,
                                )

                                // (b) Crisp Mouza PDF sub-region (up to 600 DPI, boldStroke=false) or full photo
                                drawOverlayLayersIntoRegion(
                                    canvas = tileCanvas,
                                    layers = layers,
                                    photoFallbackMap = photoFallbackMap,
                                    bounds = bounds,
                                    fullMapW = mapW,
                                    fullMapH = mapH,
                                    regionLeft = tLeftPx,
                                    regionTop = tTopPx,
                                    regionW = tW,
                                    regionH = tH,
                                    maxSubDim = max(tW, tH).coerceAtLeast(1280),
                                )

                                // (c) Crisp plots, Bengali labels, tape line, and pins shaped by HarfBuzz
                                tileCanvas.save()
                                tileCanvas.translate(-tLeftPx.toFloat(), -tTopPx.toFloat())
                                MapNokshaPdfAnnotations.drawVectorAnnotations(tileCanvas, state, bounds, mapW, mapH)
                                tileCanvas.restore()

                                val pdImg = LosslessFactory.createFromImage(outDoc, tileBmp)
                                val xPt = (tLeftPx.toFloat() / totalW) * pageW
                                val wPt = (tW.toFloat() / totalW) * pageW
                                val hPt = (tH.toFloat() / totalH) * pageH
                                val yPt = pageH - ((tTopPx + tH).toFloat() / totalH) * pageH
                                cs.drawImage(pdImg, xPt, yPt, wPt, hPt)
                            } finally {
                                if (!tileBmp.isRecycled) tileBmp.recycle()
                            }
                        }
                    }

                    // (d) Crisp full-width Bengali footer strip + graphic scale bar
                    onProgress("ফুটার ও স্কেল বার যুক্ত হচ্ছে...")
                    val footerBmp = Bitmap.createBitmap(totalW, footerH, Bitmap.Config.ARGB_8888)
                    try {
                        val fCanvas = Canvas(footerBmp)
                        fCanvas.translate(0f, -mapH.toFloat())
                        MapNokshaPdfAnnotations.drawFooterBar(
                            canvas = fCanvas,
                            mapW = mapW,
                            mapH = mapH,
                            footerH = footerH,
                            title = state.sheetFileName.ifBlank { "স্যাটেলাইট নকশা ওভারলে" },
                            layerCount = layers.size,
                            mapLayerType = state.mapLayerType,
                            centerLat = centerLat,
                            centerLon = centerLon,
                            mapSpanMetersW = mapSpanMetersW,
                            offlineNote = !hasBaseTiles,
                            effectiveDpi = targetDpi,
                        )
                        val footerImg = LosslessFactory.createFromImage(outDoc, footerBmp)
                        val footerHPt = (footerH.toFloat() / totalH) * pageH
                        cs.drawImage(footerImg, 0f, 0f, pageW, footerHPt)
                    } finally {
                        if (!footerBmp.isRecycled) footerBmp.recycle()
                    }
                }

                onProgress("PDF ফাইল সংরক্ষণ হচ্ছে...")
                val fileName = buildFileName(state.sheetFileName)
                val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                cleanupOldCachedExports(exportDir)
                val cacheFile = File(exportDir, fileName)
                withContext(Dispatchers.IO) {
                    FileOutputStream(cacheFile).use { fos -> outDoc.save(fos) }
                }

                val savedLabel = saveCopyToDownloads(appContext, cacheFile, fileName)
                val shareUri: Uri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    cacheFile,
                )

                HybridPdfExportResult(
                    fileName = fileName,
                    exportKind = HybridExportKind.LOSSLESS_TILED,
                    effectiveDpi = targetDpi,
                    outputWidthPx = totalW,
                    outputHeightPx = totalH,
                    fileSizeBytes = cacheFile.length(),
                    savedLocationLabel = savedLabel,
                    shareUri = shareUri,
                )
            } finally {
                runCatching { outDoc.close() }
            }
        } finally {
            createdFallbackBitmaps.forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    private fun buildLayerSnapshots(state: MapNokshaUiState): List<LayerSnapshot> = buildList {
        state.extraSheets.forEach { extra ->
            if (!extra.isVisible || extra.opacity <= 0.01f || extra.displayBitmap.isRecycled) return@forEach
            val (sPts, mPts) = extra.renderAnchorPair
            val targetCount = if (extra.mode == MapNokshaMode.ONE_POINT) 2 else extra.mode.pointCount
            val count = minOf(sPts.size, mPts.size, targetCount)
            if (count == 2 || count == 4) {
                add(
                    LayerSnapshot(
                        name = extra.labelTag.ifBlank { extra.fileName },
                        displayBitmap = extra.displayBitmap,
                        sourceBitmap = extra.sourceBitmap,
                        cachedPdfPath = extra.cachedPdfPath,
                        pdfPageWidthPt = extra.pdfPageWidthPt,
                        pdfPageHeightPt = extra.pdfPageHeightPt,
                        inkStyle = extra.inkStyle,
                        refLum = extra.refPaperLum,
                        cleanBorder = true,
                        sheetPoints = sPts,
                        mapPoints = mPts,
                        warpCount = count,
                        opacity = extra.opacity,
                    )
                )
            }
        }
        val activeBmp = state.displayBitmap
        val activeSrc = state.sourceBitmap ?: activeBmp
        if (state.isOverlayVisible && state.sheetOpacity > 0.01f && activeBmp != null && activeSrc != null && !activeBmp.isRecycled) {
            val (sPts, mPts) = state.renderAnchorPair
            val targetCount = if (state.mode == MapNokshaMode.ONE_POINT) 2 else state.mode.pointCount
            val count = minOf(sPts.size, mPts.size, targetCount)
            if (count == 2 || count == 4) {
                add(
                    LayerSnapshot(
                        name = state.activeLayerTag.ifBlank { state.sheetFileName.ifBlank { "মৌজা নকশা" } },
                        displayBitmap = activeBmp,
                        sourceBitmap = activeSrc,
                        cachedPdfPath = state.cachedPdfPath,
                        pdfPageWidthPt = state.pdfPageWidthPt,
                        pdfPageHeightPt = state.pdfPageHeightPt,
                        inkStyle = state.sheetInkStyle,
                        refLum = state.referencePaperLum,
                        cleanBorder = state.cleanOuterBorder,
                        sheetPoints = sPts,
                        mapPoints = mPts,
                        warpCount = count,
                        opacity = state.sheetOpacity,
                    )
                )
            }
        }
    }

    private fun drawOverlayLayersIntoRegion(
        canvas: Canvas,
        layers: List<LayerSnapshot>,
        photoFallbackMap: Map<Int, Bitmap>,
        bounds: MercatorBounds,
        fullMapW: Int,
        fullMapH: Int,
        regionLeft: Int,
        regionTop: Int,
        regionW: Int,
        regionH: Int,
        maxSubDim: Int,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        layers.forEachIndexed { idx, layer ->
            val baseW = layer.displayBitmap.width.coerceAtLeast(1)
            val baseH = layer.displayBitmap.height.coerceAtLeast(1)

            val srcBase = FloatArray(layer.warpCount * 2)
            val dstOut = FloatArray(layer.warpCount * 2)
            for (i in 0 until layer.warpCount) {
                srcBase[i * 2] = layer.sheetPoints[i].x
                srcBase[i * 2 + 1] = layer.sheetPoints[i].y
                dstOut[i * 2] = mercatorXToPx(lonToMercatorX(layer.mapPoints[i].longitude), bounds, fullMapW)
                dstOut[i * 2 + 1] = mercatorYToPx(latToMercatorY(layer.mapPoints[i].latitude), bounds, fullMapH)
            }

            val layerToTile = Matrix()
            if (!layerToTile.setPolyToPoly(srcBase, 0, dstOut, 0, layer.warpCount)) return@forEachIndexed
            layerToTile.postTranslate(-regionLeft.toFloat(), -regionTop.toFloat())
            paint.alpha = (layer.opacity * 255f).roundToInt().coerceIn(0, 255)

            // Preferred path: render ONLY the visible sub-region directly from the untouched original PDF
            if (layer.hasValidPdf) {
                val tileToLayer = Matrix()
                if (!layerToTile.invert(tileToLayer)) return@forEachIndexed
                val pad = 4f
                val corners = floatArrayOf(
                    -pad, -pad,
                    regionW + pad, -pad,
                    regionW + pad, regionH + pad,
                    -pad, regionH + pad,
                )
                tileToLayer.mapPoints(corners)
                if (corners.any { !it.isFinite() }) return@forEachIndexed

                val bw = baseW.toFloat()
                val bh = baseH.toFloat()
                val lLeft = minOf(corners[0], corners[2], corners[4], corners[6]).coerceIn(0f, bw)
                val lTop = minOf(corners[1], corners[3], corners[5], corners[7]).coerceIn(0f, bh)
                val lRight = maxOf(corners[0], corners[2], corners[4], corners[6]).coerceIn(0f, bw)
                val lBottom = maxOf(corners[1], corners[3], corners[5], corners[7]).coerceIn(0f, bh)
                if (lRight - lLeft < 1f || lBottom - lTop < 1f) return@forEachIndexed

                val edgePts = floatArrayOf(lLeft, lTop, lRight, lTop, lLeft, lBottom)
                layerToTile.mapPoints(edgePts)
                val desiredW = (hypot(edgePts[2] - edgePts[0], edgePts[3] - edgePts[1]) * 1.08f).coerceAtLeast(64f)
                val desiredH = (hypot(edgePts[4] - edgePts[0], edgePts[5] - edgePts[1]) * 1.08f).coerceAtLeast(64f)

                val sub = runCatching {
                    MapImageProcessor.renderPdfSubRegion(
                        cachedPdfPath = layer.cachedPdfPath!!,
                        pdfPageWidthPt = layer.pdfPageWidthPt,
                        pdfPageHeightPt = layer.pdfPageHeightPt,
                        baseWidthPx = baseW,
                        baseHeightPx = baseH,
                        baseLeft = lLeft,
                        baseTop = lTop,
                        baseRight = lRight,
                        baseBottom = lBottom,
                        desiredScreenWidthPx = desiredW,
                        desiredScreenHeightPx = desiredH,
                        maxTileDim = maxSubDim,
                    )
                }.getOrNull()

                if (sub != null) {
                    val finalSub = processPdfSubTileCrisp(sub.bitmap, layer, baseW, baseH, lLeft, lTop, lRight, lBottom)
                    try {
                        val subToTile = Matrix().apply {
                            postScale(
                                (lRight - lLeft) / finalSub.width.toFloat(),
                                (lBottom - lTop) / finalSub.height.toFloat(),
                            )
                            postTranslate(lLeft, lTop)
                            postConcat(layerToTile)
                        }
                        canvas.drawBitmap(finalSub, subToTile, paint)
                    } finally {
                        if (finalSub !== sub.bitmap && !sub.bitmap.isRecycled) sub.bitmap.recycle()
                        if (!finalSub.isRecycled) finalSub.recycle()
                    }
                    return@forEachIndexed
                }
            }

            // Fallback path for non-PDF photos (uses full source resolution with boldStroke = false)
            val fallback = photoFallbackMap[idx] ?: layer.displayBitmap
            if (fallback.isRecycled) return@forEachIndexed
            val scaleFromBase = Matrix().apply {
                postScale(baseW.toFloat() / fallback.width.coerceAtLeast(1), baseH.toFloat() / fallback.height.coerceAtLeast(1))
                postConcat(layerToTile)
            }
            canvas.drawBitmap(fallback, scaleFromBase, paint)
        }
    }

    private fun processPdfSubTileCrisp(
        rawSub: Bitmap,
        layer: LayerSnapshot,
        baseW: Int,
        baseH: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): Bitmap {
        val tinted = if (!layer.inkStyle.isTransparentInk) {
            rawSub
        } else {
            // Keep boldStroke = false so tiny Bengali plot digits & lines remain razor-sharp at 300-600 DPI
            val t = MapImageProcessor.extractTintedInkArgb(
                source = rawSub,
                targetArgb = layer.inkStyle.argb,
                settings = InkSettings(cleanliness = 0.34f, boldStroke = false),
                isTile = true,
                referencePaperLum = layer.refLum,
                fullBaseWidthPx = baseW,
                fullBaseHeightPx = baseH,
                tileBaseLeft = left,
                tileBaseTop = top,
                tileBaseRight = right,
                tileBaseBottom = bottom,
            )
            if (t !== rawSub && !rawSub.isRecycled) rawSub.recycle()
            t
        }
        return if (layer.cleanBorder) {
            val cleaned = MapImageProcessor.cleanOuterTileEdges(
                bitmap = tinted,
                touchesLeft = left <= baseW * 0.04f,
                touchesTop = top <= baseH * 0.04f,
                touchesRight = right >= baseW * 0.96f,
                touchesBottom = bottom >= baseH * 0.96f,
                isTransparentInk = layer.inkStyle.isTransparentInk,
            )
            if (cleaned !== tinted && !tinted.isRecycled) tinted.recycle()
            cleaned
        } else {
            tinted
        }
    }

    private fun buildCrispBitmap(
        source: Bitmap,
        style: NokshaInkStyle,
        refLum: Float,
        cleanBorder: Boolean,
    ): Bitmap {
        val base = if (!style.isTransparentInk) {
            source
        } else {
            MapImageProcessor.extractTintedInkArgb(
                source = source,
                targetArgb = style.argb,
                settings = InkSettings(cleanliness = 0.34f, boldStroke = false),
                isTile = false,
                referencePaperLum = refLum,
            )
        }
        return if (cleanBorder) {
            val cleaned = MapImageProcessor.cleanOuterSheetBorders(
                bitmap = base,
                isTransparentInk = style.isTransparentInk,
            )
            if (cleaned !== base && base !== source && !base.isRecycled) base.recycle()
            cleaned
        } else {
            base
        }
    }

    private fun computeOverlayBounds(
        layers: List<LayerSnapshot>,
        plots: List<MeasuredPlot>,
        tapePoints: List<GeoPoint>,
    ): MercatorBounds? {
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY

        fun include(lat: Double, lon: Double) {
            if (!lat.isFinite() || !lon.isFinite()) return
            val x = lonToMercatorX(lon)
            val y = latToMercatorY(lat)
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }

        layers.forEach { layer ->
            val w = layer.displayBitmap.width.toFloat()
            val h = layer.displayBitmap.height.toFloat()
            val src = FloatArray(layer.warpCount * 2)
            val dst = FloatArray(layer.warpCount * 2)
            val cX = layer.mapPoints.take(layer.warpCount).map { lonToMercatorX(it.longitude) }.average()
            val cY = layer.mapPoints.take(layer.warpCount).map { latToMercatorY(it.latitude) }.average()
            val scaleF = 1_000_000.0
            for (i in 0 until layer.warpCount) {
                src[i * 2] = layer.sheetPoints[i].x
                src[i * 2 + 1] = layer.sheetPoints[i].y
                dst[i * 2] = ((lonToMercatorX(layer.mapPoints[i].longitude) - cX) * scaleF).toFloat()
                dst[i * 2 + 1] = ((latToMercatorY(layer.mapPoints[i].latitude) - cY) * scaleF).toFloat()
            }
            val mat = Matrix()
            if (mat.setPolyToPoly(src, 0, dst, 0, layer.warpCount)) {
                val corners = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
                mat.mapPoints(corners)
                if (corners.all { it.isFinite() && abs(it) < 250_000f }) {
                    for (c in 0 until 4) {
                        val mx = cX + corners[c * 2] / scaleF
                        val my = cY + corners[c * 2 + 1] / scaleF
                        if (mx < minX) minX = mx
                        if (mx > maxX) maxX = mx
                        if (my < minY) minY = my
                        if (my > maxY) maxY = my
                    }
                    return@forEach
                }
            }
            layer.mapPoints.take(layer.warpCount).forEach { include(it.latitude, it.longitude) }
        }

        plots.forEach { plot -> if (plot.points.size >= 3) plot.points.forEach { include(it.latitude, it.longitude) } }
        if (tapePoints.size >= 2) tapePoints.forEach { include(it.latitude, it.longitude) }

        if (!minX.isFinite() || !maxX.isFinite() || !minY.isFinite() || !maxY.isFinite()) return null
        val spanX = (maxX - minX).coerceAtLeast(1e-6)
        val spanY = (maxY - minY).coerceAtLeast(1e-6)
        val padX = spanX * 0.06
        val padY = spanY * 0.06
        return MercatorBounds(minX - padX, maxX + padX, minY - padY, maxY + padY)
    }

    private fun computeViewportBounds(state: MapNokshaUiState): MercatorBounds {
        val center = state.crosshairGeoPoint
        val zoom = state.currentZoomLevel.coerceIn(5.0, 20.0)
        val worldPx = TILE_SIZE * 2.0.pow(zoom)
        val halfSpanX = (540.0 / worldPx).coerceIn(1e-6, 0.25)
        val halfSpanY = (760.0 / worldPx).coerceIn(1e-6, 0.25)
        val cx = lonToMercatorX(center.longitude)
        val cy = latToMercatorY(center.latitude)
        return MercatorBounds(
            westX = (cx - halfSpanX).coerceAtLeast(0.0),
            eastX = (cx + halfSpanX).coerceAtMost(1.0),
            northY = (cy - halfSpanY).coerceAtLeast(0.0),
            southY = (cy + halfSpanY).coerceAtMost(1.0),
        )
    }

    private fun chooseBestTileZoom(
        bounds: MercatorBounds,
        mapW: Int,
        layerType: NokshaMapLayerType,
        maxTiles: Int,
    ): Int {
        val maxZ = if (layerType == NokshaMapLayerType.TERRAIN) 17 else 19
        var best = (ln(mapW / (bounds.width * TILE_SIZE)) / ln(2.0)).roundToInt().coerceIn(4, maxZ)
        while (best > 4) {
            val n = 1 shl best
            val cols = (floor(bounds.eastX * n) - floor(bounds.westX * n) + 1).toInt()
            val rows = (floor(bounds.southY * n) - floor(bounds.northY * n) + 1).toInt()
            if (cols * rows <= maxTiles) break
            best--
        }
        return best
    }

    private suspend fun fetchMapTileCache(
        mapLayerType: NokshaMapLayerType,
        bounds: MercatorBounds,
        zoom: Int,
        userAgent: String,
    ): List<CachedMapTile> {
        val tileUrls: List<(Int, Int, Int) -> String> = when (mapLayerType) {
            NokshaMapLayerType.HYBRID -> listOf(
                { z, x, y -> "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x" },
                { z, x, y -> "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Transportation/MapServer/tile/$z/$y/$x" },
                { z, x, y -> "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/$z/$y/$x" },
            )
            NokshaMapLayerType.SATELLITE -> listOf(
                { z, x, y -> "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x" },
            )
            NokshaMapLayerType.OPEN_STREET_MAP -> listOf(
                { z, x, y -> "https://tile.openstreetmap.org/$z/$x/$y.png" },
            )
            NokshaMapLayerType.TERRAIN -> listOf(
                { z, x, y -> "https://a.tile.opentopomap.org/$z/$x/$y.png" },
            )
        }
        val isEsriImagery = mapLayerType == NokshaMapLayerType.HYBRID || mapLayerType == NokshaMapLayerType.SATELLITE
        val n = 1 shl zoom
        val xStart = floor(bounds.westX * n).toInt().coerceIn(0, n - 1)
        val xEnd = floor(bounds.eastX * n).toInt().coerceIn(xStart, n - 1)
        val yStart = floor(bounds.northY * n).toInt().coerceIn(0, n - 1)
        val yEnd = floor(bounds.southY * n).toInt().coerceIn(yStart, n - 1)

        val semaphore = Semaphore(6)
        val out = mutableListOf<CachedMapTile>()
        tileUrls.forEachIndexed { layerIdx, urlBuilder ->
            val checkPlaceholder = isEsriImagery && layerIdx == 0
            val fetched = coroutineScope {
                val jobs = mutableListOf<Deferred<CachedMapTile?>>()
                for (tx in xStart..xEnd) {
                    for (ty in yStart..yEnd) {
                        jobs.add(
                            async(Dispatchers.IO) {
                                semaphore.withPermit {
                                    val bytes = fetchTileBytesWithFallback(urlBuilder, zoom, tx, ty, userAgent, checkPlaceholder)
                                    bytes?.let { CachedMapTile(layerIdx, tx, ty, it) }
                                }
                            }
                        )
                    }
                }
                jobs.awaitAll()
            }
            fetched.forEach { if (it != null) out.add(it) }
        }
        return out
    }

    private fun drawCachedMapTilesIntoRegion(
        canvas: Canvas,
        cachedTiles: List<CachedMapTile>,
        bounds: MercatorBounds,
        zoom: Int,
        fullMapW: Int,
        fullMapH: Int,
        regionLeft: Int,
        regionTop: Int,
        regionW: Int,
        regionH: Int,
    ) {
        val n = 1 shl zoom
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rRight = (regionLeft + regionW).toFloat()
        val rBottom = (regionTop + regionH).toFloat()

        cachedTiles.forEach { tile ->
            val left = (((tile.tx.toDouble() / n) - bounds.westX) / bounds.width * fullMapW).toFloat()
            val right = ((((tile.tx + 1).toDouble() / n) - bounds.westX) / bounds.width * fullMapW).toFloat()
            val top = (((tile.ty.toDouble() / n) - bounds.northY) / bounds.height * fullMapH).toFloat()
            val bottom = ((((tile.ty + 1).toDouble() / n) - bounds.northY) / bounds.height * fullMapH).toFloat()
            if (right < regionLeft || left > rRight || bottom < regionTop || top > rBottom) return@forEach

            val bmp = BitmapFactory.decodeByteArray(tile.bytes, 0, tile.bytes.size) ?: return@forEach
            try {
                canvas.drawBitmap(
                    bmp,
                    null,
                    RectF(
                        left - regionLeft,
                        top - regionTop,
                        right - regionLeft + 0.5f,
                        bottom - regionTop + 0.5f,
                    ),
                    paint,
                )
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    private fun fetchTileBytesWithFallback(
        urlBuilder: (Int, Int, Int) -> String,
        zoom: Int,
        x: Int,
        y: Int,
        userAgent: String,
        checkEsriPlaceholder: Boolean,
    ): ByteArray? {
        val raw = downloadBytes(urlBuilder(zoom, x, y), userAgent)
        if (raw != null) {
            if (!checkEsriPlaceholder) return raw
            val testBmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
            if (testBmp != null) {
                val isPlaceholder = isEsriPlaceholderBitmap(testBmp)
                testBmp.recycle()
                if (!isPlaceholder) return raw
            }
        }
        if (!checkEsriPlaceholder || zoom <= 10) return null
        for (dz in 1..2) {
            val pz = zoom - dz
            if (pz < 4) break
            val div = 1 shl dz
            val parentBytes = downloadBytes(urlBuilder(pz, x / div, y / div), userAgent) ?: continue
            val parent = BitmapFactory.decodeByteArray(parentBytes, 0, parentBytes.size) ?: continue
            if (isEsriPlaceholderBitmap(parent)) {
                parent.recycle()
                continue
            }
            val subW = (parent.width / div).coerceAtLeast(1)
            val subH = (parent.height / div).coerceAtLeast(1)
            val cropped = Bitmap.createBitmap(parent, (x % div) * subW, (y % div) * subH, subW, subH)
            parent.recycle()
            val bos = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.PNG, 100, bos)
            cropped.recycle()
            return bos.toByteArray()
        }
        return null
    }

    private fun downloadBytes(urlStr: String, userAgent: String): ByteArray? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 6000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent)
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun isEsriPlaceholderBitmap(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 16 || h < 16) return false
        var total = 0
        var grayBg = 0
        var neutralLight = 0
        var darkOrColorful = 0
        val steps = 12
        for (iy in 1 until steps) {
            val y = (iy * h) / steps
            for (ix in 1 until steps) {
                val x = (ix * w) / steps
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px); val g = Color.green(px); val b = Color.blue(px)
                val maxDiff = maxOf(abs(r - g), abs(g - b), abs(r - b))
                total++
                if (maxDiff <= 8 && r in 188..224 && g in 188..224 && b in 188..224) {
                    grayBg++; neutralLight++
                } else if (maxDiff <= 10 && r >= 224 && g >= 224 && b >= 224) {
                    neutralLight++
                } else if (r < 145 || g < 145 || b < 145 || maxDiff > 22) {
                    darkOrColorful++
                }
            }
        }
        return total > 0 && (grayBg.toFloat() / total) >= 0.72f &&
            (neutralLight.toFloat() / total) >= 0.90f && darkOrColorful <= 3
    }

    private fun cleanupOldCachedExports(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(3).forEach { runCatching { it.delete() } }
    }

    private fun saveCopyToDownloads(context: Context, srcFile: File, fileName: String): String = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SurveyMap")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    srcFile.inputStream().use { input -> input.copyTo(out) }
                }
                return@runCatching "Downloads/SurveyMap/$fileName"
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "SurveyMap").apply { mkdirs() }
            val dest = File(dir, fileName)
            srcFile.copyTo(dest, overwrite = true)
            return@runCatching dest.absolutePath
        }
        srcFile.absolutePath
    }.getOrElse { "অ্যাপ ক্যাশ (${srcFile.name})" }

    private fun buildFileName(rawTitle: String): String {
        val clean = rawTitle.replace(Regex("""[^\w\u0980-\u09FF-]+"""), "_").trim('_').ifBlank { "mouza_map" }.take(32)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "${clean}_satellite_${stamp}.pdf"
    }
}
