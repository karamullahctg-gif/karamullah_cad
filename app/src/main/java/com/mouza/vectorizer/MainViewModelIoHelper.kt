package com.mouza.vectorizer

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.mouza.vectorizer.core.DagNumber
import com.mouza.vectorizer.core.DagStatus
import com.mouza.vectorizer.core.MapResult
import com.mouza.vectorizer.core.Plot
import com.mouza.vectorizer.export.CsvExporter
import com.mouza.vectorizer.export.DxfExporter
import com.mouza.vectorizer.export.PdfExporter
import com.mouza.vectorizer.export.PlotExporter
import com.mouza.vectorizer.export.SvgExporter
import com.mouza.vectorizer.export.TrainingDataExporter
import com.mouza.vectorizer.ocr.DigitSegmenter
import com.mouza.vectorizer.training.HardNegativeMiner
import com.mouza.vectorizer.training.ModelEvaluator
import com.mouza.vectorizer.training.TrainingStore
import com.mouza.vectorizer.ui.ExportKind
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object MainViewModelIoHelper {

    data class StartupSnapshot(
        val savedProjects: List<com.mouza.vectorizer.data.SavedProjectSummary>,
        val meta: com.mouza.vectorizer.ocr.ModelMeta,
        val hasPlotKindModel: Boolean,
        val hasPondHatchModel: Boolean,
        val storeCounts: Map<String, Int>,
        val plotStoreCounts: Map<String, Int>,
        val hatchStoreCounts: Map<String, Int>,
    )

    fun loadStartupSnapshot(
        app: Application,
        projectStore: com.mouza.vectorizer.data.ProjectStore,
        store: TrainingStore,
        plotStore: com.mouza.vectorizer.training.PlotTrainingStore,
        hatchStore: com.mouza.vectorizer.training.PlotHatchStore,
    ): StartupSnapshot = StartupSnapshot(
        savedProjects = runCatching { projectStore.list() }.getOrDefault(emptyList()),
        meta = com.mouza.vectorizer.ocr.ModelMeta.load(app),
        hasPlotKindModel = MainViewModelPlotTrainHelper.hasPlotKindModel(app),
        hasPondHatchModel = MainViewModelPlotTrainHelper.hasPondHatchModel(app),
        storeCounts = runCatching { store.counts() }.getOrDefault(emptyMap()),
        plotStoreCounts = runCatching { plotStore.counts() }.getOrDefault(emptyMap()),
        hatchStoreCounts = runCatching { hatchStore.counts() }.getOrDefault(emptyMap()),
    )

    fun resolveDisplayName(app: Application, uri: Uri): String {
        return runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "মৌজা নকশা"
    }

    fun openDecoder(path: String?): BitmapRegionDecoder? {
        if (path == null) return null
        return runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(path)
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(path, false)
            }
        }.getOrNull()
    }

    fun buildHrWriter(grayRef: Mat?): ((File) -> Unit)? {
        if (grayRef == null || grayRef.empty()) return null
        return { outFile ->
            runCatching {
                val params = org.opencv.core.MatOfInt(org.opencv.imgcodecs.Imgcodecs.IMWRITE_JPEG_QUALITY, 90)
                org.opencv.imgcodecs.Imgcodecs.imwrite(outFile.absolutePath, grayRef, params)
                params.release()
            }
        }
    }

    fun saveCornerLabel(gray: Mat, store: TrainingStore, auto: Plot, fixed: Plot): Boolean {
        return runCatching {
            val dir = File(store.root, "corners").apply { mkdirs() }
            var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (pts in listOf(auto.pts, fixed.pts)) for (i in 0 until pts.size / 2) {
                x0 = minOf(x0, pts[2 * i]); x1 = maxOf(x1, pts[2 * i])
                y0 = minOf(y0, pts[2 * i + 1]); y1 = maxOf(y1, pts[2 * i + 1])
            }
            val pad = 24
            val rx = maxOf(0, x0.toInt() - pad); val ry = maxOf(0, y0.toInt() - pad)
            val rw = minOf(gray.cols(), x1.toInt() + pad) - rx; val rh = minOf(gray.rows(), y1.toInt() + pad) - ry
            if (rw <= 0 || rh <= 0) return false
            val name = "plot_${fixed.id}_${System.currentTimeMillis().toString(36)}"
            val sub = gray.submat(Rect(rx, ry, rw, rh))
            val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(sub, bmp); sub.release()
            File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            fun arr(p: FloatArray) = (0 until p.size / 2).joinToString(",", "[", "]") {
                "[${"%.2f".format(Locale.US, p[2 * it] - rx)},${"%.2f".format(Locale.US, p[2 * it + 1] - ry)}]"
            }
            File(dir, "corner_edits.jsonl").appendText(
                "{\"image\":\"$name.png\",\"plot\":${fixed.id},\"dag\":\"${fixed.dag}\",\"offset\":[$rx,$ry]," +
                    "\"auto\":${arr(auto.pts)},\"fixed\":${arr(fixed.pts)}}\n",
            )
            true
        }.getOrDefault(false)
    }

    fun cropFromGrayMat(g: Mat, x0: Float, y0: Float, x1: Float, y1: Float, maxSide: Int): Pair<Bitmap, IntArray>? {
        return runCatching {
            val rx = x0.toInt().coerceIn(0, g.cols() - 1); val ry = y0.toInt().coerceIn(0, g.rows() - 1)
            val rx1 = x1.toInt().coerceIn(rx + 1, g.cols()); val ry1 = y1.toInt().coerceIn(ry + 1, g.rows())
            val sub = g.submat(Rect(rx, ry, rx1 - rx, ry1 - ry))
            val s = minOf(1.0, maxSide.toDouble() / maxOf(sub.cols(), sub.rows()))
            val small = Mat()
            if (s < 1.0) {
                Imgproc.resize(sub, small, Size(sub.cols() * s, sub.rows() * s), 0.0, 0.0, Imgproc.INTER_AREA)
            } else {
                sub.copyTo(small)
            }
            sub.release()
            val bmp = Bitmap.createBitmap(small.cols(), small.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(small, bmp); small.release()
            bmp to intArrayOf(rx, ry, rx1, ry1)
        }.getOrNull()
    }

    fun cropFromDecoder(
        dec: BitmapRegionDecoder,
        hrDecoderW: Int,
        hrDecoderH: Int,
        mapW: Int,
        mapH: Int,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        maxSide: Int,
    ): Pair<Bitmap, IntArray>? {
        if (dec.isRecycled || hrDecoderW <= 0 || hrDecoderH <= 0) return null
        val rx = x0.toInt().coerceIn(0, mapW - 1)
        val ry = y0.toInt().coerceIn(0, mapH - 1)
        val rx1 = x1.toInt().coerceIn(rx + 1, mapW)
        val ry1 = y1.toInt().coerceIn(ry + 1, mapH)
        return runCatching {
            val sx = hrDecoderW.toFloat() / mapW
            val sy = hrDecoderH.toFloat() / mapH
            val dx0 = (rx * sx).toInt().coerceIn(0, hrDecoderW - 1)
            val dy0 = (ry * sy).toInt().coerceIn(0, hrDecoderH - 1)
            val dx1 = (rx1 * sx).toInt().coerceIn(dx0 + 1, hrDecoderW)
            val dy1 = (ry1 * sy).toInt().coerceIn(dy0 + 1, hrDecoderH)
            val rw = dx1 - dx0
            val rh = dy1 - dy0
            var sample = 1
            while (maxOf(rw, rh) / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = dec.decodeRegion(android.graphics.Rect(dx0, dy0, dx1, dy1), opts) ?: return@runCatching null
            bmp to intArrayOf(rx, ry, rx1, ry1)
        }.getOrNull()
    }

    fun createThumbnail(gray: Mat, d: DagNumber): Bitmap {
        val pad = 6
        val x0 = maxOf(0, d.box.x - pad); val y0 = maxOf(0, d.box.y - pad)
        val x1 = minOf(gray.cols(), d.box.x + d.box.w + pad); val y1 = minOf(gray.rows(), d.box.y + d.box.h + pad)
        val sub = gray.submat(Rect(x0, y0, x1 - x0, y1 - y0))
        val bmp = Bitmap.createBitmap(sub.cols(), sub.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(sub, bmp); sub.release()
        return bmp
    }

    fun saveTrainingFromMap(
        text: Mat,
        dags: List<DagNumber>,
        deleted: List<DagNumber>,
        negatives: HardNegativeMiner.Result?,
        store: TrainingStore,
        includeAuto: Boolean,
        tag: String,
    ): String {
        var nMap = 0; var nAuto = 0; var nNeg = 0
        for (d in dags) {
            val auto = d.status == DagStatus.CONFIRMED && d.confidence >= 0.99f && d.issues.isEmpty()
            if (d.status != DagStatus.EDITED && !(includeAuto && auto)) continue
            val digits = DigitSegmenter.segment(text, d.box)
            if (digits.size != d.value.length) continue
            val pre = if (d.status == DagStatus.EDITED) "map" else "auto"
            digits.forEachIndexed { k, a ->
                if (store.save(d.value[k].toString(), "${pre}_${tag}_${d.id}_$k", a)) {
                    if (pre == "map") nMap++ else nAuto++
                }
            }
        }
        for (d in deleted) DigitSegmenter.segment(text, d.box).forEachIndexed { k, a ->
            if (store.save("junk_text", "map_${tag}_${d.id}_$k", a)) nMap++
        }
        negatives?.samples?.forEach { if (store.save(it.label, it.name, it.arr)) nNeg++ }
        return "সংরক্ষিত: যাচাই করা $nMap, স্বয়ংক্রিয় নিশ্চিত $nAuto, কঠিন নেগেটিভ $nNeg"
    }

    fun buildShareTrainingIntent(ctx: Application, store: TrainingStore, report: ModelEvaluator.Report?): Intent {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        report?.let { File(store.root, "evaluation_report.csv").writeText(ModelEvaluator.toCsv(it)) }
        val zip = store.zipTo(File(dir, "training_data.zip"))
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", zip)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildExportAllIntent(ctx: Application, r: MapResult, textMask: Mat?, deleted: List<DagNumber>): Intent {
        val dir = File(ctx.cacheDir, "exports").apply { deleteRecursively(); mkdirs() }
        val files = listOf(
            File(dir, "mouza_vector.svg").also { SvgExporter.write(r, it) },
            File(dir, "mouza_vector.dxf").also { DxfExporter.write(r, it) },
            File(dir, "mouza_vector.pdf").also { PdfExporter.write(r, it, overlayDag = false) },
            File(dir, "mouza_dag_check.pdf").also { PdfExporter.write(r, it, overlayDag = true) },
            File(dir, "mouza_plot_measure.pdf").also { PlotExporter.pdf(r, it) },
            File(dir, "plots.csv").also { PlotExporter.csv(r, it) },
        )
        val csv = File(dir, "dag_numbers.csv"); val sum = File(dir, "dag_summary.csv")
        CsvExporter.write(r, csv, sum)
        val tdir = File(dir, "training_data")
        textMask?.let { TrainingDataExporter.write(it, r.dags, tdir, deleted) }
        val zip = File(dir, "mouza_all.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            (files + csv + sum).forEach { f ->
                z.putNextEntry(ZipEntry(f.name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
            tdir.walkTopDown().filter { it.isFile }.forEach { f ->
                z.putNextEntry(ZipEntry("training_data/" + f.relativeTo(tdir).path))
                f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", zip)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildExportSingleIntent(ctx: Application, docName: String, r: MapResult, kind: ExportKind): Intent {
        val base = docName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "mouza" }
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val (file, mime) = when (kind) {
            ExportKind.DXF ->
                File(dir, "${base}.dxf").also { DxfExporter.write(r, it) } to "application/dxf"
            ExportKind.PDF_MEASURE ->
                File(dir, "${base}_plot_measure.pdf").also { PlotExporter.pdf(r, it) } to "application/pdf"
            ExportKind.PDF_DAG_CHECK ->
                File(dir, "${base}_dag_check.pdf").also { PdfExporter.write(r, it, overlayDag = true) } to "application/pdf"
            ExportKind.SVG ->
                File(dir, "${base}.svg").also { SvgExporter.write(r, it) } to "image/svg+xml"
            ExportKind.CSV_PLOTS ->
                File(dir, "${base}_plots.csv").also { PlotExporter.csv(r, it) } to "text/csv"
            ExportKind.CSV_DAGS -> {
                val list = File(dir, "${base}_dag_numbers.csv")
                val sum = File(dir, "${base}_dag_summary.csv")
                CsvExporter.write(r, list, sum)
                list to "text/csv"
            }
            ExportKind.ALL_ZIP -> error("unreachable")
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
