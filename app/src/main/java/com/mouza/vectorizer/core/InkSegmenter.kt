package com.mouza.vectorizer.core

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * ধাপ ১–২: পুরাতন হলদে কাগজ থেকে কালো কালি আলাদা করা, তারপর
 * কালিকে "সীমানা রেখা" ও "লেখা (দাগ নম্বর)" এই দুই ভাগে ভাগ করা।
 *
 * কৌশল:
 *  - Lab রঙে রূপান্তর। L = উজ্জ্বলতা, b = হলুদ↔নীল।
 *  - কাগজের অসমান রঙ/ছায়া দূর করতে পটভূমি অনুমান: ছবি ৮ গুণ ছোট করে median blur, আবার বড় করা।
 *  - কালি = L / L_পটভূমি < 0.72 (স্থানীয় অনুপাত, তাই হলদে ছোপ বা ভাঁজেও কাজ করে)।
 *  - নীল কালি (সিল, স্বাক্ষর) বাদ: b − b_পটভূমি > −16 হতে হবে।
 *  - Connected components: লম্বা দিক ≥ 70px হলে রেখা, ছোট হলে লেখা।
 */
class InkSegmenter(private val cfg: PipelineConfig) {

    class Masks(val w: Int, val h: Int, val lines: ByteArray, val text: Mat)

    private fun background(c: Mat): Mat {
        val small = Mat(); val blur = Mat(); val big = Mat()
        Imgproc.resize(c, small, Size(), 0.125, 0.125, Imgproc.INTER_AREA)
        Imgproc.medianBlur(small, blur, 9)
        Imgproc.resize(blur, big, c.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        small.release(); blur.release()
        val f = Mat(); big.convertTo(f, CvType.CV_32F); big.release()
        return f
    }

    fun inkMask(bgr: Mat): Mat {
        val lab = Mat(); Imgproc.cvtColor(bgr, lab, Imgproc.COLOR_BGR2Lab)
        val ch = ArrayList<Mat>(); Core.split(lab, ch); lab.release()
        val l = ch[0]; val b = ch[2]; ch[1].release()

        val bgL = background(l); Core.max(bgL, Scalar(1.0), bgL)
        val lf = Mat(); l.convertTo(lf, CvType.CV_32F); l.release()
        val ratio = Mat(); Core.divide(lf, bgL, ratio); lf.release(); bgL.release()
        val dark = Mat(); Core.compare(ratio, Scalar(cfg.inkRatio), dark, Core.CMP_LT); ratio.release()

        val bgB = background(b)
        val bf = Mat(); b.convertTo(bf, CvType.CV_32F); b.release()
        val db = Mat(); Core.subtract(bf, bgB, db); bf.release(); bgB.release()
        val notBlue = Mat(); Core.compare(db, Scalar(cfg.blueRejectDb), notBlue, Core.CMP_GT); db.release()

        val mask = Mat(); Core.bitwise_and(dark, notBlue, mask)
        dark.release(); notBlue.release()
        return mask   // CV_8U, 0/255
    }

    fun split(mask: Mat): Masks {
        val w = mask.cols(); val h = mask.rows()
        val labels = Mat(); val stats = Mat(); val cent = Mat()
        val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, cent, 8, CvType.CV_32S)
        val st = IntArray(n * 5); stats.get(0, 0, st); stats.release(); cent.release()

        // প্রতিটি কম্পোনেন্টের শ্রেণি: 0 = বাদ, 1 = রেখা, 2 = লেখা
        val cls = ByteArray(n)
        val m = cfg.borderMargin
        for (i in 1 until n) {
            val x = st[i * 5]; val y = st[i * 5 + 1]; val cw = st[i * 5 + 2]; val chh = st[i * 5 + 3]
            val area = st[i * 5 + 4]
            val big = maxOf(cw, chh)
            val touchesBorder = x < m || y < m || x + cw > w - m || y + chh > h - m
            cls[i] = when {
                big >= cfg.lineMinSide && !touchesBorder -> 1
                big < cfg.lineMinSide && area >= cfg.textMinArea -> 2
                else -> 0
            }
        }
        val lines = ByteArray(w * h)
        val text = ByteArray(w * h)
        val row = IntArray(w)
        for (y in 0 until h) {
            labels.get(y, 0, row)
            val base = y * w
            for (x in 0 until w) {
                when (cls[row[x]].toInt()) {
                    1 -> lines[base + x] = 1
                    2 -> text[base + x] = 1
                }
            }
        }
        labels.release()

        // রেখার ছোট ফাঁক বন্ধ (3×3 closing)
        val lm = Mat(h, w, CvType.CV_8UC1); lm.put(0, 0, lines)
        val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        Imgproc.morphologyEx(lm, lm, Imgproc.MORPH_CLOSE, k)
        lm.get(0, 0, lines); lm.release()

        val tm = Mat(h, w, CvType.CV_8UC1); tm.put(0, 0, text)
        return Masks(w, h, lines, tm)
    }
}
