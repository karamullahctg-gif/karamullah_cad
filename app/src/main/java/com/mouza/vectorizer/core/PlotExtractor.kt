package com.mouza.vectorizer.core

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * ভেক্টর রেখা থেকে প্লট (বদ্ধ বহুভুজ) বের করা:
 *  1. চূড়ান্ত ভেক্টর রেখাগুলো ১ পিক্সেল চওড়া (৮-সংযুক্ত) করে আবার আঁকা।
 *  2. ফাঁকা অংশগুলোর ৪-সংযুক্ত connected components। প্রতিটি বদ্ধ অংশ = একটি প্লট।
 *     (৮-সংযুক্ত রেখা ৪-সংযুক্ত পটভূমিকে নিশ্চিতভাবে আলাদা করে।)
 *  3. অংশটিকে ১ পিক্সেল বাড়ানো (রেখার মাঝ বরাবর সীমানা পেতে), কনট্যুর, approxPolyDP।
 *  4. প্রায়-সোজা বাহুর ওপর বাড়তি কোণা বাদ (cleanPolygon)।
 *  5. প্লটের ভেতরে পড়া দাগ নম্বর যুক্ত করা।
 */
object PlotExtractor {

    fun extract(
        lines: List<Polyline>, w: Int, h: Int, dags: List<DagNumber>,
        minAreaPx: Int = 120, approxEps: Double = 1.0, maxSideFrac: Double = 0.2,
        progress: ((Float) -> Unit)? = null,
    ): List<Plot> {
        val ras = Mat.zeros(h, w, CvType.CV_8UC1)
        val mops = lines.filter { it.size >= 2 }.map { pl ->
            MatOfPoint(*Array(pl.size) { k -> Point(pl.xy[2 * k].roundToInt().toDouble(), pl.xy[2 * k + 1].roundToInt().toDouble()) })
        }
        Imgproc.polylines(ras, mops, false, Scalar(255.0), 1, Imgproc.LINE_8)
        mops.forEach { it.release() }
        val bg = Mat(); Core.compare(ras, Scalar(0.0), bg, Core.CMP_EQ); ras.release()

        val labels = Mat(); val stats = Mat(); val cent = Mat()
        val n = Imgproc.connectedComponentsWithStats(bg, labels, stats, cent, 4, CvType.CV_32S)
        bg.release(); cent.release()
        val st = IntArray(n * 5); stats.get(0, 0, st); stats.release()

        // দাগ নম্বর → কোন অংশে পড়েছে
        val dagOf = HashMap<Int, MutableList<String>>()
        val one = IntArray(1)
        for (d in dags) {
            if (d.value.isEmpty()) continue
            val cx = d.box.cx.toInt().coerceIn(0, w - 1); val cy = d.box.cy.toInt().coerceIn(0, h - 1)
            labels.get(cy, cx, one)
            dagOf.getOrPut(one[0]) { mutableListOf() }.add(d.value)
        }

        val out = ArrayList<Plot>()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        val maxW = (w * maxSideFrac).toInt(); val maxH = (h * maxSideFrac).toInt()
        for (i in 1 until n) {
            val x = st[i * 5]; val y = st[i * 5 + 1]; val bw = st[i * 5 + 2]; val bh = st[i * 5 + 3]; val a = st[i * 5 + 4]
            if (a < minAreaPx) continue
            if (x <= 1 || y <= 1 || x + bw >= w - 1 || y + bh >= h - 1) continue   // নকশার বাইরের অংশ
            if (bw > maxW || bh > maxH) continue
            val x0 = maxOf(0, x - 2); val y0 = maxOf(0, y - 2)
            val x1 = minOf(w, x + bw + 2); val y1 = minOf(h, y + bh + 2)
            val sub = labels.submat(y0, y1, x0, x1)
            val m = Mat(); Core.compare(sub, Scalar(i.toDouble()), m, Core.CMP_EQ); sub.release()
            Imgproc.dilate(m, m, kernel)
            val cs = ArrayList<MatOfPoint>(); val hier = Mat()
            Imgproc.findContours(m, cs, hier, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
            m.release(); hier.release()
            val c = cs.maxByOrNull { Imgproc.contourArea(it) }
            if (c != null) {
                val c2 = MatOfPoint2f(*c.toArray()); val ap = MatOfPoint2f()
                Imgproc.approxPolyDP(c2, ap, approxEps, true)
                val pts = ap.toArray(); c2.release(); ap.release()
                val xy = FloatArray(pts.size * 2)
                for (k in pts.indices) { xy[2 * k] = (pts[k].x + x0).toFloat(); xy[2 * k + 1] = (pts[k].y + y0).toFloat() }
                val poly = cleanPolygon(xy, tol = 1.0, minSide = 4.5, tolShort = 1.5)
                if (poly.size >= 6) {
                    val dag = dagOf[i]?.joinToString("/") ?: ""
                    val areaPx = PlotMeasure.shoelacePx(poly)
                    var per = 0.0
                    for (k in 0 until poly.size / 2) {
                        val j = (k + 1) % (poly.size / 2)
                        per += hypot((poly[2 * k] - poly[2 * j]).toDouble(), (poly[2 * k + 1] - poly[2 * j + 1]).toDouble())
                    }
                    val meanWidth = 2 * areaPx / per
                    val kind = if (dag.isEmpty() && meanWidth < 8) PlotKind.STRIP else PlotKind.PLOT
                    out.add(Plot(out.size, poly, dag, kind))
                }
            }
            cs.forEach { it.release() }
            if (i % 200 == 0) progress?.invoke(i.toFloat() / n)
        }
        labels.release()
        return PlotTopology.weld(out, vertexTol = 5.5f, edgeTol = 5.5f, passes = 2).plots
    }

    /**
     * কোণা পরিষ্কার: কোনো কোণা তার দুই পাশের কোণার সংযোগরেখা থেকে tol পিক্সেলের কম দূরে থাকলে
     * (অর্থাৎ বাহু প্রায় সোজা) সেটি বাদ। খুব ছোট বাহুর কোণায় সীমা বড় (tolShort)।
     */
    fun cleanPolygon(xy: FloatArray, tol: Double = 3.0, minSide: Double = 6.0, tolShort: Double = 6.0): FloatArray {
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        for (k in 0 until xy.size / 2) { xs.add(xy[2 * k]); ys.add(xy[2 * k + 1]) }
        while (xs.size > 3) {
            val n = xs.size; var best = -1; var bestD = Double.MAX_VALUE
            for (k in 0 until n) {
                val a = (k - 1 + n) % n; val c = (k + 1) % n
                val acx = (xs[c] - xs[a]).toDouble(); val acy = (ys[c] - ys[a]).toDouble()
                val abx = (xs[k] - xs[a]).toDouble(); val aby = (ys[k] - ys[a]).toDouble()
                val len = hypot(acx, acy)
                val d = if (len > 1e-6) abs(acx * aby - acy * abx) / len else hypot(abx, aby)
                val short = minOf(hypot(abx, aby), hypot((xs[c] - xs[k]).toDouble(), (ys[c] - ys[k]).toDouble()))
                val lim = if (short < minSide) tolShort else tol
                if (d < lim && d < bestD) { bestD = d; best = k }
            }
            if (best < 0) break
            xs.removeAt(best); ys.removeAt(best)
        }
        val out = FloatArray(xs.size * 2)
        for (k in xs.indices) { out[2 * k] = xs[k]; out[2 * k + 1] = ys[k] }
        return out
    }
}
