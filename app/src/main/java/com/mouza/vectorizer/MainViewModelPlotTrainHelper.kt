package com.mouza.vectorizer

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotClassifier
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.core.PlotMeasure
import com.mouza.vectorizer.ml.PlotKindRecognizer
import com.mouza.vectorizer.ml.PondHatchRecognizer
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.training.PlotHatchStore
import com.mouza.vectorizer.training.PlotTrainingStore
import org.opencv.core.Mat
import java.io.File
import kotlin.math.hypot

/**
 * প্লটের ধরন ও পুকুর পাড়ের হ্যাচ (64×32 বাহু-স্ট্রিপ) অফলাইন TFLite শনাক্তকরণ ও
 * ট্রেনিং ডেটা সংরক্ষণ/শেয়ার করার সব লজিক এখানে আলাদা রাখা হয়েছে।
 */
internal object MainViewModelPlotTrainHelper {

    fun hasPlotKindModel(app: Application): Boolean =
        runCatching {
            app.assets.openFd(PlotKindRecognizer.MODEL_ASSET).close()
            true
        }.getOrDefault(false)

    fun hasPondHatchModel(app: Application): Boolean =
        runCatching {
            app.assets.openFd(PondHatchRecognizer.MODEL_ASSET).close()
            true
        }.getOrDefault(false)

    /** বর্তমান নকশা থেকে সব প্লটকে নতুন করে শ্রেণিবিন্যাস (TFLite থাকলে সেটি + হ্যাচ মডেল + OpenCV)। */
    fun reclassifyPlots(
        app: Application,
        plots: List<Plot>,
        gray: Mat?,
        textMask: Mat?,
    ): Pair<List<Plot>, String> {
        val (classified, feats) = PlotClassifier.classifyAll(app, plots, gray, textMask)
        val pondList = classified.filter { it.kind == PlotKind.POND }
        val ponds = pondList.size
        val fourBank = pondList.count { (feats[it.id]?.bankSides ?: 0) >= 4 }
        val threeBank = pondList.count { (feats[it.id]?.bankSides ?: 0) == 3 }
        val banks = classified.count { it.kind == PlotKind.POND_BANK }
        val houses = classified.count { it.kind == PlotKind.HOUSE }
        val strips = classified.count { it.kind == PlotKind.STRIP }
        val mode = when {
            hasPlotKindModel(app) && hasPondHatchModel(app) -> "TFLite+হ্যাচ"
            hasPondHatchModel(app) -> "হ্যাচ+OpenCV"
            hasPlotKindModel(app) -> "TFLite+OpenCV"
            else -> "OpenCV"
        }
        val pondDetail = if (fourBank > 0 || threeBank > 0) " (৪ পাড়: ${bn(fourBank)}, ৩ পাড়: ${bn(threeBank)})" else ""
        val msg = "$mode শনাক্ত: পুকুর ${bn(ponds)}$pondDetail, পাড় ${bn(banks)}, বাড়ি ${bn(houses)}, রাস্তা ${bn(strips)}"
        return classified to msg
    }

    /** বর্তমান নকশার সব প্লটের 64×64 প্যাচ ও মেটাডেটা plot_training_data ফোল্ডারে সংরক্ষণ করে। */
    fun saveAllPlotsToTraining(
        app: Application,
        store: PlotTrainingStore,
        plots: List<Plot>,
        gray: Mat?,
        textMask: Mat?,
        includeAuto: Boolean,
    ): String {
        val g = gray ?: return "আগে একটি নকশা প্রসেস করুন (স্ক্যান ছবি মেমোরিতে নেই)"
        val tag = System.currentTimeMillis().toString(36)
        val (_, featuresMap) = PlotClassifier.classifyAll(app, plots, g, textMask)
        var userSaved = 0
        var autoSaved = 0
        for (p in plots) {
            val isUser = p.edited
            if (!isUser && !includeAuto) continue
            val src = if (isUser) "user" else "auto"
            val ok = store.saveFromMat(g, p, p.kind, src, tag, featuresMap[p.id])
            if (ok) {
                if (isUser) userSaved++ else autoSaved++
            }
        }
        return "প্লট ডেটা সংরক্ষিত: যাচাইকৃত ${bn(userSaved)}, স্বয়ংক্রিয় ${bn(autoSaved)}"
    }

    /** বর্তমান নকশার পুকুর ও সাধারণ প্লটের বাহু থেকে ঘোরানো 64×32 হ্যাচ স্ট্রিপ সংরক্ষণ করে। */
    fun saveHatchStripsFromMap(
        store: PlotHatchStore,
        plots: List<Plot>,
        gray: Mat?,
        includeAuto: Boolean,
    ): String {
        val g = gray ?: return "আগে একটি নকশা প্রসেস করুন (স্ক্যান ছবি মেমোরিতে নেই)"
        val tag = System.currentTimeMillis().toString(36)
        var hatchSaved = 0
        var plainSaved = 0
        var plainBudget = 0
        for (p in plots) {
            val isPond = p.kind == PlotKind.POND
            val isPlain = p.kind == PlotKind.PLOT
            if (!isPond && !isPlain) continue
            if (!p.edited && !includeAuto) continue
            val src = if (p.edited) "user" else "auto"
            if (isPlain && !p.edited && plainBudget > 80) continue
            val (cx, cy) = PlotMeasure.centroid(p.pts)
            val edgeLimit = if (isPond) p.n else minOf(p.n, 2)
            for (i in 0 until edgeLimit) {
                val j = (i + 1) % p.n
                val ax = p.pts[2 * i]
                val ay = p.pts[2 * i + 1]
                val bx = p.pts[2 * j]
                val by = p.pts[2 * j + 1]
                val len = hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
                if (len < 24f) continue
                val (nx, ny) = inwardNormal(ax, ay, bx, by, cx, cy, len)
                if (store.saveEdgeFromMat(g, p, i, ax, ay, bx, by, nx, ny, hasHatch = isPond, source = src, tag = tag)) {
                    if (isPond) hatchSaved++ else { plainSaved++; plainBudget++ }
                }
            }
        }
        return "হ্যাচ স্ট্রিপ (64×32) সংরক্ষিত: হ্যাচ ${bn(hatchSaved)}, সাধারণ ${bn(plainSaved)}"
    }

    /** ইউজার ম্যানুয়ালি কোনো প্লটের ধরন বদলালে সাথে সাথে প্লট প্যাচ সংরক্ষণ করে (active learning)। */
    fun saveManualLabel(
        store: PlotTrainingStore,
        plots: List<Plot>,
        ids: Set<Int>,
        kind: PlotKind,
        gray: Mat?,
        textMask: Mat?,
    ): Int {
        val g = gray ?: return 0
        val tag = System.currentTimeMillis().toString(36)
        var saved = 0
        for (p in plots) {
            if (p.id !in ids) continue
            val feats = PlotClassifier.extractSingleFeatures(p, g, textMask)
            if (store.saveFromMat(g, p.copy(kind = kind), kind, "user", tag, feats)) saved++
        }
        return saved
    }

    /** ইউজার পুকুর/সাধারণ জমি লেবেল করলে বাহুগুলোর 64×32 হ্যাচ স্ট্রিপও অটো-সেভ করা। */
    fun saveManualHatchForPlots(
        store: PlotHatchStore,
        plots: List<Plot>,
        ids: Set<Int>,
        kind: PlotKind,
        gray: Mat?,
    ): Int {
        val g = gray ?: return 0
        if (kind != PlotKind.POND && kind != PlotKind.PLOT) return 0
        val hasHatch = kind == PlotKind.POND
        val tag = System.currentTimeMillis().toString(36)
        var saved = 0
        for (p in plots) {
            if (p.id !in ids || p.n < 3) continue
            val (cx, cy) = PlotMeasure.centroid(p.pts)
            for (i in 0 until p.n) {
                val j = (i + 1) % p.n
                val ax = p.pts[2 * i]; val ay = p.pts[2 * i + 1]
                val bx = p.pts[2 * j]; val by = p.pts[2 * j + 1]
                val len = hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
                if (len < 24f) continue
                val (nx, ny) = inwardNormal(ax, ay, bx, by, cx, cy, len)
                if (store.saveEdgeFromMat(g, p, i, ax, ay, bx, by, nx, ny, hasHatch, "user", tag)) saved++
            }
        }
        return saved
    }

    private fun inwardNormal(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, len: Float): Pair<Float, Float> {
        val dx = (bx - ax) / len
        val dy = (by - ay) / len
        var nx = -dy
        var ny = dx
        val mx = (ax + bx) * 0.5f
        val my = (ay + by) * 0.5f
        val inDist = (mx + nx - cx) * (mx + nx - cx) + (my + ny - cy) * (my + ny - cy)
        val curDist = (mx - cx) * (mx - cx) + (my - cy) * (my - cy)
        if (inDist > curDist) {
            nx = -nx
            ny = -ny
        }
        return nx to ny
    }

    /** plot_training_data.zip শেয়ার Intent। */
    fun buildSharePlotTrainingIntent(app: Application, store: PlotTrainingStore): Intent {
        val dir = File(app.cacheDir, "exports").apply { mkdirs() }
        val zip = store.zipTo(File(dir, "plot_training_data.zip"))
        val uri = FileProvider.getUriForFile(app, app.packageName + ".fileprovider", zip)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** pond_hatch_data.zip শেয়ার Intent। */
    fun buildShareHatchTrainingIntent(app: Application, store: PlotHatchStore): Intent {
        val dir = File(app.cacheDir, "exports").apply { mkdirs() }
        val zip = store.zipTo(File(dir, "pond_hatch_data.zip"))
        val uri = FileProvider.getUriForFile(app, app.packageName + ".fileprovider", zip)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun bn(v: Int) = BanglaDigits.toBn(v.toString())
}
