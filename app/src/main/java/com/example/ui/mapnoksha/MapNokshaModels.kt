package com.example.ui.mapnoksha

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import com.example.model.CameraState
import com.example.model.DEFAULT_MOUZA_SCALE_INCHES
import com.example.model.PointFData
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueBorder
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MapRedBorder
import com.example.ui.theme.MapRedSoftBg
import com.example.ui.theme.MutedText
import com.example.ui.theme.SoftCanvasTint
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SurveyNavy
import org.osmdroid.util.GeoPoint
import java.util.UUID

enum class MapNokshaMode(val pointCount: Int, val labelBn: String) {
    TWO_POINT(2, "২ পয়েন্ট"),
    FOUR_POINT(4, "৪ পয়েন্ট"),
}

enum class MapNokshaStep {
    SHEET,
    MAP,
}

enum class NokshaMapLayerType(
    val labelBn: String,
    val subtitleBn: String,
) {
    HYBRID("স্যাটেলাইট + লেবেল", "স্যাটেলাইট ভিউ ও রাস্তা/স্থাপনার নাম"),
    SATELLITE("শুধু স্যাটেলাইট", "স্যাটেলাইট ভিউ (লেবেল ছাড়া)"),
    OPEN_STREET_MAP("ওপেন স্ট্রিট ম্যাপ", "ওপেন-সোর্স রাস্তার বিস্তারিত ম্যাপ"),
    TERRAIN("টেরেইন / টোপো", "পাহাড়, নদী ও উচ্চতার মানচিত্র"),
}

enum class NokshaInkStyle(
    val id: String,
    val labelBn: String,
    val subtitleBn: String,
    val argb: Int,
    val composeColor: Color,
    val chipTextColor: Color,
    val softBg: Color,
    val borderColor: Color,
    val isTransparentInk: Boolean = true,
) {
    RED(
        id = "red",
        labelBn = "লাল",
        subtitleBn = "গাঢ় দাগ লাল, হালকা অংশ পরিষ্কার",
        argb = 0xFFF50036.toInt(),
        composeColor = MapRed,
        chipTextColor = MapRed,
        softBg = MapRedSoftBg,
        borderColor = MapRedBorder,
    ),
    BLUE(
        id = "blue",
        labelBn = "নীল",
        subtitleBn = "গাঢ় দাগ নীল, হালকা অংশ পরিষ্কার",
        argb = 0xFF0077E6.toInt(),
        composeColor = MapBlue,
        chipTextColor = MapBlue,
        softBg = MapBlueSoftBg,
        borderColor = MapBlueBorder,
    ),
    YELLOW(
        id = "yellow",
        labelBn = "হলুদ",
        subtitleBn = "গাঢ় দাগ হলুদ (স্যাটেলাইটে স্পষ্ট)",
        argb = 0xFFFFB300.toInt(),
        composeColor = Color(0xFFFFB300),
        chipTextColor = Color(0xFF9A6700),
        softBg = Color(0xFFFFF8E1),
        borderColor = Color(0xFFFFD54F),
    ),
    BLACK(
        id = "black",
        labelBn = "কালো",
        subtitleBn = "গাঢ় কালো দাগ, ব্যাকগ্রাউন্ড পরিষ্কার",
        argb = 0xFF132033.toInt(),
        composeColor = Color(0xFF132033),
        chipTextColor = SurveyNavy,
        softBg = Color(0xFFEEF2F6),
        borderColor = Color(0xFFB8C4D4),
    ),
    ORIGINAL(
        id = "original",
        labelBn = "মূল",
        subtitleBn = "আসল স্ক্যান নকশা অপরিবর্তিত",
        argb = 0xFF334155.toInt(),
        composeColor = MutedText,
        chipTextColor = SurveyNavy,
        softBg = SoftCanvasTint,
        borderColor = SubtleBorder,
        isTransparentInk = false,
    );

    companion object {
        fun fromId(id: String?): NokshaInkStyle = when (id) {
            "blue" -> BLUE
            "yellow" -> YELLOW
            "black" -> BLACK
            "original" -> ORIGINAL
            else -> RED
        }
    }
}

data class GeoReferencedSheet(
    val id: String,
    val fileName: String,
    val uriString: String?,
    val isSample: Boolean,
    val inkStyle: NokshaInkStyle,
    val sourceBitmap: Bitmap,
    val displayBitmap: Bitmap,
    val refPaperLum: Float,
    val mode: MapNokshaMode,
    val sheetPoints: List<PointFData>,
    val mapPoints: List<GeoPoint>,
    val isVisible: Boolean = true,
    val labelTag: String = "",
    val opacity: Float = 0.72f,
    val isLocked: Boolean = false,
    val scaleInchesPerMile: Float = DEFAULT_MOUZA_SCALE_INCHES,
    val adjustment: OverlayAdjustment = OverlayAdjustment(),
    val cachedPdfPath: String? = null,
    val pdfPageWidthPt: Float = 0f,
    val pdfPageHeightPt: Float = 0f,
) {
    val effectiveMapPoints: List<GeoPoint>
        get() = if (sheetPoints.size >= mode.pointCount && mapPoints.size >= mode.pointCount) {
            adjustment.applyTo(mapPoints)
        } else {
            mapPoints
        }
}

enum class GpsStatus {
    IDLE,
    SEARCHING,
    LOCKED,
    DISABLED,
}

data class PdfHdTile(
    val bitmap: Bitmap,
    val baseLeft: Float,
    val baseTop: Float,
    val baseRight: Float,
    val baseBottom: Float,
    val effectiveDpi: Int,
    val inkStyle: NokshaInkStyle,
    val loadedAtUptimeMs: Long = android.os.SystemClock.uptimeMillis(),
)

data class OverlayAdjustment(
    val offsetEastMeters: Double = 0.0,
    val offsetNorthMeters: Double = 0.0,
    val rotationDeg: Float = 0f,
    val scaleFactor: Float = 1f,
    val nudgeStepMeters: Float = 2f,
) {
    val isIdentity: Boolean
        get() = kotlin.math.abs(offsetEastMeters) < 0.01 &&
            kotlin.math.abs(offsetNorthMeters) < 0.01 &&
            kotlin.math.abs(rotationDeg) < 0.05f &&
            kotlin.math.abs(scaleFactor - 1f) < 0.001f

    fun applyTo(basePoints: List<GeoPoint>): List<GeoPoint> {
        if (basePoints.isEmpty() || isIdentity) return basePoints
        val cLat = basePoints.map { it.latitude }.average()
        val cLng = basePoints.map { it.longitude }.average()
        val cosLat = kotlin.math.cos(Math.toRadians(cLat)).coerceAtLeast(0.01)
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cosR = kotlin.math.cos(rad)
        val sinR = kotlin.math.sin(rad)
        val s = scaleFactor.toDouble().coerceIn(0.70, 1.35)

        return basePoints.map { p ->
            val eastM = (p.longitude - cLng) * METERS_PER_DEG_LAT * cosLat
            val northM = (p.latitude - cLat) * METERS_PER_DEG_LAT

            val scaledE = eastM * s
            val scaledN = northM * s

            // Clockwise rotation in East-North plane matches visual clockwise rotation on North-up map
            val rotE = scaledE * cosR + scaledN * sinR
            val rotN = -scaledE * sinR + scaledN * cosR

            val finalE = rotE + offsetEastMeters
            val finalN = rotN + offsetNorthMeters

            GeoPoint(
                cLat + (finalN / METERS_PER_DEG_LAT),
                cLng + (finalE / (METERS_PER_DEG_LAT * cosLat)),
            )
        }
    }

    companion object {
        private const val METERS_PER_DEG_LAT = 111_319.49079327358
        val NUDGE_STEPS = listOf(0.5f, 2f, 5f, 15f)
    }
}

data class MapNokshaUiState(
    val workspaceMode: MapWorkspaceMode = MapWorkspaceMode.OVERLAY,
    val measureTool: MeasureTool = MeasureTool.PLOT_AREA,
    val distanceUnit: DistanceUnit = DistanceUnit.FEET_INCH,
    val areaUnit: AreaUnit = AreaUnit.DECIMAL,
    val showTriangulation: Boolean = false,
    val showPlotDetailSheet: Boolean = false,
    val mode: MapNokshaMode = MapNokshaMode.TWO_POINT,
    val step: MapNokshaStep = MapNokshaStep.MAP,
    val mapLayerType: NokshaMapLayerType = NokshaMapLayerType.HYBRID,
    val hasLocationPermission: Boolean = false,
    val gpsStatus: GpsStatus = GpsStatus.IDLE,
    val userLocation: GeoPoint? = null,
    val userLocationAccuracyMeters: Float = 0f,
    val userLocationBearing: Float? = null,
    val userLocationProviderLabel: String = "GPS",
    val isLiveLocationActive: Boolean = false,
    val sessionId: String = UUID.randomUUID().toString(),
    val sheetFileName: String = "",
    val sheetUriString: String? = null,
    val isSampleSheet: Boolean = false,
    val sourceBitmap: Bitmap? = null,
    val displayBitmap: Bitmap? = null,
    // PDF source metadata kept for Pantograph-style anti-hang HD sub-region rendering
    val cachedPdfPath: String? = null,
    val pdfPageWidthPt: Float = 0f,
    val pdfPageHeightPt: Float = 0f,
    val referencePaperLum: Float = 235f,
    val sheetHdTile: PdfHdTile? = null,
    val mapHdTile: PdfHdTile? = null,
    val sheetInkStyle: NokshaInkStyle = NokshaInkStyle.RED,
    val cleanOuterBorder: Boolean = true,
    val sheetCamera: CameraState = CameraState(),
    val sheetHasInitialCamera: Boolean = false,
    val sheetPoints: List<PointFData> = emptyList(),
    val mapPoints: List<GeoPoint> = emptyList(),
    val overlayAdjustment: OverlayAdjustment = OverlayAdjustment(),
    val showAdjustPanel: Boolean = false,
    val activeLayerTag: String = "",
    val isActiveLayerLocked: Boolean = false,
    val activeSheetScale: Float = DEFAULT_MOUZA_SCALE_INCHES,
    val pendingSheetScale: Float = DEFAULT_MOUZA_SCALE_INCHES,
    val showScaleDialog: Boolean = false,
    val canUndoAdjust: Boolean = false,
    // Additional geo-referenced Mouza sheets kept visible in order underneath the active sheet
    val extraSheets: List<GeoReferencedSheet> = emptyList(),
    val isAddingExtraSheet: Boolean = false,
    val showExtraSheetsSheet: Boolean = false,
    // Measurement plots & tape polyline
    val plots: List<MeasuredPlot> = listOf(
        MeasuredPlot(id = "plot_1", label = "দাগ ১", colorArgb = DEFAULT_PLOT_COLORS.first())
    ),
    val activePlotIndex: Int = 0,
    val renamePlotIndex: Int? = null,
    val tapePoints: List<GeoPoint> = emptyList(),
    val canUndoMeasure: Boolean = false,
    val canRedoMeasure: Boolean = false,
    // 0f = full sheet (নকশা ১০০%), 1f = full map (নকশা ০%)
    val mapBlendRatio: Float = 0.25f,
    val showCrosshair: Boolean = true,
    val isOverlayVisible: Boolean = true,
    val isFullScreenControls: Boolean = false,
    val isSearchBarExpanded: Boolean = false,
    val showOpacityPopup: Boolean = false,
    val showInkStyleMenu: Boolean = false,
    val showOverflowMenu: Boolean = false,
    val showLayerSheet: Boolean = false,
    val showSourceDialog: Boolean = false,
    val showHelpSheet: Boolean = false,
    val showHistorySheet: Boolean = false,
    val showExportSheet: Boolean = false,
    val isExportingKmz: Boolean = false,
    val historyEntries: List<MapNokshaHistoryEntry> = emptyList(),
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val mapCameraTarget: GeoPoint = DEFAULT_BANGLADESH_CENTER,
    val mapCameraZoom: Double = 15.0,
    val crosshairGeoPoint: GeoPoint = DEFAULT_BANGLADESH_CENTER,
    val currentZoomLevel: Double = 15.0,
    val currentMetersPerPx: Float = 0f,
    val mapMoveVersion: Int = 0,
    val mapResetOrientationVersion: Int = 0,
    val fitToOverlayVersion: Int = 0,
) {
    val hasSheet: Boolean get() = displayBitmap != null
    val requiredPoints: Int get() = mode.pointCount
    val isGeoReferenced: Boolean
        get() = hasSheet &&
            sheetPoints.size >= mode.pointCount &&
            mapPoints.size >= mode.pointCount
    val effectiveMapPoints: List<GeoPoint>
        get() = if (isGeoReferenced) overlayAdjustment.applyTo(mapPoints) else mapPoints
    val sheetAlpha: Float get() = (1f - mapBlendRatio).coerceIn(0f, 1f)
    val sheetOpacity: Float get() = sheetAlpha
    val activePlot: MeasuredPlot
        get() = plots.getOrElse(activePlotIndex) { plots.first() }
    val activePlotAreaSqM: Double
        get() = GeoAreaCalculator.polygonAreaSqMeters(activePlot.points)
    val tapeLengthMeters: Double
        get() = GeoAreaCalculator.polylineLengthMeters(tapePoints)
    val totalLayerCount: Int
        get() = extraSheets.size + if (hasSheet) 1 else 0

    val allMapPointsForBounds: List<GeoPoint>
        get() = buildList {
            addAll(effectiveMapPoints)
            extraSheets.forEach { if (it.isVisible) addAll(it.effectiveMapPoints) }
        }

    companion object {
        val DEFAULT_BANGLADESH_CENTER = GeoPoint(22.3569, 91.7832)
        const val SAMPLE_ASSET_NAME = "21-Hasimpur-7_result_result.pdf"
        const val MAX_EXTRA_LAYERS = 4
        val LAYER_QUICK_TAGS = listOf("CS", "SA", "RS", "BS", "মৌজা")
    }
}
