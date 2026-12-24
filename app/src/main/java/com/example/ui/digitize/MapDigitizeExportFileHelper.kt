package com.example.ui.digitize

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.PointFData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * File I/O, encoding, raster, and KMZ packaging helpers extracted from [MapDigitizeExportHelper].
 */
internal object MapDigitizeExportFileHelper {

    private const val EXPORT_FOLDER = "KaramullahCad"

    fun baseSlug(fileName: String): String {
        val clean = fileName.substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9_\\-\u0980-\u09FF]+"), "_")
            .trim('_')
            .take(36)
            .ifBlank { "mouza_digitized" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "${clean}_$stamp"
    }

    suspend fun exportRaster(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        theme: DigitizeThemePalette,
        includeAreaLabel: Boolean,
        annotations: List<DigitizeAnnotation>,
        transparent: Boolean,
        asJpeg: Boolean,
    ): DigitizeExportFeedback = withContext(Dispatchers.IO) {
        val minX = plots.minOfOrNull { p -> p.points.minOfOrNull { it.x } ?: 0f } ?: 0f
        val minY = plots.minOfOrNull { p -> p.points.minOfOrNull { it.y } ?: 0f } ?: 0f
        val maxX = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.x } ?: 800f } ?: 800f
        val maxY = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.y } ?: 800f } ?: 800f
        val spanW = (maxX - minX).coerceAtLeast(100f)
        val spanH = (maxY - minY).coerceAtLeast(100f)
        val s = min(2200f / max(spanW, spanH), 2.5f)
        val pad = 72f
        val bmpW = (spanW * s + pad * 2f).toInt().coerceIn(400, 2600)
        val bmpH = (spanH * s + pad * 2f).toInt().coerceIn(400, 2600)

        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (!transparent) canvas.drawColor(if (asJpeg && theme.isDark) Color.WHITE else theme.canvasBgArgb.toInt())

        val strokeCol = if (transparent || (asJpeg && theme.isDark)) Color.parseColor("#0A2447") else theme.lineArgb.toInt()
        val textCol = if (transparent || (asJpeg && theme.isDark)) Color.parseColor("#0F172A") else theme.textArgb.toInt()
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeCol
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            strokeJoin = Paint.Join.ROUND
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textCol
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
                    canvas.drawText("${MapDigitizeFormatter.formatDecimal(plot.areaDecimal(feetPerPx))} শ.", cx, cy + textPaint.textSize + 2f, textPaint)
                }
            }
        }
        val annStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.2f }
        annotations.forEach { a ->
            annStroke.color = Color.parseColor("#0369A1")
            val x1 = (a.p1.x - minX) * s + pad
            val y1 = (a.p1.y - minY) * s + pad
            val x2 = (a.p2.x - minX) * s + pad
            val y2 = (a.p2.y - minY) * s + pad
            when (a.type) {
                DigitizeAnnotationType.LINE -> canvas.drawLine(x1, y1, x2, y2, annStroke)
                DigitizeAnnotationType.CIRCLE -> canvas.drawCircle(x1, y1, hypot(x2 - x1, y2 - y1).coerceAtLeast(6f), annStroke)
                DigitizeAnnotationType.TEXT -> canvas.drawText(a.text, x1, y1, textPaint)
            }
        }

        val out = ByteArrayOutputStream()
        if (asJpeg) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        } else {
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        bmp.recycle()
        val ext = if (asJpeg) "jpg" else if (transparent) "transparent.png" else "png"
        val mime = if (asJpeg) "image/jpeg" else "image/png"
        val lbl = if (asJpeg) "JPG ছবি" else if (transparent) "Transparent PNG" else "PNG ছবি"
        saveBytes(context, out.toByteArray(), "${baseSlug(fileName)}.$ext", mime, lbl)
    }

    suspend fun exportKmz(
        context: Context,
        fileName: String,
        plots: List<DigitizePlot>,
        feetPerPx: Double,
        rfDenominator: Int = 3960,
        scaleSource: DigitizeScaleSource = DigitizeScaleSource.DEFAULT_FALLBACK,
    ): DigitizeExportFeedback = withContext(Dispatchers.IO) {
        // Local schematic origin (NOT GPS-georeferenced); explicitly documented in KML description & ExtendedData
        val originLat = 22.3569
        val originLng = 91.7832
        val metersPerDegLat = 111_319.49079327358
        val cosLat = cos(Math.toRadians(originLat)).coerceAtLeast(0.05)
        val feetToMeter = 0.3048
        val minX = plots.minOfOrNull { p -> p.points.minOfOrNull { it.x } ?: 0f } ?: 0f
        val maxY = plots.maxOfOrNull { p -> p.points.maxOfOrNull { it.y } ?: 0f } ?: 0f

        fun ringToKmlCoords(ring: List<PointFData>): String =
            (ring + ring.first()).joinToString(" ") { pt ->
                val eastM = (pt.x - minX) * feetPerPx * feetToMeter
                val northM = (maxY - pt.y) * feetPerPx * feetToMeter
                val lat = originLat + northM / metersPerDegLat
                val lng = originLng + eastM / (metersPerDegLat * cosLat)
                String.format(Locale.US, "%.7f,%.7f,0", lng, lat)
            }

        val kml = buildString(plots.size * 420) {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine("""<kml xmlns="http://www.opengis.net/kml/2.2"><Document>""")
            appendLine("""  <name>${escapeXml(fileName.substringBeforeLast('.'))}</name>""")
            appendLine("""  <description>সতর্কতা: এটি জিও-রেফারেন্সড নয় — স্থানীয় স্কিম্যাটিক স্থানাঙ্কে (নমুনা মূলবিন্দু) তৈরি। স্কেল: ১:$rfDenominator (${escapeXml(scaleSource.labelBn)})।</description>""")
            appendLine("""  <ExtendedData><Data name="Georeferenced"><value>false</value></Data><Data name="CoordinateSystem"><value>Local_Schematic_Origin</value></Data><Data name="ScaleRF"><value>1:$rfDenominator</value></Data><Data name="ScaleSource"><value>${escapeXml(scaleSource.labelEn)}</value></Data></ExtendedData>""")
            appendLine("""  <Style id="plotStyle"><LineStyle><color>ff00d7ff</color><width>2</width></LineStyle><PolyStyle><color>3300d7ff</color></PolyStyle></Style>""")
            plots.forEach { plot ->
                val outerCcw = MapDigitizeStandardsHelper.ensureCcwYUp(
                    MapDigitizeStandardsHelper.removeDuplicateVertices(plot.points)
                )
                if (outerCcw.size < 3) return@forEach
                val dec = MapDigitizeFormatter.formatDecimal(plot.areaDecimal(feetPerPx))
                val coords = ringToKmlCoords(outerCcw)
                val innerXml = plot.holes.mapNotNull { rawHole ->
                    val cwHole = MapDigitizeStandardsHelper.ensureCwYUp(
                        MapDigitizeStandardsHelper.removeDuplicateVertices(rawHole)
                    )
                    if (cwHole.size < 3) null
                    else """<innerBoundaryIs><LinearRing><coordinates>${ringToKmlCoords(cwHole)}</coordinates></LinearRing></innerBoundaryIs>"""
                }.joinToString("")
                appendLine("""  <Placemark><name>দাগ ${escapeXml(plot.displayNumber)}</name><description>ক্ষেত্রফল: $dec শতক (স্থানীয় স্কিম্যাটিক নকশা)</description><styleUrl>#plotStyle</styleUrl><Polygon><outerBoundaryIs><LinearRing><coordinates>$coords</coordinates></LinearRing></outerBoundaryIs>$innerXml</Polygon></Placemark>""")
            }
            appendLine("""</Document></kml>""")
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("doc.kml"))
            zos.write(kml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        saveBytes(context, baos.toByteArray(), "${baseSlug(fileName)}.kmz", "application/vnd.google-earth.kmz", "KMZ (Google Earth)")
    }

    fun escapeXml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    /** Encodes non-ASCII Unicode characters (e.g. Bengali notes) as CAD-safe \U+XXXX escapes. */
    fun encodeDxfText(text: String): String = buildString(text.length * 2) {
        for (ch in text) {
            when {
                ch == '\n' || ch == '\r' -> append(' ')
                ch.code in 0x20..0x7E -> append(ch)
                else -> append(String.format(Locale.US, "\\U+%04X", ch.code))
            }
        }
    }

    fun shareExport(context: Context, uriString: String, mimeType: String) {
        runCatching {
            val uri = Uri.parse(uriString)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "ফাইল শেয়ার করুন"))
        }
    }

    fun saveBytes(
        context: Context,
        bytes: ByteArray,
        outName: String,
        mimeType: String,
        formatLabel: String,
    ): DigitizeExportFeedback {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, outName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$EXPORT_FOLDER")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                try {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("ফাইল স্ট্রিম খোলা যায়নি")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    return DigitizeExportFeedback(
                        fileName = outName,
                        locationLabel = "Downloads/$EXPORT_FOLDER",
                        formatLabel = formatLabel,
                        shareUriString = uri.toString(),
                    )
                } catch (t: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw t
                }
            }
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), EXPORT_FOLDER).apply { mkdirs() }
        val file = File(dir, outName)
        FileOutputStream(file).use { it.write(bytes) }
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
        return DigitizeExportFeedback(
            fileName = outName,
            locationLabel = "App Downloads/$EXPORT_FOLDER",
            formatLabel = formatLabel,
            shareUriString = uri?.toString(),
        )
    }
}
