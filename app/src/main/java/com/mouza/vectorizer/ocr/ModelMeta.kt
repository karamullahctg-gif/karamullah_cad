package com.mouza.vectorizer.ocr

import android.content.Context
import org.json.JSONObject

/**
 * মডেলের বিবরণ: assets/bn_digit_meta.json (training/train_bn_digits.py লেখে)।
 * ফাইল না থাকলে পুরোনো ১১-শ্রেণির মডেল ধরা হয় (০–৯ + junk)।
 *
 * {
 *   "classes": ["0",…,"9","junk_text","junk_line","junk_dot"],
 *   "confirm_threshold": 0.93,          // পুরো নম্বরের (অঙ্কের সম্ভাবনার গুণফল) ন্যূনতম মান
 *   "class_thresholds": {"1": 0.97},    // কোনো অঙ্কে বেশি ভুল হলে সেটির জন্য আলাদা কড়া সীমা
 *   "gate_model": "bn_digit_gate.tflite", "gate_threshold": 0.5
 * }
 */
data class ModelMeta(
    val classes: List<String>,
    val confirmThreshold: Float,
    val classThresholds: Map<Int, Float>,
    val gateModel: String?,
    val gateThreshold: Float,
) {
    /** ০–৯ ছাড়া সব শ্রেণি "অঙ্ক নয়" */
    fun isJunk(cls: Int) = cls !in 0..9
    fun junkName(cls: Int) = classes.getOrElse(cls) { "junk" }

    companion object {
        const val FILE = "bn_digit_meta.json"
        val LEGACY = ModelMeta((0..9).map { "$it" } + "junk", 0.90f, emptyMap(), null, 0.5f)

        fun load(ctx: Context): ModelMeta = try {
            val j = JSONObject(ctx.assets.open(FILE).bufferedReader().use { it.readText() })
            val ca = j.getJSONArray("classes")
            val classes = (0 until ca.length()).map { ca.getString(it) }
            val ct = HashMap<Int, Float>()
            j.optJSONObject("class_thresholds")?.let { o ->
                o.keys().forEach { k -> k.toIntOrNull()?.let { ct[it] = o.getDouble(k).toFloat() } }
            }
            ModelMeta(
                classes,
                j.optDouble("confirm_threshold", 0.90).toFloat(),
                ct,
                j.optString("gate_model", "").ifBlank { null },
                j.optDouble("gate_threshold", 0.5).toFloat(),
            )
        } catch (e: Exception) { LEGACY }
    }
}
