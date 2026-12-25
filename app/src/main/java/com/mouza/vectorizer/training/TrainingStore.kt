package com.mouza.vectorizer.training

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.mouza.vectorizer.ocr.DigitSegmenter
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * ফোনে স্থায়ী প্রশিক্ষণ ডেটা: filesDir/training_data/<শ্রেণি>/<উৎস>_<id>.png
 * শ্রেণি: 0–9, junk_text (অক্ষর/লেখা), junk_line (রেখার টুকরো/সংযোগ), junk_dot (বিন্দু/টিক/ধুলা)।
 * প্রতিটি ছবি 32×32, সাদা পটভূমি, কালো কালি। training/train_bn_digits.py হুবহু এই কাঠামো পড়ে।
 * একাধিক নকশা প্রসেস করলে ডেটা জমতে থাকে (মুছে না ফেলা পর্যন্ত)।
 */
class TrainingStore(ctx: Context) {
    val root = File(ctx.filesDir, "training_data").apply { mkdirs() }

    fun save(label: String, name: String, arr: FloatArray): Boolean {
        val f = File(root, "$label/$name.png")
        if (f.exists()) return false
        f.parentFile?.mkdirs()
        val bmp = toBitmap(arr)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return true
    }

    fun counts(): Map<String, Int> =
        (CLASSES + (root.listFiles()?.map { it.name } ?: emptyList())).distinct()
            .associateWith { File(root, it).listFiles()?.size ?: 0 }
            .filterValues { it > 0 }

    /** উৎস অনুযায়ী গণনা (ফাইলের নামের প্রথম অংশ: map, neg, synth, import) */
    fun sources(): Map<String, Int> = root.walkTopDown().filter { it.isFile && it.parentFile != root }
        .groupingBy { it.name.substringBefore('_') }.eachCount()

    fun clear(prefix: String? = null) {
        if (prefix == null) { root.deleteRecursively(); root.mkdirs(); return }
        root.walkTopDown().filter { it.isFile && it.name.startsWith(prefix + "_") }.forEach { it.delete() }
    }

    fun zipTo(out: File): File {
        ZipOutputStream(out.outputStream()).use { z ->
            root.walkTopDown().filter { it.isFile }.forEach { f ->
                z.putNextEntry(ZipEntry("training_data/" + f.relativeTo(root).path))
                f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
        return out
    }

    /** ছোট পূর্বদর্শনের জন্য কয়েকটি নমুনা */
    fun samples(label: String, n: Int): List<Bitmap> =
        (File(root, label).listFiles() ?: emptyArray()).take(n).mapNotNull { BitmapFactory.decodeFile(it.path) }

    companion object {
        val DIGITS = (0..9).map { "$it" }
        val JUNK = listOf("junk_text", "junk_line", "junk_dot")
        val CLASSES = DIGITS + JUNK
        val CLASS_BN = mapOf("junk_text" to "অক্ষর/লেখা", "junk_line" to "রেখার টুকরো", "junk_dot" to "বিন্দু/টিক")

        fun toBitmap(arr: FloatArray): Bitmap {
            val s = DigitSegmenter.SIZE
            val px = IntArray(s * s) {
                val v = 255 - (arr[it].coerceIn(0f, 1f) * 255).toInt()
                (0xff shl 24) or (v shl 16) or (v shl 8) or v
            }
            return Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888)
        }
    }
}
