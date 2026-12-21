package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.CameraState
import com.example.model.CropRegionData
import com.example.model.FineTuneAdjust
import com.example.model.InkSettings
import com.example.model.MapLayer
import com.example.model.TransformMode
import com.example.model.toBengaliDigits
import com.example.processing.MapImageProcessor
import com.example.processing.PantographTransform
import com.example.processing.ThinPlateSplineWarp
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

enum class ReportViewScope(val labelBn: String, val badgeBn: String) {
    CROPPED("ক্রপ এলাকা", "নির্দিষ্ট এলাকা ক্রপ/ফোকাস"),
    VISIBLE_ZOOM("অন-স্ক্রিন জুম", "অন-স্ক্রিন জুম দৃশ্য"),
    FULL_MAP("সম্পূর্ণ নকশা", "সম্পূর্ণ সুপারইম্পোজ নকশা"),
}

data class SurveyReportMetadata(
    val headerTitle: String = "প্যান্টাগ্রাফ নকশা সুপারইম্পোজ প্রতিবেদন",
    val mouza: String = "",
    val jlNo: String = "",
    val upazila: String = "",
    val district: String = "",
    val remarks: String = "",
)

data class GeneratedReportResult(
    val file: File,
    val contentUri: Uri,
    val fileName: String,
    val previewBitmap: Bitmap,
)

/**
 * Generates an official A4 survey superimpose report PDF (595 x 842 pt) with:
 *  - Header branding, Bengali date, and view scope badge
 *  - Editable Mouza / JL / Upazila / District metadata card
 *  - Color legend (Map 1, Map 2, and dark overlapping ink lines)
 *  - High-DPI crisp superimposed map image for Cropped / On-Screen Zoom / Full Map
 *  - Ground Control Points (GCP) coordinate table with status badges
 *  - Surveyor remarks box and signature lines
 *
 * Also supports downloading to Downloads/Pantograph, WhatsApp PDF sharing (zero quality loss),
 * and native Android PrintManager printing.
 */
object SurveyReportGenerator {

    private const val A4_W = 595
    private const val A4_H = 842
    private const val MARGIN = 26f

    private const val NAVY = 0xFF0A2447.toInt()
    private const val SLATE = 0xFF475569.toInt()
    private const val BORDER = 0xFFCBD5E1.toInt()
    private const val SOFT_BG = 0xFFF8FAFC.toInt()
    private const val GREEN_TEXT = 0xFF007A53.toInt()
    private const val GREEN_BG = 0xFFE6F6F0.toInt()
    private const val AMBER_BG = 0xFFFFF4DC.toInt()
    private const val AMBER_BORDER = 0xFFE69A00.toInt()
    private const val AMBER_TEXT = 0xFF8A5400.toInt()
    private const val RED_TEXT = 0xFFC62828.toInt()

    fun computeVisibleBaseRegion(
        map1: MapLayer,
        cam: CameraState,
        viewportW: Float,
        viewportH: Float,
    ): CropRegionData {
        val bW = map1.width.toFloat().coerceAtLeast(1f)
        val bH = map1.height.toFloat().coerceAtLeast(1f)
        if (viewportW <= 1f || viewportH <= 1f || cam.scale <= 0.001f) {
            return CropRegionData(0f, 0f, bW, bH)
        }
        val cx = viewportW / 2f
        val cy = viewportH / 2f
        val l = ((-cx - cam.offsetX) / cam.scale + bW / 2f).coerceIn(0f, bW)
        val t = ((-cy - cam.offsetY) / cam.scale + bH / 2f).coerceIn(0f, bH)
        val r = ((viewportW - cx - cam.offsetX) / cam.scale + bW / 2f).coerceIn(0f, bW)
        val b = ((viewportH - cy - cam.offsetY) / cam.scale + bH / 2f).coerceIn(0f, bH)
        if (r - l < 8f || b - t < 8f) return CropRegionData(0f, 0f, bW, bH)
        return CropRegionData(l, t, r, b)
    }

    fun generateA4Report(
        context: Context,
        map1: MapLayer,
        map2: MapLayer?,
        extraLayers: List<MapLayer>,
        mode: TransformMode,
        fineTune: FineTuneAdjust,
        inkSettings: InkSettings,
        rubberSheetEnabled: Boolean,
        ransacProtectionEnabled: Boolean,
        outlierIndices: Set<Int>,
        scope: ReportViewScope,
        cropRegionBase: CropRegionData?,
        camera: CameraState,
        viewportW: Float,
        viewportH: Float,
        metadata: SurveyReportMetadata,
    ): GeneratedReportResult {
        if (!map1.isLoaded || map1.width <= 0 || map1.height <= 0) {
            throw IllegalStateException("নকশা ১ লোড করা নেই")
        }

        val targetRegion = when (scope) {
            ReportViewScope.CROPPED -> cropRegionBase ?: computeVisibleBaseRegion(map1, camera, viewportW, viewportH)
            ReportViewScope.VISIBLE_ZOOM -> computeVisibleBaseRegion(map1, camera, viewportW, viewportH)
            ReportViewScope.FULL_MAP -> CropRegionData(0f, 0f, map1.width.toFloat(), map1.height.toFloat())
        }

        val mapBitmap = renderSuperimposedRegion(
            map1 = map1,
            map2 = map2,
            extraLayers = extraLayers,
            region = targetRegion,
            mode = mode,
            fineTune = fineTune,
            inkSettings = inkSettings,
            rubberSheetEnabled = rubberSheetEnabled,
            ransacProtectionEnabled = ransacProtectionEnabled,
            maxOutDim = 1800,
        )

        val pdfDoc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(A4_W, A4_H, 1).create()
        val page = pdfDoc.startPage(pageInfo)
        val canvas = page.canvas
        drawA4ReportPage(
            canvas = canvas,
            mapBitmap = mapBitmap,
            map1 = map1,
            map2 = map2,
            outlierIndices = outlierIndices,
            scope = scope,
            metadata = metadata,
        )
        pdfDoc.finishPage(page)

        if (!mapBitmap.isRecycled) mapBitmap.recycle()

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Pantograph_Report_${stamp}.pdf"
        val outFile = File(exportDir, fileName)
        FileOutputStream(outFile).use { pdfDoc.writeTo(it) }
        pdfDoc.close()

        val preview = renderPdfFirstPagePreview(outFile, maxWidth = 1080)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        return GeneratedReportResult(
            file = outFile,
            contentUri = uri,
            fileName = fileName,
            previewBitmap = preview,
        )
    }

    private fun renderSuperimposedRegion(
        map1: MapLayer,
        map2: MapLayer?,
        extraLayers: List<MapLayer>,
        region: CropRegionData,
        mode: TransformMode,
        fineTune: FineTuneAdjust,
        inkSettings: InkSettings,
        rubberSheetEnabled: Boolean,
        ransacProtectionEnabled: Boolean,
        maxOutDim: Int,
    ): Bitmap {
        val regW = region.width.coerceAtLeast(16f)
        val regH = region.height.coerceAtLeast(16f)
        val scale = min(maxOutDim / regW, maxOutDim / regH).coerceAtMost(4f)
        val outW = (regW * scale).roundToInt().coerceIn(240, maxOutDim)
        val outH = (regH * scale).roundToInt().coerceIn(240, maxOutDim)

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val regionToOut = Matrix().apply {
            postTranslate(-region.left, -region.top)
            postScale(outW / regW, outH / regH)
        }

        val blendPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = BlendMode.MULTIPLY
            } else {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
            }
        }

        // 1) Draw Map 1 (high-DPI PDF sub-region when available)
        if (map1.isVisible) {
            blendPaint.alpha = (map1.opacity * 255f).roundToInt().coerceIn(0, 255)
            val hd1 = renderLayerSubRegionIfPdf(
                layer = map1,
                left = region.left,
                top = region.top,
                right = region.right,
                bottom = region.bottom,
                desiredW = outW.toFloat(),
                desiredH = outH.toFloat(),
                inkSettings = inkSettings,
            )
            if (hd1 != null) {
                val dst = RectF(0f, 0f, outW.toFloat(), outH.toFloat())
                canvas.drawBitmap(hd1, null, dst, blendPaint)
                hd1.recycle()
            } else {
                map1.tintedBitmap?.let { bmp ->
                    canvas.drawBitmap(bmp, regionToOut, blendPaint)
                }
            }
        }

        // 2) Draw Map 2 + any extra layers aligned onto Map 1 coordinates
        val overlayLayers = buildList {
            if (map2 != null && map2.isVisible && map2.isLoaded) add(map2)
            extraLayers.forEach { if (it.isVisible && it.isLoaded) add(it) }
        }
        for (layer in overlayLayers) {
            blendPaint.alpha = (layer.opacity * 255f).roundToInt().coerceIn(0, 255)
            val layerFine = if (layer.slotNumber == 2) fineTune else FineTuneAdjust()
            val filtered = PantographTransform.filterInlierPairs(
                srcPoints = layer.points,
                dstPoints = map1.points,
                mode = mode,
                refWidthPx = map1.width,
                refHeightPx = map1.height,
                ransacProtectionEnabled = ransacProtectionEnabled,
            )
            val tps = if (
                rubberSheetEnabled &&
                mode == TransformMode.MULTI_POINT &&
                filtered.src.size >= ThinPlateSplineWarp.MIN_POINTS
            ) {
                ThinPlateSplineWarp.fit(filtered.src, filtered.dst, layerFine)
            } else null

            val bW = layer.width.toFloat()
            val bH = layer.height.toFloat()
            if (tps != null) {
                layer.tintedBitmap?.let { bmp ->
                    tps.drawWarpedBitmap(
                        canvas = canvas,
                        bitmap = bmp,
                        srcLeft = 0f,
                        srcTop = 0f,
                        srcRight = bW,
                        srcBottom = bH,
                        worldToCanvas = regionToOut,
                        paint = blendPaint,
                        meshCols = 22,
                        meshRows = 22,
                    )
                }
            } else {
                val align = PantographTransform.buildAlignmentMatrix(
                    srcPoints = layer.points,
                    dstPoints = map1.points,
                    mode = mode,
                    fineTune = layerFine,
                    ransacProtectionEnabled = ransacProtectionEnabled,
                    refWidthPx = map1.width,
                    refHeightPx = map1.height,
                )
                val layerToOut = Matrix()
                if (align != null) {
                    layerToOut.set(align)
                    layerToOut.postConcat(regionToOut)
                } else {
                    layerToOut.postTranslate(-bW / 2f, -bH / 2f)
                    layerToOut.postTranslate(map1.width / 2f, map1.height / 2f)
                    layerToOut.postConcat(regionToOut)
                }

                // Attempt crisp PDF sub-region crop through inverted matrix
                val inv = Matrix()
                var drewHd = false
                if (layer.isPdf && !layer.hasLensCorrection && layerToOut.invert(inv)) {
                    val corners = floatArrayOf(
                        0f, 0f,
                        outW.toFloat(), 0f,
                        outW.toFloat(), outH.toFloat(),
                        0f, outH.toFloat(),
                    )
                    inv.mapPoints(corners)
                    val l = minOf(corners[0], corners[2], corners[4], corners[6]).coerceIn(0f, bW)
                    val t = minOf(corners[1], corners[3], corners[5], corners[7]).coerceIn(0f, bH)
                    val r = maxOf(corners[0], corners[2], corners[4], corners[6]).coerceIn(0f, bW)
                    val b = maxOf(corners[1], corners[3], corners[5], corners[7]).coerceIn(0f, bH)
                    if (r - l >= 8f && b - t >= 8f) {
                        val edgePts = floatArrayOf(l, t, r, t, l, b)
                        layerToOut.mapPoints(edgePts)
                        val dW = hypot(edgePts[2] - edgePts[0], edgePts[3] - edgePts[1]).coerceAtLeast(64f)
                        val dH = hypot(edgePts[4] - edgePts[0], edgePts[5] - edgePts[1]).coerceAtLeast(64f)
                        val hd = renderLayerSubRegionIfPdf(layer, l, t, r, b, dW, dH, inkSettings)
                        if (hd != null) {
                            val m = Matrix()
                            m.setRectToRect(
                                RectF(0f, 0f, hd.width.toFloat(), hd.height.toFloat()),
                                RectF(l, t, r, b),
                                Matrix.ScaleToFit.FILL,
                            )
                            m.postConcat(layerToOut)
                            canvas.drawBitmap(hd, m, blendPaint)
                            hd.recycle()
                            drewHd = true
                        }
                    }
                }
                if (!drewHd) {
                    layer.tintedBitmap?.let { bmp ->
                        canvas.drawBitmap(bmp, layerToOut, blendPaint)
                    }
                }
            }
        }
        return out
    }

    private fun renderLayerSubRegionIfPdf(
        layer: MapLayer,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        desiredW: Float,
        desiredH: Float,
        inkSettings: InkSettings,
    ): Bitmap? {
        val path = layer.cachedPdfPath ?: return null
        if (!layer.isPdf || layer.hasLensCorrection || layer.pdfPageWidthPt <= 0f || layer.pdfPageHeightPt <= 0f) {
            return null
        }
        return try {
            val sub = MapImageProcessor.renderPdfSubRegion(
                cachedPdfPath = path,
                pdfPageWidthPt = layer.pdfPageWidthPt,
                pdfPageHeightPt = layer.pdfPageHeightPt,
                baseWidthPx = layer.width,
                baseHeightPx = layer.height,
                baseLeft = left,
                baseTop = top,
                baseRight = right,
                baseBottom = bottom,
                desiredScreenWidthPx = desiredW,
                desiredScreenHeightPx = desiredH,
                maxTileDim = 1800,
            ) ?: return null
            val tinted = MapImageProcessor.extractTintedInkBitmap(
                source = sub.bitmap,
                colorOption = layer.colorOption,
                settings = inkSettings,
                isTile = true,
                referencePaperLum = layer.referencePaperLum,
            )
            if (sub.bitmap !== tinted && !sub.bitmap.isRecycled) sub.bitmap.recycle()
            tinted
        } catch (_: Exception) {
            null
        }
    }

    private fun drawA4ReportPage(
        canvas: Canvas,
        mapBitmap: Bitmap,
        map1: MapLayer,
        map2: MapLayer?,
        outlierIndices: Set<Int>,
        scope: ReportViewScope,
        metadata: SurveyReportMetadata,
    ) {
        canvas.drawColor(Color.WHITE)

        val contentW = A4_W - MARGIN * 2f
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Outer clean page accent stripe
        fillPaint.color = NAVY
        canvas.drawRect(0f, 0f, A4_W.toFloat(), 5f, fillPaint)

        var y = 20f

        // 1) Header Row (Brand left, badge + Bengali date right)
        val dateStr = toBengaliDigits(SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date()))
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 11.5f
        textPaint.color = NAVY
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("প্যান্টাগ্রাফ ডিজিটাল জরিপ", MARGIN, y + 12f, textPaint)

        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = 7.5f
        textPaint.color = SLATE
        canvas.drawText("মৌজা নকশা তুলনা ও সীমানা বিশ্লেষণ প্রতিবেদন", MARGIN, y + 23f, textPaint)

        // Green pill badge top right
        val pillW = 104f
        val pillRect = RectF(A4_W - MARGIN - pillW, y, A4_W - MARGIN, y + 15f)
        fillPaint.color = GREEN_BG
        canvas.drawRoundRect(pillRect, 7f, 7f, fillPaint)
        textPaint.textSize = 7.2f
        textPaint.color = GREEN_TEXT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("প্যান্টাগ্রাফ সুপারইম্পোজ", pillRect.centerX(), pillRect.centerY() + 2.5f, textPaint)

        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = 7.5f
        textPaint.color = SLATE
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("তারিখ: $dateStr", A4_W - MARGIN, y + 25f, textPaint)

        y += 34f

        // Center Title
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 13.5f
        textPaint.color = NAVY
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(metadata.headerTitle.ifBlank { "প্যান্টাগ্রাফ নকশা সুপারইম্পোজ প্রতিবেদন" }, A4_W / 2f, y + 12f, textPaint)
        y += 22f

        // Divider line
        strokePaint.color = NAVY
        strokePaint.strokeWidth = 1.2f
        canvas.drawLine(MARGIN, y, A4_W - MARGIN, y, strokePaint)
        y += 8f

        // 2) Project & Location Metadata Card
        val metaRect = RectF(MARGIN, y, A4_W - MARGIN, y + 54f)
        fillPaint.color = SOFT_BG
        canvas.drawRoundRect(metaRect, 6f, 6f, fillPaint)
        strokePaint.color = BORDER
        strokePaint.strokeWidth = 0.8f
        canvas.drawRoundRect(metaRect, 6f, 6f, strokePaint)

        val projectText = buildString {
            append("প্রজেক্ট: ")
            append(map1.fileName.ifBlank { "নকশা ১" })
            if (map2 != null && map2.isLoaded) {
                append(" বনাম ")
                append(map2.fileName.ifBlank { "নকশা ২" })
            }
        }
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 7.8f
        textPaint.color = NAVY
        canvas.drawText(ellipsize(projectText, 58), MARGIN + 10f, y + 16f, textPaint)

        // Scope Amber Badge on right inside metadata card
        val scopeBadgeRect = RectF(A4_W - MARGIN - 122f, y + 6f, A4_W - MARGIN - 8f, y + 21f)
        fillPaint.color = AMBER_BG
        canvas.drawRoundRect(scopeBadgeRect, 4f, 4f, fillPaint)
        strokePaint.color = AMBER_BORDER
        strokePaint.strokeWidth = 0.7f
        canvas.drawRoundRect(scopeBadgeRect, 4f, 4f, strokePaint)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 6.8f
        textPaint.color = AMBER_TEXT
        canvas.drawText(scope.badgeBn, scopeBadgeRect.centerX(), scopeBadgeRect.centerY() + 2.4f, textPaint)

        // 4 columns: Mouza, JL, Upazila, District
        val colW = (contentW - 20f) / 4f
        val fields = listOf(
            "মৌজা" to metadata.mouza.ifBlank { "তথ্য নেই" },
            "জে এল নং" to metadata.jlNo.ifBlank { "তথ্য নেই" },
            "উপজেলা/থানা" to metadata.upazila.ifBlank { "তথ্য নেই" },
            "জেলা" to metadata.district.ifBlank { "তথ্য নেই" },
        )
        textPaint.textAlign = Paint.Align.LEFT
        fields.forEachIndexed { idx, (label, value) ->
            val fx = MARGIN + 10f + colW * idx
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = 6.8f
            textPaint.color = SLATE
            canvas.drawText(label, fx, y + 34f, textPaint)
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textSize = 7.8f
            textPaint.color = NAVY
            canvas.drawText(ellipsize(value, 18), fx, y + 45f, textPaint)
        }
        y += 62f

        // 3) Color Legend Bar
        val legRect = RectF(MARGIN, y, A4_W - MARGIN, y + 20f)
        fillPaint.color = SOFT_BG
        canvas.drawRoundRect(legRect, 4f, 4f, fillPaint)
        strokePaint.color = BORDER
        strokePaint.strokeWidth = 0.6f
        canvas.drawRoundRect(legRect, 4f, 4f, strokePaint)

        var lx = MARGIN + 10f
        fun drawLegendItem(color: Int, label: String) {
            fillPaint.color = color
            canvas.drawCircle(lx + 4f, y + 10f, 3.8f, fillPaint)
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = 7.2f
            textPaint.color = NAVY
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(label, lx + 11f, y + 12.5f, textPaint)
            lx += 11f + textPaint.measureText(label) + 18f
        }
        drawLegendItem(map1.colorOption.argb, "১নং নকশা (${map1.colorOption.labelBn})")
        if (map2 != null && map2.isLoaded) {
            drawLegendItem(map2.colorOption.argb, "২নং নকশা (${map2.colorOption.labelBn})")
        }
        drawLegendItem(0xFF1E293B.toInt(), "গাঢ় রেখা: অভিন্ন/অপরিবর্তিত দাগ")
        y += 28f

        // 4) Framed High-Res Superimposed Map Image
        val imgFrameH = 385f
        val imgFrameRect = RectF(MARGIN, y, A4_W - MARGIN, y + imgFrameH)
        fillPaint.color = Color.WHITE
        canvas.drawRoundRect(imgFrameRect, 6f, 6f, fillPaint)
        strokePaint.color = BORDER
        strokePaint.strokeWidth = 0.9f
        canvas.drawRoundRect(imgFrameRect, 6f, 6f, strokePaint)

        val pad = 8f
        val maxW = imgFrameRect.width() - pad * 2f
        val maxH = imgFrameRect.height() - pad * 2f
        val fitScale = min(maxW / mapBitmap.width.toFloat(), maxH / mapBitmap.height.toFloat())
        val drawW = mapBitmap.width * fitScale
        val drawH = mapBitmap.height * fitScale
        val drawLeft = imgFrameRect.centerX() - drawW / 2f
        val drawTop = imgFrameRect.centerY() - drawH / 2f
        val dstRect = RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
        canvas.drawBitmap(mapBitmap, Rect(0, 0, mapBitmap.width, mapBitmap.height), dstRect, Paint(Paint.FILTER_BITMAP_FLAG))

        y += imgFrameH + 8f
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 6.8f
        textPaint.color = SLATE
        textPaint.typeface = Typeface.DEFAULT
        canvas.drawText("* ${scope.badgeBn} প্রদর্শিত", A4_W / 2f, y + 6f, textPaint)
        y += 14f

        // 5) Ground Control Points (GCP) Coordinate Table
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 8.2f
        textPaint.color = NAVY
        canvas.drawText("রেফারেন্স পয়েন্ট তালিকা (Ground Control Points):", MARGIN, y + 8f, textPaint)
        y += 13f

        val pairCount = min(map1.points.size, map2?.points?.size ?: map1.points.size)
        val shownRows = pairCount.coerceAtMost(8)
        val rowH = if (shownRows > 5) 14f else 17f
        val headerH = 18f
        val tableH = headerH + (shownRows.coerceAtLeast(1) * rowH)
        val tableRect = RectF(MARGIN, y, A4_W - MARGIN, y + tableH)
        fillPaint.color = SOFT_BG
        canvas.drawRect(MARGIN, y, A4_W - MARGIN, y + headerH, fillPaint)
        strokePaint.color = BORDER
        strokePaint.strokeWidth = 0.7f
        canvas.drawRect(tableRect, strokePaint)

        val colWidths = floatArrayOf(contentW * 0.14f, contentW * 0.31f, contentW * 0.31f, contentW * 0.24f)
        val colCenters = FloatArray(4)
        var cxPos = MARGIN
        for (i in 0..3) {
            colCenters[i] = cxPos + colWidths[i] / 2f
            cxPos += colWidths[i]
            if (i < 3) canvas.drawLine(cxPos, y, cxPos, y + tableH, strokePaint)
        }
        val headers = listOf("পয়েন্ট নং", "১নং নকশা স্থানাঙ্ক (X, Y)", "২নং নকশা স্থানাঙ্ক (X, Y)", "স্ট্যাটাস")
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 7.0f
        textPaint.color = NAVY
        headers.forEachIndexed { idx, h ->
            canvas.drawText(h, colCenters[idx], y + 11.5f, textPaint)
        }
        canvas.drawLine(MARGIN, y + headerH, A4_W - MARGIN, y + headerH, strokePaint)

        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = 6.9f
        if (shownRows == 0) {
            textPaint.color = SLATE
            canvas.drawText("রেফারেন্স পয়েন্ট যুক্ত করা হয়নি", A4_W / 2f, y + headerH + 11f, textPaint)
        } else {
            for (r in 0 until shownRows) {
                val ry = y + headerH + r * rowH
                if (r > 0) canvas.drawLine(MARGIN, ry, A4_W - MARGIN, ry, strokePaint)
                val p1 = map1.points[r]
                val p2 = map2?.points?.getOrNull(r)
                val isOutlier = r in outlierIndices
                textPaint.color = NAVY
                canvas.drawText(toBengaliDigits(r + 1), colCenters[0], ry + rowH * 0.68f, textPaint)
                canvas.drawText("(${toBengaliDigits("%.1f".format(p1.x))}, ${toBengaliDigits("%.1f".format(p1.y))})", colCenters[1], ry + rowH * 0.68f, textPaint)
                canvas.drawText(
                    if (p2 != null) "(${toBengaliDigits("%.1f".format(p2.x))}, ${toBengaliDigits("%.1f".format(p2.y))})" else "-",
                    colCenters[2],
                    ry + rowH * 0.68f,
                    textPaint,
                )
                textPaint.color = if (isOutlier) RED_TEXT else GREEN_TEXT
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText(if (isOutlier) "ভুল/সুরক্ষায় বাদ" else "সঠিকভাবে যুক্ত", colCenters[3], ry + rowH * 0.68f, textPaint)
                textPaint.typeface = Typeface.DEFAULT
            }
        }
        y += tableH + 10f

        // 6) Surveyor Remarks Box (clamped safely above signatures)
        val sigLineY = A4_H - 36f
        val remarksBoxH = (sigLineY - 38f - y).coerceIn(38f, 68f)
        val remarksRect = RectF(MARGIN, y, A4_W - MARGIN, y + remarksBoxH)
        fillPaint.color = SOFT_BG
        canvas.drawRoundRect(remarksRect, 5f, 5f, fillPaint)
        strokePaint.color = BORDER
        strokePaint.strokeWidth = 0.7f
        canvas.drawRoundRect(remarksRect, 5f, 5f, strokePaint)

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 7.4f
        textPaint.color = NAVY
        canvas.drawText("সার্ভেয়ারের মন্তব্য ও পর্যবেক্ষণ:", MARGIN + 8f, y + 12f, textPaint)

        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = 7.4f
        textPaint.color = SLATE
        val remarkText = metadata.remarks.ifBlank {
            "উভয় নকশার সাধারণ রেফারেন্স পয়েন্টের ভিত্তিতে গাণিতিক সুপারইম্পোজ সম্পন্ন করা হয়েছে।"
        }
        drawWrappedText(canvas, remarkText, MARGIN + 8f, y + 25f, contentW - 16f, 11f, 3, textPaint)

        // 7) Signature Lines at bottom
        strokePaint.color = SLATE
        strokePaint.strokeWidth = 0.8f
        val sigW = 148f
        canvas.drawLine(MARGIN + 10f, sigLineY, MARGIN + 10f + sigW, sigLineY, strokePaint)
        canvas.drawLine(A4_W - MARGIN - 10f - sigW, sigLineY, A4_W - MARGIN - 10f, sigLineY, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 7.2f
        textPaint.color = NAVY
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("প্রস্তুতকারীর স্বাক্ষর", MARGIN + 10f + sigW / 2f, sigLineY + 11f, textPaint)
        canvas.drawText("সার্ভেয়ার / আমিনের স্বাক্ষর ও সিল", A4_W - MARGIN - 10f - sigW / 2f, sigLineY + 11f, textPaint)
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        startX: Float,
        startY: Float,
        maxWidth: Float,
        lineHeight: Float,
        maxLines: Int,
        paint: Paint,
    ) {
        val words = text.split(Regex("""\s+"""))
        var line = StringBuilder()
        var y = startY
        var lineCount = 0
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= maxWidth) {
                line = StringBuilder(candidate)
            } else {
                canvas.drawText(line.toString(), startX, y, paint)
                lineCount++
                if (lineCount >= maxLines) return
                y += lineHeight
                line = StringBuilder(word)
            }
        }
        if (line.isNotEmpty() && lineCount < maxLines) {
            canvas.drawText(line.toString(), startX, y, paint)
        }
    }

    private fun ellipsize(text: String, maxChars: Int): String {
        return if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
    }

    private fun renderPdfFirstPagePreview(file: File, maxWidth: Int): Bitmap {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                renderer.openPage(0).use { page ->
                    val w = maxWidth
                    val h = (maxWidth * (page.height.toFloat() / page.width.toFloat())).roundToInt()
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bmp
                }
            }
        }
    }

    fun saveReportToDownloads(context: Context, sourceFile: File, filename: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return "ক্যাশে সংরক্ষিত ($filename)"
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, filename)
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Pantograph")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Downloads ফোল্ডারে সংরক্ষণ করা যায়নি")
        resolver.openOutputStream(uri)?.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
        }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return "Downloads/Pantograph/$filename"
    }

    fun printPdfFile(context: Context, file: File, jobName: String) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?,
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?,
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination?.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        val attrs = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .build()
        pm.print(jobName, adapter, attrs)
    }
}
