package com.example.ui.autodag

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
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

                // Page 2: Detailed report table
                if (state.plots.isNotEmpty()) {
                    val page2 = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 2).create())
                    drawReportTablePage(page2.canvas, state, fpp)
                    doc.finishPage(page2)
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
            add("স্কেল: ${state.scalePreset.labelBn}")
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

            if (state.displaySettings.showEdgeLengths) {
                val edges = plot.edgeLengthsFeet(fpp)
                edges.forEachIndexed { i, ft ->
                    val a = plot.points[i]
                    val b = plot.points[(i + 1) % plot.points.size]
                    val ax = ox + a.x * fitScale
                    val ay = oy + a.y * fitScale
                    val bx = ox + b.x * fitScale
                    val by = oy + b.y * fitScale
                    if (hypot(bx - ax, by - ay) < 42f) return@forEachIndexed
                    val txt = AutoDagFormatter.formatFeetInch(ft)
                    labelPaint.textSize = 20f
                    labelPaint.color = plot.colorArgb
                    haloPaint.textSize = 20f
                    haloPaint.strokeWidth = 5f
                    val mx = (ax + bx) * 0.5f
                    val my = (ay + by) * 0.5f
                    canvas.drawText(txt, mx, my, haloPaint)
                    canvas.drawText(txt, mx, my, labelPaint)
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
            val areaTxt = "${AutoDagFormatter.formatDecimal(plot.areaDecimal(fpp))} শতক"
            labelPaint.color = Color.parseColor("#0A2447")
            canvas.drawText(areaTxt, cx, cy + 24f, haloPaint)
            canvas.drawText(areaTxt, cx, cy + 24f, labelPaint)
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
        canvas.drawText(
            "কাঠা: ${AutoDagFormatter.formatKatha(state.totalKatha)}  •  বর্গফুট: ${AutoDagFormatter.formatSqFt(state.totalSqFeet)}  •  তারিখ: $dateStr",
            margin + 32f,
            footY + 88f,
            detailPaint,
        )
    }

    private fun drawReportTablePage(canvas: Canvas, state: AutoDagUiState, fpp: Double) {
        canvas.drawColor(Color.WHITE)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A2447")
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("বিস্তারিত দাগ ও বাহুর তালিকা", 64f, 100f, titlePaint)

        val headerBg = Paint().apply { color = Color.parseColor("#0A2447") }
        canvas.drawRect(56f, 140f, PAGE_W - 56f, 204f, headerBg)

        val colPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("দাগ নং", 80f, 182f, colPaint)
        canvas.drawText("শতক", 340f, 182f, colPaint)
        canvas.drawText("কাঠা", 540f, 182f, colPaint)
        canvas.drawText("বর্গফুট", 740f, 182f, colPaint)
        canvas.drawText("পরিসীমা", 970f, 182f, colPaint)
        canvas.drawText("বাহুসমূহ (ফুট' ইঞ্চি\")", 1200f, 182f, colPaint)

        var y = 250f
        val rowText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#132033")
            textSize = 23f
        }
        val altBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val linePaint = Paint().apply { color = Color.parseColor("#E2E8F0"); strokeWidth = 1.5f }

        state.plots.forEachIndexed { idx, plot ->
            if (y > PAGE_H - 160f) return@forEachIndexed
            if (idx % 2 == 1) canvas.drawRect(56f, y - 34f, PAGE_W - 56f, y + 20f, altBg)
            val areaSqFt = plot.areaSqFeet(fpp)
            canvas.drawText(plot.label, 80f, y, rowText)
            canvas.drawText(AutoDagFormatter.formatDecimal(areaSqFt / 435.6), 340f, y, rowText)
            canvas.drawText(AutoDagFormatter.formatKatha(areaSqFt / 720.0), 540f, y, rowText)
            canvas.drawText(AutoDagFormatter.formatSqFt(areaSqFt), 740f, y, rowText)
            canvas.drawText(AutoDagFormatter.formatFeetInch(plot.perimeterFeet(fpp)), 970f, y, rowText)
            val edgesStr = plot.edgeLengthsFeet(fpp).take(4).joinToString(", ") { AutoDagFormatter.formatFeetInch(it) }
            canvas.drawText(edgesStr, 1200f, y, rowText)
            canvas.drawLine(56f, y + 20f, PAGE_W - 56f, y + 20f, linePaint)
            y += 58f
        }

        // Total row
        val totBg = Paint().apply { color = Color.parseColor("#E6F7F1") }
        canvas.drawRect(56f, y - 32f, PAGE_W - 56f, y + 28f, totBg)
        val totPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#008F63")
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("মোট (${AutoDagFormatter.formatNumber(state.plots.size)}টি)", 80f, y + 8f, totPaint)
        canvas.drawText(AutoDagFormatter.formatDecimal(state.totalDecimal), 340f, y + 8f, totPaint)
        canvas.drawText(AutoDagFormatter.formatKatha(state.totalKatha), 540f, y + 8f, totPaint)
        canvas.drawText(AutoDagFormatter.formatSqFt(state.totalSqFeet), 740f, y + 8f, totPaint)
    }

    private fun copyToDownloads(context: Context, src: File, displayName: String): String {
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
}
