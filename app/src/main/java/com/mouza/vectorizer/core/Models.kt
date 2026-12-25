package com.mouza.vectorizer.core

/** ভগ্নাংশে দেওয়া আয়তক্ষেত্র (০.০–১.০), ছবির মাপের সাপেক্ষে। */
data class FracRect(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    fun contains(fx: Double, fy: Double) = fx > left && fx < right && fy > top && fy < bottom
}

/**
 * পুরো পাইপলাইনের সেটিং। ডিফল্ট মানগুলো হাশিমপুর নকশায় (৯৩৫৪×১৩২৪৪ px স্ক্যান)
 * পরীক্ষা করে ঠিক করা, workScale=0.5 ধরে (অর্থাৎ ~৪৬৭৭×৬৬২২ px-এ কাজ)।
 */
data class PipelineConfig(
    /** প্রসেসিং রেজোলিউশন: ছবির লম্বা দিক এত পিক্সেলে নামানো হবে। */
    val workLongSide: Int = 6622,
    /** পটভূমির তুলনায় কালি কত গাঢ় হলে "কালি" ধরা হবে (L / L_bg < inkRatio)। */
    val inkRatio: Double = 0.72,
    /** নীল কালি (সিল/স্বাক্ষর) বাদ দিতে: Lab-এর b চ্যানেলে পটভূমি থেকে এর কম হলে বাদ। */
    val blueRejectDb: Double = -16.0,
    /** কোনো কালির অংশের লম্বা দিক এর বেশি হলে "সীমানা রেখা", কম হলে "লেখা"। */
    val lineMinSide: Int = 70,
    /** এর চেয়ে ছোট লেখার টুকরো (ধুলা, দাগ) বাদ। */
    val textMinArea: Int = 12,
    /** ছবির কিনারা থেকে এত px-এর মধ্যে ছোঁয়া রেখা (স্ক্যানের ফ্রেম) বাদ। */
    val borderMargin: Int = 15,
    /** খোলা প্রান্তের এর চেয়ে ছোট শাখা (spur) বাদ। */
    val spurMinLen: Double = 7.0,
    /** ট্রেসের পর Douglas-Peucker সরলীকরণ (px)। */
    val traceSimplify: Double = 1.0,
    /** রেখা জোড়া লাগানোর পর আবার সরলীকরণ (px)। */
    val mergeSimplify: Double = 0.75,
    /** লেখার কনট্যুর সরলীকরণ (px)। */
    val textSimplify: Double = 0.7,
    /** শুধু এই অংশের ভেতরের রেখা রাখা হবে (মার্জিন, স্ক্যানের বাইরের অংশ বাদ)। */
    val roi: FracRect = FracRect(0.02, 0.02, 0.98, 0.98),
    /** দাগ নম্বর খোঁজার সময় এই অংশগুলো বাদ (শিরোনাম, লেজেন্ড, ফুটার)। */
    val ocrExclude: List<FracRect> = emptyList(),
    /** নকশার আসল কাগজের প্রস্থ (mm), DXF/PDF-এর মাপের জন্য। PDF হলে পেজ থেকে নেওয়া হয়। */
    val pageWidthMm: Double = 594.0,
) {
    companion object {
        /** হাশিমপুর (জে.এল. ২১, সিট ১) নকশায় যে সেটিং ব্যবহার করা হয়েছিল। */
        val HASIMPUR = PipelineConfig(
            roi = FracRect(0.064, 0.166, 0.940, 0.885),
            ocrExclude = listOf(
                FracRect(0.0, 0.0, 0.331, 0.317),   // শিরোনাম ব্লক
                FracRect(0.0, 0.603, 0.256, 1.0),   // লেজেন্ড
                FracRect(0.251, 0.815, 0.556, 1.0), // ফুটার/স্বাক্ষর
            ),
        )
        /** হাশিমপুর (জে.এল. ২১, সিট ৭) নকশার জন্য ক্যালিব্রেট করা সেটিং (নীল কালির দাগ ও পুকুরের দাগ সংরক্ষণ)। */
        val HASIMPUR_SHEET_7 = PipelineConfig(
            blueRejectDb = -26.0,
            roi = FracRect(0.45, 0.14, 0.82, 0.78),
            ocrExclude = listOf(
                FracRect(0.0, 0.0, 0.44, 1.0),
                FracRect(0.83, 0.0, 1.0, 1.0),
            ),
        )
        val GENERAL = PipelineConfig()
    }
}

/** x0,y0,x1,y1,... (কাজের রেজোলিউশনের পিক্সেলে) */
class Polyline(val xy: FloatArray, val closed: Boolean = false) {
    val size get() = xy.size / 2
}

data class WordBox(val id: Int, val x: Int, val y: Int, val w: Int, val h: Int) {
    val cx get() = x + w / 2f
    val cy get() = y + h / 2f
}

enum class DagStatus(val bn: String) {
    CONFIRMED("নিশ্চিত"),
    UNCERTAIN("অনিশ্চিত"),
    FRAGMENT("খণ্ডাংশ হতে পারে"),
    EDITED("হাতে সংশোধিত"),
}

/** দাগ নম্বরের যৌক্তিক নিয়ম ভঙ্গ (DagValidator) */
enum class DagIssue(val bn: String) {
    LEADING_ZERO("শুরুতে ০"),
    ABOVE_MAX("সর্বোচ্চ দাগের বেশি"),
    DUPLICATE("একই নম্বর একাধিকবার"),
    NEIGHBOR_MISMATCH("আশপাশের দাগের সঙ্গে মেলে না"),
    HAS_JUNK("ভেতরে অঙ্ক নয় এমন চিহ্ন"),
}

data class DagNumber(
    val id: Int,
    val box: WordBox,
    /** ইংরেজি অঙ্কে, যেমন "1086"। ফাঁকা মানে মডেল পড়তে পারেনি। */
    val value: String,
    val confidence: Float,
    val status: DagStatus,
    /** মডেল প্রথমে যা পড়েছিল (মূল্যায়নের জন্য; ব্যবহারকারী বদলালেও এটি থাকে) */
    val autoValue: String = value,
    /** প্রতিটি অঙ্কের সম্ভাবনা */
    val digitConf: List<Float> = emptyList(),
    /** বক্সের ভেতরে কয়টি টুকরো "অঙ্ক নয়" এসেছে */
    val junkCount: Int = 0,
    val issues: Set<DagIssue> = emptySet(),
)

enum class PlotKind(val id: String, val bn: String, val shortBn: String) {
    PLOT("plot", "সাধারণ জমি", "প্লট"),
    POND("pond", "পুকুর", "পুকুর"),
    POND_BANK("pond_bank", "পুকুর পাড়", "পাড়"),
    HOUSE("house", "বাড়ি/ভিটা", "বাড়ি"),
    STRIP("strip", "রাস্তা/খাল/সরু অংশ", "রাস্তা/খাল");

    /** প্রধান পরিমাপযোগ্য জমি কি না (রাস্তা ও পাড় আলাদা ফিল্টারে দেখানো যায়)। */
    val isPrimaryLand: Boolean get() = this == PLOT || this == POND || this == HOUSE

    companion object {
        fun fromId(id: String): PlotKind = entries.firstOrNull { it.id == id } ?: PLOT
        fun fromNameSafe(name: String): PlotKind = entries.firstOrNull { it.name == name } ?: PLOT
    }
}

/**
 * একটি প্লট (বদ্ধ বহুভুজ)। pts = কোণাগুলো (কাজের রেজোলিউশনের পিক্সেলে), ক্রমানুসারে।
 * sideOverrideFt[i] = বাহু i (কোণা i → i+1)-এর হাতে দেওয়া মাপ (ফুট)।
 * diagOverrideFt[k] = PlotMeasure.diagonals(n)[k]-এর হাতে দেওয়া মাপ (ফুট)।
 */
data class Plot(
    val id: Int,
    val pts: FloatArray,
    val dag: String = "",
    val kind: PlotKind = PlotKind.PLOT,
    val sideOverrideFt: Map<Int, Double> = emptyMap(),
    val diagOverrideFt: Map<Int, Double> = emptyMap(),
    val edited: Boolean = false,
) {
    val n get() = pts.size / 2
}

/**
 * নকশার স্কেল। ১৬ ইঞ্চি = ১ মাইল মানে নকশার ১ ইঞ্চি = ৫২৮০/১৬ = ৩৩০ ফুট।
 * calibration: পরিচিত মাপ দিয়ে ঠিক করা গুণক (কাগজ সংকোচন/স্ক্যান বিকৃতি সামলাতে)।
 */
data class MapScale(val feetPerMapInch: Double = 330.0, val calibration: Double = 1.0) {
    fun ftPerPx(mmPerPx: Double) = mmPerPx / 25.4 * feetPerMapInch * calibration

    companion object {
        val PRESETS = listOf(
            "১৬ ইঞ্চি = ১ মাইল (সিএস/আরএস)" to 330.0,
            "৩২ ইঞ্চি = ১ মাইল" to 165.0,
            "৬৪ ইঞ্চি = ১ মাইল" to 82.5,
            "৮ ইঞ্চি = ১ মাইল" to 660.0,
        )
    }
}

class MapResult(
    val width: Int,
    val height: Int,
    val mmPerPx: Double,
    val lines: List<Polyline>,
    val textShapes: List<Polyline>,
    val dags: List<DagNumber>,
    val plots: List<Plot> = emptyList(),
    val scale: MapScale = MapScale(),
) {
    val ftPerPx get() = scale.ftPerPx(mmPerPx)
    fun with(
        dags: List<DagNumber> = this.dags,
        plots: List<Plot> = this.plots,
        scale: MapScale = this.scale,
        lines: List<Polyline> = this.lines,
    ) = MapResult(width, height, mmPerPx, lines, textShapes, dags, plots, scale)
}
