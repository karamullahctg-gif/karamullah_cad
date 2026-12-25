package com.mouza.vectorizer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.mouza.vectorizer.core.DagIssue
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.core.MapScale
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.core.Polyline
import com.mouza.vectorizer.core.WordBox
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SavedProjectSummary(
    val id: String,
    val name: String,
    val savedAtMs: Long,
    val plotCount: Int,
    val dagCount: Int,
    val totalDecimal: Double,
)

data class LoadedProject(
    val id: String,
    val name: String,
    val result: MapResult,
    val scanPreview: Bitmap?,
    val scanHrPath: String? = null,
    val customLines: List<Polyline> = emptyList(),
)

/**
 * ডিজিটাইজ করা মৌজা নকশাগুলো ফোনের অভ্যন্তরীণ মেমোরিতে JSON + JPEG হিসেবে সেভ/লোড করার স্টোর।
 */
class ProjectStore(context: Context) {
    private val rootDir = File(context.filesDir, "projects").apply { mkdirs() }

    private fun projectDir(id: String) = File(rootDir, id)

    fun list(): List<SavedProjectSummary> {
        val dirs = rootDir.listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val summaryFile = File(dir, "summary.json")
            if (!summaryFile.isFile) return@mapNotNull null
            runCatching {
                val o = JSONObject(summaryFile.readText())
                SavedProjectSummary(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    savedAtMs = o.optLong("savedAtMs", summaryFile.lastModified()),
                    plotCount = o.optInt("plotCount", 0),
                    dagCount = o.optInt("dagCount", 0),
                    totalDecimal = o.optDouble("totalDecimal", 0.0),
                )
            }.getOrNull()
        }.sortedByDescending { it.savedAtMs }
    }

    fun save(
        existingId: String?,
        name: String,
        result: MapResult,
        scanPreview: Bitmap?,
        hrGrayPathWriter: ((File) -> Unit)? = null,
        customLines: List<Polyline> = emptyList(),
    ): String {
        val id = existingId ?: UUID.randomUUID().toString().take(12)
        val dir = projectDir(id).apply { mkdirs() }
        val now = System.currentTimeMillis()
        val fpp = result.ftPerPx
        val totalDecimal = result.plots.sumOf { PlotMeasure.shoelacePx(it.pts) * fpp * fpp / 435.6 }

        // summary.json (দ্রুত হোম লিস্ট দেখানোর জন্য)
        val summary = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("savedAtMs", now)
            .put("plotCount", result.plots.size)
            .put("dagCount", result.dags.count { it.value.isNotEmpty() })
            .put("totalDecimal", totalDecimal)
        File(dir, "summary.json").writeText(summary.toString())

        // scan.jpg (আগে-পরে স্লাইডার ও ওভারলের হালকা প্রিভিউ)
        if (scanPreview != null) {
            val scanFile = File(dir, "scan.jpg")
            if (!scanFile.isFile || existingId == null) {
                runCatching {
                    scanFile.outputStream().use { out ->
                        scanPreview.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    }
                }
            }
        }
        // scan_hr.jpg (জুম ও ম্যাগনিফাইং গ্লাসে হ্যাং-মুক্ত হাই-রেজ ক্রপের জন্য)
        val scanHrFile = File(dir, "scan_hr.jpg")
        if (hrGrayPathWriter != null && !scanHrFile.isFile) {
            runCatching { hrGrayPathWriter(scanHrFile) }
        }

        // data.json (সম্পূর্ণ ভেক্টর, প্লট ও দাগ ডেটা)
        val data = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("width", result.width)
            .put("height", result.height)
            .put("mmPerPx", result.mmPerPx)
            .put("feetPerMapInch", result.scale.feetPerMapInch)
            .put("calibration", result.scale.calibration)

        val plotsArr = JSONArray()
        for (p in result.plots) {
            val po = JSONObject()
                .put("id", p.id)
                .put("dag", p.dag)
                .put("kind", p.kind.name)
                .put("edited", p.edited)
            val ptsArr = JSONArray()
            for (v in p.pts) ptsArr.put(v.toDouble())
            po.put("pts", ptsArr)
            val so = JSONObject()
            p.sideOverrideFt.forEach { (k, v) -> so.put(k.toString(), v) }
            po.put("sideOv", so)
            val doObj = JSONObject()
            p.diagOverrideFt.forEach { (k, v) -> doObj.put(k.toString(), v) }
            po.put("diagOv", doObj)
            plotsArr.put(po)
        }
        data.put("plots", plotsArr)

        val dagsArr = JSONArray()
        for (d in result.dags) {
            val doObj = JSONObject()
                .put("id", d.id)
                .put("x", d.box.x)
                .put("y", d.box.y)
                .put("w", d.box.w)
                .put("h", d.box.h)
                .put("value", d.value)
                .put("autoValue", d.autoValue)
                .put("conf", d.confidence.toDouble())
                .put("status", d.status.name)
                .put("junk", d.junkCount)
            val issArr = JSONArray()
            d.issues.forEach { issArr.put(it.name) }
            doObj.put("issues", issArr)
            dagsArr.put(doObj)
        }
        data.put("dags", dagsArr)

        // লাইনগুলো ছোট করে সংরক্ষণ (সর্বোচ্চ ৪০০০ রেখা যাতে JSON হালকা থাকে)
        val linesArr = JSONArray()
        for (pl in result.lines.take(4000)) {
            val arr = JSONArray()
            for (v in pl.xy) arr.put(kotlin.math.round(v * 10f) / 10.0)
            linesArr.put(arr)
        }
        data.put("lines", linesArr)

        // ব্যবহারকারীর আঁকা মুক্ত রেখা (প্লটের ভেতরে ও বাইরে)
        val customArr = JSONArray()
        for (cl in customLines) {
            val arr = JSONArray()
            for (v in cl.xy) arr.put(kotlin.math.round(v * 10f) / 10.0)
            customArr.put(arr)
        }
        data.put("customLines", customArr)

        File(dir, "data.json").writeText(data.toString())
        return id
    }

    fun load(id: String): LoadedProject? {
        val dir = projectDir(id)
        val dataFile = File(dir, "data.json")
        if (!dataFile.isFile) return null
        return runCatching {
            val o = JSONObject(dataFile.readText())
            val width = o.getInt("width")
            val height = o.getInt("height")
            val mmPerPx = o.getDouble("mmPerPx")
            val scale = MapScale(
                feetPerMapInch = o.optDouble("feetPerMapInch", 330.0),
                calibration = o.optDouble("calibration", 1.0),
            )
            val plots = ArrayList<Plot>()
            val pa = o.getJSONArray("plots")
            for (i in 0 until pa.length()) {
                val po = pa.getJSONObject(i)
                val ptsJson = po.getJSONArray("pts")
                val pts = FloatArray(ptsJson.length()) { idx -> ptsJson.getDouble(idx).toFloat() }
                val sideOv = HashMap<Int, Double>()
                po.optJSONObject("sideOv")?.let { so ->
                    so.keys().forEach { k -> k.toIntOrNull()?.let { sideOv[it] = so.getDouble(k) } }
                }
                val diagOv = HashMap<Int, Double>()
                po.optJSONObject("diagOv")?.let { dob ->
                    dob.keys().forEach { k -> k.toIntOrNull()?.let { diagOv[it] = dob.getDouble(k) } }
                }
                val kind = runCatching { PlotKind.valueOf(po.optString("kind", "PLOT")) }.getOrDefault(PlotKind.PLOT)
                plots.add(
                    Plot(
                        id = po.getInt("id"),
                        pts = pts,
                        dag = po.optString("dag", ""),
                        kind = kind,
                        sideOverrideFt = sideOv,
                        diagOverrideFt = diagOv,
                        edited = po.optBoolean("edited", false),
                    ),
                )
            }
            val dags = ArrayList<DagNumber>()
            val da = o.optJSONArray("dags")
            if (da != null) {
                for (i in 0 until da.length()) {
                    val dob = da.getJSONObject(i)
                    val iss = HashSet<DagIssue>()
                    dob.optJSONArray("issues")?.let { ia ->
                        for (j in 0 until ia.length()) {
                            runCatching { DagIssue.valueOf(ia.getString(j)) }.getOrNull()?.let { iss.add(it) }
                        }
                    }
                    val status = runCatching { DagStatus.valueOf(dob.optString("status", "CONFIRMED")) }
                        .getOrDefault(DagStatus.CONFIRMED)
                    val valStr = dob.optString("value", "")
                    dags.add(
                        DagNumber(
                            id = dob.getInt("id"),
                            box = WordBox(dob.getInt("id"), dob.getInt("x"), dob.getInt("y"), dob.getInt("w"), dob.getInt("h")),
                            value = valStr,
                            confidence = dob.optDouble("conf", 0.9).toFloat(),
                            status = status,
                            autoValue = dob.optString("autoValue", valStr),
                            junkCount = dob.optInt("junk", 0),
                            issues = iss,
                        ),
                    )
                }
            }
            val lines = ArrayList<Polyline>()
            val la = o.optJSONArray("lines")
            if (la != null) {
                for (i in 0 until la.length()) {
                    val arr = la.getJSONArray(i)
                    lines.add(Polyline(FloatArray(arr.length()) { idx -> arr.getDouble(idx).toFloat() }))
                }
            }
            val customLines = ArrayList<Polyline>()
            val ca = o.optJSONArray("customLines")
            if (ca != null) {
                for (i in 0 until ca.length()) {
                    val arr = ca.getJSONArray(i)
                    if (arr.length() >= 4) {
                        customLines.add(Polyline(FloatArray(arr.length()) { idx -> arr.getDouble(idx).toFloat() }))
                    }
                }
            }
            val scanFile = File(dir, "scan.jpg")
            val scanHrFile = File(dir, "scan_hr.jpg")
            val scanBmp = if (scanFile.isFile) BitmapFactory.decodeFile(scanFile.absolutePath) else null
            val hrPath = when {
                scanHrFile.isFile -> scanHrFile.absolutePath
                scanFile.isFile -> scanFile.absolutePath
                else -> null
            }
            LoadedProject(
                id = o.getString("id"),
                name = o.optString("name", "মৌজা নকশা"),
                result = MapResult(width, height, mmPerPx, lines, emptyList(), dags, plots, scale),
                scanPreview = scanBmp,
                scanHrPath = hrPath,
                customLines = customLines,
            )
        }.getOrNull()
    }

    fun delete(id: String) {
        projectDir(id).deleteRecursively()
    }
}
