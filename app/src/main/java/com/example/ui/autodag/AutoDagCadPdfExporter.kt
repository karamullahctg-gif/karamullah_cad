package com.example.ui.autodag

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.HybridExportKind
import com.example.data.HybridPdfExportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Generates multi-page CAD Print Studio survey PDFs supporting:
 * - 8 professional color/layout templates
 * - 3 paper sizes/orientations (A4 Portrait, A4 Landscape, Legal)
 * - CAD ruler tick border, optional drafting grid, North Arrow, Scale Bar
 * - Configurable halo outline, edge lengths, labels, corner dots, mini table, sliders
 * - Page 2+ detail table with side-boundaries, diagonals, and dual signature blocks
 * - Direct Android PrintManager printing
 */
object AutoDagCadPdfExporter {

    internal const val PAGE_W = 1654
    internal const val PAGE_H = 2339

    data class CropRectPx(val left: Float, val top: Float, val width: Float, val height: Float)

    data class PreviewPdfResult(val file: File, val pageCount: Int)

    fun computeCropRect(state: AutoDagUiState, bmpW: Int, bmpH: Int): CropRectPx {
        val ps = state.printSettings
        val fw = bmpW.toFloat().coerceAtLeast(1f)
        val fh = bmpH.toFloat().coerceAtLeast(1f)

        if (ps.cropToPlots && state.plots.isNotEmpty()) {
            val allPts = state.plots.flatMap { it.points }
            val minX = allPts.minOf { it.x }
            val maxX = allPts.maxOf { it.x }
            val minY = allPts.minOf { it.y }
            val maxY = allPts.maxOf { it.y }
            val padX = max(80f, (maxX - minX) * 0.35f)
            val padY = max(80f, (maxY - minY) * 0.35f)
            val cw = ((maxX - minX) + padX * 2f) / ps.cropZoom.coerceIn(0.6f, 4.5f)
            val ch = ((maxY - minY) + padY * 2f) / ps.cropZoom.coerceIn(0.6f, 4.5f)
            val cx = (minX + maxX) * 0.5f + (ps.cropCenterXNorm - 0.5f) * fw * 0.4f
            val cy = (minY + maxY) * 0.5f + (ps.cropCenterYNorm - 0.5f) * fh * 0.4f
            val left = (cx - cw * 0.5f).coerceIn(0f, (fw - cw.coerceAtMost(fw)).coerceAtLeast(0f))
            val top = (cy - ch * 0.5f).coerceIn(0f, (fh - ch.coerceAtMost(fh)).coerceAtLeast(0f))
            return CropRectPx(left, top, cw.coerceAtMost(fw), ch.coerceAtMost(fh))
        }

        val z = ps.cropZoom.coerceIn(1f, 4.5f)
        val cw = fw / z
        val ch = fh / z
        val cx = ps.cropCenterXNorm.coerceIn(0f, 1f) * fw
        val cy = ps.cropCenterYNorm.coerceIn(0f, 1f) * fh
        val left = (cx - cw * 0.5f).coerceIn(0f, (fw - cw).coerceAtLeast(0f))
        val top = (cy - ch * 0.5f).coerceIn(0f, (fh - ch).coerceAtLeast(0f))
        return CropRectPx(left, top, cw, ch)
    }

    suspend fun renderPreviewPdf(context: Context, state: AutoDagUiState): PreviewPdfResult =
        withContext(Dispatchers.IO) {
            val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val previewFile = File(cacheDir, "autodag_preview_temp.pdf")
            val pageCount = buildCadPdfToFile(state, previewFile)
            PreviewPdfResult(previewFile, pageCount)
        }

    suspend fun exportCadPdf(context: Context, state: AutoDagUiState): HybridPdfExportResult =
        withContext(Dispatchers.IO) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeName = "AutoDag_CAD_$stamp.pdf"
            val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val cacheFile = File(cacheDir, safeName)
            buildCadPdfToFile(state, cacheFile)

            val savedLocation = AutoDagExportHelper.copyToDownloads(context, cacheFile, safeName)
            val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
            val ps = state.printSettings.pageSize

            HybridPdfExportResult(
                fileName = safeName,
                exportKind = HybridExportKind.LOSSLESS_TILED,
                effectiveDpi = 200,
                outputWidthPx = ps.widthPx,
                outputHeightPx = ps.heightPx,
                fileSizeBytes = cacheFile.length(),
                savedLocationLabel = savedLocation,
                shareUri = shareUri,
            )
        }

    fun printPdfFile(context: Context, pdfFile: File, pageSize: AutoDagPageSize, jobName: String) {
        if (!pdfFile.exists()) {
            Toast.makeText(context, "প্রিন্টের জন্য PDF পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
            return
        }
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: run {
            Toast.makeText(context, "এই ডিভাইসে প্রিন্ট সার্ভিস পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
            return
        }
        val mediaSize = when (pageSize) {
            AutoDagPageSize.A4_PORTRAIT -> PrintAttributes.MediaSize.ISO_A4
            AutoDagPageSize.A4_LANDSCAPE -> PrintAttributes.MediaSize.ISO_A4.asLandscape()
            AutoDagPageSize.LEGAL_PORTRAIT -> PrintAttributes.MediaSize.NA_LEGAL
            AutoDagPageSize.LETTER_PORTRAIT -> PrintAttributes.MediaSize.NA_LETTER
            AutoDagPageSize.A3_PORTRAIT -> PrintAttributes.MediaSize.ISO_A3
            AutoDagPageSize.A3_LANDSCAPE -> PrintAttributes.MediaSize.ISO_A3.asLandscape()
            AutoDagPageSize.A1_LANDSCAPE -> PrintAttributes.MediaSize.ISO_A1.asLandscape()
            AutoDagPageSize.A0_LANDSCAPE -> PrintAttributes.MediaSize.ISO_A0.asLandscape()
        }
        val attrs = PrintAttributes.Builder().setMediaSize(mediaSize).build()
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?,
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback,
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, attrs)
    }

    private fun buildCadPdfToFile(state: AutoDagUiState, outFile: File): Int {
        val bmp = state.filteredBitmap ?: state.sourceBitmap ?: error("কোনো নকশা লোড করা নেই")
        val pageSize = state.printSettings.pageSize
        val pageW = pageSize.widthPx
        val pageH = pageSize.heightPx
        val fpp = state.feetPerPx
        val doc = PdfDocument()
        var pageCount = 0

        try {
            val page1 = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            drawCadSheetPage(page1.canvas, state, bmp, fpp, pageW, pageH)
            doc.finishPage(page1)
            pageCount = 1

            if (state.plots.isNotEmpty()) {
                pageCount += drawDetailSummaryPages(doc, state, fpp, pageW, pageH)
            }

            FileOutputStream(outFile).use { fos -> doc.writeTo(fos) }
        } finally {
            doc.close()
        }
        return pageCount
    }

    private fun drawCadSheetPage(
        canvas: Canvas,
        state: AutoDagUiState,
        bmp: Bitmap,
        fpp: Double,
        pageW: Int,
        pageH: Int,
    ) {
        val ps = state.printSettings
        val tpl = ps.template
        val primary = tpl.primaryInt
        val accent = tpl.accentInt
        val softBg = tpl.softBgInt
        val borderCol = tpl.borderInt
        val isLandscape = pageW > pageH
        val slate = Color.parseColor("#475569")
        val borderLight = Color.parseColor("#CBD5E1")

        canvas.drawColor(Color.WHITE)

        val m = 42f
        val innerOff = if (tpl.isDoubleFrame) 14f else 0f
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = borderCol; style = Paint.Style.STROKE; strokeWidth = 5f }
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; style = Paint.Style.STROKE; strokeWidth = 2f }
        canvas.drawRect(m, m, pageW - m, pageH - m, outerPaint)
        if (tpl.isDoubleFrame) {
            canvas.drawRect(m + innerOff, m + innerOff, pageW - m - innerOff, pageH - m - innerOff, innerPaint)
        }
        if (ps.showCadRulerBorder) {
            drawCadRulerTicks(canvas, m, pageW - m, m, pageH - m, borderCol)
        }

        val tbLeft = m + innerOff
        val tbTop = m + innerOff
        val tbRight = pageW - m - innerOff
        val tbH = if (isLandscape) 152f else 198f
        val tbBottom = tbTop + tbH
        canvas.drawRect(tbLeft, tbTop, tbRight, tbBottom, Paint().apply { color = softBg })
        if (tpl.useAccentTopBand) {
            canvas.drawRect(tbLeft, tbTop, tbRight, tbTop + 14f, Paint().apply { color = primary })
        }
        canvas.drawRect(tbLeft, tbTop, tbLeft + 14f, tbBottom, Paint().apply { color = accent })
        canvas.drawLine(tbLeft, tbBottom, tbRight, tbBottom, outerPaint)

        val instPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; textSize = 19f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; textSize = 36f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = slate; textSize = 21f }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; textSize = 20f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

        val titleTop = if (tpl.useAccentTopBand) tbTop + 42f else tbTop + 34f
        if (ps.institutionName.isNotBlank()) {
            canvas.drawText(ps.institutionName, tbLeft + 32f, titleTop, instPaint)
        }
        val mainTitle = ps.reportTitle.ifBlank { state.sessionTitle }
        canvas.drawText(mainTitle, tbLeft + 32f, titleTop + 44f, titlePaint)

        val metaLine1 = buildList {
            if (state.mouzaName.isNotBlank()) add("মৌজা: ${state.mouzaName}")
            if (ps.jlNo.isNotBlank()) add("জে.এল: ${ps.jlNo}")
            if (ps.khatianNo.isNotBlank()) add("খতিয়ান: ${ps.khatianNo}")
            if (ps.upazilaDistrict.isNotBlank()) add(ps.upazilaDistrict)
            if (state.ownerName.isNotBlank()) add("মালিক: ${state.ownerName}")
        }.joinToString("  |  ").ifBlank { "মোট দাগ: ${AutoDagFormatter.formatNumber(state.plots.size)}টি" }
        canvas.drawText(metaLine1, tbLeft + 32f, titleTop + 82f, subPaint)

        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date())
        canvas.drawText(
            "স্কেল: ১:${AutoDagFormatter.formatNumber(state.effectiveRfDenominator)} (${state.scalePreset.labelBn})  •  দাগ: ${AutoDagFormatter.formatNumber(state.plots.size)}টি  •  তারিখ: $dateStr",
            tbLeft + 32f, titleTop + 116f, metaPaint,
        )

        if (ps.showNorthArrow) {
            drawNorthArrow(canvas, tbRight - 88f, tbTop + tbH * 0.5f, if (isLandscape) 44f else 52f, primary)
        }

        val mapLeft = tbLeft + 24f
        val mapTop = tbBottom + 20f
        val mapRight = tbRight - 24f
        val showMini = ps.showLegendTable && ps.showMiniTable && state.plots.isNotEmpty() && !isLandscape
        val legendHeight = if (showMini) 236f else 0f
        val noteHeight = if (ps.reportNote.isNotBlank()) 46f else 0f
        val sigHeight = if (ps.showSignatures && !isLandscape) 94f else 0f
        val footerHeight = 62f
        val mapBottom = pageH - m - innerOff - footerHeight - sigHeight - noteHeight - legendHeight - 16f

        val availW = (mapRight - mapLeft).coerceAtLeast(100f)
        val availH = (mapBottom - mapTop).coerceAtLeast(180f)

        val rotDeg = ((ps.mapRotationDeg % 360) + 360) % 360
        val swapAxes = rotDeg == 90 || rotDeg == 270
        val crop = computeCropRect(state, bmp.width, bmp.height)
        val effCropW = if (swapAxes) crop.height else crop.width
        val effCropH = if (swapAxes) crop.width else crop.height
        val fitScale = min(availW / effCropW, availH / effCropH)
        val drawW = effCropW * fitScale
        val drawH = effCropH * fitScale
        val ox = mapLeft + (availW - drawW) * 0.5f
        val oy = mapTop + (availH - drawH) * 0.5f
        val boxCx = ox + drawW * 0.5f
        val boxCy = oy + drawH * 0.5f
        val cropCx = crop.left + crop.width * 0.5f
        val cropCy = crop.top + crop.height * 0.5f

        canvas.drawRect(ox - 2f, oy - 2f, ox + drawW + 2f, oy + drawH + 2f, Paint().apply {
            color = borderLight; style = Paint.Style.STROKE; strokeWidth = 2.5f
        })

        canvas.save()
        canvas.clipRect(ox, oy, ox + drawW, oy + drawH)
        val srcRect = Rect(
            crop.left.toInt().coerceIn(0, bmp.width - 1),
            crop.top.toInt().coerceIn(0, bmp.height - 1),
            (crop.left + crop.width).toInt().coerceIn(1, bmp.width),
            (crop.top + crop.height).toInt().coerceIn(1, bmp.height),
        )
        canvas.save()
        if (rotDeg != 0) {
            canvas.rotate(rotDeg.toFloat(), boxCx, boxCy)
        }
        val unrotW = crop.width * fitScale
        val unrotH = crop.height * fitScale
        canvas.drawBitmap(
            bmp,
            srcRect,
            RectF(boxCx - unrotW * 0.5f, boxCy - unrotH * 0.5f, boxCx + unrotW * 0.5f, boxCy + unrotH * 0.5f),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        canvas.restore()

        if (ps.showScaleGrid) {
            val gridP = Paint().apply { color = Color.argb(45, Color.red(accent), Color.green(accent), Color.blue(accent)); strokeWidth = 1f }
            val step = 110f
            var gx = ox + step
            while (gx < ox + drawW) { canvas.drawLine(gx, oy, gx, oy + drawH, gridP); gx += step }
            var gy = oy + step
            while (gy < oy + drawH) { canvas.drawLine(ox, gy, ox + drawW, gy, gridP); gy += step }
        }

        val textFactor = ps.textSizePercent / 100f
        val lineFactor = ps.lineWidthPercent / 100f
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 4.2f * lineFactor; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        }
        val diagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.6f * lineFactor; pathEffect = DashPathEffect(floatArrayOf(14f, 9f), 0f)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE; color = Color.WHITE
        }

        val lengthUnit = state.displaySettings.lengthUnit
        val areaUnit = state.displaySettings.areaUnit
        val mapPt: (Float, Float) -> Pair<Float, Float> = { ix, iy ->
            val dx = (ix - cropCx) * fitScale
            val dy = (iy - cropCy) * fitScale
            when (rotDeg) {
                90 -> (boxCx - dy) to (boxCy + dx)
                180 -> (boxCx - dx) to (boxCy - dy)
                270 -> (boxCx + dy) to (boxCy - dx)
                else -> (boxCx + dx) to (boxCy + dy)
            }
        }

        state.plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            val path = Path().apply {
                val (p0x, p0y) = mapPt(plot.points[0].x, plot.points[0].y)
                moveTo(p0x, p0y)
                for (i in 1 until plot.points.size) {
                    val (px, py) = mapPt(plot.points[i].x, plot.points[i].y)
                    lineTo(px, py)
                }
                close()
            }
            val alphaInt = ((ps.fillAlphaPercent / 100f) * 255f).toInt().coerceIn(0, 180)
            if (alphaInt > 2) {
                fillPaint.color = Color.argb(alphaInt, Color.red(plot.colorArgb), Color.green(plot.colorArgb), Color.blue(plot.colorArgb))
                canvas.drawPath(path, fillPaint)
            }
            strokePaint.color = plot.colorArgb
            canvas.drawPath(path, strokePaint)

            if (ps.showDiagonals || plot.showDiagonals) {
                diagPaint.color = accent
                plot.triangulationIndices().forEach { (i1, i2) ->
                    val a = plot.points[i1]; val b = plot.points[i2]
                    val (ax, ay) = mapPt(a.x, a.y); val (bx, by) = mapPt(b.x, b.y)
                    canvas.drawLine(ax, ay, bx, by, diagPaint)
                    val ft = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                    drawStyledText(canvas, AutoDagFormatter.formatLength(ft, lengthUnit), (ax + bx) * 0.5f, (ay + by) * 0.5f, 17f * textFactor, accent, ps.showHaloOutline, labelPaint, haloPaint)
                }
            }

            if (ps.showEdgeLengths) {
                val c = plot.centroid()
                val (scx, scy) = mapPt(c.x, c.y)
                plot.edgeLengthsFeet(fpp).forEachIndexed { idx, ft ->
                    val a = plot.points[idx]; val b = plot.points[(idx + 1) % plot.points.size]
                    val (ax, ay) = mapPt(a.x, a.y); val (bx, by) = mapPt(b.x, b.y)
                    val len = hypot(bx - ax, by - ay)
                    if (len < 42f) return@forEachIndexed
                    val mx = (ax + bx) * 0.5f
                    val my = (ay + by) * 0.5f
                    var nx = -(by - ay) / len
                    var ny = (bx - ax) / len
                    if ((mx - scx) * nx + (my - scy) * ny < 0f) {
                        nx = -nx
                        ny = -ny
                    }
                    val offsetPx = 16f * textFactor
                    drawStyledText(canvas, AutoDagFormatter.formatLength(ft, lengthUnit), mx + nx * offsetPx, my + ny * offsetPx + 5f * textFactor, 19f * textFactor, plot.colorArgb, ps.showHaloOutline, labelPaint, haloPaint)
                }
            }

            if (ps.showPlotLabels) {
                val c = plot.centroid()
                val (cx, cy) = mapPt(c.x, c.y)
                drawStyledText(canvas, plot.label, cx, cy - 6f * textFactor, 23f * textFactor, plot.colorArgb, ps.showHaloOutline, labelPaint, haloPaint)
                drawStyledText(canvas, AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), areaUnit), cx, cy + 22f * textFactor, 21f * textFactor, primary, ps.showHaloOutline, labelPaint, haloPaint)
            }

            if (ps.showCornerDots) {
                plot.points.forEach { pt ->
                    val (sx, sy) = mapPt(pt.x, pt.y)
                    canvas.drawCircle(sx, sy, 6f * lineFactor, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plot.colorArgb })
                    canvas.drawCircle(sx, sy, 3.2f * lineFactor, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
                }
            }
        }
        canvas.restore()

        if (ps.showScaleBar) {
            drawScaleBar(canvas, ox + 22f, oy + drawH - 36f, fpp, fitScale, primary)
        }

        var curY = mapBottom + 16f
        if (showMini) {
            val lLeft = mapLeft; val lRight = mapRight
            canvas.drawRect(lLeft, curY, lRight, curY + 40f, Paint().apply { color = primary })
            val hTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 20f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            canvas.drawText("দাগ নং", lLeft + 24f, curY + 27f, hTxt)
            canvas.drawText("শতক", lLeft + 340f, curY + 27f, hTxt)
            canvas.drawText("কাঠা", lLeft + 540f, curY + 27f, hTxt)
            canvas.drawText("বর্গফুট", lLeft + 740f, curY + 27f, hTxt)
            canvas.drawText("পরিসীমা", lLeft + 980f, curY + 27f, hTxt)
            curY += 40f

            val rTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); textSize = 19f }
            val lineP = Paint().apply { color = borderLight; strokeWidth = 1.2f }
            state.plots.take(4).forEachIndexed { idx, plot ->
                val sqFt = plot.areaSqFeet(fpp)
                if (idx % 2 == 1) canvas.drawRect(lLeft, curY, lRight, curY + 38f, Paint().apply { color = softBg })
                canvas.drawCircle(lLeft + 14f, curY + 19f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plot.colorArgb })
                canvas.drawText(plot.label, lLeft + 28f, curY + 25f, rTxt)
                canvas.drawText(AutoDagFormatter.formatDecimal(sqFt / 435.6), lLeft + 340f, curY + 25f, rTxt)
                canvas.drawText(AutoDagFormatter.formatKatha(sqFt / 720.0), lLeft + 540f, curY + 25f, rTxt)
                canvas.drawText(AutoDagFormatter.formatSqFt(sqFt), lLeft + 740f, curY + 25f, rTxt)
                canvas.drawText(AutoDagFormatter.formatLength(plot.perimeterFeet(fpp), lengthUnit), lLeft + 980f, curY + 25f, rTxt)
                canvas.drawLine(lLeft, curY + 38f, lRight, curY + 38f, lineP)
                curY += 38f
            }
            if (state.plots.size > 4) {
                canvas.drawText("(+ আরও ${AutoDagFormatter.formatNumber(state.plots.size - 4)}টি দাগ পরবর্তী পৃষ্ঠায়)", lLeft + 24f, curY + 24f, subPaint)
            }
        }

        if (ps.reportNote.isNotBlank()) {
            canvas.drawText("মন্তব্য: ${ps.reportNote}", mapLeft, pageH - m - innerOff - footerHeight - sigHeight - 16f, subPaint)
        }

        if (ps.showSignatures && !isLandscape) {
            drawSignatureRow(canvas, mapLeft, mapRight, pageH - m - innerOff - footerHeight - 72f, primary, ps.surveyorName, state.ownerName)
        }

        val footY = pageH - m - innerOff - footerHeight
        canvas.drawRect(tbLeft, footY, tbRight, pageH - m - innerOff, Paint().apply { color = tpl.footerBgInt })
        val totP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tpl.footerTextInt; textSize = 23f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        canvas.drawText(
            "মোট জমি: ${AutoDagFormatter.formatArea(state.totalSqFeet, areaUnit)}  •  শতক: ${AutoDagFormatter.formatDecimal(state.totalDecimal)}  •  কাঠা: ${AutoDagFormatter.formatKatha(state.totalKatha)}",
            tbLeft + 26f, footY + 38f, totP,
        )
    }

    private fun drawDetailSummaryPages(
        doc: PdfDocument,
        state: AutoDagUiState,
        fpp: Double,
        pageW: Int,
        pageH: Int,
    ): Int {
        val ps = state.printSettings
        val tpl = ps.template
        val lengthUnit = state.displaySettings.lengthUnit
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tpl.primaryInt; textSize = 34f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val headBg = Paint().apply { color = tpl.primaryInt }
        val colP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 20f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val rowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#132033"); textSize = 19f }
        val diagP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tpl.accentInt; textSize = 18f }
        val footP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 18f; textAlign = Paint.Align.RIGHT }
        val lineP = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 1.5f }
        val margin = 52f
        val contentW = pageW - margin * 2f

        var addedPages = 0
        var pageNum = 2
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = page.canvas
        addedPages++

        fun drawHeader(c: Canvas, pNum: Int) {
            c.drawColor(Color.WHITE)
            c.drawRect(margin, margin, pageW - margin, pageH - margin, Paint().apply { color = tpl.borderInt; style = Paint.Style.STROKE; strokeWidth = 3f })
            c.drawText("বিস্তারিত দাগ, বাহু ও কর্ণের তালিকা", margin + 20f, margin + 54f, titleP)
            c.drawText("পৃষ্ঠা ${AutoDagFormatter.formatNumber(pNum)}", pageW - margin - 20f, margin + 54f, footP)
            val barY = margin + 84f
            c.drawRect(margin + 12f, barY, pageW - margin - 12f, barY + 52f, headBg)
            val colX1 = margin + 28f
            val colX2 = margin + contentW * 0.17f
            val colX3 = margin + contentW * 0.27f
            val colX4 = margin + contentW * 0.37f
            val colX5 = margin + contentW * 0.49f
            c.drawText("দাগ নং", colX1, barY + 34f, colP)
            c.drawText("শতক", colX2, barY + 34f, colP)
            c.drawText("কাঠা", colX3, barY + 34f, colP)
            c.drawText("বর্গফুট", colX4, barY + 34f, colP)
            c.drawText("বাহুসমূহ ও কর্ণ (${lengthUnit.labelBn})", colX5, barY + 34f, colP)
        }

        drawHeader(canvas, pageNum)
        var y = margin + 178f
        val bottomLimit = pageH - margin - (if (ps.showSignatures) 180f else 100f)

        state.plots.forEachIndexed { idx, plot ->
            val sqFt = plot.areaSqFeet(fpp)
            val edgesStr = "বাহু: " + plot.edgeLengthsFeet(fpp).joinToString(", ") { AutoDagFormatter.formatLength(it, lengthUnit) }
            val diags = plot.triangulationIndices()
            val diagStr = if (diags.isNotEmpty()) {
                "কর্ণ (${plot.triangulationStyle.labelBn}): " + diags.joinToString(", ") { (a, b) ->
                    val ft = hypot((plot.points[b].x - plot.points[a].x).toDouble(), (plot.points[b].y - plot.points[a].y).toDouble()) * fpp
                    "${AutoDagTriangulationHelper.cornerLetter(a)}${AutoDagTriangulationHelper.cornerLetter(b)}=${AutoDagFormatter.formatLength(ft, lengthUnit)}"
                }
            } else ""
            val maxW = contentW * 0.48f
            val edgeLines = wrapText(edgesStr, rowP, maxW)
            val diagLines = if (diagStr.isNotEmpty()) wrapText(diagStr, diagP, maxW) else emptyList()
            val rowH = maxOf(58f, (edgeLines.size + diagLines.size) * 26f + 22f)

            if (y + rowH > bottomLimit) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                canvas = page.canvas
                addedPages++
                drawHeader(canvas, pageNum)
                y = margin + 178f
            }

            if (idx % 2 == 1) canvas.drawRect(margin + 12f, y - 28f, pageW - margin - 12f, y - 28f + rowH, Paint().apply { color = tpl.softBgInt })
            canvas.drawText(plot.label, margin + 28f, y, rowP)
            canvas.drawText(AutoDagFormatter.formatDecimal(sqFt / 435.6), margin + contentW * 0.17f, y, rowP)
            canvas.drawText(AutoDagFormatter.formatKatha(sqFt / 720.0), margin + contentW * 0.27f, y, rowP)
            canvas.drawText(AutoDagFormatter.formatSqFt(sqFt), margin + contentW * 0.37f, y, rowP)
            val colX5 = margin + contentW * 0.49f
            edgeLines.forEachIndexed { i, ln -> canvas.drawText(ln, colX5, y + i * 26f, rowP) }
            diagLines.forEachIndexed { i, ln -> canvas.drawText(ln, colX5, y + (edgeLines.size + i) * 26f, diagP) }
            val rBottom = y - 28f + rowH
            canvas.drawLine(margin + 12f, rBottom, pageW - margin - 12f, rBottom, lineP)
            y = rBottom + 28f
        }

        // Ensure Totals strip fits on current page above footer/signatures
        if (y + 64f > bottomLimit) {
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            canvas = page.canvas
            addedPages++
            drawHeader(canvas, pageNum)
            y = margin + 178f
        }

        // Totals strip
        canvas.drawRect(margin + 12f, y - 26f, pageW - margin - 12f, y + 32f, Paint().apply { color = tpl.footerBgInt })
        val totP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tpl.footerTextInt; textSize = 22f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        canvas.drawText("মোট (${AutoDagFormatter.formatNumber(state.plots.size)}টি)", margin + 28f, y + 10f, totP)
        canvas.drawText(AutoDagFormatter.formatDecimal(state.totalDecimal), margin + contentW * 0.17f, y + 10f, totP)
        canvas.drawText(AutoDagFormatter.formatKatha(state.totalKatha), margin + contentW * 0.27f, y + 10f, totP)
        canvas.drawText(AutoDagFormatter.formatSqFt(state.totalSqFeet), margin + contentW * 0.37f, y + 10f, totP)

        if (ps.showSignatures) {
            drawSignatureRow(canvas, margin + 28f, pageW - margin - 28f, pageH - margin - 92f, tpl.primaryInt, ps.surveyorName, state.ownerName)
        }
        doc.finishPage(page)
        return addedPages
    }

    private fun drawCadRulerTicks(canvas: Canvas, l: Float, r: Float, t: Float, b: Float, color: Int) {
        val p = Paint().apply { this.color = color; strokeWidth = 1.6f }
        var x = l + 60f
        while (x < r - 30f) {
            canvas.drawLine(x, t, x, t + 10f, p)
            canvas.drawLine(x, b - 10f, x, b, p)
            x += 80f
        }
        var y = t + 60f
        while (y < b - 30f) {
            canvas.drawLine(l, y, l + 10f, y, p)
            canvas.drawLine(r - 10f, y, r, y, p)
            y += 80f
        }
    }

    private fun drawSignatureRow(canvas: Canvas, left: Float, right: Float, topY: Float, color: Int, surveyor: String, owner: String) {
        val lineP = Paint().apply { this.color = color; strokeWidth = 2f }
        val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = 18f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.parseColor("#475569"); textSize = 16f; textAlign = Paint.Align.CENTER }
        val segW = min(320f, (right - left) * 0.36f)
        val lCx = left + segW * 0.5f
        val rCx = right - segW * 0.5f
        canvas.drawLine(left, topY + 34f, left + segW, topY + 34f, lineP)
        canvas.drawText("সার্ভেয়ার / আমিনের স্বাক্ষর", lCx, topY + 58f, txtP)
        if (surveyor.isNotBlank()) canvas.drawText(surveyor, lCx, topY + 26f, subP)
        canvas.drawLine(right - segW, topY + 34f, right, topY + 34f, lineP)
        canvas.drawText("মালিক / প্রতিনিধির স্বাক্ষর", rCx, topY + 58f, txtP)
        if (owner.isNotBlank()) canvas.drawText(owner, rCx, topY + 26f, subP)
    }

    private fun drawStyledText(
        canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int,
        withHalo: Boolean, labelPaint: Paint, haloPaint: Paint,
    ) {
        labelPaint.textSize = size; labelPaint.color = color
        if (withHalo) {
            haloPaint.textSize = size; haloPaint.strokeWidth = size * 0.28f
            canvas.drawText(text, x, y, haloPaint)
        }
        canvas.drawText(text, x, y, labelPaint)
    }

    private fun drawNorthArrow(canvas: Canvas, cx: Float, cy: Float, r: Float, primary: Int) {
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; style = Paint.Style.STROKE; strokeWidth = 3f })
        val p1 = Path().apply { moveTo(cx, cy - r + 12f); lineTo(cx - 11f, cy + 4f); lineTo(cx, cy - 4f); close() }
        val p2 = Path().apply { moveTo(cx, cy - r + 12f); lineTo(cx + 11f, cy + 4f); lineTo(cx, cy - 4f); close() }
        canvas.drawPath(p1, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626") })
        canvas.drawPath(p2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary })
        canvas.drawText("উ", cx, cy + r - 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primary; textSize = 18f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
    }

    private fun drawScaleBar(canvas: Canvas, x: Float, y: Float, fpp: Double, fitScale: Float, primary: Int) {
        val feetPerCanvasPx = fpp / fitScale.coerceAtLeast(0.01f)
        val targetFt = listOf(10.0, 20.0, 50.0, 66.0, 100.0, 165.0, 330.0, 660.0)
            .firstOrNull { (it / feetPerCanvasPx) in 80.0..280.0 } ?: 100.0
        val barW = (targetFt / feetPerCanvasPx).toFloat().coerceIn(70f, 300f)
        canvas.drawRoundRect(RectF(x - 10f, y - 28f, x + barW + 10f, y + 18f), 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 255, 255, 255) })
        val pDark = Paint().apply { color = primary }
        val pBorder = Paint().apply { color = primary; style = Paint.Style.STROKE; strokeWidth = 1.5f }
        val seg = barW / 4f
        for (i in 0 until 4) {
            val sx = x + i * seg
            if (i % 2 == 0) canvas.drawRect(sx, y, sx + seg, y + 10f, pDark)
            else canvas.drawRect(sx, y, sx + seg, y + 10f, pBorder)
        }
        val lbl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primary; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        canvas.drawText("০", x, y - 6f, lbl)
        lbl.textAlign = Paint.Align.RIGHT
        canvas.drawText("${AutoDagFormatter.formatNumber(targetFt.toInt())} ফুট", x + barW, y - 6f, lbl)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var cur = ""
        words.forEach { w ->
            val cand = if (cur.isEmpty()) w else "$cur $w"
            if (cur.isNotEmpty() && paint.measureText(cand) > maxWidth) {
                lines.add(cur); cur = w
            } else cur = cand
        }
        if (cur.isNotEmpty()) lines.add(cur)
        return lines.ifEmpty { listOf("-") }
    }
}
