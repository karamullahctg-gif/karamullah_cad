package com.example.ui.planning

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local JSON encoding/decoding and SharedPreferences storage helper for [PlotPlanningViewModel].
 */
internal object PlotPlanningStorage {

    private const val KEY_PLOTS_LEGACY = "saved_plots_json"
    private const val KEY_ACTIVE_STATE = "active_state_v2_json"
    private const val KEY_PROJECT_LIBRARY = "project_library_v2_json"

    fun saveActiveState(prefs: SharedPreferences, state: PlotPlanningUiState): String {
        val payload = encodeStateJson(state)
        prefs.edit().putString(KEY_ACTIVE_STATE, payload).apply()
        return payload
    }

    fun saveRawActiveState(prefs: SharedPreferences, payloadJson: String) {
        prefs.edit().putString(KEY_ACTIVE_STATE, payloadJson).apply()
    }

    fun loadActiveState(prefs: SharedPreferences): PlotPlanningUiState? {
        val activeRaw = prefs.getString(KEY_ACTIVE_STATE, null)
        if (activeRaw != null) {
            decodeStateJson(activeRaw)?.let { return it }
        }
        val legacyRaw = prefs.getString(KEY_PLOTS_LEGACY, null) ?: return null
        return runCatching {
            val loaded = decodePlotsArray(JSONArray(legacyRaw))
            if (loaded.isNotEmpty()) PlotPlanningUiState(plots = loaded, originalPlots = loaded) else null
        }.getOrNull()
    }

    fun persistProjectLibrary(prefs: SharedPreferences, list: List<SavedPlanningProject>) {
        val arr = JSONArray().apply {
            list.forEach { p ->
                put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("ts", p.timestampMillis)
                        put("count", p.plotCount)
                        put("dec", p.totalDecimal)
                        put("payload", p.payloadJson)
                    }
                )
            }
        }
        prefs.edit().putString(KEY_PROJECT_LIBRARY, arr.toString()).apply()
    }

    fun loadProjectLibrary(prefs: SharedPreferences): List<SavedPlanningProject> {
        val raw = prefs.getString(KEY_PROJECT_LIBRARY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        SavedPlanningProject(
                            id = o.optString("id"),
                            name = o.optString("name", "প্রজেক্ট ${i + 1}"),
                            timestampMillis = o.optLong("ts"),
                            plotCount = o.optInt("count"),
                            totalDecimal = o.optDouble("dec"),
                            payloadJson = o.optString("payload"),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeStateJson(s: PlotPlanningUiState): String = JSONObject().apply {
        put("projectName", s.projectName)
        put("unit", s.unit.name)
        put("northAngleDeg", s.northAngleDeg.toDouble())
        put("snapEnabled", s.snapEnabled)
        put("showAngles", s.showAngles)
        put("showBearings", s.showBearings)
        put("roadWidthFt", s.defaultRoadWidthFt)
        put("mouza", s.printOptions.mouzaName)
        put("jl", s.printOptions.jlNo)
        put("surveyNote", s.printOptions.surveyorNote)
        put("plots", encodePlotsArray(s.plots))
        put("originalPlots", encodePlotsArray(s.originalPlots))
        put("notes", JSONArray().apply {
            s.notes.forEach { n ->
                put(JSONObject().put("id", n.id).put("text", n.text).put("x", n.x).put("y", n.y))
            }
        })
    }.toString()

    fun decodeStateJson(raw: String): PlotPlanningUiState? = runCatching {
        val o = JSONObject(raw)
        val plots = decodePlotsArray(o.optJSONArray("plots"))
        val orig = decodePlotsArray(o.optJSONArray("originalPlots")).ifEmpty { plots }
        val notesArr = o.optJSONArray("notes")
        val notes = buildList {
            if (notesArr != null) {
                for (i in 0 until notesArr.length()) {
                    val no = notesArr.optJSONObject(i) ?: continue
                    add(
                        PlanningNote(
                            id = no.optString("id", UUID.randomUUID().toString()),
                            text = no.optString("text", ""),
                            x = no.optDouble("x"),
                            y = no.optDouble("y"),
                        )
                    )
                }
            }
        }
        val unit = runCatching { PlanningUnit.valueOf(o.optString("unit", PlanningUnit.FEET.name)) }.getOrDefault(PlanningUnit.FEET)
        PlotPlanningUiState(
            projectName = o.optString("projectName", "নতুন প্ল্যানিং প্রজেক্ট"),
            unit = unit,
            northAngleDeg = o.optDouble("northAngleDeg", 0.0).toFloat(),
            snapEnabled = o.optBoolean("snapEnabled", true),
            showAngles = o.optBoolean("showAngles", false),
            showBearings = o.optBoolean("showBearings", false),
            defaultRoadWidthFt = o.optDouble("roadWidthFt", 8.0),
            plots = plots,
            originalPlots = orig,
            notes = notes,
            printOptions = PlanningPrintOptions(
                mouzaName = o.optString("mouza", ""),
                jlNo = o.optString("jl", ""),
                surveyorNote = o.optString("surveyNote", ""),
            ),
        )
    }.getOrNull()

    private fun encodePlotsArray(plots: List<PlanningPlot>): JSONArray = JSONArray().apply {
        plots.forEach { p ->
            put(
                JSONObject().apply {
                    put("id", p.id)
                    put("label", p.label)
                    put("sub", p.subLabel)
                    put("fill", p.colorArgb)
                    put("stroke", p.strokeArgb)
                    put("road", p.isRoad)
                    put("pts", JSONArray().apply {
                        p.points.forEach { pt -> put(JSONObject().put("x", pt.x).put("y", pt.y)) }
                    })
                }
            )
        }
    }

    private fun decodePlotsArray(arr: JSONArray?): List<PlanningPlot> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ptsArr = o.optJSONArray("pts") ?: continue
                val pts = buildList {
                    for (j in 0 until ptsArr.length()) {
                        val po = ptsArr.optJSONObject(j) ?: continue
                        add(PlanningPoint(po.optDouble("x"), po.optDouble("y")))
                    }
                }
                if (pts.size >= 3) {
                    add(
                        PlanningPlot(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            label = o.optString("label", "প্লট ${i + 1}"),
                            subLabel = o.optString("sub", ""),
                            colorArgb = o.optInt("fill", PLANNING_FILL_PALETTE[0].first),
                            strokeArgb = o.optInt("stroke", PLANNING_FILL_PALETTE[0].second),
                            points = pts,
                            isRoad = o.optBoolean("road", false),
                        )
                    )
                }
            }
        }
    }
}
