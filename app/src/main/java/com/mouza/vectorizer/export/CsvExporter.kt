package com.mouza.vectorizer.export

import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.ocr.BanglaDigits
import java.io.File
import java.util.Locale

/**
 * Excel-এ সরাসরি খোলা যায় (UTF-8 BOM সহ, তাই বাংলা ঠিক দেখায়)।
 * dag_numbers.csv: প্রতিটি পড়া নম্বর ও তার অবস্থান।
 * dag_summary.csv: ক্রমানুসারে অনন্য নম্বর, কতবার এসেছে, এবং ১…সর্বোচ্চ-এর মধ্যে যেগুলো পাওয়া যায়নি।
 */
object CsvExporter {
    fun write(r: MapResult, list: File, summary: File) {
        val rows = r.dags.filter { it.value.isNotEmpty() }
            .sortedWith(compareBy({ (it.box.cy / 300).toInt() }, { it.box.cx }))
        val count = rows.groupingBy { it.value.trimStart('0').ifEmpty { "0" } }.eachCount()
        list.bufferedWriter(Charsets.UTF_8).use { o ->
            o.write("\uFEFF")
            o.write("ক্রম,দাগ নম্বর (বাংলা),দাগ নম্বর (English),অবস্থা,আস্থা,একাধিকবার,X (px),Y (px),X (mm),Y (mm),বক্স আইডি\n")
            rows.forEachIndexed { i, d ->
                val key = d.value.trimStart('0').ifEmpty { "0" }
                val xmm = d.box.cx * r.mmPerPx; val ymm = (r.height - d.box.cy) * r.mmPerPx
                o.write("${i + 1},${BanglaDigits.toBn(d.value)},${d.value},${d.status.bn},${fmt(d.confidence.toDouble(), 2)}," +
                        "${if ((count[key] ?: 0) > 1) "হ্যাঁ" else ""},${d.box.cx.toInt()},${d.box.cy.toInt()},${fmt(xmm, 1)},${fmt(ymm, 1)},${d.id}\n")
            }
        }
        val nums = rows.mapNotNull { it.value.toIntOrNull() }
        val uniq = nums.groupingBy { it }.eachCount().toSortedMap()
        summary.bufferedWriter(Charsets.UTF_8).use { o ->
            o.write("\uFEFF")
            o.write("দাগ নম্বর (বাংলা),দাগ নম্বর (English),কতবার\n")
            for ((k, v) in uniq) o.write("${BanglaDigits.toBn(k.toString())},$k,$v\n")
            if (uniq.isNotEmpty()) {
                val max = uniq.lastKey()
                val missing = (1..max).filter { it !in uniq }
                o.write("\nমোট অনন্য,${uniq.size}\nসর্বোচ্চ,$max\nপাওয়া যায়নি (${missing.size}টি),\"${missing.joinToString(" ")}\"\n")
            }
        }
    }

    private fun fmt(v: Double, d: Int) = String.format(Locale.US, "%.${d}f", v)
}
