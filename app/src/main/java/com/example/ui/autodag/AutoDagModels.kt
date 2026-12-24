package com.example.ui.autodag

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.example.data.HybridPdfExportResult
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

enum class AutoDagScreenMode {
    HOME,
    WORKSPACE,
}

enum class AutoDagToolMode(val labelBn: String) {
    AUTO_FILL("অটো ফিল"),
    MANUAL_DRAW("দাগ পরিমাপ"),
    TAPE("ফিতা মাপ"),
    SCALE_LINE("স্কেল দাগ"),
    PAN("প্যান/মুভ"),
}

enum class AutoDagFilterPreset(
    val id: String,
    val labelBn: String,
    val subtitleBn: String,
    val brightness: Float,
    val contrast: Float,
) {
    NORMAL("normal", "স্বাভাবিক", "আসল স্ক্যান নকশা", 0f, 1.0f),
    DOC_SCAN("doc_scan", "ডকুমেন্ট স্ক্যান", "দাগ পরিষ্কার ও সাদা ব্যাকগ্রাউন্ড", 18f, 1.55f),
    HIGH_CONTRAST("high_contrast", "হাই-কন্ট্রাস্ট", "হালকা আইল গাঢ় করে দেখায়", 5f, 2.0f),
    BLACK_WHITE("bw", "সাদা-কালো", "শুধু কালো দাগ ও সাদা পাতা", 10f, 2.2f),
    BRIGHTEN("brighten", "উজ্জ্বলতা বৃদ্ধি", "অন্ধকার স্ক্যান উজ্জ্বল করে", 38f, 1.15f),
    NIGHT("night", "ডার্ক / নাইট মোড", "চোখের আরামের জন্য ইনভার্ট মোড", 0f, 1.35f);

    companion object {
        fun fromId(id: String?): AutoDagFilterPreset =
            entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

enum class AutoDagLengthUnit(val labelBn: String) {
    FEET_INCH("ফুট' ইঞ্চি\""),
    LINK_KORI("লিংক / কড়ি"),
    METER("মিটার"),
}

enum class AutoDagAreaUnit(val labelBn: String, val sqFtDivisor: Double, val decimals: Int) {
    DECIMAL("শতক", 435.6, 2),
    KATHA("কাঠা", 720.0, 2),
    BIGHA("বিঘা", 14400.0, 3),
    ACRE("একর", 43560.0, 3),
    SQ_FEET("বর্গফুট", 1.0, 1),
    SQ_METER("বর্গমিটার", 10.7639104, 1),
}

enum class AutoDagCalibrationUnit(val labelBn: String, val feetFactor: Float) {
    LINK("লিংক", 0.66f),
    FEET("ফুট", 1.0f),
    METER("মিটার", 3.28084f),
}

enum class AutoDagScalePreset(
    val inchesPerMile: Int,
    val rfDenominator: Int,
    val labelBn: String,
    val defaultPxPerChain: Float,
) {
    SCALE_16(16, 3960, "১৬\" = ১ মাইল (৩৯৬০)", 80f),
    SCALE_32(32, 1980, "৩২\" = ১ মাইল (১৯৮০)", 160f),
    SCALE_64(64, 990, "৬৪\" = ১ মাইল (৯৯০)", 320f),
    SCALE_80(80, 792, "৮০\" = ১ মাইল (৭৯২)", 400f);

    companion object {
        fun fromInches(inches: Int): AutoDagScalePreset =
            entries.firstOrNull { it.inchesPerMile == inches } ?: SCALE_16

        /**
         * Computes true pixels-per-chain (66 ft / 100 links) from PDF paper width in points.
         * Falls back to preset default for non-PDF raster images.
         */
        fun computePxPerChain(
            preset: AutoDagScalePreset,
            pdfPageWidthPt: Float,
            renderedWidthPx: Int,
        ): Float {
            if (pdfPageWidthPt <= 1f || renderedWidthPx <= 1) return preset.defaultPxPerChain
            val paperInchesW = pdfPageWidthPt / 72.0
            val sheetFeetW = paperInchesW * (5280.0 / preset.inchesPerMile.toDouble())
            if (sheetFeetW <= 0.1) return preset.defaultPxPerChain
            val pxPerFoot = renderedWidthPx.toDouble() / sheetFeetW
            return (pxPerFoot * 66.0).toFloat().coerceIn(8f, 2500f)
        }
    }
}

val AUTO_DAG_PLOT_COLORS: List<Int> = listOf(
    Color.parseColor("#00A66C"), // Emerald
    Color.parseColor("#0077E6"), // Blue
    Color.parseColor("#F59E0B"), // Amber
    Color.parseColor("#EC4899"), // Pink
    Color.parseColor("#8B5CF6"), // Purple
    Color.parseColor("#06B6D4"), // Cyan
    Color.parseColor("#EF4444"), // Red
    Color.parseColor("#0D9488"), // Teal
    Color.parseColor("#65A30D"), // Lime
    Color.parseColor("#EA580C"), // Orange
)

data class AutoDagDisplaySettings(
    val textSizePercent: Float = 100f,
    val lineWidthPercent: Float = 100f,
    val fillAlphaPercent: Float = 22f,
    val showEdgeLengths: Boolean = true,
    val showPlotLabels: Boolean = true,
    val showCornerDots: Boolean = true,
    val showMagnifier: Boolean = true,
    val enableMagneticSnap: Boolean = false,
    val sealSmallGaps: Boolean = true,
    val lengthUnit: AutoDagLengthUnit = AutoDagLengthUnit.FEET_INCH,
    val areaUnit: AutoDagAreaUnit = AutoDagAreaUnit.DECIMAL,
)

data class AutoDagPrintSettings(
    val template: AutoDagCadTemplate = AutoDagCadTemplate.ROYAL_BLUE,
    val pageSize: AutoDagPageSize = AutoDagPageSize.A4_PORTRAIT,
    val institutionName: String = "ডিজিটাল সার্ভে ও ল্যান্ড কনসালটেন্সি",
    val reportTitle: String = "",
    val jlNo: String = "",
    val khatianNo: String = "",
    val upazilaDistrict: String = "",
    val surveyorName: String = "",
    val showNorthArrow: Boolean = true,
    val showScaleBar: Boolean = true,
    val showScaleGrid: Boolean = false,
    val showLegendTable: Boolean = true,
    val showMiniTable: Boolean = true,
    val showDiagonals: Boolean = true,
    val showHaloOutline: Boolean = true,
    val showEdgeLengths: Boolean = true,
    val showPlotLabels: Boolean = true,
    val showCornerDots: Boolean = true,
    val showCadRulerBorder: Boolean = true,
    val showSignatures: Boolean = true,
    val textSizePercent: Float = 100f,
    val lineWidthPercent: Float = 100f,
    val fillAlphaPercent: Float = 24f,
    val cropToPlots: Boolean = false,
    val cropCenterXNorm: Float = 0.5f,
    val cropCenterYNorm: Float = 0.5f,
    val cropZoom: Float = 1.0f,
    val reportNote: String = "",
    val mapRotationDeg: Int = 0, // 0, 90, 180, 270
    val activeTab: Int = 0, // 0 = Customize, 1 = Final PDF Preview
)

data class AutoDagPlot(
    val id: String = UUID.randomUUID().toString(),
    val number: Int,
    val label: String,
    val colorArgb: Int,
    val points: List<PointFData>,
    val showDiagonals: Boolean = false,
    val triangulationStyle: TriangulationStyle = TriangulationStyle.SHORTEST,
    val fanCornerIndex: Int = 0,
    val manualDiagonals: List<Pair<Int, Int>> = emptyList(),
) {
    fun areaSqPx(): Double {
        if (points.size < 3) return 0.0
        var sum = 0.0
        for (i in points.indices) {
            val j = (i + 1) % points.size
            sum += points[i].x.toDouble() * points[j].y.toDouble() -
                points[j].x.toDouble() * points[i].y.toDouble()
        }
        return abs(sum) * 0.5
    }

    fun areaSqFeet(feetPerPx: Double): Double = areaSqPx() * feetPerPx * feetPerPx

    fun areaDecimal(feetPerPx: Double): Double = areaSqFeet(feetPerPx) / 435.6

    fun edgeLengthsFeet(feetPerPx: Double): List<Double> {
        if (points.size < 2) return emptyList()
        val count = if (points.size >= 3) points.size else points.size - 1
        return List(count) { i ->
            val a = points[i]
            val b = points[(i + 1) % points.size]
            hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * feetPerPx
        }
    }

    fun perimeterFeet(feetPerPx: Double): Double = edgeLengthsFeet(feetPerPx).sum()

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
            PointFData(
                points.map { it.x }.average().toFloat(),
                points.map { it.y }.average().toFloat(),
            )
        }
    }

    fun triangulationIndices(): List<Pair<Int, Int>> =
        AutoDagTriangulationHelper.computeDiagonals(this)

    /**
     * Converts pixel-space plot to a local-tangent MeasuredPlot in feet -> meters -> GeoPoint
     * so it drops straight into the existing Plot Planning Studio without precision loss.
     */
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
            id = "autodag_$id",
            label = label.ifBlank { "দাগ ${toBengaliDigits(number.toString())}" },
            colorArgb = colorArgb,
            points = geoPoints,
        )
    }
}

data class AutoDagHistoryEntry(
    val id: String,
    val title: String,
    val mouzaName: String,
    val ownerName: String,
    val sourceFilePath: String,
    val sourceDisplayName: String,
    val sourceMimeType: String,
    val pdfPageIndex: Int = 0,
    val pdfPageWidthPt: Float = 0f,
    val pdfPageHeightPt: Float = 0f,
    val timestampMillis: Long,
    val scaleInchesPerMile: Int,
    val pxPerChain: Float,
    val borderThreshold: Int,
    val filterPresetId: String,
    val brightness: Float,
    val contrast: Float,
    val plotCount: Int,
    val totalDecimal: Double,
    val plots: List<AutoDagPlot>,
)

data class AutoDagUiState(
    val screenMode: AutoDagScreenMode = AutoDagScreenMode.WORKSPACE,
    val sessionId: String = UUID.randomUUID().toString(),
    val sessionTitle: String = "নকশা সেশন",
    val mouzaName: String = "",
    val ownerName: String = "",
    val fileName: String = "",
    val cachedSourcePath: String = "",
    val sourceMimeType: String = "",
    val sourceBitmap: Bitmap? = null,
    val filteredBitmap: Bitmap? = null,
    val hdTile: AutoDagHdTile? = null,
    val isRenderingHdTile: Boolean = false,
    val isPdfFile: Boolean = false,
    val pdfPageCount: Int = 1,
    val pdfPageIndex: Int = 0,
    val pdfPageWidthPt: Float = 0f,
    val pdfPageHeightPt: Float = 0f,
    val isScaleAutoFromPdf: Boolean = false,
    val activeTool: AutoDagToolMode = AutoDagToolMode.AUTO_FILL,
    val scalePreset: AutoDagScalePreset = AutoDagScalePreset.SCALE_16,
    val pxPerChain: Float = AutoDagScalePreset.SCALE_16.defaultPxPerChain,
    val calibrationDistance: Float = 100f,
    val calibrationUnit: AutoDagCalibrationUnit = AutoDagCalibrationUnit.LINK,
    val borderThreshold: Int = 125,
    val selectedColorArgb: Int = AUTO_DAG_PLOT_COLORS.first(),
    val filterPreset: AutoDagFilterPreset = AutoDagFilterPreset.NORMAL,
    val brightness: Float = 0f,
    val contrast: Float = 1.0f,
    val displaySettings: AutoDagDisplaySettings = AutoDagDisplaySettings(),
    val plots: List<AutoDagPlot> = emptyList(),
    val selectedPlotId: String? = null,
    val activeVertexIndex: Int = -1,
    val isAddVertexMode: Boolean = false,
    val isDeleteVertexMode: Boolean = false,
    val isSplitMode: Boolean = false,
    val splitFirstPoint: PointFData? = null,
    val manualDrawPoints: List<PointFData> = emptyList(),
    val nextPlotNumber: Int = 101,
    val tapePoints: List<PointFData> = emptyList(),
    val scaleLinePoints: List<PointFData> = emptyList(),
    val pendingScaleLinePx: Float? = null,
    val pendingPageSwitchIndex: Int? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val showOverflowMenu: Boolean = false,
    val showDisplaySheet: Boolean = false,
    val showFilterSheet: Boolean = false,
    val showScaleSheet: Boolean = false,
    val showBorderSheet: Boolean = false,
    val showPlotsSheet: Boolean = false,
    val showReportSheet: Boolean = false,
    val showPrintStudio: Boolean = false,
    val showPrintSettingsSheet: Boolean = false,
    val showTriangulationSheet: Boolean = false,
    val isManualDiagonalMode: Boolean = false,
    val manualDiagonalStartVertex: Int = -1,
    val printSettings: AutoDagPrintSettings = AutoDagPrintSettings(),
    val printPreviewPdfPath: String? = null,
    val printPreviewPageCount: Int = 0,
    val isGeneratingPrintPreview: Boolean = false,
    val showSaveDialog: Boolean = false,
    val showResetConfirm: Boolean = false,
    val showGuideSheet: Boolean = false,
    val showHistorySheet: Boolean = false,
    val historyEntries: List<AutoDagHistoryEntry> = emptyList(),
    val historySearchQuery: String = "",
    val isLoading: Boolean = false,
    val isProcessingFill: Boolean = false,
    val isApplyingFilter: Boolean = false,
    val isExportingPdf: Boolean = false,
    val isTileScanning: Boolean = false,
    val scanProgress: Float = 0f,
    val scanCompletedTiles: Int = 0,
    val scanTotalTiles: Int = 0,
    val scanTileRectNorm: RectF? = null,
    val scanStageLabelBn: String = "আলো ও কালি বিশ্লেষণ...",
    val showCompareSlider: Boolean = false,
    val compareSplitFraction: Float = 0.5f,
    val lastPdfExport: HybridPdfExportResult? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val fitCameraVersion: Int = 0,
    val focusPlotVersion: Int = 0,
) {
    val feetPerPx: Double
        get() = 66.0 / pxPerChain.coerceAtLeast(1f).toDouble()

    val pxPerLink: Float
        get() = pxPerChain / 100f

    val baselinePxPerChain: Float
        get() {
            val w = filteredBitmap?.width ?: sourceBitmap?.width ?: 0
            return AutoDagScalePreset.computePxPerChain(scalePreset, pdfPageWidthPt, w)
        }

    /** Effective RF denominator (e.g. 3960 -> 3990 when nudged live on a 16" map). */
    val effectiveRfDenominator: Int
        get() = (scalePreset.rfDenominator * (baselinePxPerChain / pxPerChain.coerceAtLeast(1f)))
            .roundToInt()
            .coerceIn(100, 50000)

    val selectedPlot: AutoDagPlot?
        get() = plots.firstOrNull { it.id == selectedPlotId }

    val totalSqFeet: Double
        get() = plots.sumOf { it.areaSqFeet(feetPerPx) }

    val totalDecimal: Double
        get() = totalSqFeet / 435.6

    val totalKatha: Double
        get() = totalSqFeet / 720.0

    val tapeTotalFeet: Double
        get() {
            if (tapePoints.size < 2) return 0.0
            var sum = 0.0
            for (i in 0 until tapePoints.lastIndex) {
                sum += hypot(
                    (tapePoints[i + 1].x - tapePoints[i].x).toDouble(),
                    (tapePoints[i + 1].y - tapePoints[i].y).toDouble(),
                )
            }
            return sum * feetPerPx
        }
}

object AutoDagFormatter {
    fun formatFeetInch(feet: Double): String {
        val totalInches = (feet.coerceAtLeast(0.0) * 12.0).roundToInt()
        val ft = totalInches / 12
        val inch = totalInches % 12
        return "${toBengaliDigits(ft.toString())}' ${toBengaliDigits(inch.toString())}\""
    }

    fun formatLength(feet: Double, unit: AutoDagLengthUnit): String = when (unit) {
        AutoDagLengthUnit.FEET_INCH -> formatFeetInch(feet)
        AutoDagLengthUnit.LINK_KORI -> "${toBengaliDigits(String.format(Locale.US, "%.1f", feet / 0.66))} লি."
        AutoDagLengthUnit.METER -> "${toBengaliDigits(String.format(Locale.US, "%.2f", feet * 0.3048))} মি."
    }

    fun formatArea(sqFeet: Double, unit: AutoDagAreaUnit): String {
        val v = sqFeet / unit.sqFtDivisor
        return "${toBengaliDigits(String.format(Locale.US, "%.${unit.decimals}f", v))} ${unit.labelBn}"
    }

    fun formatDecimal(value: Double): String = toBengaliDigits(String.format(Locale.US, "%.2f", value))

    fun formatKatha(value: Double): String = toBengaliDigits(String.format(Locale.US, "%.2f", value))

    fun formatSqFt(value: Double): String = toBengaliDigits(String.format(Locale.US, "%.1f", value))

    fun formatNumber(value: Int): String = toBengaliDigits(value.toString())

    fun formatPx(value: Float, decimals: Int = 1): String =
        toBengaliDigits(String.format(Locale.US, "%.${decimals}f", value))
}
