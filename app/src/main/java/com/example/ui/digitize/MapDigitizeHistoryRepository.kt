package com.example.ui.digitize

import android.content.Context
import com.example.model.PointFData
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lightweight offline JSON persistence for Tool #5 (নকশা ডিজিটালাইজড) sessions
 * and the persistent "আর দেখাবেন না" Beta dialog preference.
 */
internal object MapDigitizeHistoryRepository {

    private const val PREFS_NAME = "map_digitize_prefs"
    private const val KEY_BETA_DISMISSED = "beta_notice_dismissed"
    private const val KEY_PRINT_SETTINGS = "print_settings_json"
    private const val HISTORY_FILE = "digitize_history.json"
    private const val MAX_ENTRIES = 20

    fun isBetaNoticeDismissed(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BETA_DISMISSED, false)

    fun setBetaNoticeDismissed(context: Context, dismissed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BETA_DISMISSED, dismissed)
            .apply()
    }

    fun loadPrintSettings(context: Context): DigitizePrintSettings {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PRINT_SETTINGS, null) ?: return DigitizePrintSettings()
        return runCatching {
            val o = JSONObject(raw)
            val paperName = o.optString("paper", DigitizePagePaper.A4_LANDSCAPE.name)
            val paper = DigitizePagePaper.entries.firstOrNull { it.name == paperName }
                ?: DigitizePagePaper.A4_LANDSCAPE
            DigitizePrintSettings(
                organizationName = o.optString("org", "ডিজিটাল সার্ভে ও ল্যান্ড কনসালটেন্সি"),
                reportTitle = o.optString("title", ""),
                mouzaJlKhatian = o.optString("mouza", ""),
                upazilaDistrict = o.optString("upazila", ""),
                surveyorName = o.optString("surveyor", ""),
                footerNote = o.optString("footer", "স্বয়ংক্রিয়ভাবে ডিজিটালাইজড — মাঠ পর্যায়ের আইনি জরিপের আগে অবশ্যই যাচাই করুন"),
                showNorthArrow = o.optBoolean("north", true),
                showScaleBar = o.optBoolean("scaleBar", true),
                showSummaryTable = o.optBoolean("table", true),
                showSignatures = o.optBoolean("sig", true),
                showAreaLabel = o.optBoolean("area", true),
                paper = paper,
            )
        }.getOrDefault(DigitizePrintSettings())
    }

    fun savePrintSettings(context: Context, s: DigitizePrintSettings) {
        val json = JSONObject().apply {
            put("org", s.organizationName)
            put("title", s.reportTitle)
            put("mouza", s.mouzaJlKhatian)
            put("upazila", s.upazilaDistrict)
            put("surveyor", s.surveyorName)
            put("footer", s.footerNote)
            put("north", s.showNorthArrow)
            put("scaleBar", s.showScaleBar)
            put("table", s.showSummaryTable)
            put("sig", s.showSignatures)
            put("area", s.showAreaLabel)
            put("paper", s.paper.name)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRINT_SETTINGS, json.toString())
            .apply()
    }

    fun loadEntries(context: Context): List<DigitizeHistoryEntry> {
        val file = File(context.filesDir, HISTORY_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val plotsArr = o.optJSONArray("plots") ?: JSONArray()
                    val plots = buildList {
                        for (j in 0 until plotsArr.length()) {
                            val po = plotsArr.optJSONObject(j) ?: continue
                            val ptsArr = po.optJSONArray("pts") ?: continue
                            val pts = ArrayList<PointFData>(ptsArr.length() / 2)
                            var k = 0
                            while (k + 1 < ptsArr.length()) {
                                pts.add(PointFData(ptsArr.optDouble(k).toFloat(), ptsArr.optDouble(k + 1).toFloat()))
                                k += 2
                            }
                            if (pts.size >= 3) {
                                add(
                                    DigitizePlot(
                                        id = po.optString("id"),
                                        autoIndex = po.optInt("idx", j + 1),
                                        plotNumber = po.optString("num", ""),
                                        points = pts,
                                        needsReview = po.optBoolean("rev", false),
                                        reviewReasonBn = po.optString("reason", ""),
                                    )
                                )
                            }
                        }
                    }
                    val annArr = o.optJSONArray("annotations") ?: JSONArray()
                    val annotations = buildList {
                        for (a in 0 until annArr.length()) {
                            val ao = annArr.optJSONObject(a) ?: continue
                            val typeName = ao.optString("type", DigitizeAnnotationType.TEXT.name)
                            val type = DigitizeAnnotationType.entries.firstOrNull { it.name == typeName } ?: continue
                            val p1 = PointFData(ao.optDouble("x1", 0.0).toFloat(), ao.optDouble("y1", 0.0).toFloat())
                            val p2 = PointFData(ao.optDouble("x2", p1.x.toDouble()).toFloat(), ao.optDouble("y2", p1.y.toDouble()).toFloat())
                            add(
                                DigitizeAnnotation(
                                    id = ao.optString("id"),
                                    type = type,
                                    p1 = p1,
                                    p2 = p2,
                                    text = ao.optString("text", ""),
                                    colorArgb = ao.optInt("color", 0xFF38BDF8.toInt()),
                                )
                            )
                        }
                    }
                    add(
                        DigitizeHistoryEntry(
                            id = o.optString("id"),
                            fileName = o.optString("fileName", "নকশা"),
                            cachedSourcePath = o.optString("cachedSourcePath", ""),
                            sourceMimeType = o.optString("mimeType", "image/jpeg"),
                            isPdf = o.optBoolean("isPdf", false),
                            pdfPageIndex = o.optInt("pdfPageIndex", 0),
                            pdfPageCount = o.optInt("pdfPageCount", 1),
                            pdfPageWidthPt = o.optDouble("pdfPageWidthPt", 0.0).toFloat(),
                            pdfPageHeightPt = o.optDouble("pdfPageHeightPt", 0.0).toFloat(),
                            scalePresetId = o.optString("scalePresetId", DigitizeScalePreset.INCH_16.id),
                            rfDenominator = o.optInt("rf", 3960),
                            pxPerFoot = o.optDouble("pxPerFoot", 1.2).toFloat(),
                            timestampMillis = o.optLong("ts", System.currentTimeMillis()),
                            plotCount = plots.size,
                            totalDecimal = o.optDouble("totalDecimal", 0.0),
                            plots = plots,
                            annotations = annotations,
                        )
                    )
                }
            }.sortedByDescending { it.timestampMillis }
        }.getOrDefault(emptyList())
    }

    fun saveEntry(context: Context, entry: DigitizeHistoryEntry): List<DigitizeHistoryEntry> {
        val current = loadEntries(context).filterNot { it.id == entry.id }.toMutableList()
        current.add(0, entry)
        val trimmed = current.take(MAX_ENTRIES)
        writeEntries(context, trimmed)
        return trimmed
    }

    fun deleteEntry(context: Context, id: String): List<DigitizeHistoryEntry> {
        val remaining = loadEntries(context).filterNot { it.id == id }
        writeEntries(context, remaining)
        return remaining
    }

    private fun writeEntries(context: Context, entries: List<DigitizeHistoryEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            val plotsArr = JSONArray()
            e.plots.forEach { p ->
                val ptsArr = JSONArray()
                p.points.forEach { pt ->
                    ptsArr.put(pt.x.toDouble())
                    ptsArr.put(pt.y.toDouble())
                }
                plotsArr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("idx", p.autoIndex)
                        put("num", p.plotNumber)
                        put("rev", p.needsReview)
                        put("reason", p.reviewReasonBn)
                        put("pts", ptsArr)
                    }
                )
            }
            val annArr = JSONArray()
            e.annotations.forEach { a ->
                annArr.put(
                    JSONObject().apply {
                        put("id", a.id)
                        put("type", a.type.name)
                        put("x1", a.p1.x.toDouble())
                        put("y1", a.p1.y.toDouble())
                        put("x2", a.p2.x.toDouble())
                        put("y2", a.p2.y.toDouble())
                        put("text", a.text)
                        put("color", a.colorArgb)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("fileName", e.fileName)
                    put("cachedSourcePath", e.cachedSourcePath)
                    put("mimeType", e.sourceMimeType)
                    put("isPdf", e.isPdf)
                    put("pdfPageIndex", e.pdfPageIndex)
                    put("pdfPageCount", e.pdfPageCount)
                    put("pdfPageWidthPt", e.pdfPageWidthPt.toDouble())
                    put("pdfPageHeightPt", e.pdfPageHeightPt.toDouble())
                    put("scalePresetId", e.scalePresetId)
                    put("rf", e.rfDenominator)
                    put("pxPerFoot", e.pxPerFoot.toDouble())
                    put("ts", e.timestampMillis)
                    put("totalDecimal", e.totalDecimal)
                    put("plots", plotsArr)
                    put("annotations", annArr)
                }
            )
        }
        runCatching {
            File(context.filesDir, HISTORY_FILE).writeText(arr.toString(), Charsets.UTF_8)
        }
    }
}
