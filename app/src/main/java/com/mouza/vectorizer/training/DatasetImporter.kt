package com.mouza.vectorizer.training

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.mouza.vectorizer.ocr.DigitSegmenter
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.util.zip.ZipInputStream

/**
 * পাবলিক বাংলা হাতের লেখার অঙ্কের ডেটাসেট (ZIP) সরাসরি ফোনে আমদানি।
 * প্রতিটি ছবি অ্যাপের একই প্রক্রিয়ায় 32×32 করা হয় (training/digit_common.py-এর from_image-এর মতো):
 * গ্রেস্কেল → কালো পটভূমি হলে উল্টানো → Otsu বাইনারি → কালির চারপাশে কাটা → DigitSegmenter.normalize।
 *
 * মোড:
 *  FOLDER   : ছবির ফোল্ডারের নামই লেবেল। "0"…"9" বা "০"…"৯" সরাসরি চলে (CMATERdb, Ekush ধাঁচ)।
 *             ফোল্ডারের নাম সংখ্যা হলে folderOffset বিয়োগ করে ০–৯ পাওয়া গেলে নেওয়া হয়
 *             (যেমন কোনো ডেটাসেটে অঙ্কের ফোল্ডার 51…60 হলে offset = 51)। ডেটাসেটের README দেখে offset দিন।
 *  CSV      : NumtaDB-এর মতো, ZIP-এর ভেতরের CSV-তে "filename" ও "digit" কলাম।
 * ZIP দুবার পড়া হয় (প্রথমবার CSV, দ্বিতীয়বার ছবি), তাই বড় ZIP-ও মেমরিতে পুরো লোড হয় না।
 */
class DatasetImporter(private val ctx: Context, private val store: TrainingStore) {

    enum class Mode(val bn: String) { FOLDER("ফোল্ডারের নাম = লেবেল"), CSV("CSV লেবেল (NumtaDB)") }

    data class Result(val imported: Int, val skipped: Int, val perClass: Map<String, Int>)

    fun import(
        uri: Uri, mode: Mode, tag: String, folderOffset: Int = 0, maxPerClass: Int = 3000,
        progress: (Int) -> Unit = {},
    ): Result {
        val labels = if (mode == Mode.CSV) readCsvLabels(uri) else emptyMap()
        val per = HashMap<String, Int>(); var imported = 0; var skipped = 0; var seen = 0
        ctx.contentResolver.openInputStream(uri)!!.use { ins ->
            ZipInputStream(ins.buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name
                    val lower = name.lowercase()
                    if (!(lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".bmp"))) continue
                    seen++
                    val label = when (mode) {
                        Mode.CSV -> labels[name.substringAfterLast('/')]
                        Mode.FOLDER -> folderLabel(name, folderOffset)
                    }
                    if (label == null || (per[label] ?: 0) >= maxPerClass) { skipped++; continue }
                    val arr = toInput(z.readBytes())
                    if (arr == null) { skipped++; continue }
                    val safe = name.replace('/', '_').replace(' ', '_').substringBeforeLast('.')
                    if (store.save(label, "import_${tag}_$safe", arr)) { imported++; per[label] = (per[label] ?: 0) + 1 }
                    if (seen % 200 == 0) progress(imported)
                }
            }
        }
        return Result(imported, skipped, per)
    }

    private fun folderLabel(path: String, offset: Int): String? {
        val parts = path.split('/')
        if (parts.size < 2) return null
        val folder = parts[parts.size - 2].trim()
        val en = folder.map { c -> if (c in '০'..'৯') '0' + (c - '০') else c }.joinToString("")
        if (en.length == 1 && en[0].isDigit()) return en
        val n = en.toIntOrNull() ?: return null
        val d = n - offset
        return if (d in 0..9) "$d" else null
    }

    private fun readCsvLabels(uri: Uri): Map<String, String> {
        val out = HashMap<String, String>()
        ctx.contentResolver.openInputStream(uri)!!.use { ins ->
            ZipInputStream(ins.buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory || !e.name.lowercase().endsWith(".csv")) continue
                    val lines = z.readBytes().toString(Charsets.UTF_8).lines()
                    if (lines.isEmpty()) continue
                    val head = lines[0].split(',').map { it.trim().lowercase() }
                    val fi = head.indexOf("filename"); val di = head.indexOf("digit")
                    if (fi < 0 || di < 0) continue
                    for (l in lines.drop(1)) {
                        val c = l.split(',')
                        if (c.size <= maxOf(fi, di)) continue
                        val d = c[di].trim()
                        if (d.length == 1 && d[0].isDigit()) out[c[fi].trim().substringAfterLast('/')] = d
                    }
                }
            }
        }
        return out
    }

    /** যেকোনো অঙ্কের ছবি → 32×32 মডেল-ইনপুট */
    fun toInput(bytes: ByteArray): FloatArray? {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rgba = Mat(); Utils.bitmapToMat(bmp, rgba); bmp.recycle()
        val g = Mat(); Imgproc.cvtColor(rgba, g, Imgproc.COLOR_RGBA2GRAY); rgba.release()
        if (Core.mean(g).`val`[0] < 127) Core.bitwise_not(g, g)
        val b = Mat(); Imgproc.threshold(g, b, 0.0, 1.0, Imgproc.THRESH_BINARY_INV + Imgproc.THRESH_OTSU); g.release()
        val w = b.cols(); val h = b.rows()
        val data = ByteArray(w * h); b.get(0, 0, data); b.release()
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (data[y * w + x].toInt() != 0) {
            if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        if (x1 < 0) return null
        val cw = x1 - x0 + 1; val ch = y1 - y0 + 1
        val m = ByteArray(cw * ch) { data[(y0 + it / cw) * w + x0 + it % cw] }
        return DigitSegmenter.normalize(m, cw, ch)
    }
}
