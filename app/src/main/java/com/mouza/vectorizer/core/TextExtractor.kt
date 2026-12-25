package com.mouza.vectorizer.core

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * ধাপ ৪–৫:
 *  (ক) লেখার মাস্ক থেকে আকৃতি (কনট্যুর) বের করা, যাতে ভেক্টর নকশায় দাগ নম্বর হুবহু হাতের লেখার মতো দেখায়।
 *  (খ) পাশাপাশি অক্ষরগুলো জুড়ে "শব্দ-বক্স" বানানো (১১×৫ dilation), প্রতিটি বক্স = একটি সম্ভাব্য দাগ নম্বর।
 */
object TextExtractor {

    fun contours(text: Mat, cfg: PipelineConfig): List<Polyline> {
        val list = ArrayList<MatOfPoint>(); val hier = Mat()
        val copy = text.clone()
        Imgproc.findContours(copy, list, hier, Imgproc.RETR_CCOMP, Imgproc.CHAIN_APPROX_SIMPLE)
        copy.release(); hier.release()
        val w = text.cols(); val h = text.rows()
        val out = ArrayList<Polyline>()
        val c2f = MatOfPoint2f(); val ap = MatOfPoint2f()
        for (c in list) {
            c.convertTo(c2f, CvType.CV_32FC2)
            Imgproc.approxPolyDP(c2f, ap, cfg.textSimplify, true)
            val pts = ap.toArray()
            c.release()
            if (pts.size < 3) continue
            val xy = FloatArray(pts.size * 2)
            for (i in pts.indices) { xy[2 * i] = pts[i].x.toFloat(); xy[2 * i + 1] = pts[i].y.toFloat() }
            if (Geometry.insideFraction(xy, w, h, cfg.roi)) out.add(Polyline(xy, closed = true))
        }
        c2f.release(); ap.release()
        return out
    }

    fun wordBoxes(text: Mat, cfg: PipelineConfig): List<WordBox> {
        val w = text.cols(); val h = text.rows()
        val dil = Mat()
        Imgproc.dilate(text, dil, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(11.0, 5.0)))
        val labels = Mat(); val stats = Mat(); val cent = Mat()
        val n = Imgproc.connectedComponentsWithStats(dil, labels, stats, cent, 8, CvType.CV_32S)
        dil.release(); labels.release(); cent.release()
        val st = IntArray(n * 5); stats.get(0, 0, st); stats.release()
        val out = ArrayList<WordBox>()
        for (i in 1 until n) {
            val x = st[i * 5]; val y = st[i * 5 + 1]; val bw = st[i * 5 + 2]; val bh = st[i * 5 + 3]
            val fx = (x + bw / 2.0) / w; val fy = (y + bh / 2.0) / h
            if (!cfg.roi.contains(fx, fy)) continue
            if (cfg.ocrExclude.any { it.contains(fx, fy) }) continue
            if (bw < 6 || bh < 6 || bh > 60 || bw > 160) continue
            if (bw < 14 && bh < 14) continue
            val sub = text.submat(y, y + bh, x, x + bw)
            val ink = org.opencv.core.Core.countNonZero(sub); sub.release()
            if (ink < 25) continue
            out.add(WordBox(out.size, x, y, bw, bh))
        }
        return out
    }
}
