package com.example.ui.mapnoksha

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Tile downloading, Esri placeholder fallback, region tile drawing, and file saving helpers
 * extracted from [MapNokshaPdfExporter].
 */
internal object MapNokshaPdfTileFetcher {

    const val TILE_SIZE = 256

    data class CachedMapTile(
        val layerIdx: Int,
        val tx: Int,
        val ty: Int,
        val bytes: ByteArray,
    )

    fun chooseBestTileZoom(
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

    suspend fun fetchMapTileCache(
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

    fun drawCachedMapTilesIntoRegion(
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

    fun cleanupOldCachedExports(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(3).forEach { runCatching { it.delete() } }
    }

    fun saveCopyToDownloads(context: Context, srcFile: File, fileName: String): String = runCatching {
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

    fun buildFileName(rawTitle: String): String {
        val clean = rawTitle.replace(Regex("""[^\w\u0980-\u09FF-]+"""), "_").trim('_').ifBlank { "mouza_map" }.take(32)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "${clean}_satellite_${stamp}.pdf"
    }
}
