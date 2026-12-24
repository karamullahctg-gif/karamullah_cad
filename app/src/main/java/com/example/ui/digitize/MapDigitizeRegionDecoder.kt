package com.example.ui.digitize

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import com.example.processing.MapImageProcessor
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Metadata pointing to the original full-resolution cached file on disk so ROI crop scans
 * and Pass-2 leak recovery decode TRUE native pixels instead of cropping an already-downscaled bitmap.
 */
internal data class DigitizeSourceRef(
    val cachedSourcePath: String,
    val sourceMimeType: String,
    val isPdf: Boolean,
    val pdfPageIndex: Int,
    val pdfPageWidthPt: Float,
    val pdfPageHeightPt: Float,
    val baseWidthPx: Int,
    val baseHeightPx: Int,
)

internal data class DecodedScanRegion(
    val bitmap: Bitmap,
    val ownsBitmap: Boolean,
    val baseOffsetX: Float,
    val baseOffsetY: Float,
    val baseCropW: Float,
    val baseCropH: Float,
    /** Maps pixel x in [bitmap] -> pixel x in full `sourceBitmap` space. */
    val toSourceScaleX: Float,
    /** Maps pixel y in [bitmap] -> pixel y in full `sourceBitmap` space. */
    val toSourceScaleY: Float,
    val usedFullResDisk: Boolean,
)

internal object MapDigitizeRegionDecoder {

    /** Reads original file pixel dimensions without allocating pixel memory. */
    fun readNativeBounds(ref: DigitizeSourceRef?): Pair<Int, Int>? {
        if (ref == null || ref.cachedSourcePath.isBlank()) return null
        val file = File(ref.cachedSourcePath)
        if (!file.exists()) return null
        if (ref.isPdf) {
            // PDFs are vector/print scalable — treat effectively as high-res
            val aspect = if (ref.pdfPageWidthPt > 1f && ref.pdfPageHeightPt > 1f) {
                ref.pdfPageHeightPt / ref.pdfPageWidthPt
            } else {
                ref.baseHeightPx.toFloat() / ref.baseWidthPx.coerceAtLeast(1)
            }
            val virtualW = max(ref.baseWidthPx * 2, 4200)
            return virtualW to (virtualW * aspect).roundToInt().coerceAtLeast(100)
        }
        val isTiff = ref.sourceMimeType.contains("tiff", true) ||
            ref.sourceMimeType.contains("tif", true) ||
            ref.cachedSourcePath.endsWith(".tif", true) ||
            ref.cachedSourcePath.endsWith(".tiff", true)
        if (isTiff) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(ref.cachedSourcePath, opts)
            if (opts.outWidth > 16 && opts.outHeight > 16) opts.outWidth to opts.outHeight else null
        }.getOrNull()
    }

    /**
     * Decodes [roiRectNorm] (with optional small safety margin) directly from the original disk file
     * at up to [maxWorkDim] resolution when possible, otherwise falls back cleanly to [fallbackBitmap].
     */
    fun decodeRegion(
        fallbackBitmap: Bitmap,
        sourceRef: DigitizeSourceRef?,
        roiRectNorm: RectF?,
        maxWorkDim: Int,
        safeMarginFraction: Float = 0.012f,
    ): DecodedScanRegion {
        val baseW = fallbackBitmap.width.coerceAtLeast(16)
        val baseH = fallbackBitmap.height.coerceAtLeast(16)

        val lN: Float
        val tN: Float
        val rN: Float
        val bN: Float
        if (roiRectNorm != null) {
            val padX = if (safeMarginFraction > 0f) max(safeMarginFraction, 8f / baseW) else 0f
            val padY = if (safeMarginFraction > 0f) max(safeMarginFraction, 8f / baseH) else 0f
            lN = (roiRectNorm.left - padX).coerceIn(0f, 0.96f)
            tN = (roiRectNorm.top - padY).coerceIn(0f, 0.96f)
            rN = (roiRectNorm.right + padX).coerceIn(lN + 0.02f, 1f)
            bN = (roiRectNorm.bottom + padY).coerceIn(tN + 0.02f, 1f)
        } else {
            lN = 0f; tN = 0f; rN = 1f; bN = 1f
        }

        val baseL = lN * baseW
        val baseT = tN * baseH
        val baseR = rN * baseW
        val baseB = bN * baseH
        val baseCropW = (baseR - baseL).coerceAtLeast(16f)
        val baseCropH = (baseB - baseT).coerceAtLeast(16f)

        // Attempt TRUE full-resolution decode from original cached PDF or raster file
        if (sourceRef != null && sourceRef.cachedSourcePath.isNotBlank() && File(sourceRef.cachedSourcePath).exists()) {
            val isPdf = sourceRef.isPdf && sourceRef.pdfPageWidthPt > 1f && sourceRef.pdfPageHeightPt > 1f
            val isTiff = sourceRef.sourceMimeType.contains("tiff", true) ||
                sourceRef.sourceMimeType.contains("tif", true) ||
                sourceRef.cachedSourcePath.endsWith(".tif", true) ||
                sourceRef.cachedSourcePath.endsWith(".tiff", true)

            if (isPdf) {
                val desiredW = maxWorkDim.toFloat() * (baseCropW / max(baseCropW, baseCropH))
                val desiredH = maxWorkDim.toFloat() * (baseCropH / max(baseCropW, baseCropH))
                val rendered = runCatching {
                    MapImageProcessor.renderPdfSubRegion(
                        cachedPdfPath = sourceRef.cachedSourcePath,
                        pdfPageWidthPt = sourceRef.pdfPageWidthPt,
                        pdfPageHeightPt = sourceRef.pdfPageHeightPt,
                        baseWidthPx = baseW,
                        baseHeightPx = baseH,
                        baseLeft = baseL,
                        baseTop = baseT,
                        baseRight = baseR,
                        baseBottom = baseB,
                        desiredScreenWidthPx = desiredW,
                        desiredScreenHeightPx = desiredH,
                        maxTileDim = maxWorkDim,
                        pageIndex = sourceRef.pdfPageIndex,
                    )
                }.getOrNull()
                if (rendered != null && rendered.bitmap.width >= 16 && rendered.bitmap.height >= 16) {
                    val bmp = rendered.bitmap
                    return DecodedScanRegion(
                        bitmap = bmp,
                        ownsBitmap = true,
                        baseOffsetX = baseL,
                        baseOffsetY = baseT,
                        baseCropW = baseCropW,
                        baseCropH = baseCropH,
                        toSourceScaleX = baseCropW / bmp.width.toFloat(),
                        toSourceScaleY = baseCropH / bmp.height.toFloat(),
                        usedFullResDisk = true,
                    )
                }
            } else if (!isTiff && roiRectNorm != null) {
                val diskBmp = decodeHighResRasterCrop(
                    path = sourceRef.cachedSourcePath,
                    baseW = baseW,
                    baseH = baseH,
                    baseL = baseL,
                    baseT = baseT,
                    baseR = baseR,
                    baseB = baseB,
                    maxWorkDim = maxWorkDim,
                )
                if (diskBmp != null && diskBmp.width >= 16 && diskBmp.height >= 16) {
                    return DecodedScanRegion(
                        bitmap = diskBmp,
                        ownsBitmap = true,
                        baseOffsetX = baseL,
                        baseOffsetY = baseT,
                        baseCropW = baseCropW,
                        baseCropH = baseCropH,
                        toSourceScaleX = baseCropW / diskBmp.width.toFloat(),
                        toSourceScaleY = baseCropH / diskBmp.height.toFloat(),
                        usedFullResDisk = true,
                    )
                }
            }
        }

        // Fallback: crop & scale from in-memory sourceBitmap
        val cropL = baseL.roundToInt().coerceIn(0, baseW - 16)
        val cropT = baseT.roundToInt().coerceIn(0, baseH - 16)
        val cropR = baseR.roundToInt().coerceIn(cropL + 16, baseW)
        val cropB = baseB.roundToInt().coerceIn(cropT + 16, baseH)
        val cropW = (cropR - cropL).coerceAtLeast(16)
        val cropH = (cropB - cropT).coerceAtLeast(16)

        val cropped = if (cropL > 0 || cropT > 0 || cropW < baseW || cropH < baseH) {
            Bitmap.createBitmap(fallbackBitmap, cropL, cropT, cropW, cropH)
        } else {
            fallbackBitmap
        }
        val scale = min(1f, maxWorkDim.toFloat() / max(cropW, cropH).coerceAtLeast(1))
        val work = try {
            if (scale < 0.995f) {
                Bitmap.createScaledBitmap(
                    cropped,
                    (cropW * scale).roundToInt().coerceAtLeast(16),
                    (cropH * scale).roundToInt().coerceAtLeast(16),
                    true,
                )
            } else cropped
        } catch (t: Throwable) {
            if (cropped !== fallbackBitmap && !cropped.isRecycled) cropped.recycle()
            throw t
        }
        if (work !== cropped && cropped !== fallbackBitmap && !cropped.isRecycled) {
            cropped.recycle()
        }
        return DecodedScanRegion(
            bitmap = work,
            ownsBitmap = work !== fallbackBitmap,
            baseOffsetX = cropL.toFloat(),
            baseOffsetY = cropT.toFloat(),
            baseCropW = cropW.toFloat(),
            baseCropH = cropH.toFloat(),
            toSourceScaleX = cropW.toFloat() / work.width.toFloat(),
            toSourceScaleY = cropH.toFloat() / work.height.toFloat(),
            usedFullResDisk = false,
        )
    }

    private fun decodeHighResRasterCrop(
        path: String,
        baseW: Int,
        baseH: Int,
        baseL: Float,
        baseT: Float,
        baseR: Float,
        baseB: Float,
        maxWorkDim: Int,
    ): Bitmap? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOpts)
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= baseW * 1.1f && origH <= baseH * 1.1f) return null

        val sx = origW.toFloat() / baseW.toFloat()
        val sy = origH.toFloat() / baseH.toFloat()
        val rect = Rect(
            (baseL * sx).roundToInt().coerceIn(0, origW - 16),
            (baseT * sy).roundToInt().coerceIn(0, origH - 16),
            (baseR * sx).roundToInt().coerceIn(16, origW),
            (baseB * sy).roundToInt().coerceIn(16, origH),
        )
        if (rect.width() < 16 || rect.height() < 16) return null

        val rawMax = max(rect.width(), rect.height()).toFloat()
        var sample = 1
        while ((rawMax / (sample * 2)) >= maxWorkDim) sample *= 2

        val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BitmapRegionDecoder.newInstance(path)
        } else {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(path, false)
        } ?: return null

        try {
            val raw = decoder.decodeRegion(
                rect,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return null

            val flattened = if (raw.hasAlpha()) {
                val white = Bitmap.createBitmap(raw.width, raw.height, Bitmap.Config.ARGB_8888)
                Canvas(white).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(raw, 0f, 0f, null)
                }
                raw.recycle()
                white
            } else raw

            val fMax = max(flattened.width, flattened.height)
            if (fMax > maxWorkDim) {
                val s = maxWorkDim.toFloat() / fMax.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    flattened,
                    (flattened.width * s).roundToInt().coerceAtLeast(16),
                    (flattened.height * s).roundToInt().coerceAtLeast(16),
                    true,
                )
                if (scaled !== flattened) flattened.recycle()
                scaled
            } else {
                flattened
            }
        } finally {
            runCatching { decoder.recycle() }
        }
    }.getOrNull()
}
