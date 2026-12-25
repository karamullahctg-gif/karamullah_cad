package com.mouza.vectorizer.training

import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus

/**
 * মডেলের মান মাপা, ব্যবহারকারীর যাচাই করা নম্বর দিয়ে।
 * যে নকশা প্রশিক্ষণে ব্যবহার হয়নি, সেটি প্রসেস করে "দাগ তালিকা"-তে ঠিক/সংশোধন করলে সেটিই
 * আলাদা পরীক্ষা সেট (held-out test) হয়ে যায়। তাই নতুন নকশায় এই হিসাবই আসল নির্ভুলতা।
 *
 * সত্য (ground truth):
 *  - EDITED অবস্থা = ব্যবহারকারী "ঠিক" চেপেছেন বা নম্বর বদলেছেন → value-ই সঠিক
 *  - মুছে ফেলা বক্স = দাগ নম্বর নয় (junk)
 */
object ModelEvaluator {

    data class Report(
        val verified: Int,
        val numberCorrect: Int,
        val digitTotal: Int,
        val digitCorrect: Int,
        /** perDigit[d] = (মোট, সঠিক) */
        val perDigit: Map<Int, Pair<Int, Int>>,
        /** confusion[আসল][অনুমান] */
        val confusion: Array<IntArray>,
        val deleted: Int,
        /** মুছে ফেলা বক্সের মধ্যে কয়টি মডেল নিশ্চিত হিসেবে নম্বর বলেছিল */
        val junkFalseAccept: Int,
        val currentThreshold: Float,
        /** বর্তমান থ্রেশহোল্ডে নিশ্চিত নম্বরের নির্ভুলতা */
        val precisionAtCurrent: Double,
        val suggestedThreshold: Float?,
        val precisionAtSuggested: Double,
        /** প্রস্তাবিত থ্রেশহোল্ডে সঠিক নম্বরের কত অংশ নিশ্চিত হবে */
        val coverageAtSuggested: Double,
    ) {
        val numberAcc get() = if (verified == 0) 0.0 else numberCorrect.toDouble() / verified
        val digitAcc get() = if (digitTotal == 0) 0.0 else digitCorrect.toDouble() / digitTotal
        /** যে অঙ্কগুলোতে ভুল বেশি, সেগুলোর ডেটা আগে বাড়ানো দরকার */
        val weakDigits get() = perDigit.filter { it.value.first >= 5 }
            .map { it.key to it.value.second.toDouble() / it.value.first }.sortedBy { it.second }.take(3)
    }

    fun evaluate(dags: List<DagNumber>, deleted: List<DagNumber>, threshold: Float, targetPrecision: Double = 0.99, minCount: Int = 20): Report {
        val ver = dags.filter { it.status == DagStatus.EDITED && it.value.isNotEmpty() && it.autoValue.isNotEmpty() }
        var numOk = 0; var dTot = 0; var dOk = 0
        val per = HashMap<Int, IntArray>()
        val conf = Array(10) { IntArray(10) }
        for (d in ver) {
            if (d.autoValue == d.value) numOk++
            if (d.autoValue.length == d.value.length) {
                for (i in d.value.indices) {
                    val t = d.value[i] - '0'; val p = d.autoValue[i] - '0'
                    if (t !in 0..9 || p !in 0..9) continue
                    dTot++; if (t == p) dOk++
                    conf[t][p]++
                    per.getOrPut(t) { IntArray(2) }.let { it[0]++; if (t == p) it[1]++ }
                }
            }
        }
        val junkFA = deleted.count { it.autoValue.length > 1 && it.confidence >= threshold && it.issues.isEmpty() }

        // থ্রেশহোল্ড ক্যালিব্রেশন: (আত্মবিশ্বাস, সঠিক?) জোড়া
        val pairs = ver.filter { it.autoValue.length > 1 }.map { it.confidence to (it.autoValue == it.value) } +
            deleted.filter { it.autoValue.length > 1 }.map { it.confidence to false }
        fun prec(t: Float): Pair<Double, Int> {
            val sel = pairs.filter { it.first >= t }
            return (if (sel.isEmpty()) 1.0 else sel.count { it.second }.toDouble() / sel.size) to sel.size
        }
        val totalCorrect = pairs.count { it.second }
        var best: Float? = null; var bestP = 0.0; var bestCov = 0.0
        for (t in pairs.map { it.first }.distinct().sorted()) {   // ছোট থেকে বড়: প্রথম যেটি লক্ষ্য ছোঁয়
            val (p, n) = prec(t)
            if (n >= minCount && p >= targetPrecision) {
                best = t; bestP = p
                bestCov = if (totalCorrect == 0) 0.0 else pairs.count { it.first >= t && it.second }.toDouble() / totalCorrect
                break
            }
        }
        return Report(
            ver.size, numOk, dTot, dOk, per.mapValues { it.value[0] to it.value[1] }, conf,
            deleted.size, junkFA, threshold, prec(threshold).first, best, bestP, bestCov,
        )
    }

    fun toCsv(r: Report): String = buildString {
        appendLine("মাপকাঠি,মান")
        appendLine("যাচাই করা নম্বর,${r.verified}")
        appendLine("পুরো নম্বর সঠিক,${"%.3f".format(r.numberAcc)}")
        appendLine("অঙ্ক সঠিক,${"%.3f".format(r.digitAcc)}")
        appendLine("মুছে ফেলা বক্স,${r.deleted}")
        appendLine("ভুল করে নিশ্চিত (junk),${r.junkFalseAccept}")
        appendLine("বর্তমান থ্রেশহোল্ড,${r.currentThreshold}")
        appendLine("বর্তমান থ্রেশহোল্ডে নির্ভুলতা,${"%.3f".format(r.precisionAtCurrent)}")
        appendLine("প্রস্তাবিত থ্রেশহোল্ড,${r.suggestedThreshold ?: ""}")
        appendLine()
        appendLine("কনফিউশন (সারি = আসল; কলাম = অনুমান)," + (0..9).joinToString(","))
        for (t in 0..9) appendLine("$t," + r.confusion[t].joinToString(","))
    }
}
