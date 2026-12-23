package com.example.ui.digitize

import com.example.model.PointFData
import java.util.UUID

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
