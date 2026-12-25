package com.mouza.vectorizer.ocr

import android.content.Context
import com.mouza.vectorizer.core.DagIssue
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.WordBox
import org.opencv.core.Mat
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * হাতে লেখা বাংলা অঙ্ক চেনা, দুই ধাপে:
 *  ধাপ ক (ঐচ্ছিক, gate মডেল): "এটি কি আদৌ অঙ্ক?" — [1,1] sigmoid, ১ = অঙ্ক।
 *  ধাপ খ (মূল মডেল): ০–৯ এবং কয়েকটি "অঙ্ক নয়" শ্রেণি (junk_text / junk_line / junk_dot)।
 * শ্রেণির সংখ্যা মডেল থেকেই পড়া হয়, তাই ১১ বা ১৩ শ্রেণির যেকোনো মডেল চলে।
 * ইনপুট [1,32,32,1] float (কালি = 1)। মডেল তৈরি: training/train_bn_digits.py
 *
 * মডেল না থাকলে অ্যাপ বন্ধ হয় না। সব বক্স "অনিশ্চিত" হিসেবে ফাঁকা মানসহ তালিকায় আসে।
 */
class DigitRecognizer(
    ctx: Context,
    modelAsset: String = "bn_digit_cnn.tflite",
    /** ব্যবহারকারীর ক্যালিব্রেট করা থ্রেশহোল্ড (null = মডেলের meta থেকে) */
    confirmOverride: Float? = null,
) : AutoCloseable {

    val meta = ModelMeta.load(ctx)
    val confirmThreshold = confirmOverride ?: meta.confirmThreshold

    private val interpreter: Interpreter? = open(ctx, modelAsset)
    private val gate: Interpreter? = meta.gateModel?.let { open(ctx, it) }

    val hasModel get() = interpreter != null
    val hasGate get() = gate != null
    val classes: Int = interpreter?.getOutputTensor(0)?.shape()?.last() ?: meta.classes.size

    private val input = ByteBuffer.allocateDirect(4 * DigitSegmenter.SIZE * DigitSegmenter.SIZE).order(ByteOrder.nativeOrder())
    private val output = Array(1) { FloatArray(classes) }
    private val gateOut = Array(1) { FloatArray(1) }

    /** (শ্রেণি, সম্ভাবনা, সব সম্ভাবনা) */
    fun classifyFull(digit: FloatArray): Triple<Int, Float, FloatArray> {
        val itp = interpreter ?: return Triple(JUNK_LEGACY, 0f, FloatArray(classes))
        input.rewind(); for (v in digit) input.putFloat(v); input.rewind()
        gate?.let { g ->
            g.run(input, gateOut); input.rewind()
            val pDigit = gateOut[0][0]
            if (pDigit < meta.gateThreshold) return Triple(firstJunk(), 1f - pDigit, FloatArray(classes))
        }
        itp.run(input, output)
        val p = output[0]
        var best = 0
        for (i in 1 until classes) if (p[i] > p[best]) best = i
        return Triple(best, p[best], p.copyOf())
    }

    fun classify(digit: FloatArray): Pair<Int, Float> = classifyFull(digit).let { it.first to it.second }

    fun isJunk(cls: Int) = meta.isJunk(cls)
    private fun firstJunk() = (0 until classes).firstOrNull { meta.isJunk(it) } ?: JUNK_LEGACY

    fun read(text: Mat, box: WordBox): DagNumber? {
        if (!hasModel) return DagNumber(box.id, box, "", 0f, DagStatus.UNCERTAIN)
        val digits = DigitSegmenter.segment(text, box)
        val sb = StringBuilder(); var conf = 1f; var junk = 0
        val dc = ArrayList<Float>(); var classFail = false
        for (d in digits) {
            val (cls, p) = classify(d)
            if (isJunk(cls)) { junk++; continue }
            sb.append('0' + cls); conf *= p; dc.add(p)
            meta.classThresholds[cls]?.let { if (p < it) classFail = true }
        }
        if (sb.isEmpty()) return null                     // অঙ্কই নেই → দাগ নম্বর নয়
        val value = sb.toString()
        val issues = buildSet {
            if (junk > 0) add(DagIssue.HAS_JUNK)
            if (value.length > 1 && value.startsWith("0")) add(DagIssue.LEADING_ZERO)
        }
        val status = statusFor(value, conf, issues, classFail, confirmThreshold)
        return DagNumber(box.id, box, value, conf, status, value, dc, junk, issues)
    }

    override fun close() { interpreter?.close(); gate?.close() }

    companion object {
        const val JUNK_LEGACY = 10

        /** একই নিয়ম পরে থ্রেশহোল্ড বদলালে বা নিয়ম যাচাইয়ের পরেও প্রয়োগ হয় */
        fun statusFor(value: String, conf: Float, issues: Set<DagIssue>, classFail: Boolean, threshold: Float) = when {
            value.length == 1 -> DagStatus.FRAGMENT       // এক অঙ্ক: রেখায় কেটে যাওয়া অংশ হতে পারে
            conf >= threshold && issues.isEmpty() && !classFail -> DagStatus.CONFIRMED
            else -> DagStatus.UNCERTAIN
        }

        private fun open(ctx: Context, name: String): Interpreter? = try {
            Interpreter(loadModel(ctx, name), Interpreter.Options().setNumThreads(4))
        } catch (e: Exception) { null }

        private fun loadModel(ctx: Context, name: String): MappedByteBuffer {
            val fd = ctx.assets.openFd(name)
            FileInputStream(fd.fileDescriptor).use { fis ->
                return fis.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }
    }
}
