package com.mouza.vectorizer.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.ocr.BanglaDigits
import java.io.File

/**
 * আসল কাগজের মাপে (যেমন A1) ভেক্টর PDF। Android-এর PdfDocument Path-গুলো ভেক্টর হিসেবেই লেখে,
 * তাই যত খুশি জুম করলেও রেখা ঝাপসা হয় না। overlayDag = true দিলে যাচাইয়ের জন্য রঙিন OCR নম্বর বসে।
 */
object PdfExporter {
    fun write(r: MapResult, file: File, overlayDag: Boolean) {
        val wPt = (r.width * r.mmPerPx / 25.4 * 72).toInt()
        val hPt = (r.height * r.mmPerPx / 25.4 * 72).toInt()
        val sc = wPt.toFloat() / r.width
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(wPt, hPt, 1).create())
        val c = page.canvas
        c.drawColor(Color.WHITE)
        c.scale(sc, sc)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = 0.9f / sc
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val p = Path()
        for (pl in r.lines) addPath(p, pl.xy, false)
        c.drawPath(p, line)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.rgb(26, 26, 26) }
        val tp = Path().apply { fillType = Path.FillType.EVEN_ODD }
        for (pl in r.textShapes) addPath(tp, pl.xy, true)
        c.drawPath(tp, fill)

        if (overlayDag) {
            val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 3.2f / sc; textAlign = Paint.Align.CENTER }
            for (d in r.dags) {
                if (d.value.isEmpty()) continue
                txt.color = when (d.status) {
                    DagStatus.CONFIRMED, DagStatus.EDITED -> Color.rgb(0, 140, 0)
                    DagStatus.UNCERTAIN -> Color.rgb(230, 115, 0)
                    DagStatus.FRAGMENT -> Color.rgb(217, 0, 0)
                }
                c.drawText(BanglaDigits.toBn(d.value), d.box.cx, d.box.y - 2f, txt)
            }
        }
        doc.finishPage(page)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    private fun addPath(p: Path, xy: FloatArray, close: Boolean) {
        if (xy.size < 4) return
        p.moveTo(xy[0], xy[1])
        for (i in 1 until xy.size / 2) p.lineTo(xy[2 * i], xy[2 * i + 1])
        if (close) p.close()
    }
}
