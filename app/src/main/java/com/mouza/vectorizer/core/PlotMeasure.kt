package com.mouza.vectorizer.core

import com.mouza.vectorizer.ocr.BanglaDigits
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * প্লটের মাপ: বাহু, কর্ণ, ক্ষেত্রফল।
 *
 * কর্ণ: প্রথম কোণা (ক) থেকে বাকি অ-সংলগ্ন কোণাগুলোতে (ক-গ, ক-ঘ, …), অর্থাৎ বহুভুজকে ত্রিভুজে ভাগ করার কর্ণ।
 * আমিনরা মাঠে ঠিক এভাবেই মাপেন। চতুর্ভুজে অন্য কর্ণটিও (খ-ঘ) তথ্য হিসেবে দেখানো হয়।
 *
 * ক্ষেত্রফল:
 *  - নকশা থেকে: কোণাগুলোর স্থানাঙ্ক দিয়ে Shoelace সূত্র।
 *  - মাপ থেকে: কোনো বাহু/কর্ণ হাতে দিলে, প্রতিটি ত্রিভুজে হেরনের সূত্র দিয়ে যোগফল।
 */
object PlotMeasure {
    const val SQFT_PER_DECIMAL = 435.6
    const val SQFT_PER_ACRE = 43560.0
    const val FT_PER_LINK = 0.66
    const val M_PER_FT = 0.3048

    private const val LETTERS = "কখগঘঙচছজঝঞটঠডঢণতথদধনপফবভমযরলশসহ"
    fun vertexName(i: Int) = if (i < LETTERS.length) LETTERS[i].toString() else BanglaDigits.toBn((i + 1).toString())

    data class Diag(val a: Int, val b: Int, val inTriangulation: Boolean)

    class Measurement(
        val autoSidesFt: DoubleArray,
        val sidesFt: DoubleArray,          // হাতে দেওয়া থাকলে সেটি, নইলে স্বয়ংক্রিয়
        val diags: List<Diag>,
        val autoDiagsFt: DoubleArray,
        val diagsFt: DoubleArray,
        val shapeAreaSqFt: Double,
        val heronAreaSqFt: Double?,        // কোনো হাতের মাপ না থাকলে null
        val heronValid: Boolean,
        val convex: Boolean,
        val perimeterFt: Double,
    ) {
        /** দেখানোর জন্য মূল ক্ষেত্রফল: হাতের মাপ থাকলে ও বৈধ হলে হেরন, নইলে নকশা থেকে। */
        val areaSqFt get() = if (heronAreaSqFt != null && heronValid) heronAreaSqFt else shapeAreaSqFt
        val decimal get() = areaSqFt / SQFT_PER_DECIMAL
        val acre get() = areaSqFt / SQFT_PER_ACRE
    }

    fun diagonals(n: Int): List<Diag> {
        val d = ArrayList<Diag>()
        for (k in 2..n - 2) d.add(Diag(0, k, true))
        if (n == 4) d.add(Diag(1, 3, false))
        return d
    }

    private fun dist(p: FloatArray, i: Int, j: Int) =
        hypot((p[2 * i] - p[2 * j]).toDouble(), (p[2 * i + 1] - p[2 * j + 1]).toDouble())

    fun shoelacePx(p: FloatArray): Double {
        val n = p.size / 2; var s = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            s += p[2 * i].toDouble() * p[2 * j + 1] - p[2 * j].toDouble() * p[2 * i + 1]
        }
        return abs(s) / 2
    }

    fun isConvex(p: FloatArray): Boolean {
        val n = p.size / 2; if (n < 4) return true
        var sign = 0
        for (i in 0 until n) {
            val a = i; val b = (i + 1) % n; val c = (i + 2) % n
            val cr = (p[2 * b] - p[2 * a]) * (p[2 * c + 1] - p[2 * b + 1]) - (p[2 * b + 1] - p[2 * a + 1]) * (p[2 * c] - p[2 * b])
            val sg = if (cr > 1e-6) 1 else if (cr < -1e-6) -1 else 0
            if (sg != 0) { if (sign == 0) sign = sg else if (sg != sign) return false }
        }
        return true
    }

    private fun heron(a: Double, b: Double, c: Double): Double? {
        if (a + b <= c || a + c <= b || b + c <= a) return null
        val s = (a + b + c) / 2
        return sqrt(s * (s - a) * (s - b) * (s - c))
    }

    fun measure(plot: Plot, ftPerPx: Double): Measurement {
        val p = plot.pts; val n = plot.n
        val auto = DoubleArray(n) { dist(p, it, (it + 1) % n) * ftPerPx }
        val sides = DoubleArray(n) { plot.sideOverrideFt[it] ?: auto[it] }
        val diags = diagonals(n)
        val autoD = DoubleArray(diags.size) { dist(p, diags[it].a, diags[it].b) * ftPerPx }
        val dFt = DoubleArray(diags.size) { plot.diagOverrideFt[it] ?: autoD[it] }
        val shape = shoelacePx(p) * ftPerPx * ftPerPx
        val convex = isConvex(p)

        var heron: Double? = null; var valid = true
        if (plot.sideOverrideFt.isNotEmpty() || plot.diagOverrideFt.isNotEmpty()) {
            var sum = 0.0
            // ক থেকে পাখার মতো ত্রিভুজ: (০, k, k+1)
            for (k in 1..n - 2) {
                val a = if (k == 1) sides[0] else dFt[k - 2]
                val b = sides[k]
                val c = if (k + 1 == n - 1) sides[n - 1] else dFt[k - 1]
                val t = heron(a, b, c)
                if (t == null) { valid = false; break }
                sum += t
            }
            heron = sum
            if (!convex) valid = false   // অবতল বহুভুজে পাখা-ত্রিভুজ বাইরে পড়তে পারে
        }
        return Measurement(auto, sides, diags, autoD, dFt, shape, heron, valid, convex, sides.sum())
    }

    // ---------- দেখানোর ফরম্যাট ----------
    fun ft(v: Double) = BanglaDigits.toBn(String.format(Locale.US, "%.1f", v)) + " ফুট"
    fun ftLink(v: Double) = ft(v) + " (" + BanglaDigits.toBn(String.format(Locale.US, "%.0f", v / FT_PER_LINK)) + " লিংক)"
    fun area(m: Measurement) = BanglaDigits.toBn(String.format(Locale.US, "%.2f", m.decimal)) + " শতাংশ · " +
            BanglaDigits.toBn(String.format(Locale.US, "%.0f", m.areaSqFt)) + " বর্গফুট · " +
            BanglaDigits.toBn(String.format(Locale.US, "%.4f", m.acre)) + " একর"

    fun centroid(p: FloatArray): Pair<Float, Float> {
        val n = p.size / 2; var a = 0.0; var cx = 0.0; var cy = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            val cr = p[2 * i].toDouble() * p[2 * j + 1] - p[2 * j].toDouble() * p[2 * i + 1]
            a += cr; cx += (p[2 * i] + p[2 * j]) * cr; cy += (p[2 * i + 1] + p[2 * j + 1]) * cr
        }
        if (abs(a) < 1e-9) { var sx = 0.0; var sy = 0.0; for (i in 0 until n) { sx += p[2 * i]; sy += p[2 * i + 1] }; return (sx / n).toFloat() to (sy / n).toFloat() }
        return (cx / (3 * a)).toFloat() to (cy / (3 * a)).toFloat()
    }

    fun contains(p: FloatArray, x: Float, y: Float): Boolean {
        val n = p.size / 2; var inside = false; var j = n - 1
        for (i in 0 until n) {
            val xi = p[2 * i]; val yi = p[2 * i + 1]; val xj = p[2 * j]; val yj = p[2 * j + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }
}
