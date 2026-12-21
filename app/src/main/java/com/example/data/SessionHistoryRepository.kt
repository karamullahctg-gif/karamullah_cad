package com.example.data

import android.content.Context
import com.example.model.PointFData
import com.example.model.SavedSession
import com.example.model.TransformMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists Pantograph alignment sessions locally on-device using JSON in filesDir.
 */
class SessionHistoryRepository(context: Context) {
    private val file = File(context.filesDir, "pantograph_history.json")

    fun loadAll(): List<SavedSession> {
        if (!file.exists()) return emptyList()
        return try {
            val raw = file.readText()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val modeName = obj.optString("mode")
                    val mode = TransformMode.entries.firstOrNull { it.name == modeName }
                        ?: TransformMode.TWO_POINT
                    add(
                        SavedSession(
                            id = obj.getString("id"),
                            timestampMillis = obj.getLong("timestamp"),
                            map1Name = obj.optString("map1Name", "নকশা ১"),
                            map2Name = obj.optString("map2Name", "নকশা ২"),
                            mode = mode,
                            map1ColorId = obj.optString("map1ColorId", "red"),
                            map2ColorId = obj.optString("map2ColorId", "blue"),
                            map1Points = obj.optJSONArray("map1Points").toPointList(),
                            map2Points = obj.optJSONArray("map2Points").toPointList(),
                            map1Uri = obj.optString("map1Uri").takeIf { it.isNotBlank() },
                            map2Uri = obj.optString("map2Uri").takeIf { it.isNotBlank() },
                            map1Asset = obj.optString("map1Asset").takeIf { it.isNotBlank() },
                            map2Asset = obj.optString("map2Asset").takeIf { it.isNotBlank() },
                        )
                    )
                }
            }.sortedByDescending { it.timestampMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(session: SavedSession) {
        val current = loadAll().filterNot { it.id == session.id }.toMutableList()
        current.add(0, session)
        persist(current.take(25))
    }

    fun delete(sessionId: String) {
        persist(loadAll().filterNot { it.id == sessionId })
    }

    private fun persist(sessions: List<SavedSession>) {
        val arr = JSONArray()
        for (s in sessions) {
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("timestamp", s.timestampMillis)
                    put("map1Name", s.map1Name)
                    put("map2Name", s.map2Name)
                    put("mode", s.mode.name)
                    put("map1ColorId", s.map1ColorId)
                    put("map2ColorId", s.map2ColorId)
                    put("map1Points", s.map1Points.toJsonArray())
                    put("map2Points", s.map2Points.toJsonArray())
                    put("map1Uri", s.map1Uri.orEmpty())
                    put("map2Uri", s.map2Uri.orEmpty())
                    put("map1Asset", s.map1Asset.orEmpty())
                    put("map2Asset", s.map2Asset.orEmpty())
                }
            )
        }
        file.writeText(arr.toString())
    }

    private fun JSONArray?.toPointList(): List<PointFData> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val p = getJSONObject(i)
                add(PointFData(p.getDouble("x").toFloat(), p.getDouble("y").toFloat()))
            }
        }
    }

    private fun List<PointFData>.toJsonArray(): JSONArray {
        return JSONArray().also { arr ->
            for (p in this) {
                arr.put(JSONObject().apply {
                    put("x", p.x.toDouble())
                    put("y", p.y.toDouble())
                })
            }
        }
    }
}
