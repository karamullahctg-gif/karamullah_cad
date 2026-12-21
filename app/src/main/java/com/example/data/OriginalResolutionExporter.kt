package com.example.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.model.FineTuneAdjust
import com.example.model.InkSettings
import com.example.model.MapLayer
import com.example.model.TransformMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OriginalLayerExportResult(
    val slotNumber: Int,
    val displayName: String,
    val file: File,
    val shareUri: Uri,
    val savedLocationLabel: String,
    val fileSizeBytes: Long,
    val isByteExactOriginalPdf: Boolean,
)

/**
 * Exports individual loaded maps at their TRUE original resolution (byte-exact original PDF
 * copy whenever available, or original raw image bytes wrapped losslessly in a PDF page),
 * and can merge the combined superimposed map + every original map into a single multi-page
 * PDF bundle suitable for zero-compression WhatsApp Document sharing.
 */
object OriginalResolutionExporter {

    private fun sanitizeFileName(raw: String, fallback: String): String {
        val base = raw.substringBeforeLast('.').ifBlank { fallback }
        return base.replace(Regex("""[^a-zA-Z0-9_\-]"""), "_").take(36).ifBlank { fallback }
    }

    private fun ensureExportsDir(context: Context): File {
        return File(context.cacheDir, "exports").apply { mkdirs() }
    }

    /**
     * Exports ONE specific [layer] at its exact original resolution without downsampling or
     * re-encoding (byte-exact copy for PDFs; lossless raw embedding for gallery photos).
     */
    fun exportSingleLayerOriginal(
        context: Context,
        layer: MapLayer,
        saveToDownloads: Boolean,
    ): OriginalLayerExportResult {
        if (!layer.isLoaded) {
            throw IllegalStateException("নকশা ${layer.slotNumber} লোড করা নেই")
        }
        PDFBoxResourceLoader.init(context.applicationContext)

        val exportsDir = ensureExportsDir(context)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeBase = sanitizeFileName(layer.fileName, "map_${layer.slotNumber}")
        val outFileName = "Original_Map${layer.slotNumber}_${safeBase}_${stamp}.pdf"
        val outFile = File(exportsDir, outFileName)

        var isByteExactPdf = false
        val cachedPdf = layer.cachedPdfPath?.let { File(it) }
        if (layer.isPdf && cachedPdf != null && cachedPdf.exists() && cachedPdf.length() > 0L) {
            // Byte-for-byte exact original PDF copy — zero re-encoding, 100% original DPI & vectors
            cachedPdf.inputStream().use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            isByteExactPdf = true
        } else {
            // Image/photo source — embed raw original bytes losslessly onto a matching PDF page
            val rawBytes = layer.sourceUri?.let { uri ->
                readBytesBounded(context, uri, maxBytes = 28 * 1024 * 1024)
            }
            PDDocument().use { doc ->
                val pdImage = if (rawBytes != null && rawBytes.isNotEmpty()) {
                    try {
                        PDImageXObject.createFromByteArray(doc, rawBytes, layer.fileName.ifBlank { "image" })
                    } catch (_: Throwable) {
                        layer.sourceBitmap?.takeIf { !it.isRecycled }?.let { LosslessFactory.createFromImage(doc, it) }
                    }
                } else {
                    layer.sourceBitmap?.takeIf { !it.isRecycled }?.let { LosslessFactory.createFromImage(doc, it) }
                } ?: throw IllegalStateException("নকশার মূল ফাইল পাওয়া যায়নি")

                val pageW = pdImage.width.toFloat().coerceAtLeast(100f)
                val pageH = pdImage.height.toFloat().coerceAtLeast(100f)
                // Cap PDF coordinate page box to valid PDF standard while keeping full embedded pixel dimensions
                val scale = minOf(1f, 5000f / maxOf(pageW, pageH))
                val boxW = pageW * scale
                val boxH = pageH * scale
                val page = PDPage(PDRectangle(boxW, boxH))
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(pdImage, 0f, 0f, boxW, boxH)
                }
                doc.save(outFile)
            }
        }

        val savedLabel = if (saveToDownloads) {
            SurveyReportGenerator.saveReportToDownloads(context, outFile, outFileName)
        } else {
            "শেয়ারের জন্য প্রস্তুত"
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        return OriginalLayerExportResult(
            slotNumber = layer.slotNumber,
            displayName = layer.fileName.ifBlank { "নকশা ${layer.slotNumber}" },
            file = outFile,
            shareUri = uri,
            savedLocationLabel = savedLabel,
            fileSizeBytes = outFile.length(),
            isByteExactOriginalPdf = isByteExactPdf,
        )
    }

    /**
     * Produces a single multi-page PDF bundle containing:
     *  - Page 1: The full combined superimposed map (HybridPdfExporter full-res)
     *  - Following pages: Every loaded map individually at its untouched original resolution
     */
    fun exportFullBundlePdf(
        context: Context,
        map1: MapLayer,
        map2: MapLayer?,
        extraLayers: List<MapLayer>,
        mode: TransformMode,
        fineTune: FineTuneAdjust,
        inkSettings: InkSettings,
        rubberSheetEnabled: Boolean,
        ransacProtectionEnabled: Boolean,
        saveToDownloads: Boolean,
        onProgress: (String) -> Unit = {},
    ): OriginalLayerExportResult {
        PDFBoxResourceLoader.init(context.applicationContext)

        onProgress("জোড়া লাগানো সম্পূর্ণ নকশা প্রস্তুত হচ্ছে...")
        val combinedResult = HybridPdfExporter.exportHybridPdf(
            context = context,
            map1 = map1,
            map2 = map2,
            extraLayers = extraLayers,
            mode = mode,
            fineTune = fineTune,
            inkSettings = inkSettings,
            rubberSheetEnabled = rubberSheetEnabled,
            ransacProtectionEnabled = ransacProtectionEnabled,
            onProgress = onProgress,
        )

        val exportsDir = ensureExportsDir(context)
        val combinedFile = File(exportsDir, combinedResult.fileName)

        val loadedLayers = buildList {
            if (map1.isLoaded) add(map1)
            if (map2 != null && map2.isLoaded) add(map2)
            extraLayers.forEach { if (it.isLoaded) add(it) }
        }

        val tempIndividualFiles = mutableListOf<File>()
        try {
            val merger = PDFMergerUtility()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val bundleName = "Pantograph_AllMaps_Bundle_${stamp}.pdf"
            val bundleFile = File(exportsDir, bundleName)
            merger.destinationFileName = bundleFile.absolutePath

            if (combinedFile.exists()) {
                merger.addSource(combinedFile)
            }
            for ((idx, layer) in loadedLayers.withIndex()) {
                onProgress("অরিজিনাল নকশা ${idx + 1}/${loadedLayers.size} যুক্ত হচ্ছে...")
                val single = exportSingleLayerOriginal(context, layer, saveToDownloads = false)
                tempIndividualFiles.add(single.file)
                merger.addSource(single.file)
            }

            onProgress("সবগুলো পেজ একসাথে জোড়া হচ্ছে...")
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())

            val savedLabel = if (saveToDownloads) {
                SurveyReportGenerator.saveReportToDownloads(context, bundleFile, bundleName)
            } else {
                "শেয়ারের জন্য প্রস্তুত"
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", bundleFile)
            return OriginalLayerExportResult(
                slotNumber = 0,
                displayName = "সবগুলো নকশা বান্ডেল (${loadedLayers.size + 1} পৃষ্ঠা)",
                file = bundleFile,
                shareUri = uri,
                savedLocationLabel = savedLabel,
                fileSizeBytes = bundleFile.length(),
                isByteExactOriginalPdf = true,
            )
        } finally {
            tempIndividualFiles.forEach {
                try { it.delete() } catch (_: Exception) {}
            }
        }
    }

    private fun readBytesBounded(context: Context, uri: Uri, maxBytes: Int): ByteArray? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) return null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        }
    }
}
