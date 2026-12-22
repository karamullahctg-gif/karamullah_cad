package com.example.ui.surveytools

import android.content.Context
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
import com.example.ui.autodag.AutoDagExportHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SurveyPdfReportPayload(
    val tool: SurveyToolId,
    val title: String,
    val mouza: String = "",
    val dagOrKhatian: String = "",
    val totalSqFeet: Double,
    val inputSummaryLines: List<Pair<String, String>>,
    val tableHeaders: List<String> = emptyList(),
    val tableRows: List<List<String>> = emptyList(),
    val note: String = "",
    val drawDiagram: ((Canvas, RectF) -> Unit)? = null,
)

/**
 * Generates clean A4 PDF reports for all 9 Shape & Area and Land Division tools,
 * saving to Downloads/KaramullahCad and returning a FileProvider share URI.
 */
object SurveyPdfExporter {

    private const val PAGE_W = 1240 // A4 @ 150 DPI
    private const val PAGE_H = 1754

    suspend fun exportReport(
        context: Context,
        payload: SurveyPdfReportPayload,
    ): HybridPdfExportResult = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName = "Survey_${payload.tool.id}_$stamp.pdf"
        val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cacheFile = File(cacheDir, safeName)

        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
            drawReportPage(page.canvas, payload)
            doc.finishPage(page)
            FileOutputStream(cacheFile).use { fos -> doc.writeTo(fos) }

            val savedLocation = AutoDagExportHelper.copyToDownloads(context, cacheFile, safeName)
            val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)

            HybridPdfExportResult(
                fileName = safeName,
                exportKind = HybridExportKind.LOSSLESS_TILED,
                effectiveDpi = 150,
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

    private fun drawReportPage(canvas: Canvas, payload: SurveyPdfReportPayload) {
        val navy = Color.parseColor("#0A2447")
        val green = Color.parseColor("#008F63")
        val slate = Color.parseColor("#475569")
        val softBg = Color.parseColor("#F8FAFC")
        val border = Color.parseColor("#CBD5E1")
        val m = 44f

        canvas.drawColor(Color.WHITE)
        canvas.drawRect(m, m, PAGE_W - m, PAGE_H - m, Paint().apply { color = navy; style = Paint.Style.STROKE; strokeWidth = 4f })
        canvas.drawRect(m + 10f, m + 10f, PAGE_W - m - 10f, PAGE_H - m - 10f, Paint().apply { color = border; style = Paint.Style.STROKE; strokeWidth = 1.5f })

        val tbL = m + 10f; val tbR = PAGE_W - m - 10f; val tbT = m + 10f
        canvas.drawRect(tbL, tbT, tbR, tbT + 148f, Paint().apply { color = softBg })
        canvas.drawRect(tbL, tbT, tbL + 12f, tbT + 148f, Paint().apply { color = green })
        canvas.drawLine(tbL, tbT + 148f, tbR, tbT + 148f, Paint().apply { color = navy; strokeWidth = 3f })

        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy; textSize = 32f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = slate; textSize = 18f }
        val boldP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy; textSize = 19f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date())

        canvas.drawText(payload.title.ifBlank { payload.tool.titleBn }, tbL + 28f, tbT + 50f, titleP)
        val metaLine = buildList {
            add("টুল: ${payload.tool.titleBn}")
            if (payload.mouza.isNotBlank()) add("মৌজা: ${payload.mouza}")
            if (payload.dagOrKhatian.isNotBlank()) add("দাগ/খতিয়ান: ${payload.dagOrKhatian}")
        }.joinToString("  •  ")
        canvas.drawText(metaLine, tbL + 28f, tbT + 88f, subP)
        canvas.drawText("তারিখ: $dateStr", tbL + 28f, tbT + 122f, subP)

        var curY = tbT + 174f

        // Optional 2D Diagram Box
        payload.drawDiagram?.let { drawer ->
            val rect = RectF(tbL + 26f, curY, tbR - 26f, curY + 290f)
            canvas.drawRoundRect(rect, 12f, 12f, Paint().apply { color = softBg })
            canvas.drawRoundRect(rect, 12f, 12f, Paint().apply { color = border; style = Paint.Style.STROKE; strokeWidth = 1.5f })
            drawer(canvas, rect)
            curY += 316f
        }

        // Primary multi-unit summary banner
        val sq = payload.totalSqFeet.coerceAtLeast(0.0)
        canvas.drawRoundRect(RectF(tbL + 26f, curY, tbR - 26f, curY + 114f), 12f, 12f, Paint().apply { color = Color.parseColor("#E6F7F1") })
        val bigGreen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = green; textSize = 30f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        canvas.drawText(
            "মোট ক্ষেত্রফল: ${SurveyMathEngine.formatArea(sq, SurveyAreaUnit.DECIMAL)}",
            tbL + 50f, curY + 46f, bigGreen,
        )
        canvas.drawText(
            "কাঠা: ${SurveyMathEngine.formatNum(sq / 720.0, 2)}  •  বিঘা: ${SurveyMathEngine.formatNum(sq / 14400.0, 3)}  •  একর: ${SurveyMathEngine.formatNum(sq / 43560.0, 3)}  •  বর্গফুট: ${SurveyMathEngine.formatNum(sq, 1)}  •  বর্গমিটার: ${SurveyMathEngine.formatNum(sq / 10.7639104, 1)}",
            tbL + 50f, curY + 86f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy; textSize = 16.5f },
        )
        curY += 138f

        // Input summary key-value block
        if (payload.inputSummaryLines.isNotEmpty()) {
            canvas.drawText("ইনপুট পরিমাপসমূহ", tbL + 26f, curY + 20f, boldP)
            curY += 34f
            val rowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); textSize = 17.5f }
            val lineP = Paint().apply { color = border; strokeWidth = 1f }
            payload.inputSummaryLines.take(12).forEachIndexed { idx, (k, v) ->
                if (idx % 2 == 1) canvas.drawRect(tbL + 26f, curY, tbR - 26f, curY + 34f, Paint().apply { color = softBg })
                canvas.drawText(k, tbL + 40f, curY + 23f, rowP)
                canvas.drawText(v, tbL + 380f, curY + 23f, boldP.apply { textSize = 17.5f })
                canvas.drawLine(tbL + 26f, curY + 34f, tbR - 26f, curY + 34f, lineP)
                curY += 34f
            }
            curY += 22f
        }

        // Dynamic table (for Multi-Triangle, Ratio, Share, Road, Khata)
        if (payload.tableHeaders.isNotEmpty() && payload.tableRows.isNotEmpty()) {
            val tableW = (tbR - 26f) - (tbL + 26f)
            val colCount = payload.tableHeaders.size
            val colW = tableW / colCount.toFloat()
            canvas.drawRect(tbL + 26f, curY, tbR - 26f, curY + 42f, Paint().apply { color = navy })
            val hP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 17f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
            payload.tableHeaders.forEachIndexed { idx, h ->
                canvas.drawText(h, tbL + 38f + idx * colW, curY + 27f, hP)
            }
            curY += 42f
            val rP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); textSize = 16.5f }
            val maxRows = ((PAGE_H - m - 165f - curY) / 36f).toInt().coerceAtLeast(1)
            payload.tableRows.take(maxRows).forEachIndexed { rIdx, row ->
                if (rIdx % 2 == 1) canvas.drawRect(tbL + 26f, curY, tbR - 26f, curY + 36f, Paint().apply { color = softBg })
                row.forEachIndexed { cIdx, cell ->
                    if (cIdx < colCount) canvas.drawText(cell, tbL + 38f + cIdx * colW, curY + 24f, rP)
                }
                canvas.drawLine(tbL + 26f, curY + 36f, tbR - 26f, curY + 36f, Paint().apply { color = border; strokeWidth = 1f })
                curY += 36f
            }
        }

        if (payload.note.isNotBlank()) {
            canvas.drawText("নোট: ${payload.note}", tbL + 26f, PAGE_H - m - 140f, subP)
        }

        // Signature row
        val sigY = PAGE_H - m - 64f
        val sigLine = Paint().apply { color = navy; strokeWidth = 1.8f }
        val sigTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy; textSize = 16.5f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        canvas.drawLine(tbL + 40f, sigY - 22f, tbL + 320f, sigY - 22f, sigLine)
        canvas.drawText("সার্ভেয়ার / আমিনের স্বাক্ষর", tbL + 180f, sigY, sigTxt)
        canvas.drawLine(tbR - 320f, sigY - 22f, tbR - 40f, sigY - 22f, sigLine)
        canvas.drawText("মালিক / প্রতিনিধির স্বাক্ষর", tbR - 180f, sigY, sigTxt)
    }

    /** Helper to draw a simple annotated polygon/quad/triangle diagram inside a PDF RectF. */
    fun drawPolygonOnPdf(
        canvas: Canvas,
        box: RectF,
        pointsNorm: List<Pair<Float, Float>>,
        edgeLabels: List<String>,
        diagLabel: String? = null,
        diagIndices: Pair<Int, Int>? = null,
    ) {
        if (pointsNorm.size < 3) return
        val pad = 42f
        val minX = pointsNorm.minOf { it.first }; val maxX = pointsNorm.maxOf { it.first }
        val minY = pointsNorm.minOf { it.second }; val maxY = pointsNorm.maxOf { it.second }
        val spanX = (maxX - minX).coerceAtLeast(0.01f)
        val spanY = (maxY - minY).coerceAtLeast(0.01f)
        val scale = minOf((box.width() - pad * 2f) / spanX, (box.height() - pad * 2f) / spanY)
        val ox = box.centerX() - (minX + maxX) * 0.5f * scale
        val oy = box.centerY() - (minY + maxY) * 0.5f * scale
        val pts = pointsNorm.map { (ox + it.first * scale) to (oy + it.second * scale) }

        val path = Path().apply {
            moveTo(pts[0].first, pts[0].second)
            for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 0, 143, 99) })
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#008F63"); style = Paint.Style.STROKE; strokeWidth = 3.5f })

        if (diagIndices != null && diagIndices.first in pts.indices && diagIndices.second in pts.indices) {
            val a = pts[diagIndices.first]; val b = pts[diagIndices.second]
            canvas.drawLine(a.first, a.second, b.first, b.second, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0077E6"); strokeWidth = 2.5f; pathEffect = DashPathEffect(floatArrayOf(10f, 7f), 0f)
            })
            if (!diagLabel.isNullOrBlank()) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0077E6"); textSize = 15f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
                canvas.drawText(diagLabel, (a.first + b.first) * 0.5f, (a.second + b.second) * 0.5f - 6f, p)
            }
        }

        val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447"); textSize = 15f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        pts.forEachIndexed { idx, a ->
            val b = pts[(idx + 1) % pts.size]
            if (idx < edgeLabels.size && edgeLabels[idx].isNotBlank()) {
                canvas.drawText(edgeLabels[idx], (a.first + b.first) * 0.5f, (a.second + b.second) * 0.5f - 5f, lblP)
            }
            canvas.drawCircle(a.first, a.second, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447") })
            canvas.drawCircle(a.first, a.second, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
    }
}
