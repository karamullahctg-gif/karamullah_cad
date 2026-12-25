package com.mouza.vectorizer.ocr

import com.mouza.vectorizer.core.DagIssue
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import kotlin.math.abs
import kotlin.math.max

/**
 * দাগ নম্বরের যৌক্তিক যাচাই (মডেল ছাড়াই ভুল ধরা):
 *  1. সর্বোচ্চ দাগ নম্বরের বেশি → ভুল (হাশিমপুরে ৮০৯১ এভাবে ধরা পড়ে)।
 *  2. শুরুতে ০ → ভুল।
 *  3. একই নম্বর একাধিক বক্সে → অন্তত একটি ভুল হতে পারে (সতর্কতা)।
 *  4. আশপাশের দাগ: মৌজায় দাগ সাধারণত সাপের মতো ক্রমে বসে, তাই কাছের ১০টি দাগের অন্তত একটির
 *     মান কাছাকাছি থাকার কথা। না থাকলে সতর্কতা।
 *     হাশিমপুরে পরীক্ষা: এই নিয়ম সঠিক নম্বরেরও প্রায় ১০% চিহ্নিত করে, তাই এটি একা কোনো নম্বর
 *     বাতিল করে না। পুনরাবৃত্তি ও প্রতিবেশী দুটোই ভঙ্গ হলে এবং আত্মবিশ্বাস strongConf-এর নিচে হলে "অনিশ্চিত" করে।
 * হাতে সংশোধিত (EDITED) নম্বরের অবস্থা কখনো বদলায় না, শুধু সতর্কতা যোগ হয়।
 */
object DagValidator {

    data class Report(val maxDag: Int, val counts: Map<DagIssue, Int>, val downgraded: Int)

    fun validate(
        dags: List<DagNumber>,
        maxDag: Int? = null,
        threshold: Float = 0.90f,
        strongConf: Float = 0.98f,
        k: Int = 10,
    ): Pair<List<DagNumber>, Report> {
        val nums = dags.filter { it.value.length > 1 && it.status != DagStatus.FRAGMENT }
        val max = maxDag ?: estimateMax(nums)
        val tol = max(40, max / 50)
        val counts = nums.groupingBy { it.value }.eachCount()
        val pts = nums.map { Triple(it.box.cx, it.box.cy, it.value.toIntOrNull() ?: -1) }
        val neighborBad = HashSet<Int>()
        nums.forEachIndexed { i, d ->
            val v = pts[i].third; if (v < 0) return@forEachIndexed
            val near = pts.indices.asSequence().filter { it != i }
                .sortedBy { val dx = pts[it].first - pts[i].first; val dy = pts[it].second - pts[i].second; dx * dx + dy * dy }
                .take(k).toList()
            if (near.isNotEmpty() && near.none { pts[it].third >= 0 && abs(pts[it].third - v) <= tol }) neighborBad += d.id
        }
        var down = 0
        val out = dags.map { d ->
            if (d.value.isEmpty()) return@map d
            val v = d.value.toIntOrNull()
            val iss = d.issues.toMutableSet().apply {
                removeAll(setOf(DagIssue.ABOVE_MAX, DagIssue.DUPLICATE, DagIssue.NEIGHBOR_MISMATCH, DagIssue.LEADING_ZERO))
                if (d.value.length > 1 && d.value.startsWith("0")) add(DagIssue.LEADING_ZERO)
                if (v != null && v > max) add(DagIssue.ABOVE_MAX)
                if ((counts[d.value] ?: 0) > 1 && d.value.length > 1) add(DagIssue.DUPLICATE)
                if (d.id in neighborBad) add(DagIssue.NEIGHBOR_MISMATCH)
            }
            if (d.status != DagStatus.CONFIRMED) return@map d.copy(issues = iss)
            val hard = DagIssue.ABOVE_MAX in iss || DagIssue.LEADING_ZERO in iss || DagIssue.HAS_JUNK in iss
            // নরম নিয়ম একা নম্বর বাতিল করে না: দুটোই ভঙ্গ হলে এবং আত্মবিশ্বাস খুব উঁচু না হলে তবেই
            val soft = DagIssue.NEIGHBOR_MISMATCH in iss && DagIssue.DUPLICATE in iss && d.confidence < strongConf
            if (hard || soft || d.confidence < threshold) { down++; d.copy(issues = iss, status = DagStatus.UNCERTAIN) }
            else d.copy(issues = iss)
        }
        val rc = HashMap<DagIssue, Int>()
        out.forEach { d -> d.issues.forEach { rc[it] = (rc[it] ?: 0) + 1 } }
        return out to Report(max, rc, down)
    }

    /**
     * সর্বোচ্চ দাগ অনুমান: নিশ্চিত নম্বরগুলো সাজিয়ে ৯৫তম পার্সেন্টাইল থেকে ওপরে হাঁটা হয়।
     * প্রথম বড় ফাঁক (> max(১৫০, মানের ৫%)) পেলে তার আগের মানই সর্বোচ্চ। দাগ নম্বর ধারাবাহিক বলে আসল
     * নম্বরের মাঝে বড় ফাঁক থাকে না, আর ভুল পড়া বড় নম্বর (যেমন ৮০৯১) একা দূরে পড়ে থাকে।
     * খতিয়ান বা নকশার শেষ দাগ জানা থাকলে সেটিই দেওয়া ভালো।
     */
    fun estimateMax(nums: List<DagNumber>): Int {
        // সব (খণ্ডাংশ বাদে) নম্বর নেওয়া হয়, কারণ শুধু নিশ্চিতগুলো খুব ফাঁকা ফাঁকা হতে পারে
        val v = nums.mapNotNull { it.value.toIntOrNull() }.sorted()
        if (v.isEmpty()) return Int.MAX_VALUE
        var i = ((v.size - 1) * 0.95).toInt()
        while (i + 1 < v.size && v[i + 1] - v[i] <= maxOf(150, v[i] / 20)) i++
        return v[i]
    }
}
