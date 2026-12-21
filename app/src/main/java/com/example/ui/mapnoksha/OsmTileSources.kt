package com.example.ui.mapnoksha

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.MapTileIndex
import java.io.InputStream
import kotlin.math.abs

/**
 * Free, legal, keyless tile sources for osmdroid.
 * Esri World Imagery / Reference tiles use /{z}/{y}/{x} order.
 */
object OsmTileSources {

    @Volatile
    private var isConfigured = false

    fun ensureConfigured(context: Context) {
        if (isConfigured) return
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE)
        val config = Configuration.getInstance()
        config.load(appContext, prefs)
        config.userAgentValue = "${appContext.packageName}/1.0 (SurveyMapOverlay)"
        // Boost parallel downloads and tile caching so fast satellite zoom stays smooth (100% free)
        config.tileDownloadThreads = 6.toShort()
        config.tileFileSystemThreads = 4.toShort()
        config.tileDownloadMaxQueueSize = 100.toShort()
        config.tileFileSystemMaxQueueSize = 100.toShort()
        config.cacheMapTileCount = 120.toShort()
        config.cacheMapTileOvershoot = 64.toShort()
        config.tileFileSystemCacheMaxBytes = 250L * 1024L * 1024L
        config.tileFileSystemCacheTrimBytes = 200L * 1024L * 1024L
        config.expirationOverrideDuration = 1000L * 60L * 60L * 24L * 14L
        config.isMapTileDownloaderFollowRedirects = true
        config.isDebugMode = false
        isConfigured = true
    }

    /**
     * Esri World Imagery returns HTTP 200 with a solid light-gray JPEG saying
     * "Map data not yet available" in areas/zooms without high-res imagery.
     * Rejecting it lets osmdroid's MapTileApproximater seamlessly overzoom
     * the real crisp satellite tile from the parent zoom level (z-1 / z-2).
     */
    private fun isEsriPlaceholderBitmap(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 16 || h < 16) return false
        var total = 0
        var grayBg = 0
        var neutralLight = 0
        var darkOrColorful = 0
        val steps = 16
        for (iy in 1 until steps) {
            val y = (iy * h) / steps
            for (ix in 1 until steps) {
                val x = (ix * w) / steps
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val maxDiff = maxOf(abs(r - g), abs(g - b), abs(r - b))
                total++
                if (maxDiff <= 8 && r in 188..224 && g in 188..224 && b in 188..224) {
                    grayBg++
                    neutralLight++
                } else if (maxDiff <= 10 && r >= 224 && g >= 224 && b >= 224) {
                    // White placeholder label text ("Map data not yet available")
                    neutralLight++
                } else if (r < 145 || g < 145 || b < 145 || maxDiff > 22) {
                    darkOrColorful++
                }
            }
        }
        if (total == 0) return false
        return (grayBg.toFloat() / total) >= 0.72f &&
            (neutralLight.toFloat() / total) >= 0.90f &&
            darkOrColorful <= 3
    }

    val ESRI_WORLD_IMAGERY: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "EsriWorldImageryClean",
        0,
        19,
        256,
        ".jpg",
        arrayOf(
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/",
        ),
        "Tiles © Esri — Source: Esri, Maxar, Earthstar Geographics",
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val z = MapTileIndex.getZoom(pMapTileIndex)
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            return "$baseUrl$z/$y/$x"
        }

        override fun getDrawable(aFilePath: String?): Drawable? {
            if (aFilePath == null) return null
            val drawable = super.getDrawable(aFilePath) ?: return null
            val bmp = (drawable as? BitmapDrawable)?.bitmap
            if (bmp != null && isEsriPlaceholderBitmap(bmp)) return null
            return drawable
        }

        override fun getDrawable(aFileInputStream: InputStream?): Drawable? {
            if (aFileInputStream == null) return null
            val drawable = super.getDrawable(aFileInputStream) ?: return null
            val bmp = (drawable as? BitmapDrawable)?.bitmap
            if (bmp != null && isEsriPlaceholderBitmap(bmp)) return null
            return drawable
        }
    }

    val ESRI_BOUNDARIES_AND_PLACES: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "EsriBoundariesAndPlaces",
        0,
        19,
        256,
        ".png",
        arrayOf(
            "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/",
        ),
        "Labels © Esri",
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val z = MapTileIndex.getZoom(pMapTileIndex)
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            return "$baseUrl$z/$y/$x"
        }
    }

    val ESRI_TRANSPORTATION: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "EsriTransportation",
        0,
        19,
        256,
        ".png",
        arrayOf(
            "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Transportation/MapServer/tile/",
        ),
        "Roads © Esri",
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val z = MapTileIndex.getZoom(pMapTileIndex)
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            return "$baseUrl$z/$y/$x"
        }
    }

    val OPEN_STREET_MAP: OnlineTileSourceBase = TileSourceFactory.MAPNIK

    val OPEN_TOPO_MAP: OnlineTileSourceBase = XYTileSource(
        "OpenTopoMap",
        0,
        17,
        256,
        ".png",
        arrayOf(
            "https://a.tile.opentopomap.org/",
            "https://b.tile.opentopomap.org/",
            "https://c.tile.opentopomap.org/",
        ),
        "Map data: © OpenStreetMap contributors, SRTM | Style: © OpenTopoMap (CC-BY-SA)",
    )
}
