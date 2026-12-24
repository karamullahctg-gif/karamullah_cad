package com.example.ui.mapnoksha

import com.example.ui.common.GeoAreaCalculator
import android.app.Application
import android.graphics.Bitmap
import com.example.model.COMMON_MOUZA_SCALES
import com.example.model.InkSettings
import com.example.model.PointFData
import com.example.model.formatMouzaScaleShort
import com.example.model.toBengaliDigits
import com.example.processing.MapImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure bitmap scaling, ink extraction, HD PDF tile rendering, scale-warning, and nudge-math
 * helpers extracted from [MapNokshaViewModel].
 */
internal object MapNokshaTileHelper {

    fun downscaleIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val scale = maxDim.toFloat() / longest.toFloat()
        val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    fun buildDisplayBitmap(
        source: Bitmap,
        style: NokshaInkStyle,
        refLum: Float,
        cleanBorder: Boolean = true,
    ): Bitmap {
        val base = if (!style.isTransparentInk) {
            source
        } else {
            MapImageProcessor.extractTintedInkArgb(
                source = source,
                targetArgb = style.argb,
                settings = InkSettings(cleanliness = 0.34f, boldStroke = false, autoCleanBorder = false),
                isTile = false,
                referencePaperLum = refLum,
            )
        }
        return if (cleanBorder) {
            MapImageProcessor.cleanOuterSheetBorders(
                bitmap = base,
                isTransparentInk = style.isTransparentInk,
            )
        } else {
            base
        }
    }

    suspend fun renderAndTintPdfTile(
        context: Application,
        pdfPath: String,
        pageW: Float,
        pageH: Float,
        baseW: Int,
        baseH: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        desiredW: Float,
        desiredH: Float,
        inkStyle: NokshaInkStyle,
        refLum: Float,
        dualLayer: Boolean,
        cleanBorder: Boolean,
    ): PdfHdTile? = withContext(Dispatchers.IO) {
        val safeMaxTileDim = MapImageProcessor.computeSafeTileMaxDim(context, dualLayer = dualLayer)
        val sub = runCatching {
            MapImageProcessor.renderPdfSubRegion(
                cachedPdfPath = pdfPath,
                pdfPageWidthPt = pageW,
                pdfPageHeightPt = pageH,
                baseWidthPx = baseW,
                baseHeightPx = baseH,
                baseLeft = left,
                baseTop = top,
                baseRight = right,
                baseBottom = bottom,
                desiredScreenWidthPx = desiredW,
                desiredScreenHeightPx = desiredH,
                maxTileDim = safeMaxTileDim,
            )
        }.getOrNull() ?: return@withContext null

        val finalBitmap = if (!inkStyle.isTransparentInk) {
            if (cleanBorder) {
                withContext(Dispatchers.Default) {
                    MapImageProcessor.cleanOuterTileEdges(
                        bitmap = sub.bitmap,
                        touchesLeft = left <= baseW * 0.04f,
                        touchesTop = top <= baseH * 0.04f,
                        touchesRight = right >= baseW * 0.96f,
                        touchesBottom = bottom >= baseH * 0.96f,
                        isTransparentInk = false,
                    )
                }
            } else sub.bitmap
        } else {
            // Keep boldStroke = false on zoomed vector tiles so tiny Bengali plot digits stay razor-sharp
            withContext(Dispatchers.Default) {
                val tinted = MapImageProcessor.extractTintedInkArgb(
                    source = sub.bitmap,
                    targetArgb = inkStyle.argb,
                    settings = InkSettings(cleanliness = 0.34f, boldStroke = false, autoCleanBorder = false),
                    isTile = true,
                    referencePaperLum = refLum,
                )
                if (cleanBorder) {
                    MapImageProcessor.cleanOuterTileEdges(
                        bitmap = tinted,
                        touchesLeft = left <= baseW * 0.04f,
                        touchesTop = top <= baseH * 0.04f,
                        touchesRight = right >= baseW * 0.96f,
                        touchesBottom = bottom >= baseH * 0.96f,
                        isTransparentInk = true,
                    )
                } else tinted
            }
        }
        PdfHdTile(
            bitmap = finalBitmap,
            baseLeft = left,
            baseTop = top,
            baseRight = right,
            baseBottom = bottom,
            effectiveDpi = sub.effectiveDpi,
            inkStyle = inkStyle,
            loadedAtUptimeMs = android.os.SystemClock.uptimeMillis(),
        )
    }

    fun computeScaleMismatchWarning(
        sheetPoints: List<PointFData>,
        mapPoints: List<GeoPoint>,
        pdfPageWidthPt: Float,
        baseWidthPx: Int,
        selectedScaleInches: Float,
    ): String? {
        if (pdfPageWidthPt <= 0f || baseWidthPx <= 0 || selectedScaleInches <= 0f) return null
        if (sheetPoints.size < 2 || mapPoints.size < 2) return null
        val s1 = sheetPoints[0]
        val s2 = sheetPoints[1]
        val pxDist = hypot((s2.x - s1.x).toDouble(), (s2.y - s1.y).toDouble())
        if (pxDist < 12.0) return null
        val sheetInches = pxDist * (pdfPageWidthPt / baseWidthPx.toDouble()) / 72.0
        if (sheetInches <= 0.01) return null
        val realMeters = GeoAreaCalculator.distanceMeters(mapPoints[0], mapPoints[1])
        if (realMeters < 2.0) return null
        val realFeet = realMeters * 3.28084
        val impliedScale = (sheetInches * 5280.0 / realFeet).toFloat()
        if (impliedScale !in 4f..250f) return null
        val relDiff = abs(impliedScale - selectedScaleInches) / selectedScaleInches
        if (relDiff < 0.22f) return null
        val nearestPreset = COMMON_MOUZA_SCALES.minByOrNull { abs(it - impliedScale) }
        val hint = if (nearestPreset != null && abs(nearestPreset - impliedScale) / nearestPreset < 0.18f) {
            "সম্ভবত এটি ${formatMouzaScaleShort(nearestPreset)} স্কেলের নকশা"
        } else {
            "ম্যাপ অনুযায়ী স্কেল প্রায় ${toBengaliDigits(impliedScale.roundToInt())}\""
        }
        return "নকশা বসেছে • সতর্কতা: নির্বাচিত স্কেল ${formatMouzaScaleShort(selectedScaleInches)}, কিন্তু $hint"
    }

    fun rotateScreenDeltaToGeo(
        screenRightMeters: Double,
        screenUpMeters: Double,
        mapOrientationDeg: Float,
    ): Pair<Double, Double> {
        val rad = Math.toRadians(-mapOrientationDeg.toDouble())
        val cosA = cos(rad)
        val sinA = sin(rad)
        val eastDelta = screenRightMeters * cosA + screenUpMeters * sinA
        val northDelta = -screenRightMeters * sinA + screenUpMeters * cosA
        return eastDelta to northDelta
    }

    fun isSheetTileCovered(
        existing: PdfHdTile?,
        targetStyle: NokshaInkStyle,
        clampedLeft: Float,
        clampedTop: Float,
        clampedRight: Float,
        clampedBottom: Float,
        regW: Float,
    ): Boolean {
        if (existing == null || existing.inkStyle != targetStyle) return false
        val covers = clampedLeft >= existing.baseLeft &&
            clampedTop >= existing.baseTop &&
            clampedRight <= existing.baseRight &&
            clampedBottom <= existing.baseBottom
        val existingW = (existing.baseRight - existing.baseLeft).coerceAtLeast(1f)
        return covers && existingW <= regW * 1.45f
    }

    fun isMapTileCovered(
        existing: PdfHdTile?,
        targetStyle: NokshaInkStyle,
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        rawW: Float,
    ): Boolean {
        if (existing == null || existing.inkStyle != targetStyle) return false
        val covers = baseLeft >= existing.baseLeft &&
            baseTop >= existing.baseTop &&
            baseRight <= existing.baseRight &&
            baseBottom <= existing.baseBottom
        val existingW = (existing.baseRight - existing.baseLeft).coerceAtLeast(1f)
        return covers && existingW <= rawW * 1.95f
    }
}
