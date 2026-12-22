package com.example.ui.surveytools

import android.content.Context
import com.example.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class SurveyToolCategory(val labelBn: String) {
    SHAPE_AREA("শেপ ও ক্ষেত্রফল"),
    LAND_DIVISION("জমি বন্টন"),
    SURVEY_TRACKING("জরিপ ও ট্র্যাকিং টুলস"),
}

enum class SurveyToolId(
    val id: String,
    val category: SurveyToolCategory,
    val titleBn: String,
    val subtitleBn: String,
    val imageRes: Int,
    val badgeBn: String? = null,
) {
    QUAD("quad", SurveyToolCategory.SHAPE_AREA, "চতুর্ভুজ", "৪-বাহু বিশিষ্ট জমি পরিমাপ", R.drawable.img_tool_quad),
    TRIANGLE("triangle", SurveyToolCategory.SHAPE_AREA, "ত্রিভুজ", "৩-বাহু বিশিষ্ট জমি পরিমাপ", R.drawable.img_tool_triangle),
    MULTI_TRIANGLE("multi_tri", SurveyToolCategory.SHAPE_AREA, "একাধিক ত্রিভুজ", "জটিল আকৃতি ভাগে ভাগে মাপুন", R.drawable.img_tool_multi_tri),
    EXACT_QUAD("exact_quad", SurveyToolCategory.SHAPE_AREA, "সঠিক চতুর্ভুজ", "নিখুঁত কোণ যাচাই সহ", R.drawable.img_tool_exact_quad),
    AUTO_DIAGONAL("auto_diag", SurveyToolCategory.SHAPE_AREA, "অটো কর্ণ", "স্বয়ংক্রিয় ডায়াগোনাল হিসাব", R.drawable.img_tool_auto_diag),

    RATIO_DIV("ratio_div", SurveyToolCategory.LAND_DIVISION, "জমি বন্টন রেশিও", "আনুপাতিক জমি বন্টন", R.drawable.img_tool_ratio_div),
    SHARE_DIV("share_div", SurveyToolCategory.LAND_DIVISION, "বন্টন", "অংশ অনুযায়ী জমি ভাগ করুন", R.drawable.img_tool_share_div),
    ROAD_DIV("road_div", SurveyToolCategory.LAND_DIVISION, "রাস্তা ভিত্তিক বন্টন", "রাস্তা ধরে অংশ ভাগ করুন", R.drawable.img_tool_road_div),
    KHATA_DIV("khata_div", SurveyToolCategory.LAND_DIVISION, "খতিয়ান ও জমি বন্টন", "খতিয়ান, দাগ ও হিস্যা বন্টন", R.drawable.img_tool_khata_div),

    SAT_LINE_MAP("sat_line_map", SurveyToolCategory.SURVEY_TRACKING, "স্যাটেলাইট লাইন ম্যাপ", "সীমানা রেখার সম্পূর্ণ মানচিত্র", R.drawable.img_tool_sat_line_map),
    ANA_GONDA("ana_gonda", SurveyToolCategory.SURVEY_TRACKING, "আনা-গণ্ডা ক্যালকুলেটর", "আনা-গণ্ডা অনুযায়ী জমি বণ্টন", R.drawable.img_tool_ana_gonda),
    MUSLIM_FARAIZ("muslim_faraiz", SurveyToolCategory.SURVEY_TRACKING, "মুসলিম উত্তরাধিকার (ফারায়েজ)", "হানাফি ফারায়েজ ও ১৯৬১ ধারা ৪ অনুযায়ী বণ্টন", R.drawable.img_tool_muslim_faraiz, badgeBn = "NEW"),
    HINDU_DAYABHAG("hindu_dayabhag", SurveyToolCategory.SURVEY_TRACKING, "হিন্দু উত্তরাধিকার (দায়ভাগ)", "বাংলাদেশ দায়ভাগ, ১৯৩৭ আইন ও স্ত্রীধন", R.drawable.img_tool_hindu_dayabhag, badgeBn = "NEW"),
    SLOPE_ELEVATION("slope_elev", SurveyToolCategory.SURVEY_TRACKING, "স্লোপ / উচ্চতা", "ভূমির ঢাল ও উচ্চতা পরিমাপ", R.drawable.img_tool_slope_elev),
    LAND_SURVEY("land_survey", SurveyToolCategory.SURVEY_TRACKING, "ল্যান্ড সার্ভে", "সম্পূর্ণ জমি জরিপ পরিচালনা", R.drawable.img_tool_land_survey),
    CS_BS_TRACKER("cs_bs_tracker", SurveyToolCategory.SURVEY_TRACKING, "CS-BS ট্র্যাকার", "দাগ নম্বর মিলিয়ে ট্র্যাক করুন", R.drawable.img_tool_cs_bs_tracker),
    TOTAL_STATION_CAD("total_station_cad", SurveyToolCategory.SURVEY_TRACKING, "টোটাল স্টেশন ও অটো CAD", "মেশিনের কো-অর্ডিনেট ও অটো নকশা এডিটর", R.drawable.img_tool_total_station, badgeBn = "HOT");

    companion object {
        val shapeTools: List<SurveyToolId> = entries.filter { it.category == SurveyToolCategory.SHAPE_AREA }
        val divisionTools: List<SurveyToolId> = entries.filter { it.category == SurveyToolCategory.LAND_DIVISION }
        val trackingTools: List<SurveyToolId> = entries.filter { it.category == SurveyToolCategory.SURVEY_TRACKING }
        fun fromId(id: String?): SurveyToolId? = entries.firstOrNull { it.id == id }
    }
}

enum class SurveyLengthUnit(val labelBn: String, val shortBn: String, val toFeetFactor: Double) {
    FEET_INCH("ফুট' ইঞ্চি\"", "ফু.'ই.", 1.0),
    DECIMAL_FEET("দশমিক ফুট", "ফুট", 1.0),
    LINK("লিংক / কড়ি", "লি.", 0.66),
    METER("মিটার", "মি.", 3.280839895),
}

enum class SurveyAreaUnit(val labelBn: String, val sqFtDivisor: Double, val decimals: Int) {
    DECIMAL("শতক", 435.6, 2),
    KATHA("কাঠা", 720.0, 2),
    BIGHA("বিঘা", 14400.0, 3),
    ACRE("একর", 43560.0, 3),
    SQ_FEET("বর্গফুট", 1.0, 1),
    SQ_METER("বর্গমিটার", 10.7639104, 1),
}

enum class KhataShareInputMode(val labelBn: String) {
    ANA_GONDA("আনা-গণ্ডা"),
    DECIMAL_PERCENT("দশমিক / শতাংশ"),
}

data class LengthValue(
    val primaryText: String = "",
    val inchText: String = "",
) {
    fun toFeet(unit: SurveyLengthUnit): Double {
        val p = primaryText.trim().toDoubleOrNull() ?: 0.0
        if (p < 0.0) return 0.0
        return when (unit) {
            SurveyLengthUnit.FEET_INCH -> {
                val inc = (inchText.trim().toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                p + inc / 12.0
            }
            SurveyLengthUnit.DECIMAL_FEET -> p
            SurveyLengthUnit.LINK -> p * 0.66
            SurveyLengthUnit.METER -> p * 3.280839895
        }
    }

    fun isPositive(unit: SurveyLengthUnit): Boolean = toFeet(unit) > 0.0001
}

/**
 * Standard Bangladeshi cadastral share unit:
 * 1 taka (full) = 16 Ana = 320 Gonda = 1,280 Kora = 3,840 Kranti = 76,800 Til.
 */
data class AnaGondaShare(
    val ana: Int = 0,
    val gonda: Int = 0,
    val kora: Int = 0,
    val kranti: Int = 0,
    val til: Int = 0,
) {
    fun totalTil(): Long =
        ana.toLong() * 4800L + gonda.toLong() * 240L + kora.toLong() * 60L + kranti.toLong() * 20L + til.toLong()

    fun toFraction(): Double = totalTil().toDouble() / 76800.0

    fun toFormattedBn(): String = buildList {
        if (ana > 0) add("${SurveyMathEngine.bnNum(ana)} আ.")
        if (gonda > 0) add("${SurveyMathEngine.bnNum(gonda)} গ.")
        if (kora > 0) add("${SurveyMathEngine.bnNum(kora)} ক.")
        if (kranti > 0) add("${SurveyMathEngine.bnNum(kranti)} ক্রা.")
        if (til > 0) add("${SurveyMathEngine.bnNum(til)} তি.")
    }.joinToString(" ").ifBlank { "০ আ." }
}

data class SavedSurveyCalc(
    val id: String = UUID.randomUUID().toString(),
    val toolId: String,
    val title: String,
    val mouza: String = "",
    val dagOrKhatian: String = "",
    val totalSqFeet: Double = 0.0,
    val summaryText: String = "",
    val detailLines: List<String> = emptyList(),
    val payloadJson: String = "{}",
    val timestampMillis: Long = System.currentTimeMillis(),
)

/**
 * Local SharedPreferences JSON repository for pinned tool IDs & per-tool calculation history.
 */
class SurveyToolsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("survey_tools_prefs", Context.MODE_PRIVATE)
    private val keyPinned = "pinned_tool_ids"
    private val keyHistory = "calc_history_json"

    fun loadPinnedIds(): Set<String> =
        prefs.getStringSet(keyPinned, emptySet())?.toSet() ?: emptySet()

    fun togglePin(toolId: String): Set<String> {
        val current = loadPinnedIds().toMutableSet()
        if (!current.add(toolId)) current.remove(toolId)
        prefs.edit().putStringSet(keyPinned, current).apply()
        return current
    }

    fun loadHistory(toolId: String? = null): List<SavedSurveyCalc> {
        val raw = prefs.getString(keyHistory, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val linesArr = o.optJSONArray("detailLines")
                    val lines = buildList {
                        if (linesArr != null) {
                            for (j in 0 until linesArr.length()) add(linesArr.optString(j))
                        }
                    }
                    val item = SavedSurveyCalc(
                        id = o.optString("id"),
                        toolId = o.optString("toolId"),
                        title = o.optString("title"),
                        mouza = o.optString("mouza"),
                        dagOrKhatian = o.optString("dagOrKhatian"),
                        totalSqFeet = o.optDouble("totalSqFeet", 0.0),
                        summaryText = o.optString("summaryText"),
                        detailLines = lines,
                        payloadJson = o.optString("payloadJson", "{}"),
                        timestampMillis = o.optLong("timestampMillis", 0L),
                    )
                    if (toolId == null || item.toolId == toolId) add(item)
                }
            }.sortedByDescending { it.timestampMillis }
        }.getOrDefault(emptyList())
    }

    fun saveEntry(entry: SavedSurveyCalc): List<SavedSurveyCalc> {
        val all = loadHistory(null).filterNot { it.id == entry.id }.toMutableList()
        all.add(0, entry)
        persistHistory(all.take(80))
        return loadHistory(entry.toolId)
    }

    fun deleteEntry(entryId: String, toolId: String? = null): List<SavedSurveyCalc> {
        val all = loadHistory(null).filterNot { it.id == entryId }
        persistHistory(all)
        return loadHistory(toolId)
    }

    private fun persistHistory(list: List<SavedSurveyCalc>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("toolId", e.toolId)
                    put("title", e.title)
                    put("mouza", e.mouza)
                    put("dagOrKhatian", e.dagOrKhatian)
                    put("totalSqFeet", e.totalSqFeet)
                    put("summaryText", e.summaryText)
                    put("payloadJson", e.payloadJson)
                    put("timestampMillis", e.timestampMillis)
                    put("detailLines", JSONArray(e.detailLines))
                }
            )
        }
        prefs.edit().putString(keyHistory, arr.toString()).apply()
    }
}
