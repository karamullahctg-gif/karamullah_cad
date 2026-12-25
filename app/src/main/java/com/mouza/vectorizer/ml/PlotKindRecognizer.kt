package com.mouza.vectorizer.ml

import android.content.Context
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotKind
import org.json.JSONObject
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * প্লটের ধরন (সাধারণ জমি, পুকুর, পুকুর পাড়, বাড়ি/ভিটা, রাস্তা/খাল) চেনার অফলাইন TFLite ইঞ্জিন।
 * ইনপুট: [1, 64, 64, 1] float (০ = সাদা কাগজ, ১ = গাঢ় কালি), প্লটের চারপাশে ২৮% বাড়তি অংশসহ
 * যাতে পুকুরের পাড়ের সমান্তরাল দাগ ও বাড়ির চিহ্ন পুরোপুরি দেখা যায়।
 *
 * মডেল ফাইল (app/src/main/assets/plot_kind_cnn.tflite ও plot_kind_meta.json) তৈরি করতে
 * training/train_plot_kind.py চালান। ফাইল না থাকলেও অ্যাপ ক্র্যাশ করে না—তখন OpenCV PlotClassifier কাজ করে।
 */
class PlotKindRecognizer(
    ctx: Context,
    modelAsset: String = MODEL_ASSET,
    metaAsset: String = META_ASSET,
) : AutoCloseable {

    data class Meta(
        val classes: List<String> = DEFAULT_CLASSES,
        val inputSize: Int = PATCH_SIZE,
        val contextPad: Float = CONTEXT_PAD,
        val confirmThreshold: Float = 0.65f,
    )

    data class Prediction(
        val kind: PlotKind,
        val confidence: Float,
        val probs: FloatArray,
    )

    val meta: Meta = loadMeta(ctx, metaAsset)
    private val interpreter: Interpreter? = openInterpreter(ctx, modelAsset)

    val hasModel: Boolean get() = interpreter != null
    val numClasses: Int = interpreter?.getOutputTensor(0)?.shape()?.last() ?: meta.classes.size

    private val inputBuf: ByteBuffer = ByteBuffer
        .allocateDirect(4 * meta.inputSize * meta.inputSize)
        .order(ByteOrder.nativeOrder())
    private val outputBuf = Array(1) { FloatArray(numClasses) }

    fun classifyPatch(patch: FloatArray): Prediction? {
        val itp = interpreter ?: return null
        val expected = meta.inputSize * meta.inputSize
        if (patch.size != expected) return null
        inputBuf.rewind()
        for (v in patch) inputBuf.putFloat(v.coerceIn(0f, 1f))
        inputBuf.rewind()
        itp.run(inputBuf, outputBuf)
        val p = outputBuf[0]
        var best = 0
        for (i in 1 until numClasses) {
            if (p[i] > p[best]) best = i
        }
        val label = meta.classes.getOrNull(best) ?: PlotKind.PLOT.id
        return Prediction(
            kind = PlotKind.fromId(label),
            confidence = p[best],
            probs = p.copyOf(),
        )
    }

    fun classifyPlot(gray: Mat, plot: Plot): Prediction? {
        if (!hasModel) return null
        val patch = extractPatch(gray, plot, meta.inputSize, meta.contextPad) ?: return null
        return classifyPatch(patch)
    }

    override fun close() {
        interpreter?.close()
    }

    companion object {
        const val MODEL_ASSET = "plot_kind_cnn.tflite"
        const val META_ASSET = "plot_kind_meta.json"
        const val PATCH_SIZE = 64
        const val CONTEXT_PAD = 0.28f
        val DEFAULT_CLASSES = PlotKind.entries.map { it.id }

        /**
         * গ্রে-স্কেল নকশা থেকে প্লট ও তার আশপাশের সীমানা (পুকুর পাড়ের দাগসহ) নিয়ে
         * বর্গাকার normalized float প্যাচ তৈরি করে (0 = কাগজ, 1 = কালি)।
         */
        fun extractPatch(
            gray: Mat,
            plot: Plot,
            size: Int = PATCH_SIZE,
            contextPad: Float = CONTEXT_PAD,
        ): FloatArray? {
            if (gray.empty() || plot.n < 3) return null
            val cols = gray.cols()
            val rows = gray.rows()
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (i in 0 until plot.n) {
                val x = plot.pts[2 * i]
                val y = plot.pts[2 * i + 1]
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
            val bw = (maxX - minX).coerceAtLeast(16f)
            val bh = (maxY - minY).coerceAtLeast(16f)
            val side = maxOf(bw, bh) * (1f + 2f * contextPad)
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f

            val x0 = (cx - side * 0.5f).toInt().coerceIn(0, cols - 1)
            val y0 = (cy - side * 0.5f).toInt().coerceIn(0, rows - 1)
            val x1 = (cx + side * 0.5f).toInt().coerceIn(x0 + 1, cols)
            val y1 = (cy + side * 0.5f).toInt().coerceIn(y0 + 1, rows)
            val rw = x1 - x0
            val rh = y1 - y0
            if (rw < 4 || rh < 4) return null

            val sub = gray.submat(Rect(x0, y0, rw, rh))
            val squareSide = maxOf(rw, rh)
            val padded = Mat(squareSide, squareSide, CvType.CV_8UC1, Scalar(245.0))
            val offX = (squareSide - rw) / 2
            val offY = (squareSide - rh) / 2
            val roiDst = padded.submat(Rect(offX, offY, rw, rh))
            sub.copyTo(roiDst)
            roiDst.release()
            sub.release()

            val resized = Mat()
            Imgproc.resize(
                padded,
                resized,
                Size(size.toDouble(), size.toDouble()),
                0.0,
                0.0,
                if (squareSide > size) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR,
            )
            padded.release()

            val bytes = ByteArray(size * size)
            resized.get(0, 0, bytes)
            resized.release()

            // হালকা-গাঢ় কাগজের তারতম্য সামলাতে min/max কনট্রাস্ট নরমালাইজেশন
            var pMin = 255
            var pMax = 0
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                if (v < pMin) pMin = v
                if (v > pMax) pMax = v
            }
            val span = (pMax - pMin).coerceAtLeast(35).toFloat()
            val out = FloatArray(size * size)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                val paperNorm = ((v - pMin) / span).coerceIn(0f, 1f)
                out[i] = 1f - paperNorm
            }
            return out
        }

        private fun loadMeta(ctx: Context, assetName: String): Meta {
            return runCatching {
                val text = ctx.assets.open(assetName).bufferedReader().use { it.readText() }
                val o = JSONObject(text)
                val arr = o.optJSONArray("classes")
                val cls = if (arr != null && arr.length() > 0) {
                    List(arr.length()) { arr.getString(it) }
                } else DEFAULT_CLASSES
                Meta(
                    classes = cls,
                    inputSize = o.optInt("input_size", PATCH_SIZE),
                    contextPad = o.optDouble("context_pad", CONTEXT_PAD.toDouble()).toFloat(),
                    confirmThreshold = o.optDouble("confirm_threshold", 0.65).toFloat(),
                )
            }.getOrDefault(Meta())
        }

        private fun openInterpreter(ctx: Context, name: String): Interpreter? = try {
            Interpreter(loadModelBuffer(ctx, name), Interpreter.Options().setNumThreads(4))
        } catch (_: Exception) {
            null
        }

        private fun loadModelBuffer(ctx: Context, name: String): MappedByteBuffer {
            val fd = ctx.assets.openFd(name)
            FileInputStream(fd.fileDescriptor).use { fis ->
                return fis.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }
    }
}
