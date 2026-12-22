package com.example.ui.autodag

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.HybridExportKind
import com.example.data.HybridPdfExportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Generates an A4 CAD Print Studio survey sheet matching the live Print Studio preview:
 * double frame border with ticks, title block, mini scale bar, north arrow, cropped/full map,
 * legend table, and auto-paginated detail table on subsequent pages.
 */
object AutoDagCadPdfExporter {

    internal const val PAGE_W = 1654 // A4 @ ~200 DPI
    internal const val PAGE_H = 2339

    data class CropRectPx(val left: Float, val top: Float, val width: Float, val height: Float)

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
            val cw = ((maxX - minX) + padX * 2f) / ps.cropZoom.coerceIn(0.6f, 4f)
            val ch = ((maxY - minY) + padY * 2f) / ps.cropZoom.coerceIn(0.6f, 4f)
            val cx = (minX + maxX) * 0.5f + (ps.cropCenterXNorm - 0.5f) * fw * 0.4f
            val cy = (minY + maxY) * 0.5f + (ps.cropCenterYNorm - 0.5f) * fh * 0.4f
            val left = (cx - cw * 0.5f).coerceIn(0f, (fw - cw.coerceAtMost(fw)).coerceAtLeast(0f))
            val top = (cy - ch * 0.5f).coerceIn(0f, (fh - ch.coerceAtMost(fh)).coerceAtLeast(0f))
            return CropRectPx(left, top, cw.coerceAtMost(fw), ch.coerceAtMost(fh))
        }

        val z = ps.cropZoom.coerceIn(1f, 5f)
        val cw = fw / z
        val ch = fh / z
        val cx = (ps.cropCenterXNorm.coerceIn(0f, 1f)) * fw
        val cy = (ps.cropCenterYNorm.coerceIn(0f, 1f)) * fh
        val left = (cx - cw * 0.5f).coerceIn(0f, (fw - cw).coerceAtLeast(0f))
        val top = (cy - ch * 0.5f).coerceIn(0f, (fh - ch).coerceAtLeast(0f))
        return CropRectPx(left, top, cw, ch)
    }

    suspend fun exportCadPdf(context: Context, state: AutoDagUiState): HybridPdfExportResult =
        withContext(Dispatchers.IO) {
            val bmp = state.filteredBitmap ?: state.sourceBitmap ?: error("কোনো নকশা লোড করা নেই")
            val doc = PdfDocument()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeName = "AutoDag_CAD_$stamp.pdf"
            val fpp = state.feetPerPx

            try {
                val page1 = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
                drawCadSheetPage(page1.canvas, state, bmp, fpp)
                doc.finishPage(page1)

                if (state.plots.isNotEmpty()) {
                    AutoDagExportHelper.drawReportTablePages(doc, state, fpp)
                }

                val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val cacheFile = File(cacheDir, safeName)
                FileOutputStream(cacheFile).use { fos -> doc.writeTo(fos) }

                val savedLocation = AutoDagExportHelper.copyToDownloads(context, cacheFile, safeName)
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    cacheFile,
                )

                HybridPdfExportResult(
                    fileName = safeName,
                    exportKind = HybridExportKind.LOSSLESS_TILED,
                    effectiveDpi = 200,
                    outputWidthPx = PAGE_W,
                    outputHeightPx = PAGE_H,
                    fileSizeBytes = cacheFile.length(),
                    savedLocationLabel = savedLocation,
                    shareUri = shareUri,
                )
            } finally {
                doc.close()
            }
        }

    private fun drawCadSheetPage(canvas: Canvas, state: AutoDagUiState, bmp: Bitmap, fpp: Double) {
        val ps = state.printSettings
        canvas.drawColor(Color.WHITE)

        val navy = Color.parseColor("#0A2447")
        val green = Color.parseColor("#00A66C")
        val slate = Color.parseColor("#475569")
        val borderLight = Color.parseColor("#CBD5E1")

        // Double CAD Border Frame
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = navy; style = Paint.Style.STROKE; strokeWidth = 5f
        }
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155"); style = Paint.Style.STROKE; strokeWidth = 2f
        }
        val m = 42f
        canvas.drawRect(m, m, PAGE_W - m, PAGE_H - m, outerPaint)
        canvas.drawRect(m + 12f, m + 12f, PAGE_W - m - 12f, PAGE_H - m - 12f, innerPaint)

        // Title Block Box
        val tbLeft = m + 12f
        val tbTop = m + 12f
        val tbRight = PAGE_W - m - 12f
        val tbBottom = tbTop + 178f
        canvas.drawRect(tbLeft, tbTop, tbRight, tbBottom, Paint().apply { color = Color.parseColor("#F8FAFC") })
        canvas.drawLine(tbLeft, tbBottom, tbRight, tbBottom, outerPaint)

        val barPaint = Paint().apply { color = navy }
        canvas.drawRect(tbLeft, tbTop, tbLeft + 14f, tbBottom, barPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = navy; textSize = 38f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = slate; textSize = 23f }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy; textSize = 21f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

        canvas.drawText("ডিজিটাল সার্ভে প্রতিবেদন  •  ${state.sessionTitle}", tbLeft + 34f, tbTop + 56f, titlePaint)
        val infoLine = buildList {
            if (state.mouzaName.isNotBlank()) add("মৌজা: ${state.mouzaName}")
            if (state.ownerName.isNotBlank()) add("মালিক: ${state.ownerName}")
            add("মোট দাগ: ${AutoDagFormatter.formatNumber(state.plots.size)}টি")
        }.joinToString("   |   ")
        canvas.drawText(infoLine, tbLeft + 34f, tbTop + 102f, subPaint)

        val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date())
        canvas.drawText(
            "স্কেল: ১:${AutoDagFormatter.formatNumber(state.effectiveRfDenominator)} (${state.scalePreset.labelBn})   •   তারিখ: $dateStr",
            tbLeft + 34f, tbTop + 144f, metaPaint,
        )

        // North Arrow inside header right
        if (ps.showNorthArrow) {
            drawNorthArrow(canvas, tbRight - 90f, tbTop + 90f, 52f)
        }

        // Map viewport bounds
        val mapLeft = tbLeft + 24f
        val mapTop = tbBottom + 24f
        val mapRight = tbRight - 24f
        val legendHeight = if (ps.showLegendTable && state.plots.isNotEmpty()) 260f else 0f
        val noteHeight = if (ps.reportNote.isNotBlank()) 64f else 0f
        val mapBottom = PAGE_H - m - 12f - 84f - legendHeight - noteHeight

        val availW = (mapRight - mapLeft).coerceAtLeast(100f)
        val availH = (mapBottom - mapTop).coerceAtLeast(200f)

        val crop = computeCropRect(state, bmp.width, bmp.height)
        val fitScale = min(availW / crop.width, availH / crop.height)
        val drawW = crop.width * fitScale
        val drawH = crop.height * fitScale
        val ox = mapLeft + (availW - drawW) * 0.5f
        val oy = mapTop + (availH - drawH) * 0.5f

        val mapBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderLight; style = Paint.Style.STROKE; strokeWidth = 2.5f
        }
        canvas.drawRect(ox - 2f, oy - 2f, ox + drawW + 2f, oy + drawH + 2f, mapBorderPaint)

        // Draw cropped bitmap + clipped overlays
        canvas.save()
        canvas.clipRect(ox, oy, ox + drawW, oy + drawH)
        val srcRect = android.graphics.Rect(
            crop.left.toInt().coerceIn(0, bmp.width - 1),
            crop.top.toInt().coerceIn(0, bmp.height - 1),
            (crop.left + crop.width).toInt().coerceIn(1, bmp.width),
            (crop.top + crop.height).toInt().coerceIn(1, bmp.height),
        )
        canvas.drawBitmap(bmp, srcRect, RectF(ox, oy, ox + drawW, oy + drawH), Paint(Paint.FILTER_BITMAP_FLAG))

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 4.2f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        }
        val diagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.8f; pathEffect = DashPathEffect(floatArrayOf(14f, 9f), 0f)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE; color = Color.WHITE
        }

        val lengthUnit = state.displaySettings.lengthUnit
        val areaUnit = state.displaySettings.areaUnit
        val mapX: (Float) -> Float = { ix -> ox + (ix - crop.left) * fitScale }
        val mapY: (Float) -> Float = { iy -> oy + (iy - crop.top) * fitScale }

        state.plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            val path = Path().apply {
                moveTo(mapX(plot.points[0].x), mapY(plot.points[0].y))
                for (i in 1 until plot.points.size) lineTo(mapX(plot.points[i].x), mapY(plot.points[i].y))
                close()
            }
            fillPaint.color = Color.argb(
                ((state.displaySettings.fillAlphaPercent / 100f) * 255f).toInt().coerceIn(25, 160),
                Color.red(plot.colorArgb), Color.green(plot.colorArgb), Color.blue(plot.colorArgb),
            )
            canvas.drawPath(path, fillPaint)
            strokePaint.color = plot.colorArgb
            canvas.drawPath(path, strokePaint)

            if (ps.showDiagonals || plot.showDiagonals) {
                diagPaint.color = Color.parseColor("#0284C7")
                plot.triangulationIndices().forEach { (i1, i2) ->
                    val a = plot.points[i1]; val b = plot.points[i2]
                    val ax = mapX(a.x); val ay = mapY(a.y); val bx = mapX(b.x); val by = mapY(b.y)
                    canvas.drawLine(ax, ay, bx, by, diagPaint)
                    val ft = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                    val txt = AutoDagFormatter.formatLength(ft, lengthUnit)
                    labelPaint.textSize = 18f; labelPaint.color = Color.parseColor("#0369A1")
                    haloPaint.textSize = 18f; haloPaint.strokeWidth = 5f
                    canvas.drawText(txt, (ax + bx) * 0.5f, (ay + by) * 0.5f, haloPaint)
                    canvas.drawText(txt, (ax + bx) * 0.5f, (ay + by) * 0.5f, labelPaint)
                }
            }

            plot.edgeLengthsFeet(fpp).forEachIndexed { idx, ft ->
                val a = plot.points[idx]; val b = plot.points[(idx + 1) % plot.points.size]
                val ax = mapX(a.x); val ay = mapY(a.y); val bx = mapX(b.x); val by = mapY(b.y)
                if (hypot(bx - ax, by - ay) < 42f) return@forEachIndexed
                val txt = AutoDagFormatter.formatLength(ft, lengthUnit)
                labelPaint.textSize = 20f; labelPaint.color = plot.colorArgb
                haloPaint.textSize = 20f; haloPaint.strokeWidth = 5.5f
                canvas.drawText(txt, (ax + bx) * 0.5f, (ay + by) * 0.5f, haloPaint)
                canvas.drawText(txt, (ax + bx) * 0.5f, (ay + by) * 0.5f, labelPaint)
            }

            val c = plot.centroid()
            val cx = mapX(c.x); val cy = mapY(c.y)
            labelPaint.textSize = 24f; haloPaint.textSize = 24f; haloPaint.strokeWidth = 6f
            labelPaint.color = plot.colorArgb
            canvas.drawText(plot.label, cx, cy - 6f, haloPaint)
            canvas.drawText(plot.label, cx, cy - 6f, labelPaint)
            val areaTxt = AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), areaUnit)
            labelPaint.color = navy
            canvas.drawText(areaTxt, cx, cy + 24f, haloPaint)
            canvas.drawText(areaTxt, cx, cy + 24f, labelPaint)
        }
        canvas.restore()

        // Mini Scale Bar at bottom-left inside map area
        if (ps.showScaleBar) {
            drawScaleBar(canvas, ox + 22f, oy + drawH - 36f, fpp, fitScale)
        }

        // Compact Legend Table
        var curY = mapBottom + 20f
        if (ps.showLegendTable && state.plots.isNotEmpty()) {
            val lLeft = mapLeft
            val lRight = mapRight
            val headBg = Paint().apply { color = navy }
            canvas.drawRect(lLeft, curY, lRight, curY + 42f, headBg)
            val hTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 21f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            canvas.drawText("দাগ নং", lLeft + 24f, curY + 29f, hTxt)
            canvas.drawText("শতক", lLeft + 340f, curY + 29f, hTxt)
            canvas.drawText("কাঠা", lLeft + 540f, curY + 29f, hTxt)
            canvas.drawText("বর্গফুট", lLeft + 740f, curY + 29f, hTxt)
            canvas.drawText("পরিসীমা", lLeft + 980f, curY + 29f, hTxt)
            curY += 42f

            val rTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); textSize = 20f }
            val lineP = Paint().apply { color = borderLight; strokeWidth = 1.2f }
            state.plots.take(4).forEachIndexed { idx, plot ->
                val sqFt = plot.areaSqFeet(fpp)
                if (idx % 2 == 1) canvas.drawRect(lLeft, curY, lRight, curY + 40f, Paint().apply { color = Color.parseColor("#F8FAFC") })
                canvas.drawCircle(lLeft + 14f, curY + 20f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plot.colorArgb })
                canvas.drawText(plot.label, lLeft + 28f, curY + 27f, rTxt)
                canvas.drawText(AutoDagFormatter.formatDecimal(sqFt / 435.6), lLeft + 340f, curY + 27f, rTxt)
                canvas.drawText(AutoDagFormatter.formatKatha(sqFt / 720.0), lLeft + 540f, curY + 27f, rTxt)
                canvas.drawText(AutoDagFormatter.formatSqFt(sqFt), lLeft + 740f, curY + 27f, rTxt)
                canvas.drawText(AutoDagFormatter.formatLength(plot.perimeterFeet(fpp), lengthUnit), lLeft + 980f, curY + 27f, rTxt)
                canvas.drawLine(lLeft, curY + 40f, lRight, curY + 40f, lineP)
                curY += 40f
            }
            if (state.plots.size > 4) {
                canvas.drawText("(+ আরও ${AutoDagFormatter.formatNumber(state.plots.size - 4)}টি দাগ পরবর্তী পৃষ্ঠায়)", lLeft + 24f, curY + 26f, subPaint)
            }
        }

        if (ps.reportNote.isNotBlank()) {
            val nY = PAGE_H - m - 118f
            canvas.drawText("মন্তব্য: ${ps.reportNote}", mapLeft, nY, subPaint)
        }

        // Footer Strip
        val footY = PAGE_H - m - 74f
        canvas.drawRect(tbLeft, footY, tbRight, PAGE_H - m - 12f, Paint().apply { color = Color.parseColor("#E6F7F1") })
        val totP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = green; textSize = 25f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        canvas.drawText(
            "মোট জমি: ${AutoDagFormatter.formatArea(state.totalSqFeet, areaUnit)}   •   শতক: ${AutoDagFormatter.formatDecimal(state.totalDecimal)}   •   কাঠা: ${AutoDagFormatter.formatKatha(state.totalKatha)}",
            tbLeft + 28f, footY + 40f, totP,
        )
    }

    private fun drawNorthArrow(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447"); style = Paint.Style.STROKE; strokeWidth = 3f }
        canvas.drawCircle(cx, cy, r, ring)
        val nPath = Path().apply { moveTo(cx, cy - r + 14f); lineTo(cx - 12f, cy + 4f); lineTo(cx, cy - 4f); close() }
        val nPath2 = Path().apply { moveTo(cx, cy - r + 14f); lineTo(cx + 12f, cy + 4f); lineTo(cx, cy - 4f); close() }
        canvas.drawPath(nPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626") })
        canvas.drawPath(nPath2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447") })
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A2447"); textSize = 18f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("উ", cx, cy + r - 10f, txt)
    }

    private fun drawScaleBar(canvas: Canvas, x: Float, y: Float, fpp: Double, fitScale: Float) {
        val feetPerCanvasPx = fpp / fitScale.coerceAtLeast(0.01f)
        val targetFt = listOf(10.0, 20.0, 50.0, 66.0, 100.0, 165.0, 330.0, 660.0)
            .firstOrNull { (it / feetPerCanvasPx) in 80.0..280.0 } ?: 100.0
        val barW = (targetFt / feetPerCanvasPx).toFloat().coerceIn(70f, 300f)
        canvas.drawRoundRect(RectF(x - 10f, y - 28f, x + barW + 10f, y + 18f), 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 255, 255, 255) })
        val pDark = Paint().apply { color = Color.parseColor("#0A2447") }
        val pLight = Paint().apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f }
        val seg = barW / 4f
        for (i in 0 until 4) {
            val sx = x + i * seg
            if (i % 2 == 0) canvas.drawRect(sx, y, sx + seg, y + 10f, pDark)
            else {
                canvas.drawRect(sx, y, sx + seg, y + 10f, pLight)
                canvas.drawRect(sx, y, sx + seg, y + 10f, Paint().apply { color = Color.parseColor("#0A2447"); style = Paint.Style.STROKE; strokeWidth = 1.5f })
            }
        }
        val lbl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447"); textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        canvas.drawText("০", x, y - 6f, lbl)
        lbl.textAlign = Paint.Align.RIGHT
        canvas.drawText("${AutoDagFormatter.formatNumber(targetFt.toInt())} ফুট", x + barW, y - 6f, lbl)
    }
}
