package com.mouza.vectorizer.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.ui.theme.CadColors

enum class CadMapMode(val bn: String, val hint: String) {
    OPEN("খুলুন", "প্লটে ট্যাপ করলে তার মাপ ও এডিটর খুলবে"),
    EDIT_CORNERS("কোণা এডিট", "কোণা টেনে সরান; ফাঁকা জায়গায় টানলে ম্যাপ সরবে"),
    MULTI("বাছাই", "একাধিক প্লটে ট্যাপ করে বাছাই করুন; নিচে একসাথে এডিট করুন"),
    FILL("দাগ ফিল", "বাদ পড়া প্লটের ভেতরে ট্যাপ করুন; নতুন প্লট তৈরি হবে"),
    MERGE("জোড়া", "প্রথমে একটি প্লটে, তারপর পাশের প্লটে ট্যাপ করুন"),
    DRAW_EDGE("বাহু আঁকা", "এক পয়েন্ট থেকে আরেক পয়েন্টে ট্যাপ করলে নতুন বাহু তৈরি ও প্লট ভাগ হবে"),
    DELETE_EDGE("বাহু মোছা", "মাঝের বাহুতে ট্যাপ করলে প্লট জোড়া হবে; বাইরের বাহু মুছলে পাশের বাহু জুড়ে যাবে"),
    FREE_LINE("মুক্ত রেখা", "প্লটের ভেতরে বা বাইরে যেকোনো জায়গায় পরপর ট্যাপ করে রেখা আঁকুন"),
    DELETE_LINE("রেখা মোছা", "যেকোনো মুক্ত বা মূল রেখায় ট্যাপ করে মুছে ফেলুন"),
}

data class CadCanvasSettings(
    val backgroundColor: Color = CadColors.CanvasBlack,
    val lineColor: Color = CadColors.Gold,
    val dagColor: Color = Color(0xFFFFE58F),
    val areaColor: Color = Color(0xFF94A3B8),
    val sideColor: Color = CadColors.Cyan,
    val scanOpacity: Float = 0.45f,
    val showScan: Boolean = false,
    val showDags: Boolean = true,
    val showArea: Boolean = true,
    val showSides: Boolean = false,
    val showRawLines: Boolean = true,
    val strokeWidth: Float = 1.4f,
    val beforeAfter: Boolean = false,
    val splitFraction: Float = 0.5f,
    val colorizePlots: Boolean = true,
) {
    val isLightBg: Boolean
        get() = (backgroundColor.red * 0.299f + backgroundColor.green * 0.587f + backgroundColor.blue * 0.114f) > 0.6f

    companion object {
        /** ম্যাগনিফাইং গ্লাসে মূল নকশার কালি ও দাগ নম্বর ঝকঝকে/চকচকে দেখানোর GPU কনট্রাস্ট ফিল্টার */
        val LOUPE_INK_BOOST: ColorFilter = ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    1.55f, 0f,    0f,    0f, -68f,
                    0f,    1.55f, 0f,    0f, -68f,
                    0f,    0f,    1.55f, 0f, -68f,
                    0f,    0f,    0f,    1f,   0f,
                )
            )
        )

        val PLOT_PALETTE = listOf(
            Color(0xFF38BDF8), // আকাশী নীল
            Color(0xFFFBBF24), // সোনালি
            Color(0xFF34D399), // সবুজাভ পান্না
            Color(0xFFFB7185), // হালকা গোলাপি
            Color(0xFFA78BFA), // ল্যাভেন্ডার
            Color(0xFFFB923C), // কমলা
            Color(0xFF2DD4BF), // টিল
            Color(0xFFF472B6), // রোজ
            Color(0xFF60A5FA), // ক্লিয়ার ব্লু
            Color(0xFFA3E635), // লাইম সবুজ
            Color(0xFFE879F9), // ফুশিয়া
            Color(0xFFFCD34D), // হলুদ
            Color(0xFF4ADE80), // ফ্রেশ গ্রিন
            Color(0xFFFF8A80), // কোরাল
            Color(0xFF22D3EE), // সায়ান
            Color(0xFFC084FC), // হালকা বেগুনি
        )

        /** একই প্লট আইডির জন্য সবসময় ভিন্ন কিন্তু স্থির রঙ (পাশের প্লটগুলো আলাদা দেখাতে prime step) */
        fun plotTint(plotId: Int): Color {
            val n = PLOT_PALETTE.size
            val idx = ((plotId * 7 + 3) % n + n) % n
            return PLOT_PALETTE[idx]
        }

        /** প্লটের ধরন অনুযায়ী আলাদা চেনার রঙ (পুকুর = নীল, বাড়ি = উষ্ণ হলুদ/কমলা, পাড় = টিল, রাস্তা/খাল = ধূসর)। */
        fun plotKindColor(kind: com.mouza.vectorizer.core.PlotKind): Color? = when (kind) {
            com.mouza.vectorizer.core.PlotKind.POND -> Color(0xFF0EA5E9)
            com.mouza.vectorizer.core.PlotKind.POND_BANK -> Color(0xFF14B8A6)
            com.mouza.vectorizer.core.PlotKind.HOUSE -> Color(0xFFF59E0B)
            com.mouza.vectorizer.core.PlotKind.STRIP -> Color(0xFF94A3B8)
            com.mouza.vectorizer.core.PlotKind.PLOT -> null
        }

        val BG_SWATCHES = listOf(
            "কালো" to CadColors.CanvasBlack,
            "স্লেট" to CadColors.CanvasSlate,
            "কাগজ" to CadColors.CanvasPaper,
        )
        val LINE_SWATCHES = listOf(
            CadColors.Gold,
            Color(0xFFFF5252),
            CadColors.Cyan,
            CadColors.Emerald,
            Color(0xFFE2E8F0),
            Color(0xFF111827),
        )
        val TEXT_SWATCHES = listOf(
            Color(0xFFFFE58F),
            Color(0xFFFFFFFF),
            CadColors.Cyan,
            CadColors.Emerald,
            Color(0xFFFF8A80),
            Color(0xFF1E293B),
        )
    }
}

/** প্রাক-গণনা করা প্লটের বাউন্ডিং বক্স ও সেন্ট্রয়েড — দ্রুত রেন্ডার ও ভিউপোর্ট কালিংয়ের জন্য */
class CachedPlotGeom(
    val plot: Plot,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val cx: Float,
    val cy: Float,
    val areaDecimal: Double,
    val sideFt: DoubleArray,
)

fun buildPlotCache(plots: List<Plot>, ftPerPx: Double): List<CachedPlotGeom> {
    return plots.map { p ->
        val xy = p.pts
        val n = xy.size / 2
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var sx = 0.0
        var sy = 0.0
        var signedArea = 0.0
        val sides = DoubleArray(n)
        for (i in 0 until n) {
            val x0 = xy[2 * i]
            val y0 = xy[2 * i + 1]
            val j = (i + 1) % n
            val x1 = xy[2 * j]
            val y1 = xy[2 * j + 1]
            if (x0 < minX) minX = x0
            if (y0 < minY) minY = y0
            if (x0 > maxX) maxX = x0
            if (y0 > maxY) maxY = y0
            val cross = x0.toDouble() * y1.toDouble() - x1.toDouble() * y0.toDouble()
            signedArea += cross
            sx += (x0 + x1) * cross
            sy += (y0 + y1) * cross
            val pxLen = kotlin.math.hypot((x1 - x0).toDouble(), (y1 - y0).toDouble())
            sides[i] = p.sideOverrideFt[i] ?: (pxLen * ftPerPx)
        }
        val areaPx = kotlin.math.abs(signedArea) * 0.5
        val cx: Float
        val cy: Float
        if (kotlin.math.abs(signedArea) > 1e-3) {
            cx = (sx / (3.0 * signedArea)).toFloat().coerceIn(minX, maxX)
            cy = (sy / (3.0 * signedArea)).toFloat().coerceIn(minY, maxY)
        } else {
            cx = (minX + maxX) * 0.5f
            cy = (minY + maxY) * 0.5f
        }
        val decimal = areaPx * ftPerPx * ftPerPx / 435.6
        CachedPlotGeom(p, minX, minY, maxX, maxY, cx, cy, decimal, sides)
    }
}
