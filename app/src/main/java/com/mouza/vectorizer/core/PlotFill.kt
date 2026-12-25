package com.mouza.vectorizer.core

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

/**
 * নকশায় ট্যাপ করে প্লট তৈরি ("দাগ ফিল") এবং দুই প্লট জোড়া লাগানো, OpenCV দিয়ে।
 *
 * দাগ ফিল:
 *  1. ট্যাপের চারপাশে একটি জানালায় ভেক্টর রেখা আর ইতিমধ্যে শনাক্ত প্লটের সীমানা আঁকা হয় (দেয়াল)।
 *  2. ট্যাপের বিন্দু থেকে flood fill। ভরাট অংশ জানালার কিনারা ছুঁলে জানালা বড় করে আবার।
 *  3. সবচেয়ে বড় জানালাতেও কিনারা ছুঁলে রেখা ভাঙা আছে ধরে নিয়ে রেখা মোটা করে (gap close) আবার চেষ্টা।
 *  4. ভরাট অংশ রেখার মাঝ পর্যন্ত বাড়িয়ে কনট্যুর → সরলীকরণ → বাড়তি কোণা বাদ → আশপাশের কোণায় স্ন্যাপ।
 */
object PlotFill {

    sealed interface Result {
        data class Ok(val pts: FloatArray, val gap: Int) : Result
        data class Fail(val reasonBn: String) : Result
    }

    private val WINDOWS = intArrayOf(500, 1200, 2600)

    fun fill(
        lines: List<Polyline>, plots: List<Plot>, w: Int, h: Int, x: Float, y: Float,
        maxGap: Int = 3, maxAreaFrac: Double = 0.01, minAreaPx: Int = 40,
    ): Result {
        val sx = x.roundToInt(); val sy = y.roundToInt()
        if (sx !in 0 until w || sy !in 0 until h) return Result.Fail("নকশার বাইরে ট্যাপ")
        var lastReason = "রেখা দিয়ে ঘেরা কোনো বদ্ধ অংশ পাওয়া যায়নি"
        for (gap in 0..maxGap) {
            for ((wi, win) in WINDOWS.withIndex()) {
                val rx = maxOf(0, sx - win / 2); val ry = maxOf(0, sy - win / 2)
                val rw = minOf(w, sx + win / 2) - rx; val rh = minOf(h, sy + win / 2) - ry
                val wall = Mat.zeros(rh, rw, CvType.CV_8UC1)
                drawWalls(wall, lines, plots, rx, ry, rw, rh, thickness = 1 + 2 * gap)
                val lx = sx - rx; val ly = sy - ry
                val px = ByteArray(1); wall.get(ly, lx, px)
                if (px[0].toInt() != 0) {
                    wall.release()
                    if (gap == 0) return Result.Fail("ঠিক রেখার ওপর ট্যাপ হয়েছে; প্লটের ভেতরে ট্যাপ করুন")
                    lastReason = "রেখার খুব কাছে ট্যাপ; আরেকটু ভেতরে ট্যাপ করুন"; break
                }
                val mask = Mat.zeros(rh + 2, rw + 2, CvType.CV_8UC1)
                val bound = Rect()
                val flags = 4 or (255 shl 8) or Imgproc.FLOODFILL_MASK_ONLY
                Imgproc.floodFill(wall, mask, Point(lx.toDouble(), ly.toDouble()), Scalar(255.0), bound, Scalar(0.0), Scalar(0.0), flags)
                wall.release()
                val touchesWin = bound.x <= 0 || bound.y <= 0 || bound.x + bound.width >= rw || bound.y + bound.height >= rh
                val atImageEdge = (bound.x <= 0 && rx == 0) || (bound.y <= 0 && ry == 0) ||
                    (bound.x + bound.width >= rw && rx + rw == w) || (bound.y + bound.height >= rh && ry + rh == h)
                if (touchesWin) {
                    mask.release()
                    if (atImageEdge) { lastReason = "ভরাট অংশ নকশার কিনারা পর্যন্ত চলে যাচ্ছে (সীমানা খোলা)"; break }
                    if (wi < WINDOWS.size - 1) continue
                    lastReason = "সীমানা রেখা ভাঙা, ভরাট অংশ বাইরে চলে যাচ্ছে"; break
                }
                val region = mask.submat(1, rh + 1, 1, rw + 1)
                val area = Core.countNonZero(region)
                if (area < minAreaPx) { region.release(); mask.release(); return Result.Fail("অংশটি খুব ছোট") }
                if (area > maxAreaFrac * w * h) { region.release(); mask.release(); lastReason = "অংশটি অস্বাভাবিক বড় (সীমানা খোলা)"; break }
                val poly = regionToPolygon(region, rx, ry, grow = gap + 1)
                region.release(); mask.release()
                if (poly == null || poly.size < 6) return Result.Fail("প্লটের আকৃতি বের করা গেল না")
                val near = plots.filter { p -> (0 until p.n).any { i -> p.pts[2 * i] in rx.toFloat()..(rx + rw).toFloat() && p.pts[2 * i + 1] in ry.toFloat()..(ry + rh).toFloat() } }
                val snapped = PlotOps.snapToVertices(poly, near.map { it.pts }, tol = 2.5f + gap)
                return if (snapped.size >= 6) Result.Ok(snapped, gap) else Result.Fail("প্লটের আকৃতি বের করা গেল না")
            }
        }
        return Result.Fail(lastReason)
    }

    private fun drawWalls(m: Mat, lines: List<Polyline>, plots: List<Plot>, rx: Int, ry: Int, rw: Int, rh: Int, thickness: Int) {
        fun inside(xy: FloatArray): Boolean {
            var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (i in 0 until xy.size / 2) { x0 = minOf(x0, xy[2 * i]); x1 = maxOf(x1, xy[2 * i]); y0 = minOf(y0, xy[2 * i + 1]); y1 = maxOf(y1, xy[2 * i + 1]) }
            return x1 >= rx - 2 && x0 <= rx + rw + 2 && y1 >= ry - 2 && y0 <= ry + rh + 2
        }
        fun mop(xy: FloatArray) = MatOfPoint(*Array(xy.size / 2) { k ->
            Point((xy[2 * k] - rx).roundToInt().toDouble(), (xy[2 * k + 1] - ry).roundToInt().toDouble()) })
        val open = lines.filter { it.size >= 2 && inside(it.xy) }.map { mop(it.xy) }
        if (open.isNotEmpty()) Imgproc.polylines(m, open, false, Scalar(255.0), thickness, Imgproc.LINE_8)
        open.forEach { it.release() }
        // শনাক্ত প্লটের সীমানাও দেয়াল (নতুন প্লট পাশের প্লটের ওপর পড়বে না)
        val closed = plots.filter { it.n >= 3 && inside(it.pts) }.map { mop(it.pts) }
        if (closed.isNotEmpty()) Imgproc.polylines(m, closed, true, Scalar(255.0), 1, Imgproc.LINE_8)
        closed.forEach { it.release() }
    }

    /** বাইনারি অংশ → বহুভুজ (কাজের পিক্সেলে); grow px বাড়িয়ে রেখার মাঝ বরাবর */
    private fun regionToPolygon(region: Mat, rx: Int, ry: Int, grow: Int, eps: Double = 2.5): FloatArray? {
        val m = region.clone()
        if (grow > 0) {
            val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(2.0 * grow + 1, 2.0 * grow + 1))
            Imgproc.dilate(m, m, k); k.release()
        }
        val cs = ArrayList<MatOfPoint>(); val hier = Mat()
        Imgproc.findContours(m, cs, hier, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
        m.release(); hier.release()
        val c = cs.maxByOrNull { Imgproc.contourArea(it) } ?: return null
        val c2 = MatOfPoint2f(*c.toArray()); val ap = MatOfPoint2f()
        Imgproc.approxPolyDP(c2, ap, eps, true)
        val pts = ap.toArray(); c2.release(); ap.release(); cs.forEach { it.release() }
        val xy = FloatArray(pts.size * 2)
        for (k in pts.indices) { xy[2 * k] = (pts[k].x + rx).toFloat(); xy[2 * k + 1] = (pts[k].y + ry).toFloat() }
        return PlotExtractor.cleanPolygon(xy)
    }

    // ------------------------------------------------------------------
    // জোড়া লাগানো
    // ------------------------------------------------------------------
    /**
     * দুই প্লটের মিলিত বহুভুজ। দুটোকে ২ গুণ রেজোলিউশনে ভরাট করে আঁকা হয়, মাঝের সূক্ষ্ম ফাঁক বন্ধ করা হয়,
     * বাইরের কনট্যুর নেওয়া হয়, তারপর কোণাগুলো আসল কোণায় বসানো হয়। ছোঁয়া না থাকলে Fail।
     */
    fun merge(a: FloatArray, b: FloatArray): Result {
        if (!PlotOps.touches(a, b)) return Result.Fail("প্লট দুটি পাশাপাশি নয় (সীমানা ছোঁয়া নেই)")
        val s = 2.0
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (p in listOf(a, b)) for (i in 0 until p.size / 2) {
            x0 = minOf(x0, p[2 * i]); x1 = maxOf(x1, p[2 * i]); y0 = minOf(y0, p[2 * i + 1]); y1 = maxOf(y1, p[2 * i + 1])
        }
        val pad = 6
        val ox = x0 - pad; val oy = y0 - pad
        val mw = ((x1 - x0 + 2 * pad) * s).toInt() + 1; val mh = ((y1 - y0 + 2 * pad) * s).toInt() + 1
        val m = Mat.zeros(mh, mw, CvType.CV_8UC1)
        fun mop(p: FloatArray) = MatOfPoint(*Array(p.size / 2) { k -> Point((p[2 * k] - ox) * s, (p[2 * k + 1] - oy) * s) })
        val polys = listOf(mop(a), mop(b))
        Imgproc.fillPoly(m, polys, Scalar(255.0)); polys.forEach { it.release() }
        val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
        Imgproc.morphologyEx(m, m, Imgproc.MORPH_CLOSE, k); k.release()
        val cs = ArrayList<MatOfPoint>(); val hier = Mat()
        Imgproc.findContours(m, cs, hier, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
        m.release(); hier.release()
        val big = cs.filter { Imgproc.contourArea(it) > 8 }
        if (big.size != 1) { cs.forEach { it.release() }; return Result.Fail("প্লট দুটি জোড়া লাগানো গেল না (মাঝে ফাঁক)") }
        val c2 = MatOfPoint2f(*big[0].toArray()); val ap = MatOfPoint2f()
        Imgproc.approxPolyDP(c2, ap, 1.5 * s, true)
        val pts = ap.toArray(); c2.release(); ap.release(); cs.forEach { it.release() }
        val xy = FloatArray(pts.size * 2)
        for (i in pts.indices) { xy[2 * i] = (pts[i].x / s + ox).toFloat(); xy[2 * i + 1] = (pts[i].y / s + oy).toFloat() }
        val snapped = PlotOps.snapToVertices(PlotExtractor.cleanPolygon(xy, tol = 1.5), listOf(a, b), tol = 2.5f)
        return if (snapped.size >= 6) Result.Ok(snapped, 0) else Result.Fail("প্লটের আকৃতি বের করা গেল না")
    }
}
