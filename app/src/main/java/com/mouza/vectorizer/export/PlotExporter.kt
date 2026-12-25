package com.mouza.vectorizer.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.ocr.BanglaDigits
import java.io.File
import java.util.Locale
import kotlin.math.atan2

/** প্লটের মাপের তালিকা (CSV) ও নকশার ওপর মাপ লেখা PDF। */
object PlotExporter {

    fun csv(r: MapResult, file: File) {
        val fpp = r.ftPerPx
        file.bufferedWriter(Charsets.UTF_8).use { o ->
            o.write("\uFEFF")
            o.write("প্লট আইডি,দাগ নম্বর,ধরন,কোণা সংখ্যা,ক্ষেত্রফল (শতাংশ),ক্ষেত্রফল (বর্গফুট),ক্ষেত্রফল (একর)," +
                    "নকশা থেকে ক্ষেত্রফল (বর্গফুট),মাপ থেকে ক্ষেত্রফল (বর্গফুট),পরিসীমা (ফুট),বাহু (ফুট),কর্ণ (ফুট),হাতে সংশোধিত,উত্তল\n")
            for (pl in r.plots) {
                val m = PlotMeasure.measure(pl, fpp)
                val sides = (0 until pl.n).joinToString("; ") { i ->
                    val j = (i + 1) % pl.n
                    "${PlotMeasure.vertexName(i)}-${PlotMeasure.vertexName(j)}=${f(m.sidesFt[i], 1)}" + if (pl.sideOverrideFt.containsKey(i)) "*" else ""
                }
                val diags = m.diags.withIndex().joinToString("; ") { (k, d) ->
                    "${PlotMeasure.vertexName(d.a)}-${PlotMeasure.vertexName(d.b)}=${f(m.diagsFt[k], 1)}" + if (pl.diagOverrideFt.containsKey(k)) "*" else ""
                }
                o.write("${pl.id},${BanglaDigits.toBn(pl.dag)},${pl.kind.bn},${pl.n},${f(m.decimal, 2)},${f(m.areaSqFt, 0)},${f(m.acre, 4)}," +
                        "${f(m.shapeAreaSqFt, 0)},${m.heronAreaSqFt?.let { f(it, 0) } ?: ""},${f(m.perimeterFt, 1)}," +
                        "\"$sides\",\"$diags\",${if (pl.edited) "হ্যাঁ" else ""},${if (m.convex) "হ্যাঁ" else "না"}\n")
            }
            o.write("\nস্কেল,\"নকশার ১ ইঞ্চি = ${f(r.scale.feetPerMapInch, 1)} ফুট, ক্যালিব্রেশন গুণক ${f(r.scale.calibration, 4)}\"\n")
            o.write("টীকা,\"* = হাতে দেওয়া মাপ। মাপ থেকে ক্ষেত্রফল = ক কোণা থেকে ত্রিভুজে ভাগ করে হেরনের সূত্র।\"\n")
        }
    }

    /** নকশার ওপর প্রতিটি প্লটের বাহু (নীল), কর্ণ (ধূসর) ও ক্ষেত্রফল (সবুজ) লেখা PDF। */
    fun pdf(r: MapResult, file: File) {
        val wPt = (r.width * r.mmPerPx / 25.4 * 72).toInt(); val hPt = (r.height * r.mmPerPx / 25.4 * 72).toInt()
        val sc = wPt.toFloat() / r.width
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(wPt, hPt, 1).create())
        val c = page.canvas; c.drawColor(Color.WHITE); c.scale(sc, sc)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = 0.8f / sc }
        val path = Path()
        for (pl in r.lines) { val xy = pl.xy; path.moveTo(xy[0], xy[1]); for (i in 1 until xy.size / 2) path.lineTo(xy[2 * i], xy[2 * i + 1]) }
        c.drawPath(path, line)
        val diagP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(150, 150, 150); strokeWidth = 0.3f / sc
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(2f / sc, 1.5f / sc), 0f) }
        val sideT = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 70, 200); textSize = 1.8f / sc; textAlign = Paint.Align.CENTER }
        val diagT = Paint(sideT).apply { color = Color.rgb(110, 110, 110); textSize = 1.5f / sc }
        val areaT = Paint(sideT).apply { color = Color.rgb(0, 120, 0); textSize = 2.6f / sc; isFakeBoldText = true }
        val editT = Paint(sideT).apply { color = Color.rgb(200, 0, 160) }
        val fpp = r.ftPerPx
        for (pl in r.plots) {
            if (!pl.kind.isPrimaryLand) continue
            val m = PlotMeasure.measure(pl, fpp); val p = pl.pts; val n = pl.n
            val fillPaint = when (pl.kind) {
                com.mouza.vectorizer.core.PlotKind.POND -> Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.argb(42, 14, 165, 233) }
                com.mouza.vectorizer.core.PlotKind.HOUSE -> Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.argb(38, 245, 158, 11) }
                else -> null
            }
            if (fillPaint != null && n >= 3) {
                val pp = Path().apply { moveTo(p[0], p[1]); for (i in 1 until n) lineTo(p[2 * i], p[2 * i + 1]); close() }
                c.drawPath(pp, fillPaint)
            }
            m.diags.forEachIndexed { k, d ->
                c.drawLine(p[2 * d.a], p[2 * d.a + 1], p[2 * d.b], p[2 * d.b + 1], diagP)
                drawAlong(c, p[2 * d.a], p[2 * d.a + 1], p[2 * d.b], p[2 * d.b + 1], BanglaDigits.toBn(f(m.diagsFt[k], 0)), diagT)
            }
            for (i in 0 until n) {
                val j = (i + 1) % n
                if (m.sidesFt[i] / fpp < 10) continue   // খুব ছোট বাহুতে লেখা বসে না
                drawAlong(c, p[2 * i], p[2 * i + 1], p[2 * j], p[2 * j + 1], BanglaDigits.toBn(f(m.sidesFt[i], 0)),
                    if (pl.sideOverrideFt.containsKey(i)) editT else sideT)
            }
            val (cx, cy) = PlotMeasure.centroid(p)
            val kindTag = if (pl.kind != com.mouza.vectorizer.core.PlotKind.PLOT) " (${pl.kind.shortBn})" else ""
            if (pl.dag.isNotEmpty() || kindTag.isNotEmpty()) c.drawText(BanglaDigits.toBn(pl.dag) + kindTag, cx, cy - areaT.textSize * 0.2f, areaT)
            c.drawText(BanglaDigits.toBn(f(m.decimal, 2)) + " শতাংশ", cx, cy + areaT.textSize, areaT)
        }
        doc.finishPage(page); file.outputStream().use { doc.writeTo(it) }; doc.close()
    }

    private fun drawAlong(c: android.graphics.Canvas, ax: Float, ay: Float, bx: Float, by: Float, t: String, p: Paint) {
        var ang = Math.toDegrees(atan2((by - ay).toDouble(), (bx - ax).toDouble())).toFloat()
        if (ang > 90) ang -= 180f; if (ang < -90) ang += 180f
        c.save(); c.translate((ax + bx) / 2, (ay + by) / 2); c.rotate(ang)
        c.drawText(t, 0f, -p.textSize * 0.25f, p); c.restore()
    }

    private fun f(v: Double, d: Int) = String.format(Locale.US, "%.${d}f", v)
}
