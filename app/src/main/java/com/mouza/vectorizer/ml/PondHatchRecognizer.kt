package com.mouza.vectorizer.ml

import android.content.Context
import org.json.JSONObject
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.hypot

/**
 * পুকুর পাড়ের একই মাপের সূক্ষ্ম হ্যাচ (Hatch) দাগ চেনার জন্য বিশেষায়িত অফলাইন TFLite ইঞ্জিন।
 *
 * পুরো প্লটকে 64×64-এ ছোট করলে বড় পুকুরের পাড়ের হ্যাচ দাগ ১–২ পিক্সেলে মিশে যায়।
 * তাই এই ক্লাস প্রতিটি বাহু বরাবর ঘুরিয়ে (perspective warp) 64×32 পিক্সেলের স্ট্রিপ কেটে নেয়—
 * যাতে পুকুর ছোট হোক বা বড়, হ্যাচ দাগ সবসময় পূর্ণ ও স্পষ্ট রেজোলিউশনে থাকে।
 *
 * মডেল ফাইল: app/src/main/assets/pond_hatch_cnn.tflite এবং pond_hatch_meta.json
 * (training/train_pond_hatch.py চালিয়ে তৈরি করুন)। ফাইল না থাকলে অ্যাপ ক্র্যাশ করে না।
 */
class PondHatchRecognizer(
    ctx: Context,
    modelAsset: String = MODEL_ASSET,
    metaAsset: String = META_ASSET,
) : AutoCloseable {

    data class Meta(
        val stripWidth: Int = STRIP_W,
        val stripHeight: Int = STRIP_H,
        val confirmThreshold: Float = 0.62f,
    )

    val meta: Meta = loadMeta(ctx, metaAsset)
    private val interpreter: Interpreter? = openInterpreter(ctx, modelAsset)

    val hasModel: Boolean get() = interpreter != null

    private val inputBuf: ByteBuffer = ByteBuffer
        .allocateDirect(4 * meta.stripWidth * meta.stripHeight)
        .order(ByteOrder.nativeOrder())
    private val outputBuf = Array(1) { FloatArray(2) } // [no_hatch, hatch]

    /** 64×32 float প্যাচে হ্যাচ থাকার সম্ভাবনা (০.০ .. ১.০) ফেরত দেয়। */
    fun predictHatchProb(patch: FloatArray): Float? {
        val itp = interpreter ?: return null
        val expected = meta.stripWidth * meta.stripHeight
        if (patch.size != expected) return null
        inputBuf.rewind()
        for (v in patch) inputBuf.putFloat(v.coerceIn(0f, 1f))
        inputBuf.rewind()
        itp.run(inputBuf, outputBuf)
        return outputBuf[0][1].coerceIn(0f, 1f)
    }

    /** বাহু (ax,ay)→(bx,by) এবং ভেতরমুখী নরমাল (nx,ny) থেকে সরাসরি হ্যাচ সম্ভাবনা বের করে। */
    fun scoreEdge(
        gray: Mat,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
        nx: Float,
        ny: Float,
    ): Float? {
        if (!hasModel) return null
        val patch = extractEdgeStrip(gray, ax, ay, bx, by, nx, ny, meta.stripWidth, meta.stripHeight)
            ?: return null
        return predictHatchProb(patch)
    }

    override fun close() {
        interpreter?.close()
    }

    companion object {
        const val MODEL_ASSET = "pond_hatch_cnn.tflite"
        const val META_ASSET = "pond_hatch_meta.json"
        const val STRIP_W = 64
        const val STRIP_H = 32

        /**
         * বাহু (ax,ay)→(bx,by)-এর মাঝখান থেকে ঘোরানো 64×32 স্ট্রিপ কাটে:
         * - প্রস্থ (W): বাহু বরাবর সর্বোচ্চ ৮০px (বা বাহুর দৈর্ঘ্য, যেটি ছোট; ন্যূনতম ২৪px)
         * - উচ্চতা (H): বাহুর বাইরে ৬px থেকে ভেতরে ২২px পর্যন্ত (পাড়ের হ্যাচ ও সীমানা দুটোই থাকবে)
         * ফেরত: normalized FloatArray (0 = সাদা কাগজ, 1 = গাঢ় কালি)।
         */
        fun extractEdgeStrip(
            gray: Mat,
            ax: Float,
            ay: Float,
            bx: Float,
            by: Float,
            nx: Float,
            ny: Float,
            outW: Int = STRIP_W,
            outH: Int = STRIP_H,
            outerPx: Float = 6f,
            innerPx: Float = 22f,
        ): FloatArray? {
            if (gray.empty()) return null
            val edgeLen = hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
            if (edgeLen < 22f) return null

            val ux = (bx - ax) / edgeLen
            val uy = (by - ay) / edgeLen
            val mx = (ax + bx) * 0.5f
            val my = (ay + by) * 0.5f
            val halfSpan = (edgeLen * 0.45f).coerceIn(16f, 48f)

            val sx0 = mx - ux * halfSpan
            val sy0 = my - uy * halfSpan
            val sx1 = mx + ux * halfSpan
            val sy1 = my + uy * halfSpan

            // বাহু থেকে বাইরের (outerPx) ও ভেতরের (innerPx) ৪ কোণা
            val src = MatOfPoint2f(
                Point((sx0 - nx * outerPx).toDouble(), (sy0 - ny * outerPx).toDouble()),
                Point((sx1 - nx * outerPx).toDouble(), (sy1 - ny * outerPx).toDouble()),
                Point((sx1 + nx * innerPx).toDouble(), (sy1 + ny * innerPx).toDouble()),
                Point((sx0 + nx * innerPx).toDouble(), (sy0 + ny * innerPx).toDouble()),
            )
            val dst = MatOfPoint2f(
                Point(0.0, 0.0),
                Point((outW - 1).toDouble(), 0.0),
                Point((outW - 1).toDouble(), (outH - 1).toDouble()),
                Point(0.0, (outH - 1).toDouble()),
            )
            val m = Imgproc.getPerspectiveTransform(src, dst)
            val warped = Mat(outH, outW, CvType.CV_8UC1)
            Imgproc.warpPerspective(
                gray,
                warped,
                m,
                Size(outW.toDouble(), outH.toDouble()),
                Imgproc.INTER_LINEAR,
                org.opencv.core.Core.BORDER_REPLICATE,
            )
            src.release(); dst.release(); m.release()

            val bytes = ByteArray(outW * outH)
            warped.get(0, 0, bytes)
            warped.release()

            var pMin = 255
            var pMax = 0
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                if (v < pMin) pMin = v
                if (v > pMax) pMax = v
            }
            val span = (pMax - pMin).coerceAtLeast(35).toFloat()
            val out = FloatArray(outW * outH)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                val paperNorm = ((v - pMin) / span).coerceIn(0f, 1f)
                out[i] = 1f - paperNorm
            }
            return out
        }

        private fun loadMeta(ctx: Context, assetName: String): Meta = runCatching {
            val text = ctx.assets.open(assetName).bufferedReader().use { it.readText() }
            val o = JSONObject(text)
            Meta(
                stripWidth = o.optInt("strip_width", STRIP_W),
                stripHeight = o.optInt("strip_height", STRIP_H),
                confirmThreshold = o.optDouble("confirm_threshold", 0.62).toFloat(),
            )
        }.getOrDefault(Meta())

        private fun openInterpreter(ctx: Context, name: String): Interpreter? = try {
            Interpreter(loadModelBuffer(ctx, name), Interpreter.Options().setNumThreads(2))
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
