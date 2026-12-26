package com.mouza.vectorizer

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.core.PlotClassifier
import com.mouza.vectorizer.core.PlotKind
import com.mouza.vectorizer.ml.PlotKindRecognizer
import com.mouza.vectorizer.ocr.BanglaDigits
import com.mouza.vectorizer.training.PlotTrainingStore
import org.opencv.core.Mat
import java.io.File

/**
 * MainViewModel.kt ফাইলটি যাতে ছোট ও পরিচ্ছন্ন থাকে, তাই প্লটের ধরন শনাক্তকরণ ও
 * অফলাইন TFLite ট্রেনিং ডেটা সংরক্ষণ/শেয়ার করার সব লজিক এখানে আলাদা রাখা হয়েছে।
 */
internal object MainViewModelPlotTrainHelper {

    fun hasPlotKindModel(app: Application): Boolean =
        runCatching {
            app.assets.openFd(PlotKindRecognizer.MODEL_ASSET).close()
            true
        }.getOrDefault(false)

    /** বর্তমান নকশা থেকে সব প্লটকে নতুন করে শ্রেণিবিন্যাস (TFLite থাকলে সেটি + OpenCV)। */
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
        val mode = if (hasPlotKindModel(app)) "TFLite+OpenCV" else "OpenCV"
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

    /** ইউজার ম্যানুয়ালি কোনো প্লটের ধরন বদলালে সাথে সাথে সেটি ট্রেনিং ডেটায় যোগ হয় (active learning)। */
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

    /** plot_training_data.zip তৈরি করে FileProvider (.fileprovider) দিয়ে শেয়ার Intent বানায়। */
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

    private fun bn(v: Int) = BanglaDigits.toBn(v.toString())
}
