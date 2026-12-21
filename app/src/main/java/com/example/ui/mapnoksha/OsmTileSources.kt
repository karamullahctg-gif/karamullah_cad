package com.example.ui.mapnoksha

import android.content.Context
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.MapTileIndex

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

    val ESRI_WORLD_IMAGERY: OnlineTileSourceBase = object : OnlineTileSourceBase(
        "EsriWorldImagery",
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
