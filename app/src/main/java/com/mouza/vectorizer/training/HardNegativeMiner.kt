package com.mouza.vectorizer.training

import com.mouza.vectorizer.core.PipelineConfig
import com.mouza.vectorizer.core.WordBox
import com.mouza.vectorizer.ocr.DigitSegmenter
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import kotlin.random.Random

/**
 * কঠিন নেগেটিভ (hard negative) স্বয়ংক্রিয় সংগ্রহ: মডেল যেগুলোকে ভুল করে অঙ্ক ভাবে, সেরকম নমুনা।
 * লেবেল দিতে মানুষ লাগে না, কারণ আকৃতি দেখেই নিশ্চিত হওয়া যায় এগুলো অঙ্ক নয়:
 *  - junk_dot : লেখার মাস্কে খুব ছোট বিন্দু, টিক, ধুলা (দাগ নম্বরের উচ্চতার অর্ধেকের কম)
 *  - junk_line: লেখার মাস্কে লম্বাটে সরু টুকরো (দৈর্ঘ্য:প্রস্থ ≥ ৪) বা খুব ফাঁকা আকৃতি,
 *               এবং রেখার মাস্ক থেকে কাটা ছোট জানালা (রেখার মোড়, সংযোগ, ভাঙা অংশ)
 * পাশাপাশি সিন্থেটিক ডেটার পটভূমির জন্য রেখার 64×64 টুকরো রাখা হয়।
 *
 * অবশ্যই স্কেলেটনের আগে (রেখা পাতলা হওয়ার আগে) চালাতে হবে, কারণ মডেল মোটা রেখার টুকরোই দেখে।
 * শুধু OpenCV ও অ্যারে ব্যবহার করে, Android ছাড়াও চলে।
 */
object HardNegativeMiner {

    class Sample(val label: String, val name: String, val arr: FloatArray)
    class Result(val samples: List<Sample>, val linePatches: List<ByteArray>, val digitHeight: Int)

    const val PATCH = 64

    fun mine(
        lines: ByteArray, text: Mat, boxes: List<WordBox>, cfg: PipelineConfig, tag: String,
        maxDots: Int = 600, maxTextLines: Int = 600, maxLineWindows: Int = 800, maxPatches: Int = 300, seed: Int = 7,
    ): Result {
        val w = text.cols(); val h = text.rows()
        val hd = boxes.map { it.h }.sorted().let { if (it.isEmpty()) 20 else it[it.size / 2] }.coerceIn(10, 60)
        val rnd = Random(seed)
        val out = ArrayList<Sample>()

        fun allowed(fx: Double, fy: Double) = cfg.roi.contains(fx, fy) && cfg.ocrExclude.none { it.contains(fx, fy) }

        // ---------- ১. লেখার মাস্কের কম্পোনেন্ট ----------
        val labels = Mat(); val stats = Mat(); val cent = Mat()
        val n = Imgproc.connectedComponentsWithStats(text, labels, stats, cent, 8, CvType.CV_32S)
        cent.release()
        val st = IntArray(n * 5); stats.get(0, 0, st); stats.release()
        val dots = ArrayList<Int>(); val thin = ArrayList<Int>()
        for (i in 1 until n) {
            val x = st[i * 5]; val y = st[i * 5 + 1]; val cw = st[i * 5 + 2]; val ch = st[i * 5 + 3]; val area = st[i * 5 + 4]
            if (!allowed((x + cw / 2.0) / w, (y + ch / 2.0) / h)) continue
            val big = maxOf(cw, ch); val small = maxOf(1, minOf(cw, ch))
            val fill = area.toDouble() / (cw * ch)
            when {
                big <= hd * 0.45 -> dots += i
                big.toDouble() / small >= 4.0 && big >= hd * 0.8 -> thin += i
                fill < 0.12 && big >= hd -> thin += i
            }
        }
        fun compSample(i: Int, label: String) {
            val x = st[i * 5]; val y = st[i * 5 + 1]; val cw = st[i * 5 + 2]; val ch = st[i * 5 + 3]
            val m = ByteArray(cw * ch); val row = IntArray(cw)
            for (yy in 0 until ch) { labels.get(y + yy, x, row); for (xx in 0 until cw) if (row[xx] == i) m[yy * cw + xx] = 1 }
            out += Sample(label, "neg_${tag}_c$i", DigitSegmenter.normalize(m, cw, ch))
        }
        dots.shuffled(rnd).take(maxDots).forEach { compSample(it, "junk_dot") }
        thin.shuffled(rnd).take(maxTextLines).forEach { compSample(it, "junk_line") }
        labels.release()

        // ---------- ২. রেখার মাস্ক থেকে জানালা ----------
        val textArr = ByteArray(w * h); text.get(0, 0, textArr)
        val patches = ArrayList<ByteArray>()
        var tries = 0; var got = 0
        while ((got < maxLineWindows || patches.size < maxPatches) && tries < 200_000) {
            tries++
            val px = rnd.nextInt(w); val py = rnd.nextInt(h)
            if (lines[py * w + px].toInt() == 0) continue
            if (!allowed(px.toDouble() / w, py.toDouble() / h)) continue
            if (patches.size < maxPatches) {
                val x0 = px - PATCH / 2; val y0 = py - PATCH / 2
                if (x0 >= 0 && y0 >= 0 && x0 + PATCH <= w && y0 + PATCH <= h) {
                    patches += ByteArray(PATCH * PATCH) { k -> lines[(y0 + k / PATCH) * w + x0 + k % PATCH] }
                }
            }
            if (got >= maxLineWindows) continue
            val side = (hd * (0.7 + rnd.nextDouble() * 0.7)).toInt()
            val x0 = px - side / 2; val y0 = py - side / 2
            if (x0 < 0 || y0 < 0 || x0 + side > w || y0 + side > h) continue
            // কাছে লেখা থাকলে বাদ (ভুল করে অঙ্ক ঢুকে না যায়)
            var textNear = false
            loop@ for (yy in maxOf(0, y0 - 4) until minOf(h, y0 + side + 4)) for (xx in maxOf(0, x0 - 4) until minOf(w, x0 + side + 4)) {
                if (textArr[yy * w + xx].toInt() != 0) { textNear = true; break@loop }
            }
            if (textNear) continue
            var minX = side; var minY = side; var maxX = -1; var maxY = -1; var ink = 0
            for (yy in 0 until side) for (xx in 0 until side) if (lines[(y0 + yy) * w + x0 + xx].toInt() != 0) {
                ink++; if (xx < minX) minX = xx; if (xx > maxX) maxX = xx; if (yy < minY) minY = yy; if (yy > maxY) maxY = yy
            }
            if (ink < 12) continue
            val cw = maxX - minX + 1; val ch = maxY - minY + 1
            val m = ByteArray(cw * ch)
            for (yy in 0 until ch) for (xx in 0 until cw) m[yy * cw + xx] = lines[(y0 + minY + yy) * w + x0 + minX + xx]
            out += Sample("junk_line", "neg_${tag}_w$got", DigitSegmenter.normalize(m, cw, ch))
            got++
        }
        return Result(out, patches, hd)
    }
}
