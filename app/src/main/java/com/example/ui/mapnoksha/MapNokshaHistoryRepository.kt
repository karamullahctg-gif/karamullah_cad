package com.example.ui.mapnoksha

import com.example.ui.common.DEFAULT_PLOT_COLORS
import com.example.ui.common.MeasuredPlot
import android.content.Context
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.PointFData
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.util.UUID

data class SavedExtraLayerRecord(
    val id: String,
    val title: String,
    val labelTag: String = "",
    val modeName: String,
    val sheetUri: String?,
    val isSample: Boolean,
    val colorId: String,
    val opacity: Float = 0.72f,
    val isVisible: Boolean = true,
    val isLocked: Boolean = false,
    val scaleInchesPerMile: Float = DEFAULT_MOUZA_SCALE_INCHES,
    val sheetPoints: List<PointFData>,
    val mapPoints: List<GeoPoint>,
    val adjustOffsetEastM: Double = 0.0,
    val adjustOffsetNorthM: Double = 0.0,
    val adjustRotationDeg: Float = 0f,
    val adjustScaleFactor: Float = 1f,
)

data class MapNokshaHistoryEntry(
    val id: String,
    val title: String,
    val timestampMillis: Long,
    val modeName: String,
    val sheetUri: String?,
    val isSample: Boolean,
    val colorId: String,
    val mapBlendRatio: Float,
    val sheetPoints: List<PointFData>,
    val mapPoints: List<GeoPoint>,
    val plots: List<MeasuredPlot>,
    val adjustOffsetEastM: Double = 0.0,
    val adjustOffsetNorthM: Double = 0.0,
    val adjustRotationDeg: Float = 0f,
    val adjustScaleFactor: Float = 1f,
    val activeLayerTag: String = "",
    val isActiveLayerLocked: Boolean = false,
    val activeSheetScale: Float = DEFAULT_MOUZA_SCALE_INCHES,
    val extraLayers: List<SavedExtraLayerRecord> = emptyList(),
)

/**
 * Free, offline-first local history storage backed by SharedPreferences JSON.
 * Persists active sheet, fine adjustment, lock state, multi-layer stack, and measured plots.
 */
class MapNokshaHistoryRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<MapNokshaHistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(parseEntry(obj))
                }
            }.sortedByDescending { it.timestampMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveOrUpdate(entry: MapNokshaHistoryEntry): List<MapNokshaHistoryEntry> {
        val existing = loadAll().filterNot { it.id == entry.id }
        val updated = (listOf(entry) + existing).take(MAX_ENTRIES)
        persist(updated)
        return updated
    }

    fun delete(id: String): List<MapNokshaHistoryEntry> {
        val updated = loadAll().filterNot { it.id == id }
        persist(updated)
        return updated
    }

    private fun persist(entries: List<MapNokshaHistoryEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(serializeEntry(it)) }
        prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }

    private fun serializePoints(pts: List<PointFData>): JSONArray = JSONArray().apply {
        pts.forEach { p -> put(JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble())) }
    }

    private fun serializeGeoPoints(pts: List<GeoPoint>): JSONArray = JSONArray().apply {
        pts.forEach { gp -> put(JSONObject().put("lat", gp.latitude).put("lng", gp.longitude)) }
    }

    private fun parsePoints(arr: JSONArray?): List<PointFData> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                add(PointFData(p.optDouble("x").toFloat(), p.optDouble("y").toFloat()))
            }
        }
    }

    private fun parseGeoPoints(arr: JSONArray?): List<GeoPoint> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                add(GeoPoint(p.optDouble("lat"), p.optDouble("lng")))
            }
        }
    }

    private fun serializeEntry(e: MapNokshaHistoryEntry): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("title", e.title)
        put("ts", e.timestampMillis)
        put("mode", e.modeName)
        if (e.sheetUri != null) put("uri", e.sheetUri)
        put("isSample", e.isSample)
        put("colorId", e.colorId)
        put("blend", e.mapBlendRatio.toDouble())
        put("adjE", e.adjustOffsetEastM)
        put("adjN", e.adjustOffsetNorthM)
        put("adjRot", e.adjustRotationDeg.toDouble())
        put("adjScale", e.adjustScaleFactor.toDouble())
        put("layerTag", e.activeLayerTag)
        put("isLocked", e.isActiveLayerLocked)
        put("scale", e.activeSheetScale.toDouble())
        put("sheetPts", serializePoints(e.sheetPoints))
        put("mapPts", serializeGeoPoints(e.mapPoints))
        put("extraLayers", JSONArray().apply {
            e.extraLayers.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("title", l.title)
                    put("layerTag", l.labelTag)
                    put("mode", l.modeName)
                    if (l.sheetUri != null) put("uri", l.sheetUri)
                    put("isSample", l.isSample)
                    put("colorId", l.colorId)
                    put("opacity", l.opacity.toDouble())
                    put("isVisible", l.isVisible)
                    put("isLocked", l.isLocked)
                    put("scale", l.scaleInchesPerMile.toDouble())
                    put("adjE", l.adjustOffsetEastM)
                    put("adjN", l.adjustOffsetNorthM)
                    put("adjRot", l.adjustRotationDeg.toDouble())
                    put("adjScale", l.adjustScaleFactor.toDouble())
                    put("sheetPts", serializePoints(l.sheetPoints))
                    put("mapPts", serializeGeoPoints(l.mapPoints))
                })
            }
        })
        put("plots", JSONArray().apply {
            e.plots.forEach { plot ->
                put(JSONObject().apply {
                    put("id", plot.id)
                    put("label", plot.label)
                    put("color", plot.colorArgb)
                    put("pts", serializeGeoPoints(plot.points))
                })
            }
        })
    }

    private fun parseEntry(obj: JSONObject): MapNokshaHistoryEntry {
        val extrasArr = obj.optJSONArray("extraLayers") ?: JSONArray()
        val extraLayers = buildList {
            for (i in 0 until extrasArr.length()) {
                val lo = extrasArr.optJSONObject(i) ?: continue
                add(
                    SavedExtraLayerRecord(
                        id = lo.optString("id", UUID.randomUUID().toString()),
                        title = lo.optString("title", "নকশা"),
                        labelTag = lo.optString("layerTag", ""),
                        modeName = lo.optString("mode", MapNokshaMode.TWO_POINT.name),
                        sheetUri = lo.optString("uri").takeIf { it.isNotBlank() },
                        isSample = lo.optBoolean("isSample", false),
                        colorId = lo.optString("colorId", "blue"),
                        opacity = lo.optDouble("opacity", 0.72).toFloat().coerceIn(0f, 1f),
                        isVisible = lo.optBoolean("isVisible", true),
                        isLocked = lo.optBoolean("isLocked", false),
                        scaleInchesPerMile = lo.optDouble("scale", DEFAULT_MOUZA_SCALE_INCHES.toDouble()).toFloat().coerceIn(1f, 500f),
                        sheetPoints = parsePoints(lo.optJSONArray("sheetPts")),
                        mapPoints = parseGeoPoints(lo.optJSONArray("mapPts")),
                        adjustOffsetEastM = lo.optDouble("adjE", 0.0),
                        adjustOffsetNorthM = lo.optDouble("adjN", 0.0),
                        adjustRotationDeg = lo.optDouble("adjRot", 0.0).toFloat(),
                        adjustScaleFactor = lo.optDouble("adjScale", 1.0).toFloat().coerceIn(0.75f, 1.30f),
                    )
                )
            }
        }
        val plotsArr = obj.optJSONArray("plots") ?: JSONArray()
        val plots = buildList {
            for (i in 0 until plotsArr.length()) {
                val pl = plotsArr.optJSONObject(i) ?: continue
                add(
                    MeasuredPlot(
                        id = pl.optString("id", UUID.randomUUID().toString()),
                        label = pl.optString("label", "দাগ ${i + 1}"),
                        colorArgb = pl.optInt("color", DEFAULT_PLOT_COLORS.first()),
                        points = parseGeoPoints(pl.optJSONArray("pts")),
                    )
                )
            }
        }
        return MapNokshaHistoryEntry(
            id = obj.optString("id", UUID.randomUUID().toString()),
            title = obj.optString("title", "নকশা"),
            timestampMillis = obj.optLong("ts", System.currentTimeMillis()),
            modeName = obj.optString("mode", MapNokshaMode.TWO_POINT.name),
            sheetUri = obj.optString("uri").takeIf { it.isNotBlank() },
            isSample = obj.optBoolean("isSample", false),
            colorId = obj.optString("colorId", "red"),
            mapBlendRatio = obj.optDouble("blend", 0.25).toFloat().coerceIn(0f, 1f),
            sheetPoints = parsePoints(obj.optJSONArray("sheetPts")),
            mapPoints = parseGeoPoints(obj.optJSONArray("mapPts")),
            plots = plots,
            adjustOffsetEastM = obj.optDouble("adjE", 0.0),
            adjustOffsetNorthM = obj.optDouble("adjN", 0.0),
            adjustRotationDeg = obj.optDouble("adjRot", 0.0).toFloat(),
            adjustScaleFactor = obj.optDouble("adjScale", 1.0).toFloat().coerceIn(0.75f, 1.30f),
            activeLayerTag = obj.optString("layerTag", ""),
            isActiveLayerLocked = obj.optBoolean("isLocked", false),
            activeSheetScale = obj.optDouble("scale", DEFAULT_MOUZA_SCALE_INCHES.toDouble()).toFloat().coerceIn(1f, 500f),
            extraLayers = extraLayers,
        )
    }

    companion object {
        private const val PREFS_NAME = "map_noksha_history_prefs"
        private const val KEY_ENTRIES = "entries_json"
        private const val MAX_ENTRIES = 20
    }
}
