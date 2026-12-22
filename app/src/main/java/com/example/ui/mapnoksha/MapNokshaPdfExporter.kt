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
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.HybridExportKind
import com.example.data.HybridPdfExportResult
import com.example.model.PointFData
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.latToMercatorY
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.lonToMercatorX
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.mercatorXToLon
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.mercatorXToPx
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.mercatorYToLat
import com.example.ui.mapnoksha.MapNokshaPdfAnnotations.mercatorYToPx
import kotlinx.coroutines.CoroutineScope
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
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

enum class NokshaPdfExportScope(val labelBn: String, val descBn: String) {
    AUTO("অটো", "নকশা বসানো থাকলে পুরো নকশা, না থাকলে বর্তমান স্ক্রিন"),
    FULL_OVERLAY("পুরো নকশা", "সব দৃশ্যমান নকশা ও মাপ করা দাগ একসাথে"),
    CURRENT_VIEW("বর্তমান স্ক্রিন", "এখন ম্যাপে যতটুকু দেখা যাচ্ছে ঠিক ততটুকু"),
}

/**
 * High-resolution PDF exporter for Satellite Map Overlay (ম্যাপে নকশা ওভারলে).
 * Composes real satellite/map tiles + high-res re-rendered warped Mouza PDF/image layers +
 * crisp vector plot boundaries, Bengali labels, tape line, scale bar, and footer metadata.
 */
object MapNokshaPdfExporter {

    private const val TILE_SIZE = 256
    private const val MAX_TILES_PER_LAYER = 64
    private const val EXPORT_DPI = 200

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
                    statusMessage = "উচ্চ রেজুলেশন PDF তৈরি হচ্ছে...",
                )
            }
            runCatching { exportPdfAsync(context, state, exportScope) }
                .onSuccess { res -> uiState.update { it.copy(isExportingPdf = false, lastPdfExport = res) } }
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
        val cachedPdfPath: String?,
        val inkStyle: NokshaInkStyle,
        val refLum: Float,
        val cleanBorder: Boolean,
        val sheetPoints: List<PointFData>,
        val mapPoints: List<GeoPoint>,
        val warpCount: Int,
        val opacity: Float,
    )

    suspend fun exportPdfAsync(
        context: Context,
        state: MapNokshaUiState,
        scope: NokshaPdfExportScope,
    ): HybridPdfExportResult = withContext(Dispatchers.Default) {
        val appContext = context.applicationContext
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val maxMapDim = if (isLowRam) 1800 else 2400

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
            maxMapDim to (maxMapDim / aspect).roundToInt().coerceAtLeast(600)
        } else {
            (maxMapDim * aspect).roundToInt().coerceAtLeast(600) to maxMapDim
        }

        val footerH = (mapH * 0.085f).roundToInt().coerceIn(112, 170)
        val totalW = mapW
        val totalH = mapH + footerH

        val centerLat = mercatorYToLat((bounds.northY + bounds.southY) * 0.5)
        val centerLon = mercatorXToLon((bounds.westX + bounds.eastX) * 0.5)
        val mapSpanMetersW = (bounds.eastX - bounds.westX) * 2.0 * PI * 6_378_137.0 * cos(Math.toRadians(centerLat)).coerceAtLeast(0.05)

        val baseBitmap = Bitmap.createBitmap(mapW, mapH, Bitmap.Config.ARGB_8888)
        var tilesDrawn = 0
        try {
            val baseCanvas = Canvas(baseBitmap)
            baseCanvas.drawColor(Color.parseColor("#E6ECF2"))

            // 1. Fetch & draw satellite / map background tiles
            val zoom = chooseBestTileZoom(bounds, mapW, state.mapLayerType)
            val userAgent = "${appContext.packageName}/1.0 (SurveyMapOverlay)"
            tilesDrawn = drawMapTiles(
                canvas = baseCanvas,
                mapLayerType = state.mapLayerType,
                bounds = bounds,
                outW = mapW,
                outH = mapH,
                zoom = zoom,
                userAgent = userAgent,
            )

            // 2. Draw visible warped Mouza sheets (high-res PDF re-render when available)
            drawOverlayLayers(baseCanvas, layers, bounds, mapW, mapH, isLowRam)

            // 3. Build PDF document with bitmap base + true-vector annotations & footer
            val pdfDoc = PdfDocument()
            try {
                val pageW = ((totalW * 72f) / EXPORT_DPI).roundToInt().coerceAtLeast(300)
                val pageH = ((totalH * 72f) / EXPORT_DPI).roundToInt().coerceAtLeast(300)
                val scale = pageW.toFloat() / totalW.toFloat()
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
                val page = pdfDoc.startPage(pageInfo)
                val pdfCanvas = page.canvas

                pdfCanvas.drawBitmap(
                    baseBitmap,
                    Rect(0, 0, mapW, mapH),
                    RectF(0f, 0f, pageW.toFloat(), mapH * scale),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                )

                // Vector overlays on PDF canvas (razor sharp at any zoom!)
                pdfCanvas.save()
                pdfCanvas.scale(scale, scale)
                MapNokshaPdfAnnotations.drawVectorAnnotations(pdfCanvas, state, bounds, mapW, mapH)
                MapNokshaPdfAnnotations.drawFooterBar(
                    canvas = pdfCanvas,
                    mapW = mapW,
                    mapH = mapH,
                    footerH = footerH,
                    title = state.sheetFileName.ifBlank { "স্যাটেলাইট নকশা ওভারলে" },
                    layerCount = layers.size,
                    mapLayerType = state.mapLayerType,
                    centerLat = centerLat,
                    centerLon = centerLon,
                    mapSpanMetersW = mapSpanMetersW,
                    offlineNote = tilesDrawn == 0,
                )
                pdfCanvas.restore()
                pdfDoc.finishPage(page)

                val fileName = buildFileName(state.sheetFileName)
                val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                val cacheFile = File(exportDir, fileName)
                withContext(Dispatchers.IO) {
                    FileOutputStream(cacheFile).use { fos -> pdfDoc.writeTo(fos) }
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
                    effectiveDpi = EXPORT_DPI,
                    outputWidthPx = totalW,
                    outputHeightPx = totalH,
                    fileSizeBytes = cacheFile.length(),
                    savedLocationLabel = savedLabel,
                    shareUri = shareUri,
                )
            } finally {
                pdfDoc.close()
            }
        } finally {
            if (!baseBitmap.isRecycled) baseBitmap.recycle()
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
                        cachedPdfPath = extra.cachedPdfPath,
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
        if (state.isOverlayVisible && state.sheetOpacity > 0.01f && activeBmp != null && !activeBmp.isRecycled) {
            val (sPts, mPts) = state.renderAnchorPair
            val targetCount = if (state.mode == MapNokshaMode.ONE_POINT) 2 else state.mode.pointCount
            val count = minOf(sPts.size, mPts.size, targetCount)
            if (count == 2 || count == 4) {
                add(
                    LayerSnapshot(
                        name = state.activeLayerTag.ifBlank { state.sheetFileName.ifBlank { "মৌজা নকশা" } },
                        displayBitmap = activeBmp,
                        cachedPdfPath = state.cachedPdfPath,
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
            val bmp = layer.displayBitmap
            val w = bmp.width.toFloat()
            val h = bmp.height.toFloat()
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
                val valid = corners.all { it.isFinite() && abs(it) < 250_000f }
                if (valid) {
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

        plots.forEach { plot ->
            if (plot.points.size >= 3) plot.points.forEach { include(it.latitude, it.longitude) }
        }
        if (tapePoints.size >= 2) {
            tapePoints.forEach { include(it.latitude, it.longitude) }
        }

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

    private fun chooseBestTileZoom(bounds: MercatorBounds, mapW: Int, layerType: NokshaMapLayerType): Int {
        val maxZ = if (layerType == NokshaMapLayerType.TERRAIN) 17 else 19
        var best = (ln(mapW / (bounds.width * TILE_SIZE)) / ln(2.0)).roundToInt().coerceIn(4, maxZ)
        while (best > 4) {
            val n = 1 shl best
            val cols = (floor(bounds.eastX * n) - floor(bounds.westX * n) + 1).toInt()
            val rows = (floor(bounds.southY * n) - floor(bounds.northY * n) + 1).toInt()
            if (cols * rows <= MAX_TILES_PER_LAYER) break
            best--
        }
        return best
    }

    private suspend fun drawMapTiles(
        canvas: Canvas,
        mapLayerType: NokshaMapLayerType,
        bounds: MercatorBounds,
        outW: Int,
        outH: Int,
        zoom: Int,
        userAgent: String,
    ): Int {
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

        var baseDrawn = 0
        val semaphore = Semaphore(6)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        tileUrls.forEachIndexed { layerIdx, urlBuilder ->
            val checkPlaceholder = isEsriImagery && layerIdx == 0
            val tiles = coroutineScope {
                val jobs = mutableListOf<kotlinx.coroutines.Deferred<Triple<Int, Int, Bitmap?>>>()
                for (tx in xStart..xEnd) {
                    for (ty in yStart..yEnd) {
                        jobs.add(
                            async(Dispatchers.IO) {
                                semaphore.withPermit {
                                    val bmp = fetchTileWithFallback(urlBuilder, zoom, tx, ty, userAgent, checkPlaceholder)
                                    Triple(tx, ty, bmp)
                                }
                            }
                        )
                    }
                }
                jobs.awaitAll()
            }
            tiles.forEach { (tx, ty, bmp) ->
                if (bmp != null) {
                    val left = (((tx.toDouble() / n) - bounds.westX) / bounds.width * outW).toFloat()
                    val right = ((((tx + 1).toDouble() / n) - bounds.westX) / bounds.width * outW).toFloat()
                    val top = (((ty.toDouble() / n) - bounds.northY) / bounds.height * outH).toFloat()
                    val bottom = ((((ty + 1).toDouble() / n) - bounds.northY) / bounds.height * outH).toFloat()
                    canvas.drawBitmap(bmp, null, RectF(left, top, right + 0.5f, bottom + 0.5f), paint)
                    bmp.recycle()
                    if (layerIdx == 0) baseDrawn++
                }
            }
        }
        return baseDrawn
    }

    private fun fetchTileWithFallback(
        urlBuilder: (Int, Int, Int) -> String,
        zoom: Int,
        x: Int,
        y: Int,
        userAgent: String,
        checkEsriPlaceholder: Boolean,
    ): Bitmap? {
        val exact = downloadBitmap(urlBuilder(zoom, x, y), userAgent)
        if (exact != null && (!checkEsriPlaceholder || !isEsriPlaceholderBitmap(exact))) return exact
        exact?.recycle()
        if (!checkEsriPlaceholder || zoom <= 10) return null
        // Crop from parent zoom tile if high-zoom imagery returns Esri placeholder
        for (dz in 1..2) {
            val pz = zoom - dz
            if (pz < 4) break
            val div = 1 shl dz
            val px = x / div
            val py = y / div
            val parent = downloadBitmap(urlBuilder(pz, px, py), userAgent) ?: continue
            if (isEsriPlaceholderBitmap(parent)) {
                parent.recycle()
                continue
            }
            val subW = (parent.width / div).coerceAtLeast(1)
            val subH = (parent.height / div).coerceAtLeast(1)
            val sx = (x % div) * subW
            val sy = (y % div) * subH
            val cropped = Bitmap.createBitmap(parent, sx, sy, subW, subH)
            parent.recycle()
            return cropped
        }
        return null
    }

    private fun downloadBitmap(urlStr: String, userAgent: String): Bitmap? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 6000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent)
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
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

    private fun drawOverlayLayers(
        canvas: Canvas,
        layers: List<LayerSnapshot>,
        bounds: MercatorBounds,
        outW: Int,
        outH: Int,
        isLowRam: Boolean,
    ) {
        val pdfTargetMaxDim = if (isLowRam) 1600 else 2200
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        layers.forEach { layer ->
            val baseW = layer.displayBitmap.width.coerceAtLeast(1)
            val baseH = layer.displayBitmap.height.coerceAtLeast(1)
            val hiRes = renderHighResSheetIfPdf(layer, pdfTargetMaxDim)
            val drawBmp = hiRes ?: layer.displayBitmap
            val sx = drawBmp.width.toFloat() / baseW.toFloat()
            val sy = drawBmp.height.toFloat() / baseH.toFloat()

            val src = FloatArray(layer.warpCount * 2)
            val dst = FloatArray(layer.warpCount * 2)
            for (i in 0 until layer.warpCount) {
                src[i * 2] = layer.sheetPoints[i].x * sx
                src[i * 2 + 1] = layer.sheetPoints[i].y * sy
                dst[i * 2] = mercatorXToPx(lonToMercatorX(layer.mapPoints[i].longitude), bounds, outW)
                dst[i * 2 + 1] = mercatorYToPx(latToMercatorY(layer.mapPoints[i].latitude), bounds, outH)
            }
            val matrix = Matrix()
            if (matrix.setPolyToPoly(src, 0, dst, 0, layer.warpCount)) {
                paint.alpha = (layer.opacity * 255f).roundToInt().coerceIn(0, 255)
                canvas.drawBitmap(drawBmp, matrix, paint)
            }
            if (hiRes != null && hiRes !== layer.displayBitmap && !hiRes.isRecycled) {
                hiRes.recycle()
            }
        }
    }

    private fun renderHighResSheetIfPdf(layer: LayerSnapshot, maxDim: Int): Bitmap? {
        val path = layer.cachedPdfPath ?: return null
        val file = File(path)
        if (!file.exists() || !file.canRead()) return null
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return@runCatching null
                    renderer.openPage(0).use { page ->
                        val longest = max(page.width, page.height).coerceAtLeast(1)
                        val scale = maxDim.toFloat() / longest.toFloat()
                        val w = (page.width * scale).roundToInt().coerceIn(64, maxDim)
                        val h = (page.height * scale).roundToInt().coerceIn(64, maxDim)
                        val raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        raw.eraseColor(Color.WHITE)
                        page.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val styled = MapNokshaTileHelper.buildDisplayBitmap(
                            source = raw,
                            style = layer.inkStyle,
                            refLum = layer.refLum,
                            cleanBorder = layer.cleanBorder,
                        )
                        if (styled !== raw && !raw.isRecycled) raw.recycle()
                        styled
                    }
                }
            }
        }.getOrNull()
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
