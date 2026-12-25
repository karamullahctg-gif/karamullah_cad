package com.mouza.vectorizer.export

import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.ocr.BanglaDigits
import java.io.File
import java.util.Locale

/** Inkscape-এ আলাদা লেয়ারসহ খোলা যায় এমন SVG। */
object SvgExporter {
    fun write(r: MapResult, file: File, withDagText: Boolean = true) {
        val wMm = r.width * r.mmPerPx; val hMm = r.height * r.mmPerPx
        file.bufferedWriter(Charsets.UTF_8).use { o ->
            o.write("""<svg xmlns="http://www.w3.org/2000/svg" xmlns:inkscape="http://www.inkscape.org/namespaces/inkscape" """)
            o.write("""viewBox="0 0 ${r.width} ${r.height}" width="${f(wMm)}mm" height="${f(hMm)}mm">""" + "\n")
            o.write("""<rect width="${r.width}" height="${r.height}" fill="white"/>""" + "\n")
            o.write("""<g id="boundary_lines" inkscape:groupmode="layer" inkscape:label="Lines" fill="none" stroke="black" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">""" + "\n")
            for (p in r.lines) { o.write("<path d=\""); path(o, p.xy, false); o.write("\"/>\n") }
            o.write("</g>\n")
            o.write("""<g id="dag_shapes" inkscape:groupmode="layer" inkscape:label="Dag shapes" fill="#1a1a1a" fill-rule="evenodd"><path d="""")
            for (p in r.textShapes) { path(o, p.xy, true); o.write(" ") }
            o.write("\"/></g>\n")
            if (withDagText) {
                o.write("""<g id="dag_text" inkscape:groupmode="layer" inkscape:label="Dag text (OCR)" font-family="sans-serif" font-size="14" text-anchor="middle">""" + "\n")
                for (d in r.dags) {
                    if (d.value.isEmpty()) continue
                    val c = when (d.status) {
                        DagStatus.CONFIRMED, DagStatus.EDITED -> "#008c00"
                        DagStatus.UNCERTAIN -> "#e67300"
                        DagStatus.FRAGMENT -> "#d90000"
                    }
                    o.write("""<text x="${f(d.box.cx.toDouble())}" y="${f(d.box.y - 3.0)}" fill="$c">${BanglaDigits.toBn(d.value)}</text>""" + "\n")
                }
                o.write("</g>\n")
            }
            o.write("</svg>\n")
        }
    }

    private fun path(o: java.io.Writer, xy: FloatArray, close: Boolean) {
        for (i in 0 until xy.size / 2) {
            o.write(if (i == 0) "M" else " L"); o.write(f(xy[2 * i].toDouble())); o.write(" "); o.write(f(xy[2 * i + 1].toDouble()))
        }
        if (close) o.write(" Z")
    }

    private fun f(v: Double) = String.format(Locale.US, "%.1f", v)
}
