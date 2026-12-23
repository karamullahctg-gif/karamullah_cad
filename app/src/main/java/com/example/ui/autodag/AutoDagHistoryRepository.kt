package com.example.ui.autodag

import android.content.Context
import com.example.model.PointFData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local SharedPreferences + JSON persistence for Auto Dag saved maps and measurement history.
 * Stores metadata, plot polygons, filter/threshold/scale settings, and points to cached local sheets.
 */
class AutoDagHistoryRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<AutoDagHistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    parseEntry(arr.optJSONObject(i))?.let(::add)
                }
            }.sortedByDescending { it.timestampMillis }
        }.getOrDefault(emptyList())
    }

    fun upsert(entry: AutoDagHistoryEntry): List<AutoDagHistoryEntry> {
        val current = loadAll().filterNot { it.id == entry.id }.toMutableList()
        current.add(0, entry)
        val trimmed = current.take(MAX_ENTRIES)
        saveAll(trimmed)
        return trimmed
    }

    fun delete(entryId: String, activeSourcePath: String? = null): List<AutoDagHistoryEntry> {
        val remaining = loadAll()
        val removed = remaining.firstOrNull { it.id == entryId }
        val updated = remaining.filterNot { it.id == entryId }
        // Only remove cached sheet file if no other entry AND not the active session references it
        removed?.sourceFilePath?.takeIf { it.isNotBlank() }?.let { path ->
            val usedByActive = !activeSourcePath.isNullOrBlank() && activeSourcePath == path
            if (!usedByActive && updated.none { it.sourceFilePath == path }) {
                runCatching { File(path).delete() }
            }
        }
        saveAll(updated)
        return updated
    }

    private fun saveAll(entries: List<AutoDagHistoryEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(serializeEntry(it)) }
        prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }

    private fun serializeEntry(e: AutoDagHistoryEntry): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("title", e.title)
        put("mouzaName", e.mouzaName)
        put("ownerName", e.ownerName)
        put("sourceFilePath", e.sourceFilePath)
        put("sourceDisplayName", e.sourceDisplayName)
        put("sourceMimeType", e.sourceMimeType)
        put("pdfPageIndex", e.pdfPageIndex)
        put("pdfPageWidthPt", e.pdfPageWidthPt.toDouble())
        put("pdfPageHeightPt", e.pdfPageHeightPt.toDouble())
        put("timestampMillis", e.timestampMillis)
        put("scaleInchesPerMile", e.scaleInchesPerMile)
        put("pxPerChain", e.pxPerChain.toDouble())
        put("borderThreshold", e.borderThreshold)
        put("filterPresetId", e.filterPresetId)
        put("brightness", e.brightness.toDouble())
        put("contrast", e.contrast.toDouble())
        put("plotCount", e.plotCount)
        put("totalDecimal", e.totalDecimal)
        val plotsArr = JSONArray()
        e.plots.forEach { p ->
            plotsArr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("number", p.number)
                    put("label", p.label)
                    put("colorArgb", p.colorArgb)
                    put("showDiagonals", p.showDiagonals)
                    put("triangulationStyle", p.triangulationStyle.id)
                    put("fanCornerIndex", p.fanCornerIndex)
                    val manualDiagsArr = JSONArray()
                    p.manualDiagonals.forEach { (a, b) ->
                        manualDiagsArr.put(JSONObject().apply {
                            put("a", a)
                            put("b", b)
                        })
                    }
                    put("manualDiagonals", manualDiagsArr)
                    val ptsArr = JSONArray()
                    p.points.forEach { pt ->
                        ptsArr.put(JSONObject().apply {
                            put("x", pt.x.toDouble())
                            put("y", pt.y.toDouble())
                        })
                    }
                    put("points", ptsArr)
                }
            )
        }
        put("plots", plotsArr)
    }

    private fun parseEntry(obj: JSONObject?): AutoDagHistoryEntry? {
        if (obj == null) return null
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val plotsArr = obj.optJSONArray("plots") ?: JSONArray()
        val plots = buildList {
            for (i in 0 until plotsArr.length()) {
                val pObj = plotsArr.optJSONObject(i) ?: continue
                val ptsArr = pObj.optJSONArray("points") ?: continue
                val pts = buildList {
                    for (j in 0 until ptsArr.length()) {
                        val pt = ptsArr.optJSONObject(j) ?: continue
                        add(PointFData(pt.optDouble("x", 0.0).toFloat(), pt.optDouble("y", 0.0).toFloat()))
                    }
                }
                if (pts.size >= 3) {
                    val styleId = pObj.optString("triangulationStyle", TriangulationStyle.SHORTEST.id)
                    val style = TriangulationStyle.entries.firstOrNull { it.id == styleId }
                        ?: TriangulationStyle.SHORTEST
                    val fanCorner = pObj.optInt("fanCornerIndex", 0).coerceIn(0, pts.lastIndex)
                    val manualArr = pObj.optJSONArray("manualDiagonals")
                    val manualDiags = buildList {
                        if (manualArr != null) {
                            for (k in 0 until manualArr.length()) {
                                val dObj = manualArr.optJSONObject(k) ?: continue
                                val a = dObj.optInt("a", -1)
                                val b = dObj.optInt("b", -1)
                                if (a in pts.indices && b in pts.indices && a != b) {
                                    add(if (a < b) a to b else b to a)
                                }
                            }
                        }
                    }.distinct()
                    add(
                        AutoDagPlot(
                            id = pObj.optString("id").takeIf { it.isNotBlank() }
                                ?: java.util.UUID.randomUUID().toString(),
                            number = pObj.optInt("number", 101 + i),
                            label = pObj.optString("label", "দাগ ${101 + i}"),
                            colorArgb = pObj.optInt("colorArgb", AUTO_DAG_PLOT_COLORS.first()),
                            points = pts,
                            showDiagonals = pObj.optBoolean("showDiagonals", false),
                            triangulationStyle = style,
                            fanCornerIndex = fanCorner,
                            manualDiagonals = manualDiags,
                        )
                    )
                }
            }
        }
        return AutoDagHistoryEntry(
            id = id,
            title = obj.optString("title", "নকশা সেশন"),
            mouzaName = obj.optString("mouzaName", ""),
            ownerName = obj.optString("ownerName", ""),
            sourceFilePath = obj.optString("sourceFilePath", ""),
            sourceDisplayName = obj.optString("sourceDisplayName", ""),
            sourceMimeType = obj.optString("sourceMimeType", ""),
            pdfPageIndex = obj.optInt("pdfPageIndex", 0),
            pdfPageWidthPt = obj.optDouble("pdfPageWidthPt", 0.0).toFloat(),
            pdfPageHeightPt = obj.optDouble("pdfPageHeightPt", 0.0).toFloat(),
            timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis()),
            scaleInchesPerMile = obj.optInt("scaleInchesPerMile", 16),
            pxPerChain = obj.optDouble("pxPerChain", 80.0).toFloat(),
            borderThreshold = obj.optInt("borderThreshold", 125),
            filterPresetId = obj.optString("filterPresetId", AutoDagFilterPreset.NORMAL.id),
            brightness = obj.optDouble("brightness", 0.0).toFloat(),
            contrast = obj.optDouble("contrast", 1.0).toFloat(),
            plotCount = obj.optInt("plotCount", plots.size),
            totalDecimal = obj.optDouble("totalDecimal", 0.0),
            plots = plots,
        )
    }

    companion object {
        private const val PREFS_NAME = "auto_dag_history_prefs"
        private const val KEY_ENTRIES = "history_entries_v1"
        private const val MAX_ENTRIES = 30
    }
}
