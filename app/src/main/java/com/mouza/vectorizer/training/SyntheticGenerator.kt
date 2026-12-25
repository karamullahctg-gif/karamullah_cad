package com.mouza.vectorizer.training

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.mouza.vectorizer.core.WordBox
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.ocr.DigitSegmenter
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.random.Random

/**
 * কৃত্রিম (synthetic) দাগ নম্বর তৈরি:
 *  1. ২–৪ অঙ্কের এলোমেলো নম্বর বাংলা ফন্টে বড় করে আঁকা (ফোনের Noto Sans Bengali + assets/fonts/-এর যেকোনো .ttf)।
 *  2. ঘোরানো (±১২°), হেলানো (skew), স্ট্রোক মোটা/চিকন, ইলাস্টিক বিকৃতি (হাতের লেখার মতো কাঁপা ভাব)।
 *  3. নকশার আসল রেজোলিউশনে নামানো (দাগ নম্বরের উচ্চতা ≈ হাশিমপুরে ~২০ px), ফলে পিক্সেল ভাঙা ভাব আসে।
 *  4. নকশার মতো ত্রুটি: রেখা পার হওয়ায় কাটা অংশ (আসল নকশার রেখার টুকরো দিয়ে মোছা), পাশে বিন্দু।
 *  5. অ্যাপের DigitSegmenter দিয়েই অঙ্কে ভাঙা। ভাঙার সংখ্যা নম্বরের দৈর্ঘ্যের সঙ্গে না মিললে বাদ,
 *     তাই প্রশিক্ষণ আর আসল ব্যবহারের প্রিপ্রসেসিং হুবহু এক থাকে।
 * আরও হাতের লেখার মতো ফল চাইলে assets/fonts/-এ হাতের লেখা ধাঁচের বাংলা ফন্ট রাখুন (লাইসেন্স দেখে)।
 */
class SyntheticGenerator(private val ctx: Context) {

    private val fonts: List<Typeface> = buildList {
        add(Typeface.DEFAULT); add(Typeface.DEFAULT_BOLD); add(Typeface.SERIF)
        add(Typeface.create(Typeface.DEFAULT, Typeface.ITALIC))
        try {
            ctx.assets.list("fonts")?.filter { it.endsWith(".ttf", true) || it.endsWith(".otf", true) }
                ?.forEach { add(Typeface.createFromAsset(ctx.assets, "fonts/$it")) }
        } catch (_: Exception) {}
    }

    fun generate(
        count: Int, digitHeight: Int, linePatches: List<ByteArray>, tag: String,
        seed: Int = (System.currentTimeMillis() % 100000).toInt(),
        progress: (Int) -> Unit = {}, sink: (label: String, name: String, arr: FloatArray) -> Unit,
    ): Int {
        val rnd = Random(seed)
        var saved = 0
        for (i in 0 until count) {
            val len = when (rnd.nextInt(10)) { 0, 1 -> 2; in 2..6 -> 3; else -> 4 }
            val value = buildString { append('1' + rnd.nextInt(9)); repeat(len - 1) { append('0' + rnd.nextInt(10)) } }
            val m = render(value, digitHeight, rnd, linePatches) ?: continue
            val digits = DigitSegmenter.segment(m, WordBox(0, 0, 0, m.cols(), m.rows()), pad = 0)
            m.release()
            if (digits.size != value.length) continue
            digits.forEachIndexed { k, d -> sink(value[k].toString(), "synth_${tag}_${i}_$k", d); saved++ }
            if (i % 50 == 0) progress(i)
        }
        return saved
    }

    /** একটি নম্বর → 0/1 Mat (CV_8U), নকশার রেজোলিউশনে */
    private fun render(value: String, hd: Int, rnd: Random, patches: List<ByteArray>): Mat? {
        val up = 4
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fonts[rnd.nextInt(fonts.size)]
            textSize = hd * up * 1.25f
            color = Color.BLACK
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = hd * up * (rnd.nextFloat() * 0.04f)
            letterSpacing = rnd.nextFloat() * 0.25f
        }
        val text = BanglaDigits.toBn(value)
        val tw = paint.measureText(text).toInt()
        val bw = tw + hd * up * 2; val bh = hd * up * 3
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawColor(Color.WHITE)
            rotate((rnd.nextFloat() - 0.5f) * 24f, bw / 2f, bh / 2f)
            skew((rnd.nextFloat() - 0.5f) * 0.4f, 0f)
            drawText(text, (bw - tw) / 2f, bh * 0.62f, paint)
        }
        val rgba = Mat(); Utils.bitmapToMat(bmp, rgba); bmp.recycle()
        val g = Mat(); Imgproc.cvtColor(rgba, g, Imgproc.COLOR_RGBA2GRAY); rgba.release()
        val f = Mat(); g.convertTo(f, CvType.CV_32F, -1.0 / 255, 1.0); g.release()   // কালি = 1

        elastic(f, rnd, alpha = hd * up * 0.10, sigma = hd * up * 0.25)

        val target = hd * (0.8 + rnd.nextDouble() * 0.4)
        val k = target / (hd * up * 1.25)
        val small = Mat(); Imgproc.resize(f, small, Size(), k, k, Imgproc.INTER_AREA); f.release()
        val bin = Mat(); Imgproc.threshold(small, bin, 0.45 + rnd.nextDouble() * 0.2, 1.0, Imgproc.THRESH_BINARY); small.release()
        val m = Mat(); bin.convertTo(m, CvType.CV_8U); bin.release()

        // রেখা পার হওয়ার মতো কাটা অংশ
        if (rnd.nextFloat() < 0.3f) {
            if (patches.isNotEmpty() && rnd.nextBoolean()) {
                val p = patches[rnd.nextInt(patches.size)]
                val ox = rnd.nextInt(maxOf(1, m.cols())) - HardNegativeMiner.PATCH / 2
                val oy = rnd.nextInt(maxOf(1, m.rows())) - HardNegativeMiner.PATCH / 2
                val row = ByteArray(m.cols())
                for (y in 0 until m.rows()) {
                    val py = y - oy; if (py !in 0 until HardNegativeMiner.PATCH) continue
                    m.get(y, 0, row)
                    for (x in row.indices) { val px = x - ox; if (px in 0 until HardNegativeMiner.PATCH && p[py * HardNegativeMiner.PATCH + px].toInt() != 0) row[x] = 0 }
                    m.put(y, 0, row)
                }
            } else {
                val y = rnd.nextInt(maxOf(1, m.rows()))
                Imgproc.line(m, Point(0.0, y.toDouble()), Point(m.cols().toDouble(), (y + rnd.nextInt(-6, 7)).toDouble()), Scalar(0.0), 1 + rnd.nextInt(2))
            }
        }
        // পাশে বিন্দু/ধুলা
        if (rnd.nextFloat() < 0.2f) {
            Imgproc.circle(m, Point(rnd.nextInt(m.cols()).toDouble(), rnd.nextInt(m.rows()).toDouble()), 1, Scalar(1.0), -1)
        }
        if (Core.countNonZero(m) < 20) { m.release(); return null }
        return m
    }

    /** ইলাস্টিক বিকৃতি: মসৃণ এলোমেলো স্থানচ্যুতি দিয়ে remap */
    private fun elastic(img: Mat, rnd: Random, alpha: Double, sigma: Double) {
        val w = img.cols(); val h = img.rows()
        val dx = Mat(h, w, CvType.CV_32F); val dy = Mat(h, w, CvType.CV_32F)
        Core.setRNGSeed(rnd.nextInt())
        Core.randu(dx, -1.0, 1.0); Core.randu(dy, -1.0, 1.0)
        val ks = Size(0.0, 0.0)
        Imgproc.GaussianBlur(dx, dx, ks, sigma); Imgproc.GaussianBlur(dy, dy, ks, sigma)
        Core.normalize(dx, dx, -alpha, alpha, Core.NORM_MINMAX); Core.normalize(dy, dy, -alpha, alpha, Core.NORM_MINMAX)
        val mx = Mat(h, w, CvType.CV_32F); val my = Mat(h, w, CvType.CV_32F)
        val rx = FloatArray(w); val ry = FloatArray(w); val ax = FloatArray(w); val ay = FloatArray(w)
        for (y in 0 until h) {
            dx.get(y, 0, ax); dy.get(y, 0, ay)
            for (x in 0 until w) { rx[x] = x + ax[x]; ry[x] = y + ay[x] }
            mx.put(y, 0, rx); my.put(y, 0, ry)
        }
        val out = Mat(); Imgproc.remap(img, out, mx, my, Imgproc.INTER_LINEAR, Core.BORDER_CONSTANT, Scalar(0.0))
        out.copyTo(img); out.release(); dx.release(); dy.release(); mx.release(); my.release()
    }
}
