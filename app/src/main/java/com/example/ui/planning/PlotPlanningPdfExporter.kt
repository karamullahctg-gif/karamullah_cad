package com.example.ui.planning

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.model.toBengaliDigits
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Offline A4 PDF Print Studio & CSV Exporter for Plot Planning Studio.
 * Uses Android's built-in PdfDocument + existing FileProvider. Zero paid APIs.
 */
object PlotPlanningPdfExporter {

    fun exportAndSharePdf(
        context: Context,
        state: PlotPlanningUiState,
        options: PlanningPrintOptions = state.printOptions,
    ): File {
        val targetPlots = if (options.selectedOnly && state.selectedTableIds.isNotEmpty()) {
            state.plots.filter { it.id in state.selectedTableIds }
        } else {
            state.plots
        }

        val pageW = 595 // A4 @ 72 dpi
        val pageH = 842
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 9.5f
        }
        val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A2447")
            textSize = 10f
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#F8FAFC")
        }

        // Header Banner
        canvas.drawColor(Color.WHITE)
        canvas.drawRect(26f, 22f, pageW - 26f, 74f, Paint().apply { color = Color.parseColor("#0A2447") })
        canvas.drawText(options.projectTitle.ifBlank { "প্লট প্ল্যানিং ও ভাগবণ্টন রিপোর্ট" }, 40f, 45f, titlePaint)
        val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val metaLine = buildString {
            append("প্রজেক্ট: ${state.projectName}")
            if (options.mouzaName.isNotBlank()) append("  •  মৌজা: ${options.mouzaName}")
            if (options.jlNo.isNotBlank()) append("  •  জে.এল: ${options.jlNo}")
            append("  •  $dateStr")
        }
        canvas.drawText(metaLine, 40f, 62f, subPaint)

        // Diagram Box with vector plots + North Arrow + Scale Bar
        val boxL = 26f
        val boxT = 86f
        val boxR = pageW - 26f
        val boxB = 416f
        canvas.drawRect(boxL, boxT, boxR, boxB, bgPaint)
        canvas.drawRect(boxL, boxT, boxR, boxB, borderPaint)

        val allPts = targetPlots.flatMap { it.points }
        if (allPts.isNotEmpty()) {
            val minX = allPts.minOf { it.x }
            val maxX = allPts.maxOf { it.x }
            val minY = allPts.minOf { it.y }
            val maxY = allPts.maxOf { it.y }
            val wWorld = (maxX - minX).coerceAtLeast(10.0)
            val hWorld = (maxY - minY).coerceAtLeast(10.0)
            val pad = 34f
            val scale = min((boxR - boxL - pad * 2) / wWorld, (boxB - boxT - pad * 2) / hWorld)
            val cx = (minX + maxX) * 0.5
            val cy = (minY + maxY) * 0.5
            val midX = (boxL + boxR) * 0.5
            val midY = (boxT + boxB) * 0.5

            fun mapX(x: Double): Float = (midX + (x - cx) * scale).toFloat()
            fun mapY(y: Double): Float = (midY + (y - cy) * scale).toFloat()

            val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.4f }
            val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0A2447")
                textSize = 9.5f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            val subLblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1B4D3E")
                textSize = 7.8f
                textAlign = Paint.Align.CENTER
            }
            val diagP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = Color.parseColor("#1E88E5")
                strokeWidth = 0.9f
                pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
            }
            val path = Path()

            targetPlots.forEach { plot ->
                if (plot.points.size < 3) return@forEach
                path.reset()
                plot.points.forEachIndexed { i, p ->
                    if (i == 0) path.moveTo(mapX(p.x), mapY(p.y))
                    else path.lineTo(mapX(p.x), mapY(p.y))
                }
                path.close()
                fillP.color = plot.colorArgb
                canvas.drawPath(path, fillP)
                strokeP.color = plot.strokeArgb
                canvas.drawPath(path, strokeP)

                if ((options.showDiagonals || state.showDiagonals) && !plot.isRoad && plot.points.size >= 4) {
                    PlotGeometryEngine.triangulateDiagonals(plot.points).forEach { (i1, i2) ->
                        canvas.drawLine(mapX(plot.points[i1].x), mapY(plot.points[i1].y), mapX(plot.points[i2].x), mapY(plot.points[i2].y), diagP)
                    }
                }

                val center = PlotGeometryEngine.visualLabelCenter(plot.points)
                val sx = mapX(center.x)
                val sy = mapY(center.y)
                canvas.drawText(plot.label, sx, sy - 1f, lblP)
                if (!plot.isRoad) {
                    val dec = PlotGeometryEngine.areaSqFeet(plot.points) / 435.6
                    canvas.drawText("${toBengaliDigits("%.2f".format(dec))} শতক", sx, sy + 9f, subLblP)
                }

                // Side measurements
                for (i in plot.points.indices) {
                    val a = plot.points[i]
                    val b = plot.points[(i + 1) % plot.points.size]
                    val lenScreen = hypot((mapX(b.x) - mapX(a.x)).toDouble(), (mapY(b.y) - mapY(a.y)).toDouble())
                    if (lenScreen > 24.0) {
                        val mx = (mapX(a.x) + mapX(b.x)) * 0.5f
                        val my = (mapY(a.y) + mapY(b.y)) * 0.5f
                        canvas.drawText(state.unit.format(PlotGeometryEngine.distance(a, b)), mx, my - 2f, subLblP)
                    }
                }

                // Optional corner angles
                if (options.showAngles && !plot.isRoad) {
                    val angP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#6A1B9A")
                        textSize = 7f
                        textAlign = Paint.Align.CENTER
                    }
                    plot.points.forEachIndexed { idx, p ->
                        val deg = PlotGeometryEngine.interiorAngleDeg(plot.points, idx)
                        canvas.drawText("${toBengaliDigits("%.0f".format(deg))}°", mapX(p.x), mapY(p.y) + 9f, angP)
                    }
                }
            }

            // Custom notes inside diagram
            val noteP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#78350F")
                textSize = 8f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            state.notes.forEach { n ->
                val nx = mapX(n.x)
                val ny = mapY(n.y)
                if (nx in boxL..boxR && ny in boxT..boxB) {
                    canvas.drawText(n.text, nx, ny, noteP)
                }
            }

            // North Compass Badge (top-right inside diagram)
            val ncx = boxR - 30f
            val ncy = boxT + 30f
            canvas.drawCircle(ncx, ncy, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            canvas.drawCircle(ncx, ncy, 16f, borderPaint)
            val nRad = Math.toRadians((state.northAngleDeg - 90f).toDouble())
            val tipX = ncx + (cos(nRad) * 11.0).toFloat()
            val tipY = ncy + (sin(nRad) * 11.0).toFloat()
            canvas.drawLine(ncx, ncy, tipX, tipY, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626"); strokeWidth = 2.2f })
            canvas.drawText("উ", ncx, ncy - 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447"); textSize = 8f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD })

            // Scale Bar (bottom-left inside diagram)
            val barFeet = listOf(5.0, 10.0, 20.0, 50.0, 100.0).firstOrNull { it * scale >= 42.0 } ?: 10.0
            val barPx = (barFeet * scale).toFloat().coerceIn(30f, 110f)
            val bx = boxL + 14f
            val by = boxB - 14f
            canvas.drawLine(bx, by, bx + barPx, by, Paint().apply { color = Color.parseColor("#0A2447"); strokeWidth = 2f })
            canvas.drawLine(bx, by - 4f, bx, by + 2f, Paint().apply { color = Color.parseColor("#0A2447"); strokeWidth = 1.6f })
            canvas.drawLine(bx + barPx, by - 4f, bx + barPx, by + 2f, Paint().apply { color = Color.parseColor("#0A2447"); strokeWidth = 1.6f })
            canvas.drawText("স্কেল: ${state.unit.format(barFeet)}", bx, by - 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447"); textSize = 7.8f; typeface = Typeface.DEFAULT_BOLD })
        }

        // Measurement Table Section
        var y = 438f
        canvas.drawText("প্লট ভিত্তিক পরিমাপ সারণি (একক: ${state.unit.labelBn})", 26f, y, Paint(inkPaint).apply { textSize = 11.5f; typeface = Typeface.DEFAULT_BOLD })
        y += 10f

        val colX = floatArrayOf(26f, 52f, 152f, 326f, 396f, 466f, 522f)
        val headers = arrayOf("ক্রম", "প্লটের নাম", "বাহুসমূহ", "পরিসীমা", "বর্গফুট", "শতক", "কাঠা")
        canvas.drawRect(26f, y, pageW - 26f, y + 20f, Paint().apply { color = Color.parseColor("#EDF4FF") })
        val hdrP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A2447"); textSize = 9f; typeface = Typeface.DEFAULT_BOLD }
        headers.forEachIndexed { idx, h -> canvas.drawText(h, colX[idx] + 4f, y + 14f, hdrP) }
        y += 20f

        val rowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); textSize = 8.4f }
        targetPlots.take(14).forEachIndexed { idx, p ->
            val sqFt = PlotGeometryEngine.areaSqFeet(p.points)
            val perim = PlotGeometryEngine.perimeterFeet(p.points)
            val sides = PlotGeometryEngine.edgeLengths(p.points).joinToString("×") { state.unit.formatValueOnly(it) }.take(28)
            if (p.isRoad) {
                canvas.drawRect(26f, y, pageW - 26f, y + 17f, Paint().apply { color = Color.parseColor("#F1F5F9") })
            }
            canvas.drawText(toBengaliDigits(idx + 1), colX[0] + 4f, y + 12f, rowP)
            canvas.drawText(p.label.take(18), colX[1] + 4f, y + 12f, rowP)
            canvas.drawText(sides, colX[2] + 4f, y + 12f, rowP)
            canvas.drawText(state.unit.format(perim), colX[3] + 4f, y + 12f, rowP)
            canvas.drawText(toBengaliDigits("%.1f".format(sqFt)), colX[4] + 4f, y + 12f, rowP)
            canvas.drawText(toBengaliDigits("%.2f".format(sqFt / 435.6)), colX[5] + 4f, y + 12f, rowP)
            canvas.drawText(toBengaliDigits("%.2f".format(sqFt / 720.0)), colX[6] + 4f, y + 12f, rowP)
            canvas.drawLine(26f, y + 17f, pageW - 26f, y + 17f, borderPaint)
            y += 17f
        }

        // Separate Totals (Plot vs Road)
        val plotSqFt = targetPlots.filterNot { it.isRoad }.sumOf { PlotGeometryEngine.areaSqFeet(it.points) }
        val roadSqFt = targetPlots.filter { it.isRoad }.sumOf { PlotGeometryEngine.areaSqFeet(it.points) }
        canvas.drawRect(26f, y + 4f, pageW - 26f, y + 26f, Paint().apply { color = Color.parseColor("#E6F7F1") })
        canvas.drawText(
            "মোট প্লট জমি: ${toBengaliDigits("%.1f".format(plotSqFt))} ব.ফু. (${toBengaliDigits("%.2f".format(plotSqFt / 435.6))} শতক)   •   রাস্তা: ${toBengaliDigits("%.1f".format(roadSqFt))} ব.ফু. (${toBengaliDigits("%.2f".format(roadSqFt / 435.6))} শতক)",
            34f,
            y + 19f,
            Paint(inkPaint).apply { textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; color = Color.parseColor("#005A3C") },
        )
        y += 38f

        if (options.surveyorNote.isNotBlank() && y < 740f) {
            val noteBox = RectF(26f, y, pageW - 26f, min(y + 40f, 750f))
            canvas.drawRoundRect(noteBox, 6f, 6f, bgPaint)
            canvas.drawRoundRect(noteBox, 6f, 6f, borderPaint)
            canvas.drawText("মন্তব্য: ${options.surveyorNote.take(100)}", 34f, y + 22f, Paint(inkPaint).apply { textSize = 9f })
        }

        // Signature lines
        canvas.drawLine(40f, 796f, 180f, 796f, borderPaint)
        canvas.drawText("সার্ভেয়ার / আমিনের স্বাক্ষর", 56f, 810f, Paint(rowP).apply { textSize = 8.5f })
        canvas.drawLine(pageW - 180f, 796f, pageW - 40f, 796f, borderPaint)
        canvas.drawText("মালিক / অংশীদারের স্বাক্ষর", pageW - 160f, 810f, Paint(rowP).apply { textSize = 8.5f })

        doc.finishPage(page)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "plot_plan_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "প্লট প্ল্যানিং PDF শেয়ার করুন"))
        return file
    }

    fun exportAndShareCsv(context: Context, state: PlotPlanningUiState): File {
        val sb = StringBuilder()
        sb.appendLine("ক্রম,নাম,ধরন,মন্তব্য,বাহুসমূহ (${state.unit.labelBn}),পরিসীমা (${state.unit.labelBn}),বর্গফুট,শতক,কাঠা")
        state.plots.forEachIndexed { idx, p ->
            val sqFt = PlotGeometryEngine.areaSqFeet(p.points)
            val perim = PlotGeometryEngine.perimeterFeet(p.points)
            val sides = PlotGeometryEngine.edgeLengths(p.points).joinToString(" | ") { state.unit.formatValueOnly(it) }
            val type = if (p.isRoad) "রাস্তা" else "প্লট"
            val escLabel = p.label.replace(",", " ")
            val escSub = p.subLabel.replace(",", " ")
            sb.appendLine("${idx + 1},$escLabel,$type,$escSub,$sides,${"%.2f".format(perim)},${"%.2f".format(sqFt)},${"%.3f".format(sqFt / 435.6)},${"%.3f".format(sqFt / 720.0)}")
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "plot_table_${System.currentTimeMillis()}.csv")
        file.writeText(sb.toString(), Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "CSV মাপের তালিকা শেয়ার করুন"))
        return file
    }
}
