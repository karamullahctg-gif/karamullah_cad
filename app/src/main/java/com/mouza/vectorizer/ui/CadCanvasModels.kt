package com.mouza.vectorizer.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.Polyline
import com.mouza.vectorizer.ui.theme.CadColors

enum class CadMapMode(val bn: String, val hint: String) {
    EDIT("তথ্য/এডিট", "প্লটে ট্যাপে তথ্য; কোণা বা বাহু টানলে জালের মতো এডিট হবে"),
    MULTI("বাছাই", "একাধিক প্লটে ট্যাপ করে বাছাই করুন; নিচে একসাথে এডিট করুন"),
    FILL("দাগ ফিল", "বাদ পড়া প্লটের ভেতরে ট্যাপ করুন; নতুন প্লট তৈরি হবে"),
    DRAW_EDGE("বাহু আঁকা", "এক সীমানা থেকে উল্টো সীমানায় ট্যাপ করলে প্লট ভাগ হবে"),
    ERASE("মোছা", "বাহু বা রেখায় ট্যাপ করে মুছুন; মাঝের বাহু মুছলে প্লট জোড়া হবে"),
    CURVE_LINE("বক্র রেখা", "শুরু → মাঝের বাঁক → শেষ বিন্দুতে ট্যাপ করলে স্মুথ কার্ভ আঁকা হবে"),
    FREE_LINE("মুক্ত রেখা", "প্লটের ভেতরে বা বাইরে যেকোনো জায়গায় পরপর ট্যাপ করে রেখা আঁকুন");

    companion object {
        val PRIMARY_MODES = listOf(EDIT, MULTI, FILL, DRAW_EDGE, ERASE)
        val EXTRA_DRAW_MODES = listOf(CURVE_LINE, FREE_LINE)

        fun fromSavedName(name: String): CadMapMode = when (name) {
            "OPEN", "EDIT_CORNERS", "EDIT" -> EDIT
            "DELETE_EDGE", "DELETE_LINE", "MERGE", "ERASE" -> ERASE
            else -> entries.firstOrNull { it.name == name } ?: EDIT
        }
    }
}

data class CadCanvasSettings(
    val backgroundColor: Color = CadColors.CanvasWhite,
    val lineColor: Color = CadColors.Navy,
    val dagColor: Color = CadColors.TextPrimary,
    val areaColor: Color = CadColors.Emerald,
    val sideColor: Color = CadColors.Cyan,
    val scanOpacity: Float = 0.45f,
    val showScan: Boolean = false,
    val showDags: Boolean = true,
    val showArea: Boolean = true,
    val showSides: Boolean = false,
    val showRawLines: Boolean = true,
    val strokeWidth: Float = 1.4f,
    val dagFontScale: Float = 1.0f,
    val areaFontScale: Float = 1.0f,
    val sideFontScale: Float = 1.0f,
    val beforeAfter: Boolean = false,
    val colorizePlots: Boolean = true,
) {
    val isLightBg: Boolean
        get() = (backgroundColor.red * 0.299f + backgroundColor.green * 0.587f + backgroundColor.blue * 0.114f) > 0.6f

    companion object {
        /** ম্যাগনিফাইং গ্লাসে মূল নকশার কালি ও দাগ নম্বর ঝকঝকে দেখানোর GPU কনট্রাস্ট ফিল্টার */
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
            Color(0xFF0284C7), // আকাশী নীল
            Color(0xFFD97706), // সোনালি
            Color(0xFF059669), // পান্না সবুজ
            Color(0xFFE11D48), // গোলাপি লাল
            Color(0xFF7C3AED), // বেগুনি
            Color(0xFFEA580C), // কমলা
            Color(0xFF0D9488), // টিল
            Color(0xFFDB2777), // রোজ
            Color(0xFF2563EB), // ক্লিয়ার ব্লু
            Color(0xFF65A30D), // লাইম সবুজ
            Color(0xFFC026D3), // ফুশিয়া
            Color(0xFFB45309), // ব্রোঞ্জ
            Color(0xFF16A34A), // ফ্রেশ গ্রিন
            Color(0xFFDC2626), // কোরাল লাল
            Color(0xFF0891B2), // সায়ান
            Color(0xFF9333EA), // গাঢ় বেগুনি
        )

        /** একই প্লট আইডির জন্য সবসময় ভিন্ন কিন্তু স্থির রঙ */
        fun plotTint(plotId: Int): Color {
            val n = PLOT_PALETTE.size
            val idx = ((plotId * 7 + 3) % n + n) % n
            return PLOT_PALETTE[idx]
        }

        /** প্লটের ধরন অনুযায়ী আলাদা চেনার রঙ (পুকুর = নীল, বাড়ি = উষ্ণ কমলা, পাড় = টিল, রাস্তা/খাল = ধূসর)। */
        fun plotKindColor(kind: com.mouza.vectorizer.core.PlotKind): Color? = when (kind) {
            com.mouza.vectorizer.core.PlotKind.POND -> Color(0xFF0284C7)
            com.mouza.vectorizer.core.PlotKind.POND_BANK -> Color(0xFF0D9488)
            com.mouza.vectorizer.core.PlotKind.HOUSE -> Color(0xFFD97706)
            com.mouza.vectorizer.core.PlotKind.STRIP -> Color(0xFF64748B)
            com.mouza.vectorizer.core.PlotKind.PLOT -> null
        }

        val BG_SWATCHES = listOf(
            "সাদা" to CadColors.CanvasWhite,
            "কাগজ" to CadColors.CanvasPaper,
            "কালো" to CadColors.CanvasBlack,
        )
        val LINE_SWATCHES = listOf(
            CadColors.Navy,
            CadColors.MapRed,
            CadColors.Cyan,
            CadColors.Emerald,
            CadColors.CadGoldLine,
            Color(0xFF111827),
        )
        val TEXT_SWATCHES = listOf(
            Color(0xFF132033),
            CadColors.Navy,
            CadColors.Emerald,
            CadColors.MapRed,
            Color(0xFFFFE58F),
            Color(0xFFFFFFFF),
        )
    }
}

/** প্রাক-গণনা করা প্লটের বাউন্ডিং বক্স, সেন্ট্রয়েড, বাংলা লেবেল ও বাহু-কী — শূন্য per-frame অ্যালোকেশনে দ্রুত রেন্ডার ও ভিউপোর্ট কালিংয়ের জন্য */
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
    val dagLabel: String,
    val areaLabel: String,
    val sideLabels: Array<String>,
    val edgeKeys: LongArray,
)

/** মূল ও মুক্ত রেখার বাউন্ডিং বক্স ক্যাশ — দ্রুত ভিউপোর্ট কালিং ও ব্যাচড drawPath-এর জন্য */
class CachedLineGeom(
    val xy: FloatArray,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

fun buildLineCache(lines: List<Polyline>): List<CachedLineGeom> {
    val out = ArrayList<CachedLineGeom>(lines.size)
    for (pl in lines) {
        val xy = pl.xy
        if (xy.size < 4) continue
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var i = 0
        while (i < xy.size) {
            val x = xy[i]
            val y = xy[i + 1]
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
            i += 2
        }
        out.add(CachedLineGeom(xy, minX, minY, maxX, maxY))
    }
    return out
}

private fun packedEdgeKey(ax: Float, ay: Float, bx: Float, by: Float): Long {
    val x0 = kotlin.math.round(ax * 2f).toInt().coerceIn(0, 0xFFFF)
    val y0 = kotlin.math.round(ay * 2f).toInt().coerceIn(0, 0xFFFF)
    val x1 = kotlin.math.round(bx * 2f).toInt().coerceIn(0, 0xFFFF)
    val y1 = kotlin.math.round(by * 2f).toInt().coerceIn(0, 0xFFFF)
    val swap = (x0 > x1) || (x0 == x1 && y0 > y1)
    val lx0 = (if (swap) x1 else x0).toLong()
    val ly0 = (if (swap) y1 else y0).toLong()
    val lx1 = (if (swap) x0 else x1).toLong()
    val ly1 = (if (swap) y0 else y1).toLong()
    return (lx0 shl 48) or (ly0 shl 32) or (lx1 shl 16) or ly1
}

fun buildPlotCache(plots: List<Plot>, ftPerPx: Double): List<CachedPlotGeom> =
    plots.map { buildSinglePlotCache(it, ftPerPx) }

/**
 * লাইভ কোণা/বাহু ড্র্যাগের সময় অপরিবর্তিত প্লটের CachedPlotGeom পুনঃব্যবহার করে।
 * এতে বড় নকশায় শুধু নড়া ১–৪টি প্লটের মাপ ও বাংলা লেবেল পুনর্গণনা হয় — ফলাফল হুবহু এক, স্পিড অনেক বেশি।
 */
internal class PlotCacheHolder {
    private var lastPlots: List<Plot> = emptyList()
    private var lastFtPerPx: Double = Double.NaN
    private var lastCache: List<CachedPlotGeom> = emptyList()
    private var lastTotalDecimal: Double = 0.0

    fun get(plots: List<Plot>, ftPerPx: Double): Pair<List<CachedPlotGeom>, Double> {
        if (plots === lastPlots && ftPerPx == lastFtPerPx) {
            return lastCache to lastTotalDecimal
        }
        val canIncremental = ftPerPx == lastFtPerPx &&
            lastCache.size == plots.size &&
            lastPlots.size == plots.size &&
            plots.isNotEmpty()

        val nextCache: List<CachedPlotGeom>
        val nextTotal: Double
        if (canIncremental) {
            var sameIds = true
            for (i in plots.indices) {
                if (plots[i].id != lastPlots[i].id) { sameIds = false; break }
            }
            if (sameIds) {
                val out = ArrayList<CachedPlotGeom>(plots.size)
                var total = 0.0
                for (i in plots.indices) {
                    val p = plots[i]
                    val cached = if (p === lastPlots[i]) lastCache[i] else buildSinglePlotCache(p, ftPerPx)
                    out.add(cached)
                    total += cached.areaDecimal
                }
                nextCache = out
                nextTotal = total
            } else {
                val prevById = HashMap<Int, CachedPlotGeom>(lastCache.size)
                for (c in lastCache) prevById[c.plot.id] = c
                val out = ArrayList<CachedPlotGeom>(plots.size)
                var total = 0.0
                for (p in plots) {
                    val prev = prevById[p.id]
                    val cached = if (prev != null && prev.plot === p) prev else buildSinglePlotCache(p, ftPerPx)
                    out.add(cached)
                    total += cached.areaDecimal
                }
                nextCache = out
                nextTotal = total
            }
        } else {
            val out = buildPlotCache(plots, ftPerPx)
            var total = 0.0
            for (c in out) total += c.areaDecimal
            nextCache = out
            nextTotal = total
        }
        lastPlots = plots
        lastFtPerPx = ftPerPx
        lastCache = nextCache
        lastTotalDecimal = nextTotal
        return nextCache to nextTotal
    }
}

private fun buildSinglePlotCache(p: Plot, ftPerPx: Double): CachedPlotGeom {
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
    val sideLabels = Array(n) { "" }
    val edgeKeys = LongArray(n)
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
        val ft = p.sideOverrideFt[i] ?: (pxLen * ftPerPx)
        sides[i] = ft
        sideLabels[i] = com.mouza.vectorizer.ocr.BanglaDigits.toBn(String.format(java.util.Locale.US, "%.1f'", ft))
        edgeKeys[i] = packedEdgeKey(x0, y0, x1, y1)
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
    val kindTag = if (p.kind != com.mouza.vectorizer.core.PlotKind.PLOT) " [${p.kind.shortBn}]" else ""
    val dagLabel = com.mouza.vectorizer.ocr.BanglaDigits.toBn(p.dag) + kindTag
    val areaLabel = com.mouza.vectorizer.ocr.BanglaDigits.toBn(String.format(java.util.Locale.US, "%.2f", decimal)) + " শতক"
    return CachedPlotGeom(p, minX, minY, maxX, maxY, cx, cy, decimal, sides, dagLabel, areaLabel, sideLabels, edgeKeys)
}
