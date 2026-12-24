package com.example.ui.digitize

import com.example.model.PointFData
import java.util.UUID

enum class DigitizePrintTemplate(
    val id: String,
    val labelBn: String,
    val primaryHex: String,
    val accentHex: String,
    val fillHex: String,
    val stripeHex: String,
) {
    CLASSIC("classic", "ক্লাসিক নেভি", "#0A2447", "#0284C7", "#100284C7", "#F8FAFC"),
    EMERALD("emerald", "এমেরাল্ড লিগ্যাল", "#065F46", "#059669", "#12059669", "#ECFDF5"),
    TEAL("teal", "টিল মডার্ন", "#0F766E", "#0D9488", "#120D9488", "#F0FDFA"),
    MAROON("maroon", "মেরুন অফিসিয়াল", "#7F1D1D", "#B91C1C", "#12B91C1C", "#FEF2F2"),
    MINIMAL("minimal", "সাদামাটা মিনিমাল", "#1E293B", "#475569", "#0C334155", "#F8FAFC");

    companion object {
        fun fromId(id: String): DigitizePrintTemplate =
            entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

/**
 * Custom Print Studio options for Tool #5 (নকশা ডিজিটালাইজড) PDF reports.
 */
data class DigitizePrintSettings(
    val organizationName: String = "ডিজিটাল সার্ভে ও ল্যান্ড কনসালটেন্সি",
    val reportTitle: String = "",
    val mouzaJlKhatian: String = "",
    val upazilaDistrict: String = "",
    val surveyorName: String = "",
    val footerNote: String = "স্বয়ংক্রিয়ভাবে ডিজিটালাইজড — মাঠ পর্যায়ের আইনি জরিপের আগে অবশ্যই যাচাই করুন",
    val showNorthArrow: Boolean = true,
    val showScaleBar: Boolean = true,
    val showSummaryTable: Boolean = true,
    val showSignatures: Boolean = true,
    val showAreaLabel: Boolean = true,
    val paper: DigitizePagePaper = DigitizePagePaper.A4_LANDSCAPE,
    val rotationDegrees: Int = 0,
    val templateId: String = DigitizePrintTemplate.CLASSIC.id,
)

enum class DigitizeAnnotationType {
    LINE,
    CIRCLE,
    TEXT,
}

/**
 * Lightweight CAD drawing annotations layered over the digitized Mouza sheet
 * (straight lines, marker circles, and text notes).
 */
data class DigitizeAnnotation(
    val id: String = UUID.randomUUID().toString(),
    val type: DigitizeAnnotationType,
    val p1: PointFData,
    val p2: PointFData = p1,
    val text: String = "",
    val colorArgb: Int = 0xFF38BDF8.toInt(),
)
