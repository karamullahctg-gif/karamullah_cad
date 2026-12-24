package com.example.ui.autodag

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color

/**
 * 8 professional CAD Print Studio color/layout templates for digital Mouza survey sheets.
 */
enum class AutoDagCadTemplate(
    val id: String,
    val labelBn: String,
    val subtitleBn: String,
    val primaryHex: String,
    val accentHex: String,
    val softBgHex: String,
    val footerBgHex: String,
    val footerTextHex: String,
    val borderHex: String,
    val isDoubleFrame: Boolean = true,
    val useAccentTopBand: Boolean = false,
) {
    ROYAL_BLUE(
        id = "royal_blue",
        labelBn = "রয়্যাল ব্লু",
        subtitleBn = "ক্লাসিক ইঞ্জিনিয়ারিং",
        primaryHex = "#0A2447",
        accentHex = "#0077E6",
        softBgHex = "#F8FAFC",
        footerBgHex = "#E6F7F1",
        footerTextHex = "#008F63",
        borderHex = "#0A2447",
    ),
    EMERALD_GREEN(
        id = "emerald_green",
        labelBn = "এমেরাল্ড গ্রিন",
        subtitleBn = "ভূমি জরিপ প্রো",
        primaryHex = "#064E3B",
        accentHex = "#059669",
        softBgHex = "#F0FDF4",
        footerBgHex = "#DCFCE7",
        footerTextHex = "#166534",
        borderHex = "#065F46",
    ),
    CLASSIC_AMBER(
        id = "classic_amber",
        labelBn = "ক্লাসিক অ্যাম্বার",
        subtitleBn = "হ্যারিটেজ মৌজা",
        primaryHex = "#78350F",
        accentHex = "#D97706",
        softBgHex = "#FFFBEB",
        footerBgHex = "#FEF3C7",
        footerTextHex = "#92400E",
        borderHex = "#92400E",
    ),
    MODERN_MINIMAL(
        id = "modern_minimal",
        labelBn = "মডার্ন মিনিমালিস্ট",
        subtitleBn = "পরিচ্ছন্ন সাদামাটা",
        primaryHex = "#1E293B",
        accentHex = "#475569",
        softBgHex = "#F8FAFC",
        footerBgHex = "#F1F5F9",
        footerTextHex = "#0F172A",
        borderHex = "#334155",
        isDoubleFrame = false,
    ),
    NAVY_CADASTRAL(
        id = "navy_cadastral",
        labelBn = "নেভি ক্যাডাস্ট্রাল",
        subtitleBn = "সরকারি CAD ফ্রেম",
        primaryHex = "#0F172A",
        accentHex = "#0284C7",
        softBgHex = "#F0F9FF",
        footerBgHex = "#E0F2FE",
        footerTextHex = "#0369A1",
        borderHex = "#0F172A",
        useAccentTopBand = true,
    ),
    OFFICIAL_SETTLEMENT(
        id = "official_settlement",
        labelBn = "অফিসিয়াল সেটেলমেন্ট",
        subtitleBn = "সেটেলমেন্ট অফিস স্টাইল",
        primaryHex = "#14532D",
        accentHex = "#15803D",
        softBgHex = "#F7FEE7",
        footerBgHex = "#ECFCCB",
        footerTextHex = "#14532D",
        borderHex = "#166534",
        useAccentTopBand = true,
    ),
    LEGAL_BATOWARA(
        id = "legal_batowara",
        labelBn = "আইনি বাটোয়ারা",
        subtitleBn = "দলিল ও বণ্টননামা",
        primaryHex = "#4C1D95",
        accentHex = "#7C3AED",
        softBgHex = "#F5F3FF",
        footerBgHex = "#EDE9FE",
        footerTextHex = "#5B21B6",
        borderHex = "#5B21B6",
    ),
    ARCHITECTURAL_MASTER(
        id = "architectural_master",
        labelBn = "আর্কিটেকচারাল মাস্টারপ্ল্যান",
        subtitleBn = "প্লট প্ল্যানিং লেআউট",
        primaryHex = "#1E1B4B",
        accentHex = "#0891B2",
        softBgHex = "#EEF2FF",
        footerBgHex = "#CFFAFE",
        footerTextHex = "#155E75",
        borderHex = "#312E81",
        useAccentTopBand = true,
    );

    val primaryInt: Int get() = AndroidColor.parseColor(primaryHex)
    val accentInt: Int get() = AndroidColor.parseColor(accentHex)
    val softBgInt: Int get() = AndroidColor.parseColor(softBgHex)
    val footerBgInt: Int get() = AndroidColor.parseColor(footerBgHex)
    val footerTextInt: Int get() = AndroidColor.parseColor(footerTextHex)
    val borderInt: Int get() = AndroidColor.parseColor(borderHex)

    val primaryColor: Color get() = Color(primaryInt)
    val accentColor: Color get() = Color(accentInt)
    val softBgColor: Color get() = Color(softBgInt)
    val footerBgColor: Color get() = Color(footerBgInt)
    val footerTextColor: Color get() = Color(footerTextInt)
    val borderColor: Color get() = Color(borderInt)
}

/**
 * Print Studio paper sizes & orientations rendered at ~200 DPI for crisp print & PDF output.
 */
enum class AutoDagPageSize(
    val id: String,
    val labelBn: String,
    val shortLabelBn: String,
    val dimLabelBn: String,
    val widthPx: Int,
    val heightPx: Int,
) {
    A4_PORTRAIT(
        id = "a4_portrait",
        labelBn = "A4 পোর্ট্রেট",
        shortLabelBn = "A4 খাড়া",
        dimLabelBn = "২১০ × ২৯৭ মিমি",
        widthPx = 1654,
        heightPx = 2339,
    ),
    A4_LANDSCAPE(
        id = "a4_landscape",
        labelBn = "A4 ল্যান্ডস্কেপ",
        shortLabelBn = "A4 আড়াআড়ি",
        dimLabelBn = "২৯৭ × ২১০ মিমি",
        widthPx = 2339,
        heightPx = 1654,
    ),
    LEGAL_PORTRAIT(
        id = "legal_portrait",
        labelBn = "লিগ্যাল সাইজ",
        shortLabelBn = "লিগ্যাল",
        dimLabelBn = "৮.৫\" × ১৪\"",
        widthPx = 1700,
        heightPx = 2800,
    ),
    LETTER_PORTRAIT(
        id = "letter_portrait",
        labelBn = "লেটার সাইজ",
        shortLabelBn = "লেটার",
        dimLabelBn = "৮.৫\" × ১১\"",
        widthPx = 1700,
        heightPx = 2200,
    ),
    A3_PORTRAIT(
        id = "a3_portrait",
        labelBn = "A3 পোর্ট্রেট",
        shortLabelBn = "A3 খাড়া",
        dimLabelBn = "২৯৭ × ৪২০ মিমি",
        widthPx = 1984,
        heightPx = 2806,
    ),
    A3_LANDSCAPE(
        id = "a3_landscape",
        labelBn = "A3 ল্যান্ডস্কেপ",
        shortLabelBn = "A3 আড়াআড়ি",
        dimLabelBn = "৪২০ × ২৯৭ মিমি",
        widthPx = 2806,
        heightPx = 1984,
    ),
    A1_LANDSCAPE(
        id = "a1_landscape",
        labelBn = "A1 ল্যান্ডস্কেপ",
        shortLabelBn = "A1 বড়",
        dimLabelBn = "৮৪১ × ৫৯৪ মিমি",
        widthPx = 2800,
        heightPx = 1978,
    ),
    A0_LANDSCAPE(
        id = "a0_landscape",
        labelBn = "A0 ল্যান্ডস্কেপ",
        shortLabelBn = "A0 প্লটার",
        dimLabelBn = "১১৮৯ × ৮৪১ মিমি",
        widthPx = 2800,
        heightPx = 1980,
    );

    val aspectRatio: Float get() = widthPx.toFloat() / heightPx.toFloat()
}

/**
 * 4 triangulation diagonal generation patterns for survey plots.
 */
enum class TriangulationStyle(
    val id: String,
    val labelBn: String,
    val subtitleBn: String,
) {
    SHORTEST("shortest", "ছোট কর্ণ", "ন্যূনতম দৈর্ঘ্যের কর্ণ"),
    OPPOSITE("opposite", "বিপরীত কর্ণ", "বিকল্প লম্বা কর্ণ বিন্যাস"),
    FAN("fan", "পাখা কর্ণ (A)", "একটি নির্দিষ্ট কোণা থেকে"),
    ZIG_ZAG("zigzag", "জিগ-জ্যাগ কর্ণ", "দুই পাশ বদলে ত্রিভুজ");
}
