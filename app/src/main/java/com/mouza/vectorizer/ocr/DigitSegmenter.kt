package com.mouza.vectorizer.ocr

import com.mouza.vectorizer.core.WordBox
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * একটি শব্দ-বক্সকে আলাদা আলাদা অঙ্কে ভাঙে এবং প্রতিটি অঙ্ককে মডেলের ইনপুট (32×32, কালি = 1.0) বানায়।
 * হাতে লেখা বাংলা সংখ্যার প্রতিটি অঙ্ক সাধারণত একটি টানা স্ট্রোক, তাই connected components-ই যথেষ্ট।
 * যে টুকরোগুলো অনুভূমিকভাবে একে অপরের ওপর পড়ে (যেমন ভাঙা স্ট্রোক), সেগুলো এক অঙ্ক ধরা হয়।
 *
 * গুরুত্বপূর্ণ: training/train_bn_digits.py-তে ঠিক একই normalize() আছে। একটি বদলালে অন্যটিও বদলাতে হবে।
 */
object DigitSegmenter {
    const val SIZE = 32
    private const val INNER = 28

    fun segment(text: Mat, box: WordBox, pad: Int = 3): List<FloatArray> {
        val x0 = maxOf(0, box.x - pad); val y0 = maxOf(0, box.y - pad)
        val x1 = minOf(text.cols(), box.x + box.w + pad); val y1 = minOf(text.rows(), box.y + box.h + pad)
        val crop = text.submat(y0, y1, x0, x1).clone()
        val labels = Mat(); val stats = Mat(); val cent = Mat()
        val n = Imgproc.connectedComponentsWithStats(crop, labels, stats, cent, 8, CvType.CV_32S)
        cent.release()
        val st = IntArray(n * 5); stats.get(0, 0, st); stats.release()

        // কম্পোনেন্ট: [x0, x1, y0, y1, ids...]
        data class G(var a: Int, var b: Int, var t: Int, var btm: Int, val ids: MutableList<Int>)
        val groups = ArrayList<G>()
        for (i in 1 until n) {
            if (st[i * 5 + 4] < 8) continue
            groups.add(G(st[i * 5], st[i * 5] + st[i * 5 + 2], st[i * 5 + 1], st[i * 5 + 1] + st[i * 5 + 3], mutableListOf(i)))
        }
        groups.sortBy { it.a }
        // অনুভূমিক ওভারল্যাপ ≥ সরু অংশের ৫০% হলে জোড়া
        val merged = ArrayList<G>()
        for (g in groups) {
            val last = merged.lastOrNull()
            if (last != null) {
                val ov = minOf(last.b, g.b) - maxOf(last.a, g.a)
                val narrow = minOf(last.b - last.a, g.b - g.a)
                if (ov >= 0.5 * narrow) {
                    last.a = minOf(last.a, g.a); last.b = maxOf(last.b, g.b)
                    last.t = minOf(last.t, g.t); last.btm = maxOf(last.btm, g.btm); last.ids += g.ids
                    continue
                }
            }
            merged.add(g)
        }
        val w = crop.cols()
        val row = IntArray(w)
        val out = ArrayList<FloatArray>()
        for (g in merged) {
            val gw = g.b - g.a; val gh = g.btm - g.t
            val m = ByteArray(gw * gh)
            val idSet = g.ids.toHashSet()
            for (yy in 0 until gh) {
                labels.get(g.t + yy, 0, row)
                for (xx in 0 until gw) if (row[g.a + xx] in idSet) m[yy * gw + xx] = 1
            }
            out.add(normalize(m, gw, gh))
        }
        labels.release(); crop.release()
        return out
    }

    /** বাইনারি অঙ্ক → বর্গাকার প্যাড → 28×28 (INTER_AREA) → চারপাশে ২px → 32×32 float। */
    fun normalize(mask: ByteArray, w: Int, h: Int): FloatArray {
        val side = maxOf(w, h)
        val sq = Mat.zeros(side, side, CvType.CV_32F)
        val ox = (side - w) / 2; val oy = (side - h) / 2
        val rowF = FloatArray(w)
        for (y in 0 until h) {
            for (x in 0 until w) rowF[x] = mask[y * w + x].toFloat()
            sq.put(oy + y, ox, rowF)
        }
        val small = Mat()
        Imgproc.resize(sq, small, Size(INNER.toDouble(), INNER.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
        sq.release()
        val inner = FloatArray(INNER * INNER); small.get(0, 0, inner); small.release()
        val out = FloatArray(SIZE * SIZE)
        val off = (SIZE - INNER) / 2
        for (y in 0 until INNER) for (x in 0 until INNER) out[(y + off) * SIZE + x + off] = inner[y * INNER + x]
        return out
    }
}
