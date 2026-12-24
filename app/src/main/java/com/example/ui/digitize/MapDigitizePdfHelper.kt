package com.example.ui.digitize

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.model.toBengaliDigits
import java.io.ByteArrayOutputStream
import kotlin.math.hypot
import kotlin.math.min

/**
 * Upgraded multi-page A4 / A3 Print Studio PDF report builder for Tool #5 (নকশা ডিজিটালাইজড):
 * - Custom header (organization, title, mouza/JL/khatian, upazila/district)
 * - Vector plot map + CAD annotations (lines, circles, text notes)
 * - Optional North Arrow, dynamic Graphic Scale Bar, Signature boxes
 * - Optional Page 2+ paginated Plot Summary Table
 */
internal object MapDigitizePdfHelper {

    fun buildPdfBytes(
        fileName: String,
        scaleLabelBn: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        printSettings: DigitizePrintSettings,
        annotations: List<DigitizeAnnotation> = emptyList(),
    ): ByteArray {
        val paper = printSettings.paper
        val doc = PdfDocument()
        val margin = 24f
        val hasMeta = printSettings.mouzaJlKhatian.isNotBlank() || printSettings.upazilaDistrict.isNotBlank()
        val headerH = if (hasMeta) 60f else 46f
        val totalDec = plots.sumOf { it.areaDecimal(feetPerPx) }
        val totalAcre = plots.sumOf { it.areaAcre(feetPerPx) }

        val template = DigitizePrintTemplate.fromId(printSettings.templateId)
        val primaryCol = Color.parseColor(template.primaryHex)
        val accentCol = Color.parseColor(template.accentHex)
        val fillCol = Color.parseColor(template.fillHex)
        val stripeCol = Color.parseColor(template.stripeHex)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryCol
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }
        val orgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryCol
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 8.6f
        }

        // ---- PAGE 1: VECTOR MAP + ANNOTATIONS + COMPASS + SCALE BAR + SIGNATURES ----
        val page1 = doc.startPage(PdfDocument.PageInfo.Builder(paper.widthPt, paper.heightPt, 1).create())
        val c1 = page1.canvas
        c1.drawColor(Color.WHITE)
        c1.drawRect(margin, margin, paper.widthPt - margin, paper.heightPt - margin, borderPaint)

        val headerMaxW = paper.widthPt - (margin + 12f) * 2f
        val org = printSettings.organizationName.ifBlank { "ডিজিটাল সার্ভে ও ল্যান্ড কনসালটেন্সি" }
        val title = printSettings.reportTitle.ifBlank { "ডিজিটালাইজড মৌজা নকশা — ${fileName.substringBeforeLast('.')}" }
        c1.drawText(ellipsizeToWidth(org, orgPaint, headerMaxW), margin + 12f, margin + 17f, orgPaint)
        c1.drawText(ellipsizeToWidth(title, titlePaint, headerMaxW), margin + 12f, margin + 31f, titlePaint)
        var metaY = margin + 42f
        if (hasMeta) {
            val metaParts = listOfNotNull(
                printSettings.mouzaJlKhatian.takeIf { it.isNotBlank() },
                printSettings.upazilaDistrict.takeIf { it.isNotBlank() },
            ).joinToString("  •  ")
            c1.drawText(ellipsizeToWidth(metaParts, subPaint, headerMaxW), margin + 12f, metaY, subPaint)
            metaY += 12f
        }
        val summaryLine = "প্লট: ${toBengaliDigits(plots.size)}টি  •  মোট: ${MapDigitizeFormatter.formatDecimal(totalDec)} শতক (${MapDigitizeFormatter.formatAcre(totalAcre)} একর)  •  স্কেল: $scaleLabelBn"
        c1.drawText(ellipsizeToWidth(summaryLine, subPaint, headerMaxW), margin + 12f, metaY, subPaint)
        c1.drawLine(margin, margin + headerH, paper.widthPt - margin, margin + headerH, borderPaint)

        val footerReserve = if (printSettings.showSignatures) 66f else 36f
        val bodyL = margin + 14f
        val bodyT = margin + headerH + 14f
        val bodyR = paper.widthPt - margin - 14f
        val bodyB = paper.heightPt - margin - footerReserve
        val bodyW = (bodyR - bodyL).coerceAtLeast(100f)
        val bodyH = (bodyB - bodyT).coerceAtLeast(100f)

        val rotDeg = ((printSettings.rotationDegrees % 360) + 360) % 360
        fun rotPt(x: Float, y: Float, maxX0: Float, maxY0: Float, minX0: Float, minY0: Float): Pair<Float, Float> {
            val rx = x - minX0
            val ry = y - minY0
            val w0 = maxX0 - minX0
            val h0 = maxY0 - minY0
            return when (rotDeg) {
                90 -> (h0 - ry) to rx
                180 -> (w0 - rx) to (h0 - ry)
                270 -> ry to (w0 - rx)
                else -> rx to ry
            }
        }

        val rawMinX = plots.minOfOrNull { p -> p.points.minOfOrNull { it.x } ?: 0f } ?: 0f
        val rawMinY = plots.minOfOrNull { p -> p.points.minOfOrNull { it.y } ?: 0f } ?: 0f
        val rawMaxX = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.x } ?: 100f } ?: 100f
        val rawMaxY = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.y } ?: 100f } ?: 100f
        val rawSpanW = (rawMaxX - rawMinX).coerceAtLeast(1f)
        val rawSpanH = (rawMaxY - rawMinY).coerceAtLeast(1f)
        val spanW = if (rotDeg == 90 || rotDeg == 270) rawSpanH else rawSpanW
        val spanH = if (rotDeg == 90 || rotDeg == 270) rawSpanW else rawSpanH
        val fitScale = min(bodyW / spanW, bodyH / spanH)
        val offX = bodyL + (bodyW - spanW * fitScale) * 0.5f
        val offY = bodyT + (bodyH - spanH * fitScale) * 0.5f

        val plotStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryCol
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
            strokeJoin = Paint.Join.ROUND
        }
        val plotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillCol
            style = Paint.Style.FILL
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 6.5f
        }

        c1.save()
        c1.clipRect(bodyL, bodyT, bodyR, bodyB)

        val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
        plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            path.reset()
            plot.points.forEachIndexed { idx, p ->
                val (rx, ry) = rotPt(p.x, p.y, rawMaxX, rawMaxY, rawMinX, rawMinY)
                val x = offX + rx * fitScale
                val y = offY + ry * fitScale
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            plot.holes.forEach { hole ->
                if (hole.size >= 3) {
                    hole.forEachIndexed { idx, p ->
                        val (rx, ry) = rotPt(p.x, p.y, rawMaxX, rawMaxY, rawMinX, rawMinY)
                        val x = offX + rx * fitScale
                        val y = offY + ry * fitScale
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                }
            }
            c1.drawPath(path, plotFill)
            c1.drawPath(path, plotStroke)

            val wPt = plot.bounds().width() * fitScale
            if (wPt >= 14f) {
                val cen = plot.centroid()
                val (rcx, rcy) = rotPt(cen.x, cen.y, rawMaxX, rawMaxY, rawMinX, rawMinY)
                val cx = offX + rcx * fitScale
                val cy = offY + rcy * fitScale
                labelPaint.textSize = (wPt * 0.24f).coerceIn(4.5f, 9f)
                c1.drawText(plot.displayNumber, cx, cy, labelPaint)
                if (printSettings.showAreaLabel && wPt >= 26f) {
                    labelPaint.textSize = (labelPaint.textSize * 0.72f).coerceAtLeast(3.8f)
                    c1.drawText(
                        MapDigitizeFormatter.formatDecimal(plot.areaDecimal(feetPerPx)),
                        cx, cy + labelPaint.textSize + 1.4f, labelPaint,
                    )
                }
            }
        }

        // Draw CAD annotations using print-safe high-contrast colors on white paper
        val annPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }
        val annTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val annHaloPaint = Paint(annTextPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            color = Color.WHITE
        }
        annotations.forEach { a ->
            val (rx1, ry1) = rotPt(a.p1.x, a.p1.y, rawMaxX, rawMaxY, rawMinX, rawMinY)
            val (rx2, ry2) = rotPt(a.p2.x, a.p2.y, rawMaxX, rawMaxY, rawMinX, rawMinY)
            val x1 = offX + rx1 * fitScale
            val y1 = offY + ry1 * fitScale
            val x2 = offX + rx2 * fitScale
            val y2 = offY + ry2 * fitScale
            val printColor = when (a.type) {
                DigitizeAnnotationType.LINE -> accentCol
                DigitizeAnnotationType.CIRCLE -> Color.parseColor("#BE185D") // Deep magenta
                DigitizeAnnotationType.TEXT -> Color.parseColor("#9A3412") // High-contrast burnt amber
            }
            annPaint.color = printColor
            annTextPaint.color = printColor
            when (a.type) {
                DigitizeAnnotationType.LINE -> {
                    c1.drawLine(x1, y1, x2, y2, annPaint)
                    val lenFt = hypot((a.p2.x - a.p1.x).toDouble(), (a.p2.y - a.p1.y).toDouble()) * feetPerPx
                    val lbl = "${MapDigitizeFormatter.formatFeet(lenFt)}'"
                    val lx = (x1 + x2) * 0.5f
                    val ly = (y1 + y2) * 0.5f - 3f
                    c1.drawText(lbl, lx, ly, annHaloPaint)
                    c1.drawText(lbl, lx, ly, annTextPaint)
                }
                DigitizeAnnotationType.CIRCLE -> {
                    val r = hypot(x2 - x1, y2 - y1).coerceAtLeast(6f)
                    c1.drawCircle(x1, y1, r, annPaint)
                }
                DigitizeAnnotationType.TEXT -> {
                    c1.drawText(a.text, x1, y1, annHaloPaint)
                    c1.drawText(a.text, x1, y1, annTextPaint)
                }
            }
        }
        c1.restore()

        if (printSettings.showNorthArrow) {
            drawNorthArrow(c1, paper.widthPt - margin - 26f, margin + headerH + 28f)
        }
        if (printSettings.showScaleBar) {
            drawScaleBar(c1, margin + 14f, paper.heightPt - margin - footerReserve + 12f, fitScale, feetPerPx)
        }
        if (printSettings.showSignatures) {
            val sigY = paper.heightPt - margin - 26f
            val lineP = Paint().apply { color = Color.parseColor("#64748B"); strokeWidth = 0.8f }
            c1.drawLine(paper.widthPt * 0.36f, sigY - 9f, paper.widthPt * 0.62f, sigY - 9f, lineP)
            val survLabel = printSettings.surveyorName.ifBlank { "সার্ভেয়ারের স্বাক্ষর" }
            c1.drawText(survLabel, paper.widthPt * 0.37f, sigY + 2f, subPaint)
            c1.drawLine(paper.widthPt * 0.68f, sigY - 9f, paper.widthPt - margin - 18f, sigY - 9f, lineP)
            c1.drawText("মালিকের স্বাক্ষর / তারিখ", paper.widthPt * 0.69f, sigY + 2f, subPaint)
        }
        val footerPaint = Paint(subPaint).apply { textSize = 7.2f }
        val maxFooterChars = ((paper.widthPt - margin * 2f - 24f) / 3.8f).toInt().coerceAtLeast(48)
        val safeFooter = if (printSettings.footerNote.length > maxFooterChars) {
            printSettings.footerNote.take(maxFooterChars - 1) + "…"
        } else {
            printSettings.footerNote
        }
        c1.drawText(safeFooter, margin + 12f, paper.heightPt - margin - 7f, footerPaint)
        doc.finishPage(page1)

        // ---- PAGE 2+: OPTIONAL SUMMARY AREA TABLE ----
        if (printSettings.showSummaryTable && plots.isNotEmpty()) {
            subPaint.textSize = 8.6f
            val rowH = 19f
            val tableTop = margin + headerH + 18f
            val tableBottom = paper.heightPt - margin - 24f
            val rowsPerPage = ((tableBottom - tableTop - 22f) / rowH).toInt().coerceAtLeast(10)
            val chunks = plots.chunked(rowsPerPage)

            chunks.forEachIndexed { pageIdx, chunk ->
                val pNum = pageIdx + 2
                val page = doc.startPage(PdfDocument.PageInfo.Builder(paper.widthPt, paper.heightPt, pNum).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                c.drawRect(margin, margin, paper.widthPt - margin, paper.heightPt - margin, borderPaint)
                val pageHeader = "প্লট সারণি ও জমির হিসাব (পৃষ্ঠা ${toBengaliDigits(pNum)}) — $org"
                c.drawText(ellipsizeToWidth(pageHeader, orgPaint, headerMaxW), margin + 12f, margin + 22f, orgPaint)
                c.drawLine(margin, margin + headerH, paper.widthPt - margin, margin + headerH, borderPaint)

                val tL = margin + 14f
                val tW = paper.widthPt - (margin + 14f) * 2f
                val cols = floatArrayOf(0f, 0.10f, 0.28f, 0.46f, 0.64f, 0.82f, 1.0f)
                val headers = listOf("ক্র.", "দাগ নং", "শতক", "একর", "বর্গফুট", "পরিসীমা (ফুট)")

                val headBg = Paint().apply { color = primaryCol }
                val headTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = 9f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val cellTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 8.6f }
                val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 0.7f }
                val stripePaint = Paint().apply { color = stripeCol }

                var y = tableTop
                c.drawRect(tL, y, tL + tW, y + 22f, headBg)
                headers.forEachIndexed { ci, h -> c.drawText(h, tL + cols[ci] * tW + 6f, y + 14.5f, headTxt) }
                y += 22f

                val baseSl = pageIdx * rowsPerPage
                chunk.forEachIndexed { ri, plot ->
                    if (ri % 2 == 1) c.drawRect(tL, y, tL + tW, y + rowH, stripePaint)
                    val vals = listOf(
                        toBengaliDigits(baseSl + ri + 1),
                        plot.displayNumber,
                        MapDigitizeFormatter.formatDecimal(plot.areaDecimal(feetPerPx)),
                        MapDigitizeFormatter.formatAcre(plot.areaAcre(feetPerPx)),
                        MapDigitizeFormatter.formatSqFt(plot.areaSqFeet(feetPerPx)),
                        MapDigitizeFormatter.formatFeet(plot.perimeterFeet(feetPerPx)),
                    )
                    vals.forEachIndexed { ci, v ->
                        val colW = (cols[ci + 1] - cols[ci]) * tW - 10f
                        c.drawText(ellipsizeToWidth(v, cellTxt, colW), tL + cols[ci] * tW + 6f, y + 13f, cellTxt)
                    }
                    c.drawLine(tL, y + rowH, tL + tW, y + rowH, linePaint)
                    y += rowH
                }

                if (pageIdx == chunks.lastIndex) {
                    val totalSqFt = plots.sumOf { it.areaSqFeet(feetPerPx) }
                    val totalPerim = plots.sumOf { it.perimeterFeet(feetPerPx) }
                    val sumBg = Paint().apply { color = stripeCol }
                    c.drawRect(tL, y, tL + tW, y + 22f, sumBg)
                    val sumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = primaryCol; textSize = 8.6f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    }
                    c.drawText("মোট (${toBengaliDigits(plots.size)})", tL + 6f, y + 14.5f, sumPaint)
                    c.drawText(MapDigitizeFormatter.formatDecimal(totalDec), tL + cols[2] * tW + 6f, y + 14.5f, sumPaint)
                    c.drawText(MapDigitizeFormatter.formatAcre(totalAcre), tL + cols[3] * tW + 6f, y + 14.5f, sumPaint)
                    c.drawText(MapDigitizeFormatter.formatSqFt(totalSqFt), tL + cols[4] * tW + 6f, y + 14.5f, sumPaint)
                    c.drawText(MapDigitizeFormatter.formatFeet(totalPerim), tL + cols[5] * tW + 6f, y + 14.5f, sumPaint)
                }
                doc.finishPage(page)
            }
        }

        val baos = ByteArrayOutputStream()
        doc.writeTo(baos)
        doc.close()
        return baos.toByteArray()
    }

    private fun drawNorthArrow(c: Canvas, cx: Float, cy: Float) {
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447"); style = Paint.Style.FILL }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447"); style = Paint.Style.STROKE; strokeWidth = 1f }
        c.drawCircle(cx, cy, 14f, ringPaint)
        val p = Path().apply {
            moveTo(cx, cy - 11f); lineTo(cx - 5f, cy + 5f); lineTo(cx, cy + 1f); lineTo(cx + 5f, cy + 5f); close()
        }
        c.drawPath(p, arrowPaint)
        val nPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DC2626"); textSize = 8f; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText("উ", cx, cy - 16f, nPaint)
    }

    private fun drawScaleBar(c: Canvas, x: Float, y: Float, fitScale: Float, feetPerPx: Double) {
        val ptPerFoot = (fitScale / feetPerPx.coerceAtLeast(0.001)).toFloat()
        if (ptPerFoot <= 0.001f) return
        val candidatesFt = listOf(10, 25, 50, 100, 200, 500, 1000, 2000)
        val barFt = candidatesFt.firstOrNull { it * ptPerFoot >= 42f } ?: 2000
        val barPt = (barFt * ptPerFoot).coerceIn(36f, 130f)

        val dark = Paint().apply { color = Color.parseColor("#0A2447") }
        val stroke = Paint().apply { color = Color.parseColor("#0A2447"); style = Paint.Style.STROKE; strokeWidth = 0.8f }
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); textSize = 7.2f }
        val txtRight = Paint(txt).apply { textAlign = Paint.Align.RIGHT }
        c.drawRect(x, y - 5f, x + barPt * 0.5f, y, dark)
        c.drawRect(x + barPt * 0.5f, y - 5f, x + barPt, y, stroke)
        c.drawText("০", x, y + 8.5f, txt)
        c.drawText("${toBengaliDigits(barFt)} ফুট", x + barPt, y + 8.5f, txtRight)
    }

    private fun ellipsizeToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 4f || paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }
}
