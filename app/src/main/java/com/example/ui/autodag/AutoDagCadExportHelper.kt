package com.example.ui.autodag

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

enum class AutoDagExportFormat(
    val id: String,
    val labelBn: String,
    val mimeType: String,
    val extension: String,
) {
    DXF("dxf", "DXF (AutoCAD)", "application/dxf", "dxf"),
    DXF_POINTS("dxf_points", "পয়েন্ট DXF", "application/dxf", "dxf"),
    SVG("svg", "SVG ভেক্টর", "image/svg+xml", "svg"),
    PNG("png", "PNG ছবি", "image/png", "png"),
    PNG_TRANSPARENT("png_transparent", "স্বচ্ছ PNG", "image/png", "png"),
    JPG("jpg", "JPG ছবি", "image/jpeg", "jpg"),
    KMZ("kmz", "KMZ (Google Earth)", "application/vnd.google-earth.kmz", "kmz"),
}

/**
 * Multi-format offline CAD/GIS/Image exporter for Auto Dag plots.
 * Exports directly to Downloads/KaramullahCad and launches the system share sheet.
 */
internal object AutoDagCadExportHelper {

    suspend fun exportAndShare(
        context: Context,
        state: AutoDagUiState,
        format: AutoDagExportFormat,
    ): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val suffix = if (format == AutoDagExportFormat.DXF_POINTS) "_points" else if (format == AutoDagExportFormat.PNG_TRANSPARENT) "_transparent" else ""
        val fileName = "AutoDag_${stamp}$suffix.${format.extension}"

        val cacheFile = withContext(Dispatchers.IO) {
            val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(cacheDir, fileName)
            when (format) {
                AutoDagExportFormat.DXF -> writeDxf(outFile, state, pointsOnly = false)
                AutoDagExportFormat.DXF_POINTS -> writeDxf(outFile, state, pointsOnly = true)
                AutoDagExportFormat.SVG -> writeSvg(outFile, state)
                AutoDagExportFormat.PNG -> writeRaster(outFile, state, Bitmap.CompressFormat.PNG, transparent = false)
                AutoDagExportFormat.PNG_TRANSPARENT -> writeRaster(outFile, state, Bitmap.CompressFormat.PNG, transparent = true)
                AutoDagExportFormat.JPG -> writeRaster(outFile, state, Bitmap.CompressFormat.JPEG, transparent = false)
                AutoDagExportFormat.KMZ -> writeKmz(outFile, state)
            }
            saveCopyToDownloads(context, outFile, fileName, format.mimeType)
            outFile
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            val chooser = Intent.createChooser(intent, "${format.labelBn} শেয়ার করুন").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "শেয়ার করার অ্যাপ পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
        }
        return fileName
    }

    private fun writeDxf(outFile: File, state: AutoDagUiState, pointsOnly: Boolean) {
        val fpp = state.feetPerPx
        val allPts = state.plots.flatMap { it.points }
        val minX = allPts.minOfOrNull { it.x } ?: 0f
        val maxY = allPts.maxOfOrNull { it.y } ?: 0f
        val sb = StringBuilder()

        fun pair(code: Int, value: String) {
            sb.append(code).append('\n').append(value).append('\n')
        }

        pair(0, "SECTION"); pair(2, "HEADER")
        pair(9, "\$INSUNITS"); pair(70, "2") // 2 = Feet
        pair(0, "ENDSEC")

        pair(0, "SECTION"); pair(2, "TABLES")
        pair(0, "TABLE"); pair(2, "LAYER"); pair(70, "3")
        listOf("PLOTS" to "3", "LABELS" to "5", "POINTS" to "1").forEach { (name, col) ->
            pair(0, "LAYER"); pair(2, name); pair(70, "0"); pair(62, col); pair(6, "CONTINUOUS")
        }
        pair(0, "ENDTAB"); pair(0, "ENDSEC")

        pair(0, "SECTION"); pair(2, "ENTITIES")
        state.plots.forEachIndexed { plotIdx, plot ->
            if (plot.points.size < 3) return@forEachIndexed
            val aci = ((plotIdx % 7) + 1).toString()

            if (!pointsOnly) {
                pair(0, "POLYLINE")
                pair(8, "PLOTS")
                pair(62, aci)
                pair(66, "1")
                pair(70, "1") // closed
                plot.points.forEach { pt ->
                    pair(0, "VERTEX")
                    pair(8, "PLOTS")
                    pair(10, fmt((pt.x - minX) * fpp))
                    pair(20, fmt((maxY - pt.y) * fpp))
                    pair(30, "0.0")
                }
                pair(0, "SEQEND")
            }

            plot.points.forEach { pt ->
                pair(0, "POINT")
                pair(8, "POINTS")
                pair(62, "1")
                pair(10, fmt((pt.x - minX) * fpp))
                pair(20, fmt((maxY - pt.y) * fpp))
                pair(30, "0.0")
            }

            val c = plot.centroid()
            val labelText = "${plot.label} (${String.format(Locale.US, "%.2f", plot.areaDecimal(fpp))} dec)"
            pair(0, "TEXT")
            pair(8, "LABELS")
            pair(62, aci)
            pair(10, fmt((c.x - minX) * fpp))
            pair(20, fmt((maxY - c.y) * fpp))
            pair(30, "0.0")
            pair(40, "6.0")
            pair(1, labelText)
        }
        pair(0, "ENDSEC")
        pair(0, "EOF")

        outFile.writeText(sb.toString(), Charsets.UTF_8)
    }

    private fun writeSvg(outFile: File, state: AutoDagUiState) {
        val fpp = state.feetPerPx
        val bmp = state.filteredBitmap ?: state.sourceBitmap
        val allPts = state.plots.flatMap { it.points }
        val pad = 40f
        val minX = (allPts.minOfOrNull { it.x } ?: 0f) - pad
        val minY = (allPts.minOfOrNull { it.y } ?: 0f) - pad
        val maxX = (allPts.maxOfOrNull { it.x } ?: (bmp?.width?.toFloat() ?: 800f)) + pad
        val maxY = (allPts.maxOfOrNull { it.y } ?: (bmp?.height?.toFloat() ?: 800f)) + pad
        val w = (maxX - minX).coerceAtLeast(100f)
        val h = (maxY - minY).coerceAtLeast(100f)

        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${fmt(w.toDouble())} ${fmt(h.toDouble())}" width="${w.toInt()}" height="${h.toInt()}">""")
        sb.appendLine("""  <rect width="100%" height="100%" fill="#FFFFFF"/>""")

        state.plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            val hex = String.format(Locale.US, "#%06X", 0xFFFFFF and plot.colorArgb)
            val ptsStr = plot.points.joinToString(" ") { "${fmt((it.x - minX).toDouble())},${fmt((it.y - minY).toDouble())}" }
            val fillOpacity = (state.displaySettings.fillAlphaPercent / 100f).coerceIn(0.05f, 0.55f)
            sb.appendLine("""  <polygon points="$ptsStr" fill="$hex" fill-opacity="${fmt(fillOpacity.toDouble())}" stroke="$hex" stroke-width="2.5"/>""")
            val c = plot.centroid()
            val areaStr = AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), state.displaySettings.areaUnit)
            sb.appendLine("""  <text x="${fmt((c.x - minX).toDouble())}" y="${fmt((c.y - minY - 4f).toDouble())}" text-anchor="middle" font-family="sans-serif" font-size="14" font-weight="bold" fill="$hex">${xmlEscape(plot.label)}</text>""")
            sb.appendLine("""  <text x="${fmt((c.x - minX).toDouble())}" y="${fmt((c.y - minY + 14f).toDouble())}" text-anchor="middle" font-family="sans-serif" font-size="12" fill="#0A2447">${xmlEscape(areaStr)}</text>""")
        }
        sb.appendLine("</svg>")
        outFile.writeText(sb.toString(), Charsets.UTF_8)
    }

    private fun writeRaster(
        outFile: File,
        state: AutoDagUiState,
        compressFormat: Bitmap.CompressFormat,
        transparent: Boolean,
    ) {
        val base = state.filteredBitmap ?: state.sourceBitmap
        val outW: Int
        val outH: Int
        val drawBmp: Bitmap?
        if (!transparent && base != null && !base.isRecycled) {
            val scale = min(1f, 2200f / max(base.width, base.height).coerceAtLeast(1))
            outW = (base.width * scale).toInt().coerceAtLeast(1)
            outH = (base.height * scale).toInt().coerceAtLeast(1)
            drawBmp = if (scale < 0.99f) Bitmap.createScaledBitmap(base, outW, outH, true) else base
        } else {
            val wSrc = base?.width ?: 1600
            val hSrc = base?.height ?: 1600
            val scale = min(1f, 2200f / max(wSrc, hSrc).coerceAtLeast(1))
            outW = (wSrc * scale).toInt().coerceAtLeast(1)
            outH = (hSrc * scale).toInt().coerceAtLeast(1)
            drawBmp = null
        }

        val scaleX = outW.toFloat() / (base?.width?.toFloat()?.coerceAtLeast(1f) ?: outW.toFloat())
        val scaleY = outH.toFloat() / (base?.height?.toFloat()?.coerceAtLeast(1f) ?: outH.toFloat())

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        if (transparent) {
            canvas.drawColor(Color.TRANSPARENT)
        } else {
            canvas.drawColor(Color.WHITE)
            if (drawBmp != null) {
                canvas.drawBitmap(drawBmp, 0f, 0f, null)
            }
        }

        val fpp = state.feetPerPx
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(2.5f, outW * 0.0022f)
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = max(16f, outW * 0.015f)
        }
        val haloPaint = Paint(textPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = textPaint.textSize * 0.25f
            color = Color.WHITE
        }

        state.plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            val path = Path().apply {
                moveTo(plot.points[0].x * scaleX, plot.points[0].y * scaleY)
                for (i in 1 until plot.points.size) {
                    lineTo(plot.points[i].x * scaleX, plot.points[i].y * scaleY)
                }
                close()
            }
            val alpha = ((state.displaySettings.fillAlphaPercent / 100f) * 255f).toInt().coerceIn(20, 140)
            fillPaint.color = Color.argb(alpha, Color.red(plot.colorArgb), Color.green(plot.colorArgb), Color.blue(plot.colorArgb))
            canvas.drawPath(path, fillPaint)
            strokePaint.color = plot.colorArgb
            canvas.drawPath(path, strokePaint)

            val c = plot.centroid()
            val cx = c.x * scaleX
            val cy = c.y * scaleY
            textPaint.color = plot.colorArgb
            canvas.drawText(plot.label, cx, cy - textPaint.textSize * 0.2f, haloPaint)
            canvas.drawText(plot.label, cx, cy - textPaint.textSize * 0.2f, textPaint)
            val areaTxt = AutoDagFormatter.formatArea(plot.areaSqFeet(fpp), state.displaySettings.areaUnit)
            textPaint.color = Color.parseColor("#0A2447")
            canvas.drawText(areaTxt, cx, cy + textPaint.textSize * 0.95f, haloPaint)
            canvas.drawText(areaTxt, cx, cy + textPaint.textSize * 0.95f, textPaint)
        }

        FileOutputStream(outFile).use { fos ->
            val quality = if (compressFormat == Bitmap.CompressFormat.JPEG) 92 else 100
            result.compress(compressFormat, quality, fos)
        }
        result.recycle()
        if (drawBmp != null && drawBmp !== base && !drawBmp.isRecycled) drawBmp.recycle()
    }

    private fun writeKmz(outFile: File, state: AutoDagUiState) {
        val fpp = state.feetPerPx
        val originLat = 22.3569
        val originLng = 91.7832
        val metersPerDegLat = 111_319.49079327358
        val cosLat = cos(Math.toRadians(originLat)).coerceAtLeast(0.05)
        val feetToMeter = 0.3048
        val allPts = state.plots.flatMap { it.points }
        val refX = allPts.map { it.x }.average().takeIf { !it.isNaN() }?.toFloat() ?: 0f
        val refY = allPts.map { it.y }.average().takeIf { !it.isNaN() }?.toFloat() ?: 0f

        val kml = StringBuilder()
        kml.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        kml.appendLine("""<kml xmlns="http://www.opengis.net/kml/2.2">""")
        kml.appendLine("  <Document>")
        kml.appendLine("    <name>${xmlEscape(state.sessionTitle.ifBlank { "AutoDag Plots" })}</name>")
        kml.appendLine("    <description>Estimated local-tangent plot layout (not georeferenced GPS)</description>")

        state.plots.forEach { plot ->
            if (plot.points.size < 3) return@forEach
            val r = Color.red(plot.colorArgb)
            val g = Color.green(plot.colorArgb)
            val b = Color.blue(plot.colorArgb)
            val lineCol = String.format(Locale.US, "FF%02X%02X%02X", b, g, r)
            val fillCol = String.format(Locale.US, "55%02X%02X%02X", b, g, r)
            val coords = (plot.points + plot.points.first()).joinToString(" ") { p ->
                val eastM = (p.x - refX) * fpp * feetToMeter
                val northM = -(p.y - refY) * fpp * feetToMeter
                val lat = originLat + northM / metersPerDegLat
                val lng = originLng + eastM / (metersPerDegLat * cosLat)
                String.format(Locale.US, "%.7f,%.7f,0", lng, lat)
            }
            val desc = "শতক: ${AutoDagFormatter.formatDecimal(plot.areaDecimal(fpp))} | বর্গফুট: ${AutoDagFormatter.formatSqFt(plot.areaSqFeet(fpp))}"
            kml.appendLine("    <Placemark>")
            kml.appendLine("      <name>${xmlEscape(plot.label)}</name>")
            kml.appendLine("      <description>${xmlEscape(desc)}</description>")
            kml.appendLine("      <Style><LineStyle><color>$lineCol</color><width>2.5</width></LineStyle><PolyStyle><color>$fillCol</color></PolyStyle></Style>")
            kml.appendLine("      <Polygon><outerBoundaryIs><LinearRing><coordinates>$coords</coordinates></LinearRing></outerBoundaryIs></Polygon>")
            kml.appendLine("    </Placemark>")
        }

        kml.appendLine("  </Document>")
        kml.appendLine("</kml>")

        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            zos.putNextEntry(ZipEntry("doc.kml"))
            zos.write(kml.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
    }

    private fun saveCopyToDownloads(context: Context, src: File, displayName: String, mimeType: String) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/KaramullahCad")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
                resolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "KaramullahCad").apply { mkdirs() }
                src.copyTo(File(dir, displayName), overwrite = true)
            }
        }
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.3f", v)

    private fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
