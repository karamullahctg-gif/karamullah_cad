package com.mouza.vectorizer.export

import android.graphics.Bitmap
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.ocr.DigitSegmenter
import org.opencv.core.Mat
import java.io.File

/**
 * ব্যবহারকারী যে নম্বরগুলো সংশোধন বা নিশ্চিত করেছেন, সেগুলোর অঙ্ক-ছবি ও লেবেল সংরক্ষণ করে।
 * ফোল্ডার কাঠামো: training_data/<অঙ্ক>/<id>_<k>.png, যা training/train_bn_digits.py সরাসরি পড়তে পারে।
 * যত বেশি নকশা সংশোধন হবে, মডেল তত ভালো হবে।
 */
object TrainingDataExporter {
    fun write(text: Mat, dags: List<DagNumber>, dir: File, deleted: List<DagNumber> = emptyList()): Int {
        var saved = 0
        // ব্যবহারকারীর মুছে ফেলা বক্স = দাগ নম্বর নয় → junk_text
        for (d in deleted) DigitSegmenter.segment(text, d.box).forEachIndexed { k, arr ->
            saveArr(arr, File(dir, "junk_text/${d.id}_$k.png")); saved++
        }
        for (d in dags) {
            if (d.status != DagStatus.EDITED && d.status != DagStatus.CONFIRMED) continue
            val digits = DigitSegmenter.segment(text, d.box)
            if (digits.size != d.value.length) continue   // ভাঙা অংশ মেলেনি, এটি বাদ
            digits.forEachIndexed { k, arr ->
                val label = d.value[k].toString()
                saveArr(arr, File(dir, "$label/${d.id}_$k.png")); saved++
            }
        }
        return saved
    }

    private fun saveArr(arr: FloatArray, f: File) {
        f.parentFile?.mkdirs()
        val bmp = com.mouza.vectorizer.training.TrainingStore.toBitmap(arr)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }
}
