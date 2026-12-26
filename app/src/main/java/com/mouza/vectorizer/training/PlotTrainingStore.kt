package com.mouza.vectorizer.training

import android.content.Context
import android.graphics.Bitmap
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotFeatures
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.ml.PlotKindRecognizer
import org.json.JSONObject
import org.opencv.core.Mat
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * পুকুর, পুকুর পাড়, বাড়ি/ভিটা, রাস্তা/খাল ও সাধারণ জমির অফলাইন TFLite ট্রেনিং ডেটা স্টোর।
 * কাঠামো:
 *   filesDir/plot_training_data/<class_id>/<source>_<tag>_<plotId>.png   (64x64 সাদা কাগজে কালো কালি)
 *   filesDir/plot_training_data/plot_labels.jsonl                          (প্রতিটি নমুনার মেটাডেটা)
 *
 * training/train_plot_kind.py স্ক্রিপ্টটি হুবহু এই ZIP ফরম্যাট পড়ে plot_kind_cnn.tflite তৈরি করে।
 */
class PlotTrainingStore(ctx: Context) {
    val root = File(ctx.filesDir, "plot_training_data").apply { mkdirs() }
    private val metaFile = File(root, "plot_labels.jsonl")

    fun savePatch(
        kind: PlotKind,
        source: String,
        tag: String,
        plot: Plot,
        patch: FloatArray,
        features: PlotFeatures? = null,
    ): Boolean {
        val dir = File(root, kind.id).apply { mkdirs() }
        val fileName = "${source}_${tag}_${plot.id}.png"
        val outFile = File(dir, fileName)
        if (outFile.exists()) return false

        val bmp = patchToBitmap(patch, PlotKindRecognizer.PATCH_SIZE)
        runCatching {
            outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.onFailure {
            bmp.recycle()
            return false
        }
        bmp.recycle()

        val row = JSONObject()
            .put("file", "${kind.id}/$fileName")
            .put("label", kind.id)
            .put("source", source)
            .put("plot_id", plot.id)
            .put("dag", plot.dag)
            .put("vertices", plot.n)
            .put("timestamp", System.currentTimeMillis())
        if (features != null) {
            row.put("area_px", features.areaPx)
            row.put("perimeter_px", features.perimeterPx)
            row.put("mean_width_px", features.meanWidthPx)
            row.put("compactness", features.compactness)
            row.put("adj_small_cells", features.adjSmallCells)
            row.put("edge_hatch_score", features.edgeHatchScore)
            row.put("has_homestead", features.hasHomesteadSymbol)
            row.put("confidence", features.confidence.toDouble())
            row.put("bank_sides", features.bankSides)
        }
        runCatching { metaFile.appendText(row.toString() + "\n") }
        return true
    }

    /** গ্রে-স্কেল Mat থেকে সরাসরি একটি প্লটের প্যাচ কেটে সংরক্ষণ করে। */
    fun saveFromMat(
        gray: Mat,
        plot: Plot,
        kind: PlotKind,
        source: String,
        tag: String,
        features: PlotFeatures? = null,
    ): Boolean {
        val patch = PlotKindRecognizer.extractPatch(gray, plot) ?: return false
        return savePatch(kind, source, tag, plot, patch, features)
    }

    /** প্রতি শ্রেণির নমুনার সংখ্যা। */
    fun counts(): Map<String, Int> = PlotKind.entries.associate { k ->
        val n = File(root, k.id).listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }?.size ?: 0
        k.id to n
    }

    /** মোট নমুনার সংখ্যা। */
    fun totalCount(): Int = counts().values.sum()

    /** নির্দিষ্ট প্রিফিক্স ("auto" বা "user") মুছে ফেলে; null হলে সব। */
    fun clear(prefix: String? = null) {
        if (prefix == null) {
            root.deleteRecursively()
            root.mkdirs()
            return
        }
        root.walkTopDown()
            .filter { it.isFile && it.parentFile != root && it.name.startsWith("${prefix}_") }
            .forEach { it.delete() }
        // jsonl ফিল্টার করে রাখা যাতে মেটাডেটা সিঙ্ক থাকে
        if (metaFile.isFile) {
            val kept = metaFile.readLines().filterNot { line ->
                line.contains("\"source\":\"$prefix\"")
            }
            metaFile.writeText(if (kept.isEmpty()) "" else kept.joinToString("\n") + "\n")
        }
    }

    /** পুরো plot_training_data ফোল্ডার ZIP করে (Colab/PC-তে train_plot_kind.py চালানোর জন্য)। */
    fun zipTo(out: File): File {
        ZipOutputStream(out.outputStream()).use { z ->
            root.walkTopDown().filter { it.isFile }.forEach { f ->
                val entryName = "plot_training_data/" + f.relativeTo(root).path.replace('\\', '/')
                z.putNextEntry(ZipEntry(entryName))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
            // ছোট README সংযুক্ত করা হয় যাতে Colab-এ ব্যবহার সহজ হয়
            z.putNextEntry(ZipEntry("plot_training_data/README.txt"))
            z.write(README_TEXT.toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
        return out
    }

    companion object {
        private val README_TEXT = """
            Mouza Plot-Kind Offline TFLite Dataset
            ======================================
            Classes: plot, pond, pond_bank, house, strip
            Image format: 64x64 grayscale PNG (white background, dark ink, 28% context margin)
            Train command:
              python training/train_plot_kind.py --zip plot_training_data.zip --out app/src/main/assets
        """.trimIndent()

        fun patchToBitmap(arr: FloatArray, size: Int): Bitmap {
            val px = IntArray(size * size) { i ->
                val v = 255 - (arr[i].coerceIn(0f, 1f) * 255f).toInt()
                (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
        }
    }
}
