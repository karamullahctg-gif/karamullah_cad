package com.example.ui.autodag

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.beyka.tiffbitmapfactory.TiffBitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Loads Mouza sheets from local JPG/PNG/WEBP images, PDF (multi-page via PdfRenderer),
 * and TIFF (.tif/.tiff via Android-TiffBitmapFactory / libtiff).
 * Copies picked files to app-private storage so saved history entries always reopen offline.
 */
object AutoDagFileLoader {

    data class LoadedSheet(
        val bitmap: Bitmap,
        val displayName: String,
        val cachedFilePath: String,
        val mimeType: String,
        val isPdf: Boolean,
        val pageCount: Int,
        val pageIndex: Int,
        val pdfPageWidthPt: Float = 0f,
        val pdfPageHeightPt: Float = 0f,
    )

    private const val DIR_NAME = "autodag_sheets"

    fun loadFromUri(context: Context, uri: Uri, pageIndex: Int = 0): LoadedSheet {
        val displayName = resolveDisplayName(context, uri)
        val rawMime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val lowerName = displayName.lowercase()
        val isPdf = rawMime == "application/pdf" || lowerName.endsWith(".pdf")
        val isTiff = rawMime == "image/tiff" ||
            rawMime == "image/tif" ||
            lowerName.endsWith(".tif") ||
            lowerName.endsWith(".tiff")
        val isSupportedImage = rawMime.startsWith("image/") ||
            lowerName.endsWith(".png") ||
            lowerName.endsWith(".webp") ||
            lowerName.endsWith(".jpg") ||
            lowerName.endsWith(".jpeg") ||
            lowerName.endsWith(".bmp")

        if (!isPdf && !isTiff && !isSupportedImage) {
            error("এই ফাইল ফরম্যাটটি সমর্থিত নয়। অনুগ্রহ করে PDF, TIFF, JPG, PNG বা WEBP ফাইল নির্বাচন করুন।")
        }

        val ext = when {
            isPdf -> "pdf"
            isTiff -> "tif"
            lowerName.endsWith(".png") || rawMime == "image/png" -> "png"
            lowerName.endsWith(".webp") || rawMime == "image/webp" -> "webp"
            lowerName.endsWith(".bmp") || rawMime == "image/bmp" -> "bmp"
            else -> "jpg"
        }

        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val target = File(dir, "sheet_${UUID.randomUUID().toString().take(10)}.$ext")

        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } ?: error("ফাইলটি পড়া যায়নি")

            if (!target.exists() || target.length() == 0L) {
                error("ফাইলটি খালি বা নষ্ট")
            }
        } catch (t: Throwable) {
            runCatching { target.delete() }
            throw t
        }

        val effectiveMime = when {
            isPdf -> "application/pdf"
            isTiff -> "image/tiff"
            rawMime.isNotBlank() -> rawMime
            ext == "png" -> "image/png"
            ext == "webp" -> "image/webp"
            ext == "bmp" -> "image/bmp"
            else -> "image/jpeg"
        }

        return try {
            loadFromCachedFile(
                context = context,
                file = target,
                displayName = displayName,
                mimeType = effectiveMime,
                pageIndex = pageIndex,
            )
        } catch (t: Throwable) {
            runCatching { target.delete() }
            throw t
        }
    }

    fun loadFromCachedFile(
        context: Context,
        file: File,
        displayName: String,
        mimeType: String,
        pageIndex: Int = 0,
    ): LoadedSheet {
        if (!file.exists()) error("সংরক্ষিত নকশা ফাইলটি পাওয়া যায়নি")
        val lowerPath = file.name.lowercase()
        val isPdf = mimeType == "application/pdf" || lowerPath.endsWith(".pdf")
        val isTiff = mimeType.contains("tiff") || mimeType.contains("tif") ||
            lowerPath.endsWith(".tif") || lowerPath.endsWith(".tiff")
        val maxDim = computeSafeMaxDimension(context)

        return when {
            isPdf -> {
                val (bmp, count, safePage, dims) = decodePdfPage(file, pageIndex, maxDim)
                LoadedSheet(bmp, displayName, file.absolutePath, "application/pdf", true, count, safePage, dims.first, dims.second)
            }
            isTiff -> {
                val (bmp, count, safePage) = decodeTiffPage(file, pageIndex, maxDim)
                LoadedSheet(bmp, displayName, file.absolutePath, "image/tiff", count > 1, count, safePage)
            }
            else -> {
                val bmp = decodeRasterImage(file, maxDim)
                LoadedSheet(bmp, displayName, file.absolutePath, mimeType.ifBlank { "image/jpeg" }, false, 1, 0)
            }
        }
    }

    private data class DecodedPdf(
        val bitmap: Bitmap,
        val pageCount: Int,
        val pageIndex: Int,
        val pageDimsPt: Pair<Float, Float>,
    )

    private fun decodePdfPage(file: File, pageIndex: Int, maxDim: Int): DecodedPdf {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use {
            val renderer = PdfRenderer(it)
            renderer.use { pdf ->
                val count = pdf.pageCount.coerceAtLeast(1)
                val safeIdx = pageIndex.coerceIn(0, count - 1)
                pdf.openPage(safeIdx).use { page ->
                    val pageW = page.width.toFloat()
                    val pageH = page.height.toFloat()
                    val ratio = min(
                        maxDim.toFloat() / max(page.width, 1),
                        maxDim.toFloat() / max(page.height, 1),
                    ).coerceIn(1.0f, 4.0f)
                    val outW = (page.width * ratio).toInt().coerceIn(300, maxDim)
                    val outH = (page.height * ratio).toInt().coerceIn(300, maxDim)
                    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    return DecodedPdf(bmp, count, safeIdx, pageW to pageH)
                }
            }
        }
    }

    private fun decodeTiffPage(file: File, pageIndex: Int, maxDim: Int): Triple<Bitmap, Int, Int> {
        // First try native libtiff via Android-TiffBitmapFactory
        val libTiffResult = runCatching {
            val bounds = TiffBitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            TiffBitmapFactory.decodeFile(file, bounds)
            val count = bounds.outDirectoryCount.coerceAtLeast(1)
            val safeIdx = pageIndex.coerceIn(0, count - 1)
            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            val opts = TiffBitmapFactory.Options().apply {
                inJustDecodeBounds = false
                inSampleSize = sample
                inDirectoryNumber = safeIdx
                inAvailableMemory = 64L * 1024L * 1024L
            }
            val decoded = TiffBitmapFactory.decodeFile(file, opts)
            decoded?.let { Triple(normalizeWhiteBackground(it), count, safeIdx) }
        }.getOrNull()

        if (libTiffResult != null) return libTiffResult

        // Fallback: Android BitmapFactory sometimes decodes simple uncompressed TIFFs natively
        val fallback = runCatching { decodeRasterImage(file, maxDim) }.getOrNull()
        return if (fallback != null) {
            Triple(fallback, 1, 0)
        } else {
            error("এই TIFF ফাইলটি পড়া যায়নি। অনুগ্রহ করে ছবি বা PDF আকারে চেষ্টা করুন।")
        }
    }

    private fun decodeRasterImage(file: File, maxDim: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: error("ছবি ফাইলটি খোলা যায়নি")
        return normalizeWhiteBackground(raw)
    }

    private fun normalizeWhiteBackground(src: Bitmap): Bitmap {
        if (!src.hasAlpha()) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, 0f, 0f, null)
        if (out !== src) src.recycle()
        return out
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxSide = max(width, height)
        if (maxSide > maxDim) {
            var half = maxSide / 2
            while ((half / inSampleSize) >= maxDim) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun computeSafeMaxDimension(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memClass = am?.memoryClass ?: 128
        return when {
            memClass >= 256 -> 2600
            memClass >= 192 -> 2200
            else -> 1800
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "নকশা"
    }
}
