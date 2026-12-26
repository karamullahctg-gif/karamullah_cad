package com.mouza.vectorizer.training

import android.content.Context
import android.graphics.Bitmap
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.ml.PondHatchRecognizer
import org.json.JSONObject
import org.opencv.core.Mat
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * পুকুর পাড়ের একই মাপের হ্যাচ (Hatch) দাগ শেখানোর জন্য ঘোরানো 64×32 বাহু-স্ট্রিপ ডেটাসেট স্টোর।
 * কাঠামো:
 *   filesDir/pond_hatch_data/hatch/<source>_<tag>_<plotId>_<edgeIdx>.png
 *   filesDir/pond_hatch_data/no_hatch/<source>_<tag>_<plotId>_<edgeIdx>.png
 *   filesDir/pond_hatch_data/hatch_labels.jsonl
 */
class PlotHatchStore(ctx: Context) {
    val root = File(ctx.filesDir, "pond_hatch_data").apply { mkdirs() }
    private val metaFile = File(root, "hatch_labels.jsonl")

    fun saveStrip(
        hasHatch: Boolean,
        source: String,
        tag: String,
        plot: Plot,
        edgeIdx: Int,
        edgeLenPx: Float,
        patch: FloatArray,
        w: Int = PondHatchRecognizer.STRIP_W,
        h: Int = PondHatchRecognizer.STRIP_H,
    ): Boolean {
        val label = if (hasHatch) LABEL_HATCH else LABEL_NO_HATCH
        val dir = File(root, label).apply { mkdirs() }
        val fileName = "${source}_${tag}_${plot.id}_${edgeIdx}.png"
        val outFile = File(dir, fileName)
        if (outFile.exists()) return false

        val bmp = stripToBitmap(patch, w, h)
        runCatching {
            outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.onFailure {
            bmp.recycle()
            return false
        }
        bmp.recycle()

        val row = JSONObject()
            .put("file", "$label/$fileName")
            .put("label", label)
            .put("source", source)
            .put("plot_id", plot.id)
            .put("edge_idx", edgeIdx)
            .put("edge_len_px", edgeLenPx.toDouble())
            .put("dag", plot.dag)
            .put("timestamp", System.currentTimeMillis())
        runCatching { metaFile.appendText(row.toString() + "\n") }
        return true
    }

    /** গ্রে-স্কেল Mat থেকে একটি বাহুর 64×32 স্ট্রিপ কেটে সরাসরি সংরক্ষণ করে। */
    fun saveEdgeFromMat(
        gray: Mat,
        plot: Plot,
        edgeIdx: Int,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
        nx: Float,
        ny: Float,
        hasHatch: Boolean,
        source: String,
        tag: String,
    ): Boolean {
        val patch = PondHatchRecognizer.extractEdgeStrip(gray, ax, ay, bx, by, nx, ny) ?: return false
        val len = kotlin.math.hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
        return saveStrip(hasHatch, source, tag, plot, edgeIdx, len, patch)
    }

    fun counts(): Map<String, Int> = listOf(LABEL_HATCH, LABEL_NO_HATCH).associateWith { lbl ->
        File(root, lbl).listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }?.size ?: 0
    }

    fun totalCount(): Int = counts().values.sum()

    fun clear(prefix: String? = null) {
        if (prefix == null) {
            root.deleteRecursively()
            root.mkdirs()
            return
        }
        root.walkTopDown()
            .filter { it.isFile && it.parentFile != root && it.name.startsWith("${prefix}_") }
            .forEach { it.delete() }
        if (metaFile.isFile) {
            val kept = metaFile.readLines().filterNot { it.contains("\"source\":\"$prefix\"") }
            metaFile.writeText(if (kept.isEmpty()) "" else kept.joinToString("\n") + "\n")
        }
    }

    fun zipTo(out: File): File {
        ZipOutputStream(out.outputStream()).use { z ->
            root.walkTopDown().filter { it.isFile }.forEach { f ->
                val entryName = "pond_hatch_data/" + f.relativeTo(root).path.replace('\\', '/')
                z.putNextEntry(ZipEntry(entryName))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
            z.putNextEntry(ZipEntry("pond_hatch_data/README.txt"))
            z.write(README_TEXT.toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
        return out
    }

    companion object {
        const val LABEL_HATCH = "hatch"
        const val LABEL_NO_HATCH = "no_hatch"

        private val README_TEXT = """
            Pond-Bank Hatch Strip Offline TFLite Dataset
            ============================================
            Classes: no_hatch (0), hatch (1)
            Image format: 64x32 grayscale PNG (rotated perpendicular to plot edge, white bg, dark ink)
            Train command:
              python training/train_pond_hatch.py --zip pond_hatch_data.zip --out app/src/main/assets
        """.trimIndent()

        fun stripToBitmap(arr: FloatArray, w: Int, h: Int): Bitmap {
            val px = IntArray(w * h) { i ->
                val v = 255 - (arr[i].coerceIn(0f, 1f) * 255f).toInt()
                (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }
    }
}
