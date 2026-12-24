package com.example.ui.digitize

import android.graphics.Bitmap
import android.graphics.RectF
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import com.example.ui.common.MeasuredPlot
import org.osmdroid.util.GeoPoint
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class DigitizeEditTool(val labelBn: String) {
    SELECT("সিলেক্ট"),
    MULTI_SELECT("একাধিক"),
    DRAG_SELECT("টেনে বাছাই"),
    MOVE_POINT("পয়েন্ট সরান"),
    ADD_POINT("পয়েন্ট যোগ"),
    DELETE_POINT("পয়েন্ট মুছুন"),
    DRAW_LINE("লাইন"),
    DRAW_CIRCLE("বৃত্ত"),
    ADD_TEXT("নোট"),
    SCALE_LINE("স্কেল দাগ"),
}

enum class DigitizeThemePalette(
    val labelBn: String,
    val canvasBgArgb: Long,
    val lineArgb: Long,
    val selectedLineArgb: Long,
    val fillArgb: Long,
    val textArgb: Long,
    val isDark: Boolean,
) {
    DARK_GOLD(
        labelBn = "ডার্ক গোল্ড (CAD)",
        canvasBgArgb = 0xFF0B1120,
        lineArgb = 0xFFFACC15,
        selectedLineArgb = 0xFF38BDF8,
        fillArgb = 0x26FACC15,
        textArgb = 0xFFFEF08A,
        isDark = true,
    ),
    BLUEPRINT_CYAN(
        labelBn = "ব্লুপ্রিন্ট সায়ান",
        canvasBgArgb = 0xFF071A2E,
        lineArgb = 0xFF38BDF8,
        selectedLineArgb = 0xFFFBBF24,
        fillArgb = 0x2638BDF8,
        textArgb = 0xFFE0F2FE,
        isDark = true,
    ),
    DARK_EMERALD(
        labelBn = "ডার্ক এমেরাল্ড",
        canvasBgArgb = 0xFF091A16,
        lineArgb = 0xFF34D399,
        selectedLineArgb = 0xFFFACC15,
        fillArgb = 0x2634D399,
        textArgb = 0xFFD1FAE5,
        isDark = true,
    ),
    CLASSIC_PAPER(
        labelBn = "সাদা কাগজ (প্রিন্ট)",
        canvasBgArgb = 0xFFF8FAFC,
        lineArgb = 0xFF0A2447,
        selectedLineArgb = 0xFFDC2626,
        fillArgb = 0x1F0284C7,
        textArgb = 0xFF0F172A,
        isDark = false,
    ),
}

enum class DigitizeScalePreset(
    val id: String,
    val labelBn: String,
    val rfDenominator: Int,
    val inchesPerMile: Float?,
) {
    INCH_4("in4", "৪\" = ১ মাইল", 15840, 4f),
    INCH_8("in8", "৮\" = ১ মাইল", 7920, 8f),
    INCH_16("in16", "১৬\" = ১ মাইল", 3960, 16f),
    INCH_32("in32", "৩২\" = ১ মাইল", 1980, 32f),
    INCH_48("in48", "৪৮\" = ১ মাইল", 1320, 48f),
    INCH_64("in64", "৬৪\" = ১ মাইল", 990, 64f),
    METRIC_500("m500", "১ : ৫০০", 500, null),
    METRIC_1000("m1000", "১ : ১০০০", 1000, null),
    METRIC_2000("m2000", "১ : ২০০০", 2000, null),
    METRIC_2500("m2500", "১ : ২৫০০", 2500, null),
    METRIC_5000("m5000", "১ : ৫০০০", 5000, null),
    CUSTOM("custom", "কাস্টম স্কেল", 3960, null);

    companion object {
        fun computePxPerFoot(
            rfDenominator: Int,
            pdfPageWidthPt: Float,
            renderedWidthPx: Int,
            scanDpi: Int = 0,
        ): Float {
            if (scanDpi >= 30 && rfDenominator > 0) {
                // Real-world feet per inch on paper = rfDenominator / 12
                // Therefore pxPerFoot = (scanDpi * 12) / rfDenominator
                return ((scanDpi * 12.0) / rfDenominator.toDouble()).toFloat().coerceIn(0.05f, 120f)
            }
            if (pdfPageWidthPt > 1f && renderedWidthPx > 1 && rfDenominator > 0) {
                val paperFeetW = (pdfPageWidthPt / 72.0) / 12.0
                val realFeetW = paperFeetW * rfDenominator.toDouble()
                if (realFeetW > 0.1) {
                    return (renderedWidthPx.toDouble() / realFeetW).toFloat().coerceIn(0.05f, 120f)
                }
            }
            // Fallback reasonable density for raw raster photos without physical DPI metadata
            val refPxPerChain = (3960.0 / rfDenominator.coerceAtLeast(100)) * 80.0
            return (refPxPerChain / 66.0).toFloat().coerceIn(0.05f, 120f)
        }
    }
}

enum class DigitizeScaleSource(val labelEn: String, val labelBn: String) {
    CALIBRATED_2PT("2-Point_Calibrated", "২-পয়েন্ট ক্যালিব্রেটেড"),
    DPI_BASED("DPI_Metadata", "DPI ভিত্তিক"),
    PDF_VECTOR("PDF_Page_Dimensions", "PDF মাপ ভিত্তিক"),
    DEFAULT_FALLBACK("Uncalibrated_Default_Estimate", "ডিফল্ট অনুমান (অ-ক্যালিব্রেটেড)"),
}

enum class DigitizeExportScope(val labelBn: String) {
    ALL_PLOTS("সম্পূর্ণ নকশা"),
    SELECTED_PLOTS("নির্বাচিত দাগ"),
}

enum class DigitizePagePaper(val labelBn: String, val widthPt: Int, val heightPt: Int) {
    A4_PORTRAIT("A4 লম্বা", 595, 842),
    A4_LANDSCAPE("A4 আড়াআড়ি", 842, 595),
    LETTER_PORTRAIT("Letter", 612, 792),
    LEGAL_PORTRAIT("Legal", 612, 1008),
    A3_PORTRAIT("A3 লম্বা", 842, 1191),
    A3_LANDSCAPE("A3 আড়াআড়ি", 1191, 842),
    A1_LANDSCAPE("A1 বড়", 2384, 1684),
    A0_LANDSCAPE("A0 বিশাল", 3370, 2384),
}

enum class DigitizeCalibrationUnit(val labelBn: String, val feetFactor: Float) {
    LINK("লিংক/কড়ি", 0.66f),
    FEET("ফুট", 1.0f),
    METER("মিটার", 3.28084f),
}

data class DigitizeHistoryEntry(
    val id: String,
    val fileName: String,
    val cachedSourcePath: String,
    val sourceMimeType: String,
    val isPdf: Boolean,
    val pdfPageIndex: Int,
    val pdfPageCount: Int,
    val pdfPageWidthPt: Float,
    val pdfPageHeightPt: Float,
    val scalePresetId: String,
    val rfDenominator: Int,
    val pxPerFoot: Float,
    val timestampMillis: Long,
    val plotCount: Int,
    val totalDecimal: Double,
    val plots: List<DigitizePlot>,
    val annotations: List<DigitizeAnnotation> = emptyList(),
    val roiLeft: Float? = null,
    val roiTop: Float? = null,
    val roiRight: Float? = null,
    val roiBottom: Float? = null,
)

data class DigitizePlot(
    val id: String = UUID.randomUUID().toString(),
    val autoIndex: Int,
    val plotNumber: String = "",
    val points: List<PointFData>,
    val holes: List<List<PointFData>> = emptyList(),
    val needsReview: Boolean = false,
    val reviewReasonBn: String = "",
) {
    val displayNumber: String
        get() = plotNumber.trim().ifEmpty { toBengaliDigits(autoIndex) }

    fun grossAreaSqPx(): Double = abs(MapDigitizeStandardsHelper.signedAreaYDown(points))

    fun areaSqPx(): Double {
        if (points.size < 3) return 0.0
        val outer = grossAreaSqPx()
        if (holes.isEmpty()) return outer
        val holeSum = holes.sumOf { abs(MapDigitizeStandardsHelper.signedAreaYDown(it)) }
        return maxOf(0.0, outer - holeSum)
    }

    fun areaSqFeet(feetPerPx: Double): Double = areaSqPx() * feetPerPx * feetPerPx

    fun areaDecimal(feetPerPx: Double): Double = areaSqFeet(feetPerPx) / 435.6

    /** Standard Bangladesh Katha = 720 sq ft (1.6529 decimal). */
    fun areaKatha(feetPerPx: Double): Double = areaSqFeet(feetPerPx) / 720.0

    /** Standard Bangladesh Bigha = 20 Katha = 14,400 sq ft (33.0579 decimal). */
    fun areaBigha(feetPerPx: Double): Double = areaSqFeet(feetPerPx) / 14400.0

    fun areaAcre(feetPerPx: Double): Double = areaSqFeet(feetPerPx) / 43560.0

    fun edgeLengthsFeet(feetPerPx: Double): List<Double> {
        if (points.size < 2) return emptyList()
        return List(points.size) { i ->
            val a = points[i]
            val b = points[(i + 1) % points.size]
            hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * feetPerPx
        }
    }

    fun perimeterFeet(feetPerPx: Double): Double = edgeLengthsFeet(feetPerPx).sum()

    fun bounds(): RectF {
        if (points.isEmpty()) return RectF(0f, 0f, 0f, 0f)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        return RectF(minX, minY, maxX, maxY)
    }

    fun centroid(): PointFData {
        if (points.isEmpty()) return PointFData(0f, 0f)
        if (points.size < 3) {
            return PointFData(
                points.map { it.x }.average().toFloat(),
                points.map { it.y }.average().toFloat(),
            )
        }
        var cx = 0.0
        var cy = 0.0
        var twiceArea = 0.0
        for (i in points.indices) {
            val j = (i + 1) % points.size
            val cross = points[i].x.toDouble() * points[j].y.toDouble() -
                points[j].x.toDouble() * points[i].y.toDouble()
            twiceArea += cross
            cx += (points[i].x + points[j].x) * cross
            cy += (points[i].y + points[j].y) * cross
        }
        return if (abs(twiceArea) > 1e-3) {
            PointFData((cx / (3.0 * twiceArea)).toFloat(), (cy / (3.0 * twiceArea)).toFloat())
        } else {
            val b = bounds()
            PointFData(b.centerX(), b.centerY())
        }
    }

    fun toMeasuredPlotForPlanning(feetPerPx: Double): MeasuredPlot {
        val originLat = 22.3569
        val originLng = 91.7832
        val metersPerDegLat = 111_319.49079327358
        val cosLat = cos(Math.toRadians(originLat)).coerceAtLeast(0.05)
        val feetToMeter = 0.3048
        val c = centroid()
        val geoPoints = points.map { p ->
            val eastMeters = (p.x - c.x) * feetPerPx * feetToMeter
            val northMeters = -(p.y - c.y) * feetPerPx * feetToMeter
            GeoPoint(
                originLat + northMeters / metersPerDegLat,
                originLng + eastMeters / (metersPerDegLat * cosLat),
            )
        }
        return MeasuredPlot(
            id = "digitize_$id",
            label = "দাগ $displayNumber",
            colorArgb = 0xFF0A2447.toInt(),
            points = geoPoints,
        )
    }
}

data class DigitizeDisplaySettings(
    val theme: DigitizeThemePalette = DigitizeThemePalette.CLASSIC_PAPER,
    val showRawScan: Boolean = false,
    val rawScanOpacity: Float = 0.42f,
    val showPlotNumbers: Boolean = true,
    val showAreaDecimal: Boolean = true,
    val showEdgeLengths: Boolean = false,
    val lineWidthPercent: Float = 100f,
    val textSizePercent: Float = 100f,
    val sealGapsStrength: Int = 1, // 0, 1, or 2 dilation passes
    val simplifyStrength: Int = 1, // 0 = কম (শার্প), 1 = হালকা, 2 = মাঝারি (অতিরিক্ত সোজা)
    val borderThreshold: Int = 158,
)

data class DigitizeSnapshot(
    val plots: List<DigitizePlot>,
    val selectedPlotId: String?,
    val annotations: List<DigitizeAnnotation> = emptyList(),
)

data class DigitizeExportFeedback(
    val fileName: String,
    val locationLabel: String,
    val formatLabel: String,
    val shareUriString: String?,
)

data class DigitizeDebugMask(
    val bitmap: Bitmap,
    val baseLeft: Float,
    val baseTop: Float,
    val baseRight: Float,
    val baseBottom: Float,
    val wallPixelCount: Int = 0,
    val bluePixelCount: Int = 0,
    val paperChromaMedian: Int = 0,
    val inkChromaP50: Int = 0,
    val inkChromaP95: Int = 0,
    val inkChromaMax: Int = 0,
)

data class MapDigitizeUiState(
    val sessionId: String = UUID.randomUUID().toString(),
    val historyEntries: List<DigitizeHistoryEntry> = emptyList(),
    val historySearchQuery: String = "",
    val showHistorySheet: Boolean = false,
    val showGuideSheet: Boolean = false,
    val fileName: String = "",
    val cachedSourcePath: String = "",
    val sourceMimeType: String = "",
    val isPdfFile: Boolean = false,
    val pdfPageCount: Int = 1,
    val pdfPageIndex: Int = 0,
    val pdfPageWidthPt: Float = 0f,
    val pdfPageHeightPt: Float = 0f,
    val sourceBitmap: Bitmap? = null,
    val hdTile: DigitizeHdTile? = null,
    val debugMask: DigitizeDebugMask? = null,
    val showDebugMask: Boolean = false,
    val annotations: List<DigitizeAnnotation> = emptyList(),
    val pendingAnnotationStart: PointFData? = null,
    val pendingTextPoint: PointFData? = null,
    val showPrintStudio: Boolean = false,
    val printSettings: DigitizePrintSettings = DigitizePrintSettings(),
    val isLoadingFile: Boolean = false,
    val isScanning: Boolean = false,
    val scanStageLabelBn: String = "লাইন খোঁজা হচ্ছে...",
    val scanProgress: Float = 0f,
    val scanCompletedTiles: Int = 0,
    val scanTotalTiles: Int = 0,
    val scanFoundPlots: Int = 0,
    val scanTileRectNorm: RectF? = null,
    val showRoiSelector: Boolean = false,
    val suggestedRoiNorm: RectF? = null,
    val activeRoiNorm: RectF? = null,
    val plots: List<DigitizePlot> = emptyList(),
    val selectedPlotId: String? = null,
    val selectedVertexIdx: Int = -1,
    val snapEnabled: Boolean = false,
    val multiSelectedIds: Set<String> = emptySet(),
    val activeEditMode: Boolean = false,
    val activeEditTool: DigitizeEditTool = DigitizeEditTool.SELECT,
    val scalePreset: DigitizeScalePreset = DigitizeScalePreset.INCH_16,
    val rfDenominator: Int = 3960,
    val scanDpi: Int = 0,
    val pxPerFoot: Float = 1.2f,
    val scaleSource: DigitizeScaleSource = DigitizeScaleSource.DEFAULT_FALLBACK,
    val scaleBannerDismissed: Boolean = false,
    val scaleLinePoints: List<PointFData> = emptyList(),
    val pendingScaleLinePx: Float? = null,
    val display: DigitizeDisplaySettings = DigitizeDisplaySettings(),
    val showCompareSlider: Boolean = false,
    val compareSplitFraction: Float = 0.5f,
    val hasUnsavedChanges: Boolean = false,
    val showScaleSheet: Boolean = false,
    val showDisplaySheet: Boolean = false,
    val showPlotDetailSheet: Boolean = false,
    val showReviewDialog: Boolean = false,
    val showExportSheet: Boolean = false,
    val showAutoNumberDialog: Boolean = false,
    val pendingDeletePlotId: String? = null,
    val showDeleteMultiConfirm: Boolean = false,
    val isExporting: Boolean = false,
    val exportPaper: DigitizePagePaper = DigitizePagePaper.A4_LANDSCAPE,
    val exportScope: DigitizeExportScope = DigitizeExportScope.ALL_PLOTS,
    val exportIncludeArea: Boolean = true,
    val lastExport: DigitizeExportFeedback? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val fitCameraVersion: Int = 0,
    val focusPlotVersion: Int = 0,
    val activeThumbnailBitmap: Bitmap? = null,
) {
    val feetPerPx: Double
        get() = 1.0 / pxPerFoot.coerceAtLeast(0.01f).toDouble()

    val totalSqFeet: Double
        get() = plots.sumOf { it.areaSqFeet(feetPerPx) }

    val totalDecimal: Double
        get() = totalSqFeet / 435.6

    val selectedPlot: DigitizePlot?
        get() = plots.firstOrNull { it.id == selectedPlotId }

    val reviewQueuePlots: List<DigitizePlot>
        get() = plots.filter { it.needsReview }

    val scaleDisplayLabelBn: String
        get() = when {
            scalePreset != DigitizeScalePreset.CUSTOM ->
                "১ : ${toBengaliDigits(rfDenominator)} (${scalePreset.labelBn})"
            else -> "১ : ${toBengaliDigits(rfDenominator)}"
        }
}

object MapDigitizeFormatter {
    fun formatDecimal(value: Double): String =
        toBengaliDigits(String.format(Locale.US, "%.2f", value))

    fun formatAcre(value: Double): String =
        toBengaliDigits(String.format(Locale.US, "%.4f", value))

    fun formatKatha(value: Double): String =
        toBengaliDigits(String.format(Locale.US, "%.2f", value))

    fun formatBigha(value: Double): String =
        toBengaliDigits(String.format(Locale.US, "%.3f", value))

    fun formatSqFt(value: Double): String =
        toBengaliDigits(String.format(Locale.US, "%,.0f", value))

    fun formatFeet(value: Double): String =
        toBengaliDigits(String.format(Locale.US, "%.1f", value))

    fun formatInt(value: Int): String = toBengaliDigits(value)
}
