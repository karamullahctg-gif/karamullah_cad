package com.example.ui.autodag

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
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
import kotlin.math.min

/**
 * Generates high-resolution A4 PDF reports for Auto Dag sessions:
 * - Page 1: Full annotated Mouza sheet with detected plots, edge lengths & Bengali labels.
 * - Page 2+: Detailed plot table (দাগ নং, শতক, কাঠা, বর্গফুট, পরিসীমা ও বাহুর মাপ).
 * Saves to Downloads and exposes a FileProvider URI for safe WhatsApp / generic sharing.
 */
object AutoDagExportHelper {

    private const val PAGE_W = 1654 // A4 @ ~200 DPI
    private const val PAGE_H = 2339

    suspend fun exportPdf(context: Context, state: AutoDagUiState): HybridPdfExportResult =
        withContext(Dispatchers.IO) {
            val bmp = state.filteredBitmap ?: state.sourceBitmap ?: error("কোনো নকশা লোড করা নেই")
            val doc = PdfDocument()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeName = "AutoDag_$stamp.pdf"
            val fpp = state.feetPerPx

            try {
                // Page 1: Annotated map + summary header/footer
                val page1 = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
                drawMapPage(page1.canvas, state, bmp, fpp)
                doc.finishPage(page1)

                // Page 2+: Auto-paginated detailed report table (zero truncation)
                if (state.plots.isNotEmpty()) {
                    drawReportTablePages(doc, state, fpp)
                }

                val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val cacheFile = File(cacheDir, safeName)
                FileOutputStream(cacheFile).use { fos -> doc.writeTo(fos) }

                val savedLocation = copyToDownloads(context, cacheFile, safeName)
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

    private fun drawMapPage(
        canvas: Canvas,
        state: AutoDagUiState,
        bmp: android.graphics.Bitmap,
        fpp: Double,
    ) {
        canvas.drawColor(Color.WHITE)

        // Header bar
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447") }
        canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 150f, headerPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("নকশায় অটো দাগ — পরিমাপ রিপোর্ট", 56f, 70f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 24f
        }
        val subtitle = buildList {
            if (state.mouzaName.isNotBlank()) add("মৌজা: ${state.mouzaName}")
            if (state.ownerName.isNotBlank()) add("মালিক: ${state.ownerName}")
            add("স্কেল: ১:${AutoDagFormatter.formatNumber(state.effectiveRfDenominator)} (${state.scalePreset.labelBn})")
        }.joinToString("  •  ")
        canvas.drawText(subtitle, 56f, 118f, subPaint)

        // Image box
        val margin = 52f
        val top = 186f
        val availW = PAGE_W - margin * 2f
        val availH = PAGE_H - top - 220f
        val fitScale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
        val drawW = bmp.width * fitScale
        val drawH = bmp.height * fitScale
        val ox = margin + (availW - drawW) * 0.5f
        val oy = top + (availH - drawH) * 0.5f

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRect(ox - 2f, oy - 2f, ox + drawW + 2f, oy + drawH + 2f, borderPaint)
        canvas.drawBitmap(bmp, null, RectF(ox, oy, ox + drawW, oy + drawH), Paint(Paint.FILTER_BITMAP_FLAG))

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE
            color = Color.WHITE
        }

        val lengthUnit = state.displaySettings.lengthUnit
        val areaUnit = state.displaySettings.areaUnit
        val diagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
            pathEffect = DashPathEffect(floatArrayOf(14f, 9f), 0f)
        }

        state.plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            val path = Path().apply {
                val p0 = plot.points[0]
                moveTo(ox + p0.x * fitScale, oy + p0.y * fitScale)
                for (i in 1 until plot.points.size) {
                    val p = plot.points[i]
                    lineTo(ox + p.x * fitScale, oy + p.y * fitScale)
                }
                close()
            }
            fillPaint.color = Color.argb(
                ((state.displaySettings.fillAlphaPercent / 100f) * 255f).toInt().coerceIn(0, 180),
                Color.red(plot.colorArgb),
                Color.green(plot.colorArgb),
                Color.blue(plot.colorArgb),
            )
            canvas.drawPath(path, fillPaint)
            strokePaint.color = plot.colorArgb
            canvas.drawPath(path, strokePaint)

            if (plot.showDiagonals) {
                diagPaint.color = plot.colorArgb
                plot.triangulationIndices().forEach { (i1, i2) ->
                    if (i1 in plot.points.indices && i2 in plot.points.indices) {
                        val a = plot.points[i1]
                        val b = plot.points[i2]
                        val ax = ox + a.x * fitScale
                        val ay = oy + a.y * fitScale
                        val bx = ox + b.x * fitScale
                        val by = oy + b.y * fitScale
                        canvas.drawLine(ax, ay, bx, by, diagPaint)
                        val ft = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                        val dTxt = AutoDagFormatter.formatLength(ft, lengthUnit)
                        val mx = (ax + bx) * 0.5f
                        val my = (ay + by) * 0.5f
                        labelPaint.textSize = 17f
                        labelPaint.color = Color.parseColor("#0A2447")
                        haloPaint.textSize = 17f
                        haloPaint.strokeWidth = 4.5f
                        canvas.drawText(dTxt, mx, my, haloPaint)
                        canvas.drawText(dTxt, mx, my, labelPaint)
                    }
                }
            }

            if (state.displaySettings.showEdgeLengths) {
                val c = plot.centroid()
                val scx = ox + c.x * fitScale
                val scy = oy + c.y * fitScale
                val edges = plot.edgeLengthsFeet(fpp)
                edges.forEachIndexed { i, ft ->
                    val a = plot.points[i]
                    val b = plot.points[(i + 1) % plot.points.size]
                    val ax = ox + a.x * fitScale
                    val ay = oy + a.y * fitScale
                    val bx = ox + b.x * fitScale
                    val by = oy + b.y * fitScale
                    val len = hypot(bx - ax, by - ay)
                    if (len < 42f) return@forEachIndexed
                    val txt = AutoDagFormatter.formatLength(ft, lengthUnit)
                    labelPaint.textSize = 20f
                    labelPaint.color = plot.colorArgb
                    haloPaint.textSize = 20f
                    haloPaint.strokeWidth = 5f
                    val mx = (ax + bx) * 0.5f
                    val my = (ay + by) * 0.5f
                    var nx = -(by - ay) / len
                    var ny = (bx - ax) / len
                    if ((mx - scx) * nx + (my - scy) * ny < 0f) {
                        nx = -nx
                        ny = -ny
                    }
                    val lx = mx + nx * 16f
                    val ly = my + ny * 16f + 6f
                    canvas.drawText(txt, lx, ly, haloPaint)
                    canvas.drawText(txt, lx, ly, labelPaint)
                }
            }

            val c = plot.centroid()
            val cx = ox + c.x * fitScale
            val cy = oy + c.y * fitScale
            labelPaint.textSize = 24f
            haloPaint.textSize = 24f
            haloPaint.strokeWidth = 6f
            labelPaint.color = plot.colorArgb
            canvas.drawText(plot.label, cx, cy - 6f, haloPaint)
            canvas.drawText(plot.label, cx, cy - 6f, labelPaint)
            val areaTxt = AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), areaUnit)
            labelPaint.color = Color.parseColor("#0A2447")
            canvas.drawText(areaTxt, cx, cy + 24f, haloPaint)
            canvas.drawText(areaTxt, cx, cy + 24f, labelPaint)
        }

        // Tape measurement overlay (if active)
        if (state.tapePoints.isNotEmpty()) {
            val tapeLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#EA580C")
                style = Paint.Style.STROKE
                strokeWidth = 4f
                strokeCap = Paint.Cap.ROUND
            }
            val tapeDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#EA580C")
                style = Paint.Style.FILL
            }
            for (i in 0 until state.tapePoints.lastIndex) {
                val a = state.tapePoints[i]
                val b = state.tapePoints[i + 1]
                val ax = ox + a.x * fitScale
                val ay = oy + a.y * fitScale
                val bx = ox + b.x * fitScale
                val by = oy + b.y * fitScale
                canvas.drawLine(ax, ay, bx, by, tapeLinePaint)
                val ft = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) * fpp
                val tTxt = AutoDagFormatter.formatLength(ft, lengthUnit)
                labelPaint.textSize = 19f
                labelPaint.color = Color.parseColor("#C2410C")
                haloPaint.textSize = 19f
                haloPaint.strokeWidth = 5f
                canvas.drawText(tTxt, (ax + bx) * 0.5f, (ay + by) * 0.5f - 6f, haloPaint)
                canvas.drawText(tTxt, (ax + bx) * 0.5f, (ay + by) * 0.5f - 6f, labelPaint)
            }
            state.tapePoints.forEach { pt ->
                canvas.drawCircle(ox + pt.x * fitScale, oy + pt.y * fitScale, 7f, tapeDotPaint)
            }
        }

        // Footer summary strip
        val footY = PAGE_H - 165f
        val footBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F1F5F9") }
        canvas.drawRoundRect(RectF(margin, footY, PAGE_W - margin, PAGE_H - 52f), 18f, 18f, footBg)

        val sumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A2447")
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(
            "চিহ্নিত দাগ: ${AutoDagFormatter.formatNumber(state.plots.size)}টি   |   মোট জমি: ${AutoDagFormatter.formatDecimal(state.totalDecimal)} শতক",
            margin + 32f,
            footY + 48f,
            sumPaint,
        )
        val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 23f
        }
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date())
        val tapeNote = if (state.tapePoints.size >= 2) {
            "  •  ফিতা: ${AutoDagFormatter.formatLength(state.tapeTotalFeet, lengthUnit)}"
        } else ""
        canvas.drawText(
            "কাঠা: ${AutoDagFormatter.formatKatha(state.totalKatha)}  •  বর্গফুট: ${AutoDagFormatter.formatSqFt(state.totalSqFeet)}$tapeNote  •  তারিখ: $dateStr",
            margin + 32f,
            footY + 88f,
            detailPaint,
        )
    }

    internal fun drawReportTablePages(doc: PdfDocument, state: AutoDagUiState, fpp: Double) {
        val lengthUnit = state.displaySettings.lengthUnit
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A2447")
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerBg = Paint().apply { color = Color.parseColor("#0A2447") }
        val colPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rowText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#132033")
            textSize = 21f
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 19f
            textAlign = Paint.Align.RIGHT
        }
        val altBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val linePaint = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 1.5f }

        var pageNum = 2
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
        var canvas = page.canvas

        fun drawTableHeader(c: Canvas, pNum: Int) {
            c.drawColor(Color.WHITE)
            val heading = if (pNum == 2) "বিস্তারিত দাগ ও বাহুর তালিকা" else "বিস্তারিত দাগ ও বাহুর তালিকা (চলমান)"
            c.drawText(heading, 56f, 92f, titlePaint)
            c.drawText("পৃষ্ঠা ${AutoDagFormatter.formatNumber(pNum)}", PAGE_W - 56f, 92f, footerPaint)
            c.drawRect(56f, 130f, PAGE_W - 56f, 192f, headerBg)
            c.drawText("দাগ নং", 72f, 170f, colPaint)
            c.drawText("শতক", 290f, 170f, colPaint)
            c.drawText("কাঠা", 455f, 170f, colPaint)
            c.drawText("বর্গফুট", 620f, 170f, colPaint)
            c.drawText("পরিসীমা", 805f, 170f, colPaint)
            c.drawText("বাহুসমূহ (${lengthUnit.labelBn})", 1000f, 170f, colPaint)
        }

        drawTableHeader(canvas, pageNum)
        var y = 236f
        val maxEdgeWidth = (PAGE_W - 72f) - 1000f
        val lineHeight = 30f
        val bottomLimit = PAGE_H - 120f

        state.plots.forEachIndexed { idx, plot ->
            val areaSqFt = plot.areaSqFeet(fpp)
            val allEdges = plot.edgeLengthsFeet(fpp).map { AutoDagFormatter.formatLength(it, lengthUnit) }
            val edgeLines = wrapItems(allEdges, rowText, maxEdgeWidth)
            val rowH = maxOf(56f, edgeLines.size * lineHeight + 24f)

            if (y + rowH > bottomLimit) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                canvas = page.canvas
                drawTableHeader(canvas, pageNum)
                y = 236f
            }

            if (idx % 2 == 1) canvas.drawRect(56f, y - 32f, PAGE_W - 56f, y - 32f + rowH, altBg)
            canvas.drawText(plot.label, 72f, y, rowText)
            canvas.drawText(AutoDagFormatter.formatDecimal(areaSqFt / 435.6), 290f, y, rowText)
            canvas.drawText(AutoDagFormatter.formatKatha(areaSqFt / 720.0), 455f, y, rowText)
            canvas.drawText(AutoDagFormatter.formatSqFt(areaSqFt), 620f, y, rowText)
            canvas.drawText(AutoDagFormatter.formatLength(plot.perimeterFeet(fpp), lengthUnit), 805f, y, rowText)
            edgeLines.forEachIndexed { lIdx, line ->
                canvas.drawText(line, 1000f, y + lIdx * lineHeight, rowText)
            }
            val rowBottom = y - 32f + rowH
            canvas.drawLine(56f, rowBottom, PAGE_W - 56f, rowBottom, linePaint)
            y = rowBottom + 32f
        }

        // Ensure Total row fits on current page
        if (y + 64f > bottomLimit) {
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            canvas = page.canvas
            drawTableHeader(canvas, pageNum)
            y = 236f
        }

        val totBg = Paint().apply { color = Color.parseColor("#E6F7F1") }
        canvas.drawRect(56f, y - 30f, PAGE_W - 56f, y + 30f, totBg)
        val totPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#008F63")
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("মোট (${AutoDagFormatter.formatNumber(state.plots.size)}টি)", 72f, y + 9f, totPaint)
        canvas.drawText(AutoDagFormatter.formatDecimal(state.totalDecimal), 290f, y + 9f, totPaint)
        canvas.drawText(AutoDagFormatter.formatKatha(state.totalKatha), 455f, y + 9f, totPaint)
        canvas.drawText(AutoDagFormatter.formatSqFt(state.totalSqFeet), 620f, y + 9f, totPaint)
        doc.finishPage(page)
    }

    private fun wrapItems(items: List<String>, paint: Paint, maxWidth: Float): List<String> {
        if (items.isEmpty()) return listOf("-")
        val lines = mutableListOf<String>()
        var current = ""
        items.forEach { token ->
            val candidate = if (current.isEmpty()) token else "$current, $token"
            if (current.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                lines.add("$current,")
                current = token
            } else {
                current = candidate
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }

    internal fun copyToDownloads(context: Context, src: File, displayName: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/KaramullahCad")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { inp -> inp.copyTo(out) }
                }
                "Downloads/KaramullahCad/$displayName"
            } else {
                src.absolutePath
            }
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "KaramullahCad",
            ).apply { mkdirs() }
            val dst = File(dir, displayName)
            src.copyTo(dst, overwrite = true)
            "Downloads/KaramullahCad/$displayName"
        }
    }

    fun sharePdf(context: Context, shareUri: Uri, targetPackage: String? = null) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!targetPackage.isNullOrBlank()) setPackage(targetPackage)
        }
        try {
            val chooser = if (targetPackage.isNullOrBlank()) {
                Intent.createChooser(intent, "PDF শেয়ার করুন")
            } else {
                intent
            }
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                if (targetPackage == "com.whatsapp") "WhatsApp ইনস্টল করা নেই" else "শেয়ার করার অ্যাপ পাওয়া যায়নি",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    suspend fun shareCsv(context: Context, state: AutoDagUiState) {
        val fpp = state.feetPerPx
        val lengthUnit = state.displaySettings.lengthUnit
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val csvFile = withContext(Dispatchers.IO) {
            val sb = StringBuilder()
            sb.append('\uFEFF') // UTF-8 BOM for proper Bengali rendering in Excel
            sb.appendLine("দাগ নং,শতক,কাঠা,বিঘা,বর্গফুট,পরিসীমা,বাহুসমূহ")
            state.plots.forEach { plot ->
                val sqFt = plot.areaSqFeet(fpp)
                val edges = plot.edgeLengthsFeet(fpp)
                    .joinToString(" | ") { AutoDagFormatter.formatLength(it, lengthUnit) }
                sb.appendLine(
                    listOf(
                        plot.label,
                        String.format(Locale.US, "%.2f", sqFt / 435.6),
                        String.format(Locale.US, "%.2f", sqFt / 720.0),
                        String.format(Locale.US, "%.3f", sqFt / 14400.0),
                        String.format(Locale.US, "%.1f", sqFt),
                        AutoDagFormatter.formatLength(plot.perimeterFeet(fpp), lengthUnit),
                        edges,
                    ).joinToString(",") { csvEscape(it) }
                )
            }
            sb.appendLine(
                listOf(
                    "মোট (${state.plots.size}টি)",
                    String.format(Locale.US, "%.2f", state.totalDecimal),
                    String.format(Locale.US, "%.2f", state.totalKatha),
                    String.format(Locale.US, "%.3f", state.totalSqFeet / 14400.0),
                    String.format(Locale.US, "%.1f", state.totalSqFeet),
                    "",
                    "",
                ).joinToString(",") { csvEscape(it) }
            )
            val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
            File(cacheDir, "AutoDag_$stamp.csv").apply { writeText(sb.toString(), Charsets.UTF_8) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", csvFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            val chooser = Intent.createChooser(intent, "CSV / এক্সেল রিপোর্ট শেয়ার করুন").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "শেয়ার করার অ্যাপ পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
