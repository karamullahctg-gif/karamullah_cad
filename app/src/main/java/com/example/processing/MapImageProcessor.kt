package com.example.processing

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.model.InkSettings
import com.example.model.MapColorOption
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-resolution Mouza map loader, 300-400 DPI sub-region PDF renderer, and crisp
 * anti-aliased ink extractor.
 */
object MapImageProcessor {

    private val pdfLock = Any()

    private class PdfSession(
        val pfd: ParcelFileDescriptor,
        val renderer: PdfRenderer,
        val pageIndex: Int,
        val page: PdfRenderer.Page,
        val lastModified: Long,
        val fileLength: Long,
    ) {
        fun closeQuietly() {
            try { page.close() } catch (_: Exception) {}
            try { renderer.close() } catch (_: Exception) {}
            try { pfd.close() } catch (_: Exception) {}
        }
    }

    // Keep up to 2 open PDF sessions (Map 1 & Map 2) so zoomed tiles skip disk open & PDF re-parse
    private val openPdfSessions = LinkedHashMap<String, PdfSession>(3, 0.75f, true)

    private fun evictPdfSessionLocked(path: String) {
        openPdfSessions.remove(path)?.closeQuietly()
    }

    private fun getOrOpenPdfSessionLocked(pdfFile: File, pageIndex: Int): PdfSession {
        val key = pdfFile.absolutePath
        val existing = openPdfSessions[key]
        val mod = pdfFile.lastModified()
        val len = pdfFile.length()
        if (
            existing != null &&
            existing.pageIndex == pageIndex &&
            existing.lastModified == mod &&
            existing.fileLength == len
        ) {
            return existing
        }
        existing?.closeQuietly()
        openPdfSessions.remove(key)

        // Evict oldest session if we already hold 2 open PDFs
        while (openPdfSessions.size >= 2) {
            val oldestKey = openPdfSessions.entries.first().key
            evictPdfSessionLocked(oldestKey)
        }

        val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        val safeIndex = pageIndex.coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
        val page = renderer.openPage(safeIndex)
        val session = PdfSession(pfd, renderer, safeIndex, page, mod, len)
        openPdfSessions[key] = session
        return session
    }

    data class LoadedMapSource(
        val bitmap: Bitmap,
        val cachedPdfPath: String? = null,
        val pdfPageWidthPt: Float = 0f,
        val pdfPageHeightPt: Float = 0f,
        val referencePaperLum: Float = 235f,
    )

    data class SubRegionResult(
        val bitmap: Bitmap,
        val effectiveDpi: Int,
    )

    private fun computeMaxDimension(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memClass = am?.memoryClass ?: 128
        return when {
            memClass >= 256 -> 3200
            memClass >= 160 -> 2800
            else -> 2200
        }
    }

    fun computeSafeTileMaxDim(context: Context, dualLayer: Boolean): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memClass = am?.memoryClass ?: 128
        return if (dualLayer) {
            when {
                memClass >= 256 -> 1152
                memClass >= 160 -> 1024
                else -> 896
            }
        } else {
            when {
                memClass >= 256 -> 1280
                memClass >= 160 -> 1152
                else -> 960
            }
        }
    }

    fun getDisplayName(context: Context, uri: Uri): String {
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
        return uri.lastPathSegment?.substringAfterLast('/') ?: "নকশা ফাইল"
    }

    fun loadFromAssetPdf(context: Context, assetName: String, pageIndex: Int = 0): LoadedMapSource {
        val cacheFile = File(context.cacheDir, "asset_pdf_$assetName")
        if (!cacheFile.exists() || cacheFile.length() == 0L) {
            context.assets.open(assetName).use { input ->
                FileOutputStream(cacheFile).use { output ->
                    input.copyTo(output)
                }
            }
        }
        return loadPdfFile(context, cacheFile, pageIndex)
    }

    fun loadFromUri(
        context: Context,
        uri: Uri,
        slotNumber: Int,
        pageIndex: Int = 0,
        cacheKey: String? = null,
    ): LoadedMapSource {
        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        val displayName = getDisplayName(context, uri).lowercase()
        val isPdf = mime == "application/pdf" || displayName.endsWith(".pdf")
        return if (isPdf) {
            val safeKey = cacheKey?.replace(Regex("""[^a-zA-Z0-9_-]"""), "").orEmpty()
            val fileName = if (safeKey.isNotEmpty()) "layer_pdf_$safeKey.pdf" else "slot_pdf_${slotNumber}.pdf"
            val cacheFile = File(context.cacheDir, fileName)
            synchronized(pdfLock) {
                evictPdfSessionLocked(cacheFile.absolutePath)
            }
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(cacheFile).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("PDF ফাইল খোলা যায়নি")
            loadPdfFile(context, cacheFile, pageIndex)
        } else {
            val bmp = decodeHighResImage(context, uri)
            val refLum = estimateGlobalPaperLuminance(bmp)
            LoadedMapSource(bitmap = bmp, referencePaperLum = refLum)
        }
    }

    fun deleteCachedPdf(path: String?) {
        if (path.isNullOrBlank()) return
        val file = File(path)
        if (!file.name.startsWith("layer_pdf_")) return
        synchronized(pdfLock) {
            evictPdfSessionLocked(file.absolutePath)
        }
        runCatching { file.delete() }
    }

    private fun loadPdfFile(context: Context, pdfFile: File, pageIndex: Int): LoadedMapSource {
        val maxDim = computeMaxDimension(context)
        return synchronized(pdfLock) {
            val session = getOrOpenPdfSessionLocked(pdfFile, pageIndex)
            val page = session.page
            val pageW = page.width.toFloat().coerceAtLeast(1f)
            val pageH = page.height.toFloat().coerceAtLeast(1f)
            val pageMax = max(pageW, pageH)
            val scale = maxDim / pageMax
            val outW = (pageW * scale).roundToInt().coerceAtLeast(1)
            val outH = (pageH * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val refLum = estimateGlobalPaperLuminance(bitmap)
            LoadedMapSource(
                bitmap = bitmap,
                cachedPdfPath = pdfFile.absolutePath,
                pdfPageWidthPt = pageW,
                pdfPageHeightPt = pageH,
                referencePaperLum = refLum,
            )
        }
    }

    /**
     * Renders ONLY the zoomed visible PDF sub-region at high DPI (up to 400 DPI)
     * into a compact bitmap (longest side capped at [maxTileDim]) so huge A1 Mouza sheets
     * stay razor-sharp with tiny RAM footprint.
     */
    fun renderPdfSubRegion(
        cachedPdfPath: String,
        pdfPageWidthPt: Float,
        pdfPageHeightPt: Float,
        baseWidthPx: Int,
        baseHeightPx: Int,
        baseLeft: Float,
        baseTop: Float,
        baseRight: Float,
        baseBottom: Float,
        desiredScreenWidthPx: Float,
        desiredScreenHeightPx: Float,
        maxTileDim: Int = 1536,
        pageIndex: Int = 0,
    ): SubRegionResult? {
        val pdfFile = File(cachedPdfPath)
        if (!pdfFile.exists() || baseWidthPx <= 0 || baseHeightPx <= 0) return null
        val regBaseW = (baseRight - baseLeft).coerceAtLeast(1f)
        val regBaseH = (baseBottom - baseTop).coerceAtLeast(1f)

        val baseToPageX = pdfPageWidthPt / baseWidthPx.toFloat()
        val baseToPageY = pdfPageHeightPt / baseHeightPx.toFloat()
        val regPageLeft = baseLeft * baseToPageX
        val regPageTop = baseTop * baseToPageY
        val regPageW = (regBaseW * baseToPageX).coerceAtLeast(0.5f)
        val regPageH = (regBaseH * baseToPageY).coerceAtLeast(0.5f)

        // Clamp rendered tile size cleanly between screen resolution and maxTileDim (~9MB max)
        val screenMax = max(desiredScreenWidthPx, desiredScreenHeightPx).coerceAtLeast(256f)
        val capScale = min(1f, maxTileDim.toFloat() / screenMax)
        val rawTileW = (desiredScreenWidthPx * capScale).roundToInt().coerceIn(64, maxTileDim)
        val rawTileH = (desiredScreenHeightPx * capScale).roundToInt().coerceIn(64, maxTileDim)

        // Effective DPI achieved on the actual physical PDF sheet (72 pt = 1 inch)
        val dpiX = rawTileW / (regPageW / 72f)
        val dpiY = rawTileH / (regPageH / 72f)
        val rawDpi = min(dpiX, dpiY)
        val effectiveDpi = rawDpi.roundToInt().coerceIn(1, 600)

        // Cap output density at 600 DPI so extreme pinch zoom stays razor-sharp without extra CPU
        val dpiClamp = if (rawDpi > 600f) 600f / rawDpi else 1f
        val tileW = (rawTileW * dpiClamp).roundToInt().coerceIn(64, maxTileDim)
        val tileH = (rawTileH * dpiClamp).roundToInt().coerceIn(64, maxTileDim)

        val transform = Matrix().apply {
            postTranslate(-regPageLeft, -regPageTop)
            postScale(tileW / regPageW, tileH / regPageH)
        }

        return synchronized(pdfLock) {
            val session = getOrOpenPdfSessionLocked(pdfFile, pageIndex)
            val tile = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
            Canvas(tile).drawColor(Color.WHITE)
            session.page.render(tile, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            SubRegionResult(bitmap = tile, effectiveDpi = effectiveDpi)
        }
    }

    private fun decodeHighResImage(context: Context, uri: Uri): Bitmap {
        val maxDim = computeMaxDimension(context)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) {
            throw IllegalStateException("ছবি পড়া যায়নি")
        }

        var sampleSize = 1
        while (max(rawW / sampleSize, rawH / sampleSize) > maxDim * 1.45f) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IllegalStateException("ছবি ডিকোড করা যায়নি")

        val rotationDeg = readExifRotation(context, uri)
        val longest = max(decoded.width, decoded.height)
        val needsScale = longest > maxDim
        if (rotationDeg == 0f && !needsScale) return decoded

        val matrix = Matrix()
        if (rotationDeg != 0f) matrix.postRotate(rotationDeg)
        if (needsScale) {
            val scale = maxDim.toFloat() / longest.toFloat()
            matrix.postScale(scale, scale)
        }
        val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (transformed !== decoded) decoded.recycle()
        return transformed
    }

    private fun readExifRotation(context: Context, uri: Uri): Float {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
    }

    private fun estimateGlobalPaperLuminance(source: Bitmap): Float {
        val w = source.width
        val h = source.height
        val hist = IntArray(256)
        val stepX = max(1, w / 96)
        val stepY = max(1, h / 96)
        var count = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = source.getPixel(x, y)
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val lum = (77 * r + 150 * g + 29 * b) ushr 8
                hist[lum]++
                count++
                x += stepX
            }
            y += stepY
        }
        val target = (count * 0.80f).toInt().coerceAtLeast(1)
        var acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= target) return v.toFloat().coerceAtLeast(120f)
        }
        return 235f
    }

    /**
     * Produces a razor-sharp, anti-aliased transparent bitmap tinted in [colorOption].
     * When [referencePaperLum] is supplied (for zoomed PDF tiles), it stabilizes local
     * paper estimation so dense plot grids and blank areas match seamlessly.
     */
    fun extractTintedInkBitmap(
        source: Bitmap,
        colorOption: MapColorOption,
        settings: InkSettings,
        isTile: Boolean = false,
        referencePaperLum: Float? = null,
    ): Bitmap = extractTintedInkArgb(
        source = source,
        targetArgb = colorOption.argb,
        settings = settings,
        isTile = isTile,
        referencePaperLum = referencePaperLum,
    )

    fun extractTintedInkArgb(
        source: Bitmap,
        targetArgb: Int,
        settings: InkSettings,
        isTile: Boolean = false,
        referencePaperLum: Float? = null,
    ): Bitmap {
        val w = source.width
        val h = source.height
        val total = w * h
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val lum = ByteArray(total)
        for (i in 0 until total) {
            val p = pixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val y = (77 * r + 150 * g + 29 * b) ushr 8
            lum[i] = y.toByte()
        }

        // Smaller grid column count on zoomed tiles prevents small plot blocks from skewing bg
        val gridCols = if (isTile) 12 else 48
        val tileW = max(16, ceil(w.toFloat() / gridCols).toInt())
        val actualCols = ceil(w.toFloat() / tileW).toInt()
        val actualRows = ceil(h.toFloat() / tileW).toInt()
        val bgGrid = FloatArray(actualCols * actualRows)

        val hist = IntArray(256)
        val histStride = if (isTile) 4 else 2
        val refFloor = if (referencePaperLum != null) (referencePaperLum * 0.80f).coerceAtLeast(70f) else 70f
        for (gr in 0 until actualRows) {
            val yStart = gr * tileW
            val yEnd = min(h, yStart + tileW)
            for (gc in 0 until actualCols) {
                val xStart = gc * tileW
                val xEnd = min(w, xStart + tileW)
                hist.fill(0)
                var count = 0
                var y = yStart
                while (y < yEnd) {
                    val rowOffset = y * w
                    var x = xStart
                    while (x < xEnd) {
                        hist[lum[rowOffset + x].toInt() and 0xFF]++
                        count++
                        x += histStride
                    }
                    y += histStride
                }
                val target = (count * 0.84f).toInt().coerceAtLeast(1)
                var acc = 0
                var p84 = 240
                for (v in 0..255) {
                    acc += hist[v]
                    if (acc >= target) {
                        p84 = v
                        break
                    }
                }
                val blended = if (referencePaperLum != null && isTile) {
                    (p84.toFloat() * 0.72f + referencePaperLum * 0.28f)
                } else {
                    p84.toFloat()
                }
                bgGrid[gr * actualCols + gc] = blended.coerceAtLeast(refFloor)
            }
        }

        val tmpGrid = FloatArray(bgGrid.size)
        repeat(2) {
            for (gr in 0 until actualRows) {
                for (gc in 0 until actualCols) {
                    var sum = 0f
                    var cnt = 0
                    for (dy in -1..1) {
                        val ny = (gr + dy).coerceIn(0, actualRows - 1)
                        for (dx in -1..1) {
                            val nx = (gc + dx).coerceIn(0, actualCols - 1)
                            sum += bgGrid[ny * actualCols + nx]
                            cnt++
                        }
                    }
                    tmpGrid[gr * actualCols + gc] = sum / cnt
                }
            }
            System.arraycopy(tmpGrid, 0, bgGrid, 0, bgGrid.size)
        }

        val clean = settings.cleanliness.coerceIn(0f, 1f)
        val lowEdge = 0.055f + clean * 0.28f
        val highEdge = (lowEdge + 0.155f).coerceAtMost(0.88f)
        val invSpan = 1f / (highEdge - lowEdge).coerceAtLeast(0.05f)

        val invTile = 1f / tileW.toFloat()
        val targetRgb = targetArgb and 0x00FFFFFF

        // Ultra-fast single-pass path for zoomed tiles when bold pen dilation is off
        if (isTile && !settings.boldStroke) {
            for (y in 0 until h) {
                val gyF = (y * invTile - 0.5f).coerceIn(0f, (actualRows - 1).toFloat())
                val gy0 = gyF.toInt()
                val gy1 = min(actualRows - 1, gy0 + 1)
                val fy = gyF - gy0
                val row0 = gy0 * actualCols
                val row1 = gy1 * actualCols
                val pRow = y * w

                for (x in 0 until w) {
                    val gxF = (x * invTile - 0.5f).coerceIn(0f, (actualCols - 1).toFloat())
                    val gx0 = gxF.toInt()
                    val gx1 = min(actualCols - 1, gx0 + 1)
                    val fx = gxF - gx0

                    val b00 = bgGrid[row0 + gx0]
                    val b10 = bgGrid[row0 + gx1]
                    val b01 = bgGrid[row1 + gx0]
                    val b11 = bgGrid[row1 + gx1]
                    val top = b00 + (b10 - b00) * fx
                    val bot = b01 + (b11 - b01) * fx
                    val localBg = top + (bot - top) * fy

                    val yVal = (lum[pRow + x].toInt() and 0xFF).toFloat()
                    val darkness = 1f - (yVal / localBg)

                    pixels[pRow + x] = when {
                        darkness <= lowEdge -> 0
                        darkness >= highEdge -> (0xFF shl 24) or targetRgb
                        else -> {
                            val t = (darkness - lowEdge) * invSpan
                            val smooth = t * t * (3f - 2f * t)
                            val a = (smooth * 255f).toInt().coerceIn(0, 255)
                            if (a == 0) 0 else (a shl 24) or targetRgb
                        }
                    }
                }
            }
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }

        val rawAlpha = ByteArray(total)
        for (y in 0 until h) {
            val gyF = (y * invTile - 0.5f).coerceIn(0f, (actualRows - 1).toFloat())
            val gy0 = gyF.toInt()
            val gy1 = min(actualRows - 1, gy0 + 1)
            val fy = gyF - gy0
            val row0 = gy0 * actualCols
            val row1 = gy1 * actualCols
            val pRow = y * w

            for (x in 0 until w) {
                val gxF = (x * invTile - 0.5f).coerceIn(0f, (actualCols - 1).toFloat())
                val gx0 = gxF.toInt()
                val gx1 = min(actualCols - 1, gx0 + 1)
                val fx = gxF - gx0

                val b00 = bgGrid[row0 + gx0]
                val b10 = bgGrid[row0 + gx1]
                val b01 = bgGrid[row1 + gx0]
                val b11 = bgGrid[row1 + gx1]
                val top = b00 + (b10 - b00) * fx
                val bot = b01 + (b11 - b01) * fx
                val localBg = top + (bot - top) * fy

                val yVal = (lum[pRow + x].toInt() and 0xFF).toFloat()
                val darkness = (1f - (yVal / localBg)).coerceIn(0f, 1f)

                if (darkness <= lowEdge) {
                    rawAlpha[pRow + x] = 0
                } else if (darkness >= highEdge) {
                    rawAlpha[pRow + x] = 255.toByte()
                } else {
                    val t = (darkness - lowEdge) * invSpan
                    val smooth = t * t * (3f - 2f * t)
                    rawAlpha[pRow + x] = (smooth * 255f).roundToInt().coerceIn(0, 255).toByte()
                }
            }
        }

        val finalAlpha = refineAlpha(rawAlpha, w, h, boldStroke = settings.boldStroke)

        for (i in 0 until total) {
            val a = finalAlpha[i].toInt() and 0xFF
            pixels[i] = if (a == 0) 0 else (a shl 24) or targetRgb
        }

        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun refineAlpha(src: ByteArray, w: Int, h: Int, boldStroke: Boolean): ByteArray {
        val out = ByteArray(src.size)
        for (y in 0 until h) {
            val row = y * w
            val upRow = max(0, y - 1) * w
            val dnRow = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val xl = max(0, x - 1)
                val xr = min(w - 1, x + 1)
                val c = src[row + x].toInt() and 0xFF
                val n = src[upRow + x].toInt() and 0xFF
                val s = src[dnRow + x].toInt() and 0xFF
                val l = src[row + xl].toInt() and 0xFF
                val r = src[row + xr].toInt() and 0xFF

                val cardMax = max(max(n, s), max(l, r))
                var best = c

                if (c in 1..145 && cardMax < 35) {
                    best = 0
                } else if (boldStroke) {
                    val cardBoost = (cardMax * 115) ushr 8
                    if (cardBoost > best) best = cardBoost
                }
                out[row + x] = best.toByte()
            }
        }
        return out
    }

    /**
     * Non-destructive outer border cleaner for Mouza sheets.
     * Removes ONLY dark scanner shadows, continuous outer rectangular frame lines, and tiny
     * paper-rim dust inside the narrow outer edge band (~4.5%), leaving all interior plots,
     * dag numbers, mouza titles, and scale text 100% untouched.
     */
    fun cleanOuterSheetBorders(
        bitmap: Bitmap,
        isTransparentInk: Boolean,
    ): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 64 || h < 64) return bitmap
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return bitmap
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val clearColor = if (isTransparentInk) 0 else Color.WHITE
        val bandX = (w * 0.045f).roundToInt().coerceIn(8, 120)
        val bandY = (h * 0.045f).roundToInt().coerceIn(8, 120)
        val rimX = (w * 0.008f).roundToInt().coerceIn(2, 16)
        val rimY = (h * 0.008f).roundToInt().coerceIn(2, 16)

        fun isInk(argb: Int): Boolean {
            return if (isTransparentInk) {
                (argb ushr 24) > 36
            } else {
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                ((77 * r + 150 * g + 29 * b) ushr 8) < 205
            }
        }

        // 1. Clean tiny dark rim strip / scanner edge shadow touching outer borders
        for (y in 0 until rimY) {
            val rowOff = y * w
            var dark = 0
            for (x in 0 until w) if (isInk(pixels[rowOff + x])) dark++
            if (dark >= w * 0.18f || y < 2) {
                for (x in 0 until w) pixels[rowOff + x] = clearColor
            }
        }
        for (y in h - rimY until h) {
            val rowOff = y * w
            var dark = 0
            for (x in 0 until w) if (isInk(pixels[rowOff + x])) dark++
            if (dark >= w * 0.18f || y >= h - 2) {
                for (x in 0 until w) pixels[rowOff + x] = clearColor
            }
        }
        for (x in 0 until rimX) {
            var dark = 0
            for (y in 0 until h) if (isInk(pixels[y * w + x])) dark++
            if (dark >= h * 0.18f || x < 2) {
                for (y in 0 until h) pixels[y * w + x] = clearColor
            }
        }
        for (x in w - rimX until w) {
            var dark = 0
            for (y in 0 until h) if (isInk(pixels[y * w + x])) dark++
            if (dark >= h * 0.18f || x >= w - 2) {
                for (y in 0 until h) pixels[y * w + x] = clearColor
            }
        }

        // 2. Detect & erase long continuous straight outer frame border lines (span >= 50%)
        val sampleStartX = (w * 0.08f).roundToInt()
        val sampleEndX = (w * 0.92f).roundToInt()
        val sampleW = (sampleEndX - sampleStartX).coerceAtLeast(1)
        val rowsToErase = BooleanArray(h)

        for (y in 0 until bandY) {
            val rowOff = y * w
            var dark = 0
            for (x in sampleStartX until sampleEndX) if (isInk(pixels[rowOff + x])) dark++
            if (dark >= sampleW * 0.50f) {
                for (dy in -2..2) {
                    val yy = y + dy
                    if (yy in 0 until bandY) rowsToErase[yy] = true
                }
            }
        }
        for (y in h - bandY until h) {
            val rowOff = y * w
            var dark = 0
            for (x in sampleStartX until sampleEndX) if (isInk(pixels[rowOff + x])) dark++
            if (dark >= sampleW * 0.50f) {
                for (dy in -2..2) {
                    val yy = y + dy
                    if (yy in h - bandY until h) rowsToErase[yy] = true
                }
            }
        }

        val sampleStartY = (h * 0.08f).roundToInt()
        val sampleEndY = (h * 0.92f).roundToInt()
        val sampleH = (sampleEndY - sampleStartY).coerceAtLeast(1)
        val colsToErase = BooleanArray(w)

        for (x in 0 until bandX) {
            var dark = 0
            for (y in sampleStartY until sampleEndY) if (isInk(pixels[y * w + x])) dark++
            if (dark >= sampleH * 0.50f) {
                for (dx in -2..2) {
                    val xx = x + dx
                    if (xx in 0 until bandX) colsToErase[xx] = true
                }
            }
        }
        for (x in w - bandX until w) {
            var dark = 0
            for (y in sampleStartY until sampleEndY) if (isInk(pixels[y * w + x])) dark++
            if (dark >= sampleH * 0.50f) {
                for (dx in -2..2) {
                    val xx = x + dx
                    if (xx in w - bandX until w) colsToErase[xx] = true
                }
            }
        }

        for (y in 0 until h) {
            if (!rowsToErase[y]) continue
            val rowOff = y * w
            for (x in 0 until w) pixels[rowOff + x] = clearColor
        }
        for (x in 0 until w) {
            if (!colsToErase[x]) continue
            for (y in 0 until h) pixels[y * w + x] = clearColor
        }

        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Fast outer-edge cleaner for zoomed HD PDF sub-region tiles — runs ONLY along the sides
     * that touch the full sheet's outer perimeter so plot details remain 100% crisp.
     */
    fun cleanOuterTileEdges(
        bitmap: Bitmap,
        touchesLeft: Boolean,
        touchesTop: Boolean,
        touchesRight: Boolean,
        touchesBottom: Boolean,
        isTransparentInk: Boolean,
    ): Bitmap {
        if (!touchesLeft && !touchesTop && !touchesRight && !touchesBottom) return bitmap
        val w = bitmap.width
        val h = bitmap.height
        if (w < 32 || h < 32) return bitmap
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return bitmap
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val clearColor = if (isTransparentInk) 0 else Color.WHITE
        val bandX = (w * 0.08f).roundToInt().coerceIn(4, 64)
        val bandY = (h * 0.08f).roundToInt().coerceIn(4, 64)

        fun isInk(argb: Int): Boolean {
            return if (isTransparentInk) {
                (argb ushr 24) > 36
            } else {
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                ((77 * r + 150 * g + 29 * b) ushr 8) < 205
            }
        }

        if (touchesTop) {
            for (y in 0 until bandY) {
                val rowOff = y * w
                var dark = 0
                for (x in 0 until w) if (isInk(pixels[rowOff + x])) dark++
                if (y < 2 || dark >= w * 0.45f) {
                    for (x in 0 until w) pixels[rowOff + x] = clearColor
                }
            }
        }
        if (touchesBottom) {
            for (y in h - bandY until h) {
                val rowOff = y * w
                var dark = 0
                for (x in 0 until w) if (isInk(pixels[rowOff + x])) dark++
                if (y >= h - 2 || dark >= w * 0.45f) {
                    for (x in 0 until w) pixels[rowOff + x] = clearColor
                }
            }
        }
        if (touchesLeft) {
            for (x in 0 until bandX) {
                var dark = 0
                for (y in 0 until h) if (isInk(pixels[y * w + x])) dark++
                if (x < 2 || dark >= h * 0.45f) {
                    for (y in 0 until h) pixels[y * w + x] = clearColor
                }
            }
        }
        if (touchesRight) {
            for (x in w - bandX until w) {
                var dark = 0
                for (y in 0 until h) if (isInk(pixels[y * w + x])) dark++
                if (x >= w - 2 || dark >= h * 0.45f) {
                    for (y in 0 until h) pixels[y * w + x] = clearColor
                }
            }
        }

        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}
