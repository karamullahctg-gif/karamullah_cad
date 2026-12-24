package com.example.ui.mapnoksha

import com.example.ui.common.GeoAreaCalculator
import com.example.ui.common.MeasuredPlot
import com.example.ui.common.DistanceUnit
import com.example.ui.common.AreaUnit
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.content.FileProvider
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

data class KmzLayerInput(
    val name: String,
    val bitmap: Bitmap,
    val sheetPoints: List<PointFData>,
    val mapPoints: List<GeoPoint>,
    val opacity: Float = 0.72f,
    val warpPointCount: Int? = null,
)

private data class PreWarpedOverlay(
    val name: String,
    val href: String,
    val bitmap: Bitmap,
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double,
    val opacity: Float,
)

/**
 * Free, pure Kotlin KML & KMZ exporter for Google Earth / Google My Maps / GIS apps.
 * Pre-warps 2-point rotated and 4-point perspective-warped Mouza sheets onto exact
 * North-up transparent PNGs so <LatLonBox> aligns with meter accuracy anywhere!
 */
object KmlKmzExporter {

    private const val METERS_PER_DEG_LAT = 111_319.49079327358
    private const val MAX_WARPED_EXPORT_DIM = 1600

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun argbToKmlColor(argb: Int, alphaHex: String = "CC"): String {
        val b = String.format(Locale.US, "%02X", Color.blue(argb))
        val g = String.format(Locale.US, "%02X", Color.green(argb))
        val r = String.format(Locale.US, "%02X", Color.red(argb))
        return "$alphaHex$b$g$r"
    }

    private fun opacityToKmlColor(opacity: Float): String {
        val a = (opacity.coerceIn(0.1f, 1f) * 255f).roundToInt().coerceIn(25, 255)
        return String.format(Locale.US, "%02XFFFFFF", a)
    }

    /**
     * Warps [layer] into a North-up transparent ARGB bitmap aligned with its true geo-referenced
     * corner bounds so rotated or perspective-warped sheets match Google Earth / My Maps 1:1.
     */
    private fun preWarpLayer(layer: KmzLayerInput, href: String): PreWarpedOverlay? {
        val bmp = layer.bitmap
        if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return null
        val available = minOf(layer.sheetPoints.size, layer.mapPoints.size)
        val requested = layer.warpPointCount ?: available
        val effective = minOf(available, requested)
        val useCount = when {
            effective >= 4 -> 4
            effective >= 2 -> 2
            else -> return null
        }

        val cLat = layer.mapPoints.take(useCount).map { it.latitude }.average()
        val cLng = layer.mapPoints.take(useCount).map { it.longitude }.average()
        val cosLat = cos(Math.toRadians(cLat)).coerceAtLeast(0.01)

        val src = FloatArray(useCount * 2)
        val dstMeters = FloatArray(useCount * 2)
        for (i in 0 until useCount) {
            src[i * 2] = layer.sheetPoints[i].x
            src[i * 2 + 1] = layer.sheetPoints[i].y
            val eastM = (layer.mapPoints[i].longitude - cLng) * METERS_PER_DEG_LAT * cosLat
            val northM = (layer.mapPoints[i].latitude - cLat) * METERS_PER_DEG_LAT
            // Screen Y points downward = South
            dstMeters[i * 2] = eastM.toFloat()
            dstMeters[i * 2 + 1] = (-northM).toFloat()
        }

        val polyMatrix = Matrix()
        if (!polyMatrix.setPolyToPoly(src, 0, dstMeters, 0, useCount)) {
            return null
        }

        // Map all 4 outer sheet corners into real-world tangent-plane meters
        val corners = floatArrayOf(
            0f, 0f,
            bmp.width.toFloat(), 0f,
            bmp.width.toFloat(), bmp.height.toFloat(),
            0f, bmp.height.toFloat(),
        )
        polyMatrix.mapPoints(corners)
        if (corners.any { !it.isFinite() }) return null

        val minE = minOf(corners[0], corners[2], corners[4], corners[6]).toDouble()
        val maxE = maxOf(corners[0], corners[2], corners[4], corners[6]).toDouble()
        val minS = minOf(corners[1], corners[3], corners[5], corners[7]).toDouble()
        val maxS = maxOf(corners[1], corners[3], corners[5], corners[7]).toDouble()

        val spanE = (maxE - minE).coerceAtLeast(1.0)
        val spanN = (maxS - minS).coerceAtLeast(1.0)
        if (!spanE.isFinite() || !spanN.isFinite() || spanE > 150_000.0 || spanN > 150_000.0) {
            return null
        }
        val longest = max(spanE, spanN)
        val pxPerMeter = (MAX_WARPED_EXPORT_DIM.toDouble() / longest)

        val outW = (spanE * pxPerMeter).roundToInt().coerceIn(64, MAX_WARPED_EXPORT_DIM)
        val outH = (spanN * pxPerMeter).roundToInt().coerceIn(64, MAX_WARPED_EXPORT_DIM)

        val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        val drawMatrix = Matrix(polyMatrix)
        drawMatrix.postTranslate((-minE).toFloat(), (-minS).toFloat())
        drawMatrix.postScale(outW / spanE.toFloat(), outH / spanN.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bmp, drawMatrix, paint)

        val northLat = cLat + (-minS / METERS_PER_DEG_LAT)
        val southLat = cLat + (-maxS / METERS_PER_DEG_LAT)
        val eastLng = cLng + (maxE / (METERS_PER_DEG_LAT * cosLat))
        val westLng = cLng + (minE / (METERS_PER_DEG_LAT * cosLat))

        return PreWarpedOverlay(
            name = layer.name,
            href = href,
            bitmap = outBmp,
            north = northLat,
            south = southLat,
            east = eastLng,
            west = westLng,
            opacity = layer.opacity,
        )
    }

    private fun buildKml(
        title: String,
        mapPoints: List<GeoPoint>,
        plots: List<MeasuredPlot>,
        tapePoints: List<GeoPoint>,
        distanceUnit: DistanceUnit,
        overlays: List<PreWarpedOverlay> = emptyList(),
    ): String {
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<kml xmlns="http://www.opengis.net/kml/2.2">""")
        sb.appendLine("<Document>")
        sb.appendLine("  <name>${escapeXml(title)}</name>")

        // Exact North-up pre-warped GroundOverlays (one per visible layer!)
        overlays.forEach { ov ->
            sb.appendLine("  <GroundOverlay>")
            sb.appendLine("    <name>${escapeXml(ov.name)}</name>")
            sb.appendLine("    <color>${opacityToKmlColor(ov.opacity)}</color>")
            sb.appendLine("    <Icon><href>${escapeXml(ov.href)}</href></Icon>")
            sb.appendLine("    <LatLonBox>")
            sb.appendLine("      <north>${ov.north}</north><south>${ov.south}</south>")
            sb.appendLine("      <east>${ov.east}</east><west>${ov.west}</west>")
            sb.appendLine("    </LatLonBox>")
            sb.appendLine("  </GroundOverlay>")
        }

        // Control points of active layer
        mapPoints.forEachIndexed { idx, gp ->
            sb.appendLine("  <Placemark>")
            sb.appendLine("    <name>পয়েন্ট ${toBengaliDigits(idx + 1)}</name>")
            sb.appendLine("    <Point><coordinates>${gp.longitude},${gp.latitude},0</coordinates></Point>")
            sb.appendLine("  </Placemark>")
        }

        // Measured plots (polygons)
        plots.forEach { plot ->
            if (plot.points.size >= 3) {
                val areaSqM = GeoAreaCalculator.polygonAreaSqMeters(plot.points)
                val perimM = GeoAreaCalculator.polygonPerimeterMeters(plot.points)
                val desc = "${AreaUnit.DECIMAL.format(areaSqM)} | ${AreaUnit.KATHA.format(areaSqM)} | ${AreaUnit.SQ_FEET.format(areaSqM)} | পরিসীমা: ${distanceUnit.format(perimM)}"
                val lineColor = argbToKmlColor(plot.colorArgb, "FF")
                val fillColor = argbToKmlColor(plot.colorArgb, "55")
                sb.appendLine("  <Placemark>")
                sb.appendLine("    <name>${escapeXml(plot.label)}</name>")
                sb.appendLine("    <description>${escapeXml(desc)}</description>")
                sb.appendLine("    <Style>")
                sb.appendLine("      <LineStyle><color>$lineColor</color><width>3</width></LineStyle>")
                sb.appendLine("      <PolyStyle><color>$fillColor</color></PolyStyle>")
                sb.appendLine("    </Style>")
                sb.appendLine("    <Polygon><outerBoundaryIs><LinearRing><coordinates>")
                plot.points.forEach { gp ->
                    sb.append("${gp.longitude},${gp.latitude},0 ")
                }
                val first = plot.points.first()
                sb.appendLine("${first.longitude},${first.latitude},0")
                sb.appendLine("    </coordinates></LinearRing></outerBoundaryIs></Polygon>")
                sb.appendLine("  </Placemark>")
            }
        }

        // Tape distance line
        if (tapePoints.size >= 2) {
            val totalM = GeoAreaCalculator.polylineLengthMeters(tapePoints)
            sb.appendLine("  <Placemark>")
            sb.appendLine("    <name>ফিতা মাপ (${distanceUnit.format(totalM)})</name>")
            sb.appendLine("    <Style><LineStyle><color>FF00D6FF</color><width>4</width></LineStyle></Style>")
            sb.appendLine("    <LineString><coordinates>")
            tapePoints.forEach { gp ->
                sb.append("${gp.longitude},${gp.latitude},0 ")
            }
            sb.appendLine("</coordinates></LineString>")
            sb.appendLine("  </Placemark>")
        }

        sb.appendLine("</Document>")
        sb.appendLine("</kml>")
        return sb.toString()
    }

    fun exportAndShareKml(
        context: Context,
        title: String,
        mapPoints: List<GeoPoint>,
        plots: List<MeasuredPlot>,
        tapePoints: List<GeoPoint>,
        distanceUnit: DistanceUnit,
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = sanitizeFileName(title)
        val outFile = File(dir, "$safeName.kml")
        val kml = buildKml(title, mapPoints, plots, tapePoints, distanceUnit)
        outFile.writeText(kml, Charsets.UTF_8)
        shareFile(context, outFile, "application/vnd.google-earth.kml+xml", "$title (KML)")
        return outFile
    }

    suspend fun exportAndShareKmzAsync(
        context: Context,
        title: String,
        layers: List<KmzLayerInput>,
        mapPoints: List<GeoPoint>,
        plots: List<MeasuredPlot>,
        tapePoints: List<GeoPoint>,
        distanceUnit: DistanceUnit,
    ): File {
        val outFile = withContext(Dispatchers.Default) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = sanitizeFileName(title)
            val file = File(dir, "$safeName.kmz")

            val warped = layers.mapIndexedNotNull { idx, layer ->
                preWarpLayer(layer, "files/layer_${idx + 1}.png")
            }

            val kml = buildKml(title, mapPoints, plots, tapePoints, distanceUnit, warped)

            withContext(Dispatchers.IO) {
                ZipOutputStream(FileOutputStream(file)).use { zos ->
                    zos.putNextEntry(ZipEntry("doc.kml"))
                    zos.write(kml.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    warped.forEach { ov ->
                        zos.putNextEntry(ZipEntry(ov.href))
                        ov.bitmap.compress(Bitmap.CompressFormat.PNG, 92, zos)
                        zos.closeEntry()
                        ov.bitmap.recycle()
                    }
                }
            }
            file
        }
        shareFile(context, outFile, "application/vnd.google-earth.kmz", "$title (KMZ)")
        return outFile
    }

    fun shareSummaryText(
        context: Context,
        title: String,
        mapPoints: List<GeoPoint>,
        plots: List<MeasuredPlot>,
        tapePoints: List<GeoPoint>,
        distanceUnit: DistanceUnit,
    ) {
        val text = buildString {
            appendLine("ম্যাপে নকশা ওভারলে — $title")
            appendLine("--------------------------")
            if (plots.isNotEmpty()) {
                plots.forEach { plot ->
                    if (plot.points.size >= 3) {
                        val areaSqM = GeoAreaCalculator.polygonAreaSqMeters(plot.points)
                        val perimM = GeoAreaCalculator.polygonPerimeterMeters(plot.points)
                        appendLine("${plot.label}: ${AreaUnit.DECIMAL.format(areaSqM)} | ${AreaUnit.KATHA.format(areaSqM)} | ${AreaUnit.SQ_FEET.format(areaSqM)} | পরিসীমা: ${distanceUnit.format(perimM)}")
                    }
                }
            }
            if (tapePoints.size >= 2) {
                appendLine("ফিতা মাপ: ${distanceUnit.format(GeoAreaCalculator.polylineLengthMeters(tapePoints))}")
            }
            if (mapPoints.isNotEmpty()) {
                val center = GeoAreaCalculator.polygonCentroid(mapPoints)
                if (center != null) {
                    val latStr = String.format(Locale.US, "%.6f", center.latitude)
                    val lngStr = String.format(Locale.US, "%.6f", center.longitude)
                    appendLine("অবস্থান: $latStr, $lngStr")
                    appendLine("Google Maps: https://maps.google.com/?q=$latStr,$lngStr")
                }
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        launchShareChooser(context, intent, "পরিমাপ রিপোর্ট শেয়ার করুন")
    }

    private fun shareFile(context: Context, file: File, mimeType: String, subject: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launchShareChooser(context, intent, "এক্সপোর্ট / শেয়ার করুন")
    }

    private fun launchShareChooser(context: Context, intent: Intent, chooserTitle: String) {
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            throw IllegalStateException("শেয়ার করার মতো কোনো অ্যাপ পাওয়া যায়নি")
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val clean = raw.replace(Regex("""[^\w\u0980-\u09FF-]+"""), "_").trim('_')
        return clean.ifBlank { "mouza_map_export" }.take(40)
    }
}
