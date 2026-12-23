package com.example.model

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueBorder
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapOrange
import com.example.ui.theme.MapOrangeBorder
import com.example.ui.theme.MapOrangeSoftBg
import com.example.ui.theme.MapPurple
import com.example.ui.theme.MapPurpleBorder
import com.example.ui.theme.MapPurpleSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MapRedBorder
import com.example.ui.theme.MapRedSoftBg

enum class TransformMode(val pointCount: Int, val labelBn: String, val maxPoints: Int = pointCount) {
    TWO_POINT(2, "২ পয়েন্ট", 2),
    FOUR_POINT(4, "৪ পয়েন্ট", 4),
    MULTI_POINT(5, "৫+ পয়েন্ট", 12),
}

enum class AppStep {
    MAP_1,
    MAP_2,
    PANTOGRAPH,
}

enum class AlignRelationHint(val labelBn: String) {
    OVERLAP("ওভারল্যাপ"),
    ADJACENT("পাশের সিট"),
}

enum class MapPlacementOption(val labelBn: String) {
    TOP("উপরে"),
    BOTTOM("নিচে"),
    RIGHT("ডানে"),
    LEFT("বামে"),
    OVERLAP("ওভারল্যাপ"),
}

enum class MapColorOption(
    val id: String,
    val labelBn: String,
    val argb: Int,
    val composeColor: Color,
    val softBg: Color,
    val borderColor: Color,
) {
    RED(
        id = "red",
        labelBn = "লাল",
        argb = 0xFFF50036.toInt(),
        composeColor = MapRed,
        softBg = MapRedSoftBg,
        borderColor = MapRedBorder,
    ),
    BLUE(
        id = "blue",
        labelBn = "নীল",
        argb = 0xFF0077E6.toInt(),
        composeColor = MapBlue,
        softBg = MapBlueSoftBg,
        borderColor = MapBlueBorder,
    ),
    GREEN(
        id = "green",
        labelBn = "সবুজ",
        argb = 0xFF008F63.toInt(),
        composeColor = MapGreen,
        softBg = MapGreenSoftBg,
        borderColor = MapGreenBorder,
    ),
    PURPLE(
        id = "purple",
        labelBn = "বেগুনি",
        argb = 0xFF7B1FA2.toInt(),
        composeColor = MapPurple,
        softBg = MapPurpleSoftBg,
        borderColor = MapPurpleBorder,
    ),
    ORANGE(
        id = "orange",
        labelBn = "কমলা",
        argb = 0xFFE65100.toInt(),
        composeColor = MapOrange,
        softBg = MapOrangeSoftBg,
        borderColor = MapOrangeBorder,
    );

    companion object {
        fun fromId(id: String): MapColorOption = entries.firstOrNull { it.id == id } ?: RED
    }
}

data class PointFData(val x: Float, val y: Float)

data class CameraState(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

enum class FineTunePrecision(
    val labelBn: String,
    val shiftPx: Float,
    val rotDeg: Float,
    val scaleStep: Float,
) {
    ULTRA("অতি সূক্ষ্ম", 0.5f, 0.05f, 0.001f),
    FINE("সূক্ষ্ম", 2f, 0.2f, 0.003f),
    COARSE("সাধারণ", 10f, 1.0f, 0.01f),
}

data class CropRegionData(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

data class FineTuneAdjust(
    val shiftX: Float = 0f,
    val shiftY: Float = 0f,
    val scaleXMul: Float = 1f,
    val scaleYMul: Float = 1f,
    val rotationDeg: Float = 0f,
) {
    val isIdentity: Boolean
        get() = shiftX == 0f && shiftY == 0f && scaleXMul == 1f && scaleYMul == 1f && rotationDeg == 0f
}

data class HighResTile(
    val slotNumber: Int,
    val bitmap: Bitmap,
    val baseLeft: Float,
    val baseTop: Float,
    val baseRight: Float,
    val baseBottom: Float,
    val effectiveDpi: Int,
    val colorOption: MapColorOption,
    val cleanliness: Float,
    val boldStroke: Boolean,
)

data class MapLayer(
    val id: String,
    val slotNumber: Int,
    val fileName: String,
    val sourceUri: Uri? = null,
    val bundledAssetName: String? = null,
    val cachedPdfPath: String? = null,
    val pdfPageWidthPt: Float = 0f,
    val pdfPageHeightPt: Float = 0f,
    val referencePaperLum: Float = 235f,
    val sourceBitmap: Bitmap? = null,
    val tintedBitmap: Bitmap? = null,
    val colorOption: MapColorOption = MapColorOption.RED,
    val opacity: Float = 1f,
    val isVisible: Boolean = true,
    val points: List<PointFData> = emptyList(),
    val anchorSlot: Int = 1,
    val anchorPoints: List<PointFData> = emptyList(),
    val placementOption: MapPlacementOption? = null,
    val alignMode: TransformMode = TransformMode.TWO_POINT,
    val camera: CameraState = CameraState(),
    val hasInitialCamera: Boolean = false,
    val scaleInchesPerMile: Float? = DEFAULT_MOUZA_SCALE_INCHES,
    val scaleAutoDetected: Boolean = false,
    val lensK1: Float = 0f,
    val lensK2: Float = 0f,
) {
    val width: Int get() = tintedBitmap?.width ?: sourceBitmap?.width ?: 0
    val height: Int get() = tintedBitmap?.height ?: sourceBitmap?.height ?: 0
    val isLoaded: Boolean get() = tintedBitmap != null
    val isPdf: Boolean get() = cachedPdfPath != null && pdfPageWidthPt > 0f && pdfPageHeightPt > 0f
    val hasLensCorrection: Boolean get() = kotlin.math.abs(lensK1) >= 0.002f || kotlin.math.abs(lensK2) >= 0.002f
}

const val DEFAULT_MOUZA_SCALE_INCHES = 16f
val COMMON_MOUZA_SCALES = listOf(16f, 32f, 64f, 80f, 128f)

fun formatMouzaScaleValue(inchesPerMile: Float): String {
    val raw = if (inchesPerMile % 1f == 0f) {
        inchesPerMile.toInt().toString()
    } else {
        "%.1f".format(inchesPerMile).trimEnd('0').trimEnd('.')
    }
    return toBengaliDigits(raw)
}

fun formatMouzaScaleChip(inchesPerMile: Float?): String {
    return if (inchesPerMile != null && inchesPerMile > 0f) {
        "স্কেল: ${formatMouzaScaleValue(inchesPerMile)}\""
    } else {
        "স্কেল: ?"
    }
}

fun formatMouzaScaleShort(inchesPerMile: Float?): String {
    return if (inchesPerMile != null && inchesPerMile > 0f) {
        "${formatMouzaScaleValue(inchesPerMile)}\""
    } else {
        "?"
    }
}

data class InkSettings(
    val cleanliness: Float = 0.32f,
    val boldStroke: Boolean = false,
    val showCrosshair: Boolean = true,
    val showPlotHighlight: Boolean = false,
    val autoCleanBorder: Boolean = false,
    val edgeTrimPercent: Float = 0f,
)

data class SavedSession(
    val id: String,
    val timestampMillis: Long,
    val map1Name: String,
    val map2Name: String,
    val mode: TransformMode,
    val map1ColorId: String,
    val map2ColorId: String,
    val map1Points: List<PointFData>,
    val map2Points: List<PointFData>,
    val map1Uri: String? = null,
    val map2Uri: String? = null,
    val map1Asset: String? = null,
    val map2Asset: String? = null,
)

fun toBengaliDigits(number: Int): String = toBengaliDigits(number.toString())

fun toBengaliDigits(raw: String): String {
    val map = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
    return buildString(raw.length) {
        for (ch in raw) {
            if (ch in '0'..'9') append(map[ch - '0']) else append(ch)
        }
    }
}
