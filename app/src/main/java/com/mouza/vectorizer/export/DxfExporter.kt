package com.mouza.vectorizer.export

import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.core.PlotMeasure
import kotlin.math.atan2
import java.io.File
import java.io.Writer
import java.util.Locale

/**
 * AutoCAD R12 ASCII DXF (AutoCAD, QGIS, LibreCAD সবাই পড়তে পারে)। একক: mm, Y উপরের দিকে।
 * লেয়ার: BOUNDARY (সীমানা), DAG_NO (দাগ নম্বরের আকৃতি), DAG_TEXT (OCR করা নম্বর, আসল TEXT),
 * PLOTS (প্লট বহুভুজ), PLOT_SIDE (বাহুর মাপ, ফুট), PLOT_DIAG (কর্ণ), PLOT_AREA (দাগ + শতাংশ)।
 */
object DxfExporter {
    fun write(r: MapResult, file: File, textHeightMm: Double = 1.2) {
        val s = r.mmPerPx; val h = r.height
        file.bufferedWriter(Charsets.US_ASCII).use { o ->
            g(o, 0, "SECTION"); g(o, 2, "HEADER")
            g(o, 9, "\$ACADVER"); g(o, 1, "AC1009")
            g(o, 9, "\$INSUNITS"); g(o, 70, "4")
            g(o, 0, "ENDSEC")
            g(o, 0, "SECTION"); g(o, 2, "ENTITIES")
            for (p in r.lines) poly(o, "BOUNDARY", 7, p.xy, false, s, h)
            for (p in r.textShapes) poly(o, "DAG_NO", 1, p.xy, true, s, h)
            for (d in r.dags) {
                if (d.value.isEmpty()) continue
                val color = when (d.status) {
                    DagStatus.CONFIRMED, DagStatus.EDITED -> 3
                    DagStatus.UNCERTAIN -> 2
                    DagStatus.FRAGMENT -> 1
                }
                val x = d.box.cx * s; val y = (h - d.box.cy) * s
                g(o, 0, "TEXT"); g(o, 8, "DAG_TEXT"); g(o, 62, color.toString())
                g(o, 10, n(x)); g(o, 20, n(y)); g(o, 30, "0.0")
                g(o, 40, n(textHeightMm)); g(o, 1, d.value)
                g(o, 72, "1"); g(o, 73, "2")                  // মাঝখানে বসানো
                g(o, 11, n(x)); g(o, 21, n(y)); g(o, 31, "0.0")
            }
            // প্লট ও মাপ
            val fpp = r.ftPerPx
            val drawnDxfSides = HashSet<String>()
            for (pl in r.plots) {
                poly(o, "PLOTS", if (pl.edited) 6 else 4, pl.pts, true, s, h)
                val m = PlotMeasure.measure(pl, fpp)
                val n = pl.n
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    val ax = pl.pts[2 * i]; val ay = pl.pts[2 * i + 1]; val bx = pl.pts[2 * j]; val by = pl.pts[2 * j + 1]
                    val eKey = com.mouza.vectorizer.core.PlotTopology.edgeKey(ax, ay, bx, by)
                    if (!drawnDxfSides.add(eKey)) continue
                    var ang = Math.toDegrees(atan2(-(by - ay).toDouble(), (bx - ax).toDouble()))
                    if (ang > 90) ang -= 180; if (ang < -90) ang += 180   // উল্টো লেখা এড়াতে
                    text(o, "PLOT_SIDE", (ax + bx) / 2 * s, (h - (ay + by) / 2) * s, textHeightMm * 0.6,
                        String.format(Locale.US, "%.1f'", m.sidesFt[i]), ang, if (pl.sideOverrideFt.containsKey(i)) 6 else 5)
                }
                m.diags.forEachIndexed { k, d ->
                    val ax = pl.pts[2 * d.a]; val ay = pl.pts[2 * d.a + 1]; val bx = pl.pts[2 * d.b]; val by = pl.pts[2 * d.b + 1]
                    line(o, "PLOT_DIAG", ax * s, (h - ay) * s, bx * s, (h - by) * s)
                    var ang = Math.toDegrees(atan2(-(by - ay).toDouble(), (bx - ax).toDouble()))
                    if (ang > 90) ang -= 180; if (ang < -90) ang += 180
                    text(o, "PLOT_DIAG", (ax + bx) / 2 * s, (h - (ay + by) / 2) * s, textHeightMm * 0.5,
                        String.format(Locale.US, "%.1f'", m.diagsFt[k]), ang, 8)
                }
                val (cx, cy) = PlotMeasure.centroid(pl.pts)
                val label = (if (pl.dag.isNotEmpty()) pl.dag + "  " else "") + String.format(Locale.US, "%.2f dec", m.decimal)
                text(o, "PLOT_AREA", cx * s, (h - cy) * s - textHeightMm, textHeightMm * 0.7, label, 0.0, 3)
            }
            g(o, 0, "ENDSEC"); g(o, 0, "EOF")
        }
    }

    private fun poly(o: Writer, layer: String, color: Int, xy: FloatArray, closed: Boolean, s: Double, h: Int) {
        g(o, 0, "POLYLINE"); g(o, 8, layer); g(o, 62, color.toString()); g(o, 66, "1")
        g(o, 10, "0.0"); g(o, 20, "0.0"); g(o, 30, "0.0"); g(o, 70, if (closed) "1" else "0")
        for (i in 0 until xy.size / 2) {
            g(o, 0, "VERTEX"); g(o, 8, layer)
            g(o, 10, n(xy[2 * i] * s)); g(o, 20, n((h - xy[2 * i + 1]) * s)); g(o, 30, "0.0")
        }
        g(o, 0, "SEQEND"); g(o, 8, layer)
    }

    private fun text(o: Writer, layer: String, x: Double, y: Double, ht: Double, v: String, rot: Double, color: Int) {
        g(o, 0, "TEXT"); g(o, 8, layer); g(o, 62, color.toString())
        g(o, 10, n(x)); g(o, 20, n(y)); g(o, 30, "0.0"); g(o, 40, n(ht)); g(o, 1, v)
        g(o, 50, n(rot)); g(o, 72, "1"); g(o, 73, "2")
        g(o, 11, n(x)); g(o, 21, n(y)); g(o, 31, "0.0")
    }

    private fun line(o: Writer, layer: String, x1: Double, y1: Double, x2: Double, y2: Double) {
        g(o, 0, "LINE"); g(o, 8, layer); g(o, 62, "8")
        g(o, 10, n(x1)); g(o, 20, n(y1)); g(o, 30, "0.0"); g(o, 11, n(x2)); g(o, 21, n(y2)); g(o, 31, "0.0")
    }

    private fun g(o: Writer, code: Int, v: String) { o.write(code.toString()); o.write("\n"); o.write(v); o.write("\n") }
    private fun n(v: Double) = String.format(Locale.US, "%.3f", v)
}
