package com.example.ui.digitize

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Offline CAD & document exporter for Tool #5 (নকশা ডিজিটালাইজড):
 * - AutoCAD ASCII DXF (R12 compatible POLYLINE/VERTEX/SEQEND + TEXT labels in real feet!)
 * - Vector SVG
 * - High-res PNG / Transparent PNG / JPG
 * - Coordinate & Area CSV table
 * - A4 / A3 PDF Report & KMZ (Google Earth)
 */
internal object MapDigitizeExportHelper {

    suspend fun exportDxf(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        includeAreaLabel: Boolean,
        annotations: List<DigitizeAnnotation> = emptyList(),
        rfDenominator: Int = 3960,
        scaleSource: DigitizeScaleSource = DigitizeScaleSource.DEFAULT_FALLBACK,
    ): DigitizeExportFeedback = withContext(Dispatchers.IO) {
        val minX = plots.minOfOrNull { p -> p.points.minOfOrNull { it.x } ?: 0f } ?: 0f
        val maxY = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.y } ?: 0f } ?: 0f

        val sb = StringBuilder(plots.size * 512)
        sb.appendLine("999\nUNITS=FEET | SCALE_RF=1:$rfDenominator | CALIBRATION=${scaleSource.labelEn} | GEOREFERENCED=FALSE")
        sb.appendLine("0\nSECTION\n2\nHEADER\n9\n\$ACADVER\n1\nAC1009\n0\nENDSEC")
        sb.appendLine("0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n70\n4")
        sb.appendLine("0\nLAYER\n2\nPLOTS\n70\n0\n62\n2\n6\nCONTINUOUS")
        sb.appendLine("0\nLAYER\n2\nHOLES\n70\n0\n62\n4\n6\nCONTINUOUS")
        sb.appendLine("0\nLAYER\n2\nLABELS\n70\n0\n62\n7\n6\nCONTINUOUS")
        sb.appendLine("0\nLAYER\n2\nANNOTATIONS\n70\n0\n62\n5\n6\nCONTINUOUS")
        sb.appendLine("0\nENDTAB\n0\nENDSEC")
        sb.appendLine("0\nSECTION\n2\nENTITIES")

        plots.forEach { plot ->
            val outerRing = MapDigitizeStandardsHelper.ensureCcwYUp(
                MapDigitizeStandardsHelper.removeDuplicateVertices(plot.points)
            )
            if (outerRing.size < 3) return@forEach
            sb.appendLine("0\nPOLYLINE\n8\nPLOTS\n66\n1\n70\n1\n62\n2")
            outerRing.forEach { pt ->
                val xFt = (pt.x - minX) * feetPerPx
                val yFt = (maxY - pt.y) * feetPerPx // DXF Y-up coordinate space
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "0\nVERTEX\n8\nPLOTS\n10\n%.3f\n20\n%.3f\n30\n0.0",
                        xFt,
                        yFt,
                    )
                )
            }
            sb.appendLine("0\nSEQEND\n8\nPLOTS")

            // Export inner enclave/hole rings with CW winding on dedicated HOLES layer
            plot.holes.forEach { rawHole ->
                val holeRing = MapDigitizeStandardsHelper.ensureCwYUp(
                    MapDigitizeStandardsHelper.removeDuplicateVertices(rawHole)
                )
                if (holeRing.size < 3) return@forEach
                sb.appendLine("0\nPOLYLINE\n8\nHOLES\n66\n1\n70\n1\n62\n4")
                holeRing.forEach { pt ->
                    val xFt = (pt.x - minX) * feetPerPx
                    val yFt = (maxY - pt.y) * feetPerPx
                    sb.appendLine(
                        String.format(
                            Locale.US,
                            "0\nVERTEX\n8\nHOLES\n10\n%.3f\n20\n%.3f\n30\n0.0",
                            xFt,
                            yFt,
                        )
                    )
                }
                sb.appendLine("0\nSEQEND\n8\nHOLES")
            }

            val c = plot.centroid()
            val cxFt = (c.x - minX) * feetPerPx
            val cyFt = (maxY - c.y) * feetPerPx
            val asciiNum = MapDigitizeStandardsHelper.toAsciiDigits(plot.displayNumber)
            val labelText = if (includeAreaLabel) {
                "$asciiNum (${String.format(Locale.US, "%.2f", plot.areaDecimal(feetPerPx))}d)"
            } else {
                asciiNum
            }
            val heightFt = max(4.0, (plot.bounds().height() * feetPerPx * 0.14).coerceAtMost(24.0))
            sb.appendLine(
                String.format(
                    Locale.US,
                    "0\nTEXT\n8\nLABELS\n10\n%.3f\n20\n%.3f\n30\n0.0\n40\n%.2f\n1\n%s\n72\n1\n11\n%.3f\n21\n%.3f\n31\n0.0\n73\n2",
                    cxFt, cyFt, heightFt, MapDigitizeExportFileHelper.encodeDxfText(labelText), cxFt, cyFt,
                )
            )
        }
        annotations.forEach { a ->
            val x1 = (a.p1.x - minX) * feetPerPx
            val y1 = (maxY - a.p1.y) * feetPerPx
            val x2 = (a.p2.x - minX) * feetPerPx
            val y2 = (maxY - a.p2.y) * feetPerPx
            when (a.type) {
                DigitizeAnnotationType.LINE -> {
                    sb.appendLine(
                        String.format(Locale.US, "0\nLINE\n8\nANNOTATIONS\n10\n%.3f\n20\n%.3f\n30\n0.0\n11\n%.3f\n21\n%.3f\n31\n0.0", x1, y1, x2, y2)
                    )
                }
                DigitizeAnnotationType.CIRCLE -> {
                    val r = hypot(x2 - x1, y2 - y1).coerceAtLeast(1.0)
                    sb.appendLine(
                        String.format(Locale.US, "0\nCIRCLE\n8\nANNOTATIONS\n10\n%.3f\n20\n%.3f\n30\n0.0\n40\n%.3f", x1, y1, r)
                    )
                }
                DigitizeAnnotationType.TEXT -> {
                    val txt = MapDigitizeExportFileHelper.encodeDxfText(MapDigitizeStandardsHelper.toAsciiDigits(a.text))
                    sb.appendLine(
                        String.format(Locale.US, "0\nTEXT\n8\nANNOTATIONS\n10\n%.3f\n20\n%.3f\n30\n0.0\n40\n6.0\n1\n%s", x1, y1, txt)
                    )
                }
            }
        }
        sb.appendLine("0\nENDSEC\n0\nEOF")

        MapDigitizeExportFileHelper.saveBytes(
            context = context,
            bytes = sb.toString().toByteArray(Charsets.UTF_8),
            outName = "${MapDigitizeExportFileHelper.baseSlug(fileName)}.dxf",
            mimeType = "application/dxf",
            formatLabel = "DXF (AutoCAD)",
        )
    }

    suspend fun exportSvg(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        theme: DigitizeThemePalette,
        includeAreaLabel: Boolean,
        annotations: List<DigitizeAnnotation> = emptyList(),
    ): DigitizeExportFeedback = withContext(Dispatchers.IO) {
        val minX = plots.minOfOrNull { p -> p.points.minOfOrNull { it.x } ?: 0f } ?: 0f
        val minY = plots.minOfOrNull { p -> p.points.minOfOrNull { it.y } ?: 0f } ?: 0f
        val maxX = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.x } ?: 100f } ?: 100f
        val maxY = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.y } ?: 100f } ?: 100f
        val pad = 32f
        val w = (maxX - minX + pad * 2f).coerceAtLeast(100f)
        val h = (maxY - minY + pad * 2f).coerceAtLeast(100f)

        val bgHex = String.format("#%06X", (theme.canvasBgArgb.toInt() and 0xFFFFFF))
        val strokeHex = String.format("#%06X", (theme.lineArgb.toInt() and 0xFFFFFF))
        val textHex = String.format("#%06X", (theme.textArgb.toInt() and 0xFFFFFF))

        val sb = StringBuilder(plots.size * 320)
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $w $h" width="$w" height="$h">""")
        sb.appendLine("""  <rect width="$w" height="$h" fill="$bgHex"/>""")
        plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            if (plot.holes.isEmpty()) {
                val ptsStr = plot.points.joinToString(" ") { p ->
                    String.format(Locale.US, "%.1f,%.1f", p.x - minX + pad, p.y - minY + pad)
                }
                sb.appendLine("""  <polygon points="$ptsStr" fill="none" stroke="$strokeHex" stroke-width="1.6"/>""")
            } else {
                val d = buildString {
                    plot.points.forEachIndexed { i, p ->
                        append(if (i == 0) "M " else "L ")
                        append(String.format(Locale.US, "%.1f %.1f ", p.x - minX + pad, p.y - minY + pad))
                    }
                    append("Z ")
                    plot.holes.forEach { hole ->
                        if (hole.size >= 3) {
                            hole.forEachIndexed { i, p ->
                                append(if (i == 0) "M " else "L ")
                                append(String.format(Locale.US, "%.1f %.1f ", p.x - minX + pad, p.y - minY + pad))
                            }
                            append("Z ")
                        }
                    }
                }
                sb.appendLine("""  <path d="$d" fill="none" fill-rule="evenodd" stroke="$strokeHex" stroke-width="1.6"/>""")
            }
            val c = plot.centroid()
            val label = if (includeAreaLabel) {
                "${plot.displayNumber} (${MapDigitizeFormatter.formatDecimal(plot.areaDecimal(feetPerPx))})"
            } else {
                plot.displayNumber
            }
            sb.appendLine(
                String.format(
                    Locale.US,
                    """  <text x="%.1f" y="%.1f" fill="$textHex" font-size="11" text-anchor="middle" dominant-baseline="middle">%s</text>""",
                    c.x - minX + pad,
                    c.y - minY + pad,
                    MapDigitizeExportFileHelper.escapeXml(label),
                )
            )
        }
        annotations.forEach { a ->
            val drawColor = if (theme.isDark) a.colorArgb else when (a.type) {
                DigitizeAnnotationType.LINE -> 0xFF0369A1.toInt()
                DigitizeAnnotationType.CIRCLE -> 0xFFBE185D.toInt()
                DigitizeAnnotationType.TEXT -> 0xFF9A3412.toInt()
            }
            val colHex = String.format("#%06X", (drawColor and 0xFFFFFF))
            val x1 = a.p1.x - minX + pad
            val y1 = a.p1.y - minY + pad
            val x2 = a.p2.x - minX + pad
            val y2 = a.p2.y - minY + pad
            when (a.type) {
                DigitizeAnnotationType.LINE -> {
                    sb.appendLine(String.format(Locale.US, """  <line x1="%.1f" y1="%.1f" x2="%.1f" y2="%.1f" stroke="$colHex" stroke-width="2.0"/>""", x1, y1, x2, y2))
                }
                DigitizeAnnotationType.CIRCLE -> {
                    val r = hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()).coerceAtLeast(3.0)
                    sb.appendLine(String.format(Locale.US, """  <circle cx="%.1f" cy="%.1f" r="%.1f" fill="none" stroke="$colHex" stroke-width="2.0"/>""", x1, y1, r))
                }
                DigitizeAnnotationType.TEXT -> {
                    val safe = MapDigitizeExportFileHelper.escapeXml(a.text)
                    sb.appendLine(String.format(Locale.US, """  <text x="%.1f" y="%.1f" fill="$colHex" font-size="13" font-weight="bold" text-anchor="middle">%s</text>""", x1, y1, safe))
                }
            }
        }
        sb.appendLine("</svg>")

        MapDigitizeExportFileHelper.saveBytes(
            context = context,
            bytes = sb.toString().toByteArray(Charsets.UTF_8),
            outName = "${MapDigitizeExportFileHelper.baseSlug(fileName)}.svg",
            mimeType = "image/svg+xml",
            formatLabel = "SVG ভেক্টর",
        )
    }

    suspend fun exportCsv(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        rfDenominator: Int = 3960,
        scaleSource: DigitizeScaleSource = DigitizeScaleSource.DEFAULT_FALLBACK,
    ): DigitizeExportFeedback = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        sb.appendLine("SL,DagNumber,AreaDecimal,AreaAcre,AreaSqFeet,PerimeterFeet,VertexCount,HoleCount,IsValidRing,CentroidX_ft,CentroidY_ft,ScaleRF,ScaleSource")
        val minX = plots.minOfOrNull { p -> p.points.minOfOrNull { it.x } ?: 0f } ?: 0f
        val maxY = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.y } ?: 0f } ?: 0f
        plots.forEachIndexed { i, p ->
            val c = p.centroid()
            val valid = p.points.size >= 3 && !MapDigitizeStandardsHelper.hasSelfIntersection(p.points)
            sb.appendLine(
                String.format(
                    Locale.US,
                    "%d,%s,%.2f,%.4f,%.1f,%.1f,%d,%d,%s,%.2f,%.2f,1:%d,%s",
                    i + 1,
                    MapDigitizeStandardsHelper.csvEscapeSafe(p.displayNumber),
                    p.areaDecimal(feetPerPx),
                    p.areaAcre(feetPerPx),
                    p.areaSqFeet(feetPerPx),
                    p.perimeterFeet(feetPerPx),
                    p.points.size,
                    p.holes.size,
                    if (valid) "TRUE" else "FALSE",
                    (c.x - minX) * feetPerPx,
                    (maxY - c.y) * feetPerPx,
                    rfDenominator,
                    MapDigitizeStandardsHelper.csvEscapeSafe(scaleSource.labelEn),
                )
            )
        }
        MapDigitizeExportFileHelper.saveBytes(
            context = context,
            bytes = MapDigitizeStandardsHelper.toUtf8WithBom(sb.toString()),
            outName = "${MapDigitizeExportFileHelper.baseSlug(fileName)}_coords.csv",
            mimeType = "text/csv; charset=UTF-8",
            formatLabel = "CSV বিবরণ",
        )
    }

    suspend fun exportPng(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        theme: DigitizeThemePalette,
        includeAreaLabel: Boolean,
        annotations: List<DigitizeAnnotation> = emptyList(),
    ): DigitizeExportFeedback = withContext(Dispatchers.IO) {
        val minX = plots.minOfOrNull { p -> p.points.minOfOrNull { it.x } ?: 0f } ?: 0f
        val minY = plots.minOfOrNull { p -> p.points.minOfOrNull { it.y } ?: 0f } ?: 0f
        val maxX = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.x } ?: 800f } ?: 800f
        val maxY = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.y } ?: 800f } ?: 800f
        val spanW = (maxX - minX).coerceAtLeast(100f)
        val spanH = (maxY - minY).coerceAtLeast(100f)
        val targetMax = 2200f
        val s = min(targetMax / max(spanW, spanH), 2.5f)
        val pad = 72f
        val bmpW = (spanW * s + pad * 2f).toInt().coerceIn(400, 2600)
        val bmpH = (spanH * s + pad * 2f).toInt().coerceIn(400, 2600)

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(theme.canvasBgArgb.toInt())

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.lineArgb.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            strokeJoin = Paint.Join.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.fillArgb.toInt()
            style = Paint.Style.FILL
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textArgb.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 20f
        }

        val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
        plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            path.reset()
            plot.points.forEachIndexed { i, p ->
                val x = (p.x - minX) * s + pad
                val y = (p.y - minY) * s + pad
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            plot.holes.forEach { hole ->
                if (hole.size >= 3) {
                    hole.forEachIndexed { i, p ->
                        val x = (p.x - minX) * s + pad
                        val y = (p.y - minY) * s + pad
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                }
            }
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)

            val c = plot.centroid()
            val cx = (c.x - minX) * s + pad
            val cy = (c.y - minY) * s + pad
            val boxW = plot.bounds().width() * s
            if (boxW >= 32f) {
                textPaint.textSize = (boxW * 0.22f).coerceIn(11f, 22f)
                canvas.drawText(plot.displayNumber, cx, cy - if (includeAreaLabel) 4f else -5f, textPaint)
                if (includeAreaLabel && boxW >= 54f) {
                    textPaint.textSize = (textPaint.textSize * 0.72f).coerceAtLeast(9f)
                    canvas.drawText(
                        "${MapDigitizeFormatter.formatDecimal(plot.areaDecimal(feetPerPx))} শ.",
                        cx, cy + textPaint.textSize + 2f, textPaint,
                    )
                }
            }
        }

        val annStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.2f }
        val annTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textSize = 18f }
        annotations.forEach { a ->
            val x1 = (a.p1.x - minX) * s + pad
            val y1 = (a.p1.y - minY) * s + pad
            val x2 = (a.p2.x - minX) * s + pad
            val y2 = (a.p2.y - minY) * s + pad
            val drawColor = if (theme.isDark) a.colorArgb else when (a.type) {
                DigitizeAnnotationType.LINE -> 0xFF0369A1.toInt()
                DigitizeAnnotationType.CIRCLE -> 0xFFBE185D.toInt()
                DigitizeAnnotationType.TEXT -> 0xFF9A3412.toInt()
            }
            annStroke.color = drawColor
            annTxt.color = drawColor
            when (a.type) {
                DigitizeAnnotationType.LINE -> {
                    canvas.drawLine(x1, y1, x2, y2, annStroke)
                    val lenFt = hypot((a.p2.x - a.p1.x).toDouble(), (a.p2.y - a.p1.y).toDouble()) * feetPerPx
                    canvas.drawText("${MapDigitizeFormatter.formatFeet(lenFt)}'", (x1 + x2) * 0.5f, (y1 + y2) * 0.5f - 6f, annTxt)
                }
                DigitizeAnnotationType.CIRCLE -> {
                    canvas.drawCircle(x1, y1, hypot(x2 - x1, y2 - y1).coerceAtLeast(6f), annStroke)
                }
                DigitizeAnnotationType.TEXT -> {
                    canvas.drawText(a.text, x1, y1, annTxt)
                }
            }
        }

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
        bmp.recycle()

        MapDigitizeExportFileHelper.saveBytes(
            context = context,
            bytes = out.toByteArray(),
            outName = "${MapDigitizeExportFileHelper.baseSlug(fileName)}.png",
            mimeType = "image/png",
            formatLabel = "PNG ছবি",
        )
    }

    suspend fun exportPdf(
        context: Context,
        fileName: String,
        scaleLabelBn: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        printSettings: DigitizePrintSettings,
        annotations: List<DigitizeAnnotation> = emptyList(),
    ): DigitizeExportFeedback = withContext(Dispatchers.IO) {
        val bytes = MapDigitizePdfHelper.buildPdfBytes(
            fileName = fileName,
            scaleLabelBn = scaleLabelBn,
            plots = plots,
            feetPerPx = feetPerPx,
            printSettings = printSettings,
            annotations = annotations,
        )
        MapDigitizeExportFileHelper.saveBytes(
            context = context,
            bytes = bytes,
            outName = "${MapDigitizeExportFileHelper.baseSlug(fileName)}_${printSettings.paper.name.lowercase()}.pdf",
            mimeType = "application/pdf",
            formatLabel = "${printSettings.paper.labelBn} PDF",
        )
    }

    suspend fun exportPointOnlyDxf(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        rfDenominator: Int = 3960,
        scaleSource: DigitizeScaleSource = DigitizeScaleSource.DEFAULT_FALLBACK,
    ): DigitizeExportFeedback = withContext(Dispatchers.IO) {
        val minX = plots.minOfOrNull { p -> p.points.minOfOrNull { it.x } ?: 0f } ?: 0f
        val maxY = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.y } ?: 0f } ?: 0f
        val sb = StringBuilder(plots.size * 384)
        sb.appendLine("999\nUNITS=FEET | SCALE_RF=1:$rfDenominator | CALIBRATION=${scaleSource.labelEn} | GEOREFERENCED=FALSE")
        sb.appendLine("0\nSECTION\n2\nHEADER\n9\n\$ACADVER\n1\nAC1009\n0\nENDSEC")
        sb.appendLine("0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n70\n2")
        sb.appendLine("0\nLAYER\n2\nPOINTS\n70\n0\n62\n1\n6\nCONTINUOUS")
        sb.appendLine("0\nLAYER\n2\nLABELS\n70\n0\n62\n7\n6\nCONTINUOUS")
        sb.appendLine("0\nENDTAB\n0\nENDSEC\n0\nSECTION\n2\nENTITIES")
        plots.forEach { plot ->
            plot.points.forEach { pt ->
                val xFt = (pt.x - minX) * feetPerPx
                val yFt = (maxY - pt.y) * feetPerPx
                sb.appendLine(String.format(Locale.US, "0\nPOINT\n8\nPOINTS\n10\n%.3f\n20\n%.3f\n30\n0.0", xFt, yFt))
            }
            val c = plot.centroid()
            val cxFt = (c.x - minX) * feetPerPx
            val cyFt = (maxY - c.y) * feetPerPx
            val label = MapDigitizeExportFileHelper.encodeDxfText(MapDigitizeStandardsHelper.toAsciiDigits(plot.displayNumber))
            val h = max(4.0, (plot.bounds().height() * feetPerPx * 0.14).coerceAtMost(24.0))
            sb.appendLine(String.format(Locale.US, "0\nTEXT\n8\nLABELS\n10\n%.3f\n20\n%.3f\n30\n0.0\n40\n%.2f\n1\n%s\n72\n1\n11\n%.3f\n21\n%.3f\n31\n0.0\n73\n2", cxFt, cyFt, h, label, cxFt, cyFt))
        }
        sb.appendLine("0\nENDSEC\n0\nEOF")
        MapDigitizeExportFileHelper.saveBytes(
            context,
            sb.toString().toByteArray(Charsets.UTF_8),
            "${MapDigitizeExportFileHelper.baseSlug(fileName)}_points.dxf",
            "application/dxf",
            "Point-only DXF",
        )
    }

    suspend fun exportTransparentPng(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        theme: DigitizeThemePalette,
        includeAreaLabel: Boolean,
        annotations: List<DigitizeAnnotation> = emptyList(),
    ): DigitizeExportFeedback = MapDigitizeExportFileHelper.exportRaster(
        context, fileName, plots, feetPerPx, theme, includeAreaLabel, annotations,
        transparent = true, asJpeg = false,
    )

    suspend fun exportJpg(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        theme: DigitizeThemePalette,
        includeAreaLabel: Boolean,
        annotations: List<DigitizeAnnotation> = emptyList(),
    ): DigitizeExportFeedback = MapDigitizeExportFileHelper.exportRaster(
        context, fileName, plots, feetPerPx, theme, includeAreaLabel, annotations,
        transparent = false, asJpeg = true,
    )

    suspend fun exportKmz(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        rfDenominator: Int = 3960,
        scaleSource: DigitizeScaleSource = DigitizeScaleSource.DEFAULT_FALLBACK,
    ): DigitizeExportFeedback = MapDigitizeExportFileHelper.exportKmz(
        context, fileName, plots, feetPerPx, rfDenominator, scaleSource,
    )

    fun shareExport(context: Context, uriString: String, mimeType: String) {
        MapDigitizeExportFileHelper.shareExport(context, uriString, mimeType)
    }
}

