package com.example.data

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BlendMode as AndroidBlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.FineTuneAdjust
import com.example.model.InkSettings
import com.example.model.MapLayer
import com.example.model.TransformMode
import com.example.processing.MapImageProcessor
import com.example.processing.PantographTransform
import com.example.processing.ThinPlateSplineWarp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode as PdfBlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class HybridExportKind(val labelBn: String) {
    VECTOR_MERGE("আসল ভেক্টর মার্জ (অসীম জুম)"),
    TRUE_HYBRID("ট্রু-হাইব্রিড (ভেক্টর + লসলেস টাইল)"),
    LOSSLESS_TILED("লসলেস হাই-ডিপিআই টাইল PDF"),
}

data class HybridPdfExportResult(
    val fileName: String,
    val exportKind: HybridExportKind,
    val effectiveDpi: Int,
    val outputWidthPx: Int,
    val outputHeightPx: Int,
    val fileSizeBytes: Long,
    val savedLocationLabel: String,
    val shareUri: Uri,
)

/**
 * Full True-Hybrid PDF exporter:
 * - True Vector PDFs with affine (2-point) transforms are merged losslessly as PDF Form XObjects (infinite zoom).
 * - Scanned PDFs, images, or 4-point homography warps are rendered tile-by-tile directly from source PDFs
 *   at high DPI (up to 300 DPI) using lossless Flate compression (no JPEG blur), keeping peak RAM tiny.
 * - Bounding box automatically expands so Adjacent (side-by-side) sheets are never cropped.
 */
object HybridPdfExporter {

    @Volatile
    private var pdfBoxInitialized = false

    private fun ensureInitialized(context: Context) {
        if (!pdfBoxInitialized) {
            synchronized(this) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    pdfBoxInitialized = true
                }
            }
        }
    }

    private data class PreparedLayer(
        val layer: MapLayer,
        val alignToWorld: Matrix,
        val isVectorCandidate: Boolean,
        val isAffine: Boolean,
        val tpsWarp: ThinPlateSplineWarp? = null,
        val tpsPadPx: Float = 0f,
    ) {
        val useVectorPath: Boolean get() = isVectorCandidate && isAffine && tpsWarp == null
    }

    fun exportHybridPdf(
        context: Context,
        map1: MapLayer,
        map2: MapLayer?,
        extraLayers: List<MapLayer>,
        mode: TransformMode,
        fineTune: FineTuneAdjust,
        inkSettings: InkSettings,
        rubberSheetEnabled: Boolean = false,
        ransacProtectionEnabled: Boolean = true,
        onProgress: (String) -> Unit = {},
    ): HybridPdfExportResult {
        ensureInitialized(context)
        if (!map1.isLoaded) throw IllegalStateException("নকশা ১ লোড করা নেই")

        onProgress("নকশার ধরন বিশ্লেষণ করা হচ্ছে...")

        val visibleLayers = buildList {
            if (map1.isVisible && map1.isLoaded) add(map1)
            if (map2 != null && map2.isVisible && map2.isLoaded) add(map2)
            extraLayers.forEach { if (it.isVisible && it.isLoaded) add(it) }
        }
        if (visibleLayers.isEmpty()) {
            throw IllegalStateException("অন্তত একটি দৃশ্যমান নকশা থাকতে হবে")
        }

        // Prepare transform matrices + optional RANSAC filter + optional TPS warp + auto-detect true vector PDF pages
        val prepared = visibleLayers.map { layer ->
            val filtered = if (layer.slotNumber == map1.slotNumber) null else {
                PantographTransform.filterInlierPairs(
                    srcPoints = layer.points,
                    dstPoints = map1.points,
                    mode = mode,
                    refWidthPx = map1.width,
                    refHeightPx = map1.height,
                    ransacProtectionEnabled = ransacProtectionEnabled,
                )
            }
            val align = if (layer.slotNumber == map1.slotNumber) {
                Matrix()
            } else {
                PantographTransform.buildAlignmentMatrix(
                    srcPoints = layer.points,
                    dstPoints = map1.points,
                    mode = mode,
                    fineTune = if (layer.slotNumber == 2) fineTune else FineTuneAdjust(),
                    ransacProtectionEnabled = ransacProtectionEnabled,
                    refWidthPx = map1.width,
                    refHeightPx = map1.height,
                ) ?: Matrix()
            }
            val tpsWarp = if (
                filtered != null &&
                rubberSheetEnabled &&
                mode == TransformMode.MULTI_POINT &&
                filtered.src.size >= ThinPlateSplineWarp.MIN_POINTS
            ) {
                ThinPlateSplineWarp.fit(
                    srcPoints = filtered.src,
                    dstPoints = filtered.dst,
                    fineTune = if (layer.slotNumber == 2) fineTune else FineTuneAdjust(),
                )
            } else null
            val tpsPad = if (tpsWarp != null && filtered != null) {
                tpsWarp.maxNonLinearDeviationPx(align, filtered.src).coerceAtLeast(32f)
            } else 0f
            val affine = tpsWarp == null && isAffineMatrix(align)
            val vector = layer.isPdf && !layer.hasLensCorrection && affine && isVectorPdfPage(layer.cachedPdfPath, pageIndex = 0)
            PreparedLayer(
                layer = layer,
                alignToWorld = align,
                isVectorCandidate = vector,
                isAffine = affine,
                tpsWarp = tpsWarp,
                tpsPadPx = tpsPad,
            )
        }

        val vectorLayers = prepared.filter { it.useVectorPath }
        val rasterLayers = prepared.filter { !it.useVectorPath }
        val exportKind = when {
            vectorLayers.isNotEmpty() && rasterLayers.isEmpty() -> HybridExportKind.VECTOR_MERGE
            vectorLayers.isNotEmpty() && rasterLayers.isNotEmpty() -> HybridExportKind.TRUE_HYBRID
            else -> HybridExportKind.LOSSLESS_TILED
        }

        // Full union bounding box in map1.basePx coordinates (prevents Adjacent sheet & TPS edge clipping)
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in prepared) {
            val lw = p.layer.width.toFloat()
            val lh = p.layer.height.toFloat()
            if (p.tpsWarp != null) {
                val wb = p.tpsWarp.computeWarpedBounds(lw, lh, samples = 8)
                minX = min(minX, wb[0])
                minY = min(minY, wb[1])
                maxX = max(maxX, wb[2])
                maxY = max(maxY, wb[3])
            } else {
                val corners = floatArrayOf(0f, 0f, lw, 0f, lw, lh, 0f, lh)
                p.alignToWorld.mapPoints(corners)
                for (i in 0..6 step 2) {
                    minX = min(minX, corners[i])
                    maxX = max(maxX, corners[i])
                    minY = min(minY, corners[i + 1])
                    maxY = max(maxY, corners[i + 1])
                }
            }
        }
        val worldW = (maxX - minX).coerceAtLeast(10f)
        val worldH = (maxY - minY).coerceAtLeast(10f)

        // Physical page dimensions in PDF points (72 pt = 1 inch)
        val ptPerBaseX = if (map1.isPdf && map1.width > 0) {
            map1.pdfPageWidthPt / map1.width.toFloat()
        } else 72f / 200f
        val ptPerBaseY = if (map1.isPdf && map1.height > 0) {
            map1.pdfPageHeightPt / map1.height.toFloat()
        } else 72f / 200f

        var pageW = worldW * ptPerBaseX
        var pageH = worldH * ptPerBaseY
        // PDF specification cap is 14400 pt (200 in)
        val maxPagePt = max(pageW, pageH)
        if (maxPagePt > 14000f) {
            val clamp = 14000f / maxPagePt
            pageW *= clamp
            pageH *= clamp
        }
        val worldToPdfX = pageW / worldW
        val worldToPdfY = pageH / worldH

        // Choose safe, ultra-crisp export DPI based on sheet size and available RAM
        val (targetDpi, tileSizePx) = computeExportDpiAndTile(context, pageW, pageH)
        val outPxW = ((pageW / 72f) * targetDpi).roundToInt().coerceIn(512, 10000)
        val outPxH = ((pageH / 72f) * targetDpi).roundToInt().coerceIn(512, 10000)
        val effectiveDpi = min(
            (outPxW / (pageW / 72f)),
            (outPxH / (pageH / 72f)),
        ).roundToInt().coerceIn(72, 300)

        val outDoc = PDDocument()
        val openedSrcDocs = mutableListOf<PDDocument>()
        try {
            val page = PDPage(PDRectangle(pageW, pageH))
            outDoc.addPage(page)

            // 1) Draw True Vector layers losslessly as PDF Form XObjects (infinite zoom)
            if (vectorLayers.isNotEmpty()) {
                onProgress("ভেক্টর লেয়ার অরিজিনাল কোয়ালিটিতে জোড়া লাগছে...")
                val layerUtility = LayerUtility(outDoc)
                PDPageContentStream(outDoc, page, PDPageContentStream.AppendMode.OVERWRITE, true, true).use { cs ->
                    for (pl in vectorLayers) {
                        val path = pl.layer.cachedPdfPath ?: continue
                        val srcDoc = PDDocument.load(File(path), MemoryUsageSetting.setupTempFileOnly())
                        openedSrcDocs.add(srcDoc)
                        if (srcDoc.numberOfPages <= 0) continue
                        val srcPage = srcDoc.getPage(0)
                        val crop = srcPage.cropBox ?: srcPage.mediaBox
                        val srcW = crop.width.coerceAtLeast(1f)
                        val srcH = crop.height.coerceAtLeast(1f)

                        val form = layerUtility.importPageAsForm(srcDoc, 0)
                        val formMatrix = Matrix().apply {
                            // srcPdf (cropBox origin, bottom-left) -> layer.basePx (top-left)
                            postTranslate(-crop.lowerLeftX, -crop.lowerLeftY)
                            postScale(pl.layer.width.toFloat() / srcW, -pl.layer.height.toFloat() / srcH)
                            postTranslate(0f, pl.layer.height.toFloat())
                            // layer.basePx -> map1.basePx (world)
                            postConcat(pl.alignToWorld)
                            // world -> output PDF (bottom-left)
                            postTranslate(-minX, -minY)
                            postScale(worldToPdfX, -worldToPdfY)
                            postTranslate(0f, pageH)
                        }
                        val v = FloatArray(9)
                        formMatrix.getValues(v)

                        val gs = PDExtendedGraphicsState().apply {
                            nonStrokingAlphaConstant = pl.layer.opacity.coerceIn(0.1f, 1f)
                            strokingAlphaConstant = pl.layer.opacity.coerceIn(0.1f, 1f)
                            blendMode = PdfBlendMode.MULTIPLY
                        }
                        cs.saveGraphicsState()
                        cs.setGraphicsStateParameters(gs)
                        cs.transform(PdfMatrix(v[0], v[3], v[1], v[4], v[2], v[5]))
                        cs.drawForm(form)
                        cs.restoreGraphicsState()
                    }
                }
            }

            // 2) Draw Raster / Scanned / 4-Point layers as lossless Flate PNG tiles
            if (rasterLayers.isNotEmpty()) {
                val hasVectorBelow = vectorLayers.isNotEmpty()
                val cols = ceil(outPxW.toFloat() / tileSizePx).toInt().coerceAtLeast(1)
                val rows = ceil(outPxH.toFloat() / tileSizePx).toInt().coerceAtLeast(1)
                val totalTiles = cols * rows
                val worldToOutPxX = outPxW / worldW
                val worldToOutPxY = outPxH / worldH

                val appendMode = if (hasVectorBelow) {
                    PDPageContentStream.AppendMode.APPEND
                } else {
                    PDPageContentStream.AppendMode.OVERWRITE
                }
                PDPageContentStream(outDoc, page, appendMode, true, true).use { cs ->
                    if (!hasVectorBelow) {
                        // Crisp white sheet background in PDF vector (0 extra image bytes)
                        cs.setNonStrokingColor(255, 255, 255)
                        cs.addRect(0f, 0f, pageW, pageH)
                        cs.fill()
                    }
                    val multiplyGs = PDExtendedGraphicsState().apply {
                        blendMode = PdfBlendMode.MULTIPLY
                    }

                    var done = 0
                    for (r in 0 until rows) {
                        val tTopPx = r * tileSizePx
                        val tH = min(tileSizePx, outPxH - tTopPx)
                        for (c in 0 until cols) {
                            val tLeftPx = c * tileSizePx
                            val tW = min(tileSizePx, outPxW - tLeftPx)
                            done++
                            onProgress("লসলেস হাই-ডিপিআই PDF তৈরি হচ্ছে ($done/$totalTiles)...")

                            val tileBitmap = Bitmap.createBitmap(tW, tH, Bitmap.Config.ARGB_8888)
                            try {
                                val tileCanvas = Canvas(tileBitmap)
                                tileCanvas.drawColor(if (hasVectorBelow) Color.TRANSPARENT else Color.WHITE)
                                val hasAnyInk = drawRasterLayersIntoTile(
                                    canvas = tileCanvas,
                                    tileLeftPx = tLeftPx,
                                    tileTopPx = tTopPx,
                                    tileW = tW,
                                    tileH = tH,
                                    worldMinX = minX,
                                    worldMinY = minY,
                                    worldToOutPxX = worldToOutPxX,
                                    worldToOutPxY = worldToOutPxY,
                                    rasterLayers = rasterLayers,
                                    inkSettings = inkSettings,
                                )
                                // Skip blank white/transparent tiles for dramatically faster export & smaller PDF
                                if (hasAnyInk && !isTileBlank(tileBitmap, hasVectorBelow)) {
                                    val pdImg = LosslessFactory.createFromImage(outDoc, tileBitmap)
                                    val xPt = (tLeftPx.toFloat() / outPxW) * pageW
                                    val wPt = (tW.toFloat() / outPxW) * pageW
                                    val hPt = (tH.toFloat() / outPxH) * pageH
                                    val yPt = pageH - ((tTopPx + tH).toFloat() / outPxH) * pageH
                                    if (hasVectorBelow) {
                                        cs.saveGraphicsState()
                                        cs.setGraphicsStateParameters(multiplyGs)
                                        cs.drawImage(pdImg, xPt, yPt, wPt, hPt)
                                        cs.restoreGraphicsState()
                                    } else {
                                        cs.drawImage(pdImg, xPt, yPt, wPt, hPt)
                                    }
                                }
                            } finally {
                                tileBitmap.recycle()
                            }
                        }
                    }
                }
            }

            onProgress("PDF ফাইল সংরক্ষণ হচ্ছে...")
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val filename = "Pantograph_$stamp.pdf"
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            cleanupOldCachedExports(exportDir)
            val cacheFile = File(exportDir, filename)
            FileOutputStream(cacheFile).use { fos ->
                outDoc.save(fos)
            }

            // Copy permanently to Downloads/Pantograph (zero storage permission needed on API 29+)
            val savedLabel = saveCopyToDownloads(context, cacheFile, filename)
            val shareUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                cacheFile,
            )

            return HybridPdfExportResult(
                fileName = filename,
                exportKind = exportKind,
                effectiveDpi = if (exportKind == HybridExportKind.VECTOR_MERGE) 0 else effectiveDpi,
                outputWidthPx = outPxW,
                outputHeightPx = outPxH,
                fileSizeBytes = cacheFile.length(),
                savedLocationLabel = savedLabel,
                shareUri = shareUri,
            )
        } finally {
            openedSrcDocs.forEach {
                try { it.close() } catch (_: Exception) {}
            }
            try { outDoc.close() } catch (_: Exception) {}
        }
    }

    private fun drawRasterLayersIntoTile(
        canvas: Canvas,
        tileLeftPx: Int,
        tileTopPx: Int,
        tileW: Int,
        tileH: Int,
        worldMinX: Float,
        worldMinY: Float,
        worldToOutPxX: Float,
        worldToOutPxY: Float,
        rasterLayers: List<PreparedLayer>,
        inkSettings: InkSettings,
    ): Boolean {
        val worldToTile = Matrix().apply {
            postTranslate(-worldMinX, -worldMinY)
            postScale(worldToOutPxX, worldToOutPxY)
            postTranslate(-tileLeftPx.toFloat(), -tileTopPx.toFloat())
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = AndroidBlendMode.MULTIPLY
            }
        }
        var drewAny = false
        for (pl in rasterLayers) {
            val layer = pl.layer
            val layerToTile = Matrix().apply {
                set(pl.alignToWorld)
                postConcat(worldToTile)
            }
            val tileToLayer = Matrix()
            if (!layerToTile.invert(tileToLayer)) continue

            val pad = 4f
            val corners = floatArrayOf(
                -pad, -pad,
                tileW + pad, -pad,
                tileW + pad, tileH + pad,
                -pad, tileH + pad,
            )
            tileToLayer.mapPoints(corners)
            val lw = layer.width.toFloat()
            val lh = layer.height.toFloat()
            val extraMargin = if (pl.tpsWarp != null) (pl.tpsPadPx * 1.6f + 16f) else 0f
            val lLeft = (minOf(corners[0], corners[2], corners[4], corners[6]) - extraMargin).coerceIn(0f, lw)
            val lTop = (minOf(corners[1], corners[3], corners[5], corners[7]) - extraMargin).coerceIn(0f, lh)
            val lRight = (maxOf(corners[0], corners[2], corners[4], corners[6]) + extraMargin).coerceIn(0f, lw)
            val lBottom = (maxOf(corners[1], corners[3], corners[5], corners[7]) + extraMargin).coerceIn(0f, lh)
            if (lRight - lLeft < 1f || lBottom - lTop < 1f) continue

            paint.alpha = (layer.opacity * 255f).roundToInt().coerceIn(0, 255)

            val pdfPath = layer.cachedPdfPath
            if (layer.isPdf && !layer.hasLensCorrection && pdfPath != null) {
                val edgePts = floatArrayOf(lLeft, lTop, lRight, lTop, lLeft, lBottom)
                layerToTile.mapPoints(edgePts)
                val desiredW = hypot(edgePts[2] - edgePts[0], edgePts[3] - edgePts[1]).coerceAtLeast(64f)
                val desiredH = hypot(edgePts[4] - edgePts[0], edgePts[5] - edgePts[1]).coerceAtLeast(64f)
                val maxSubDim = max(tileW, tileH).coerceAtLeast(1024)
                val rawSub = MapImageProcessor.renderPdfSubRegion(
                    cachedPdfPath = pdfPath,
                    pdfPageWidthPt = layer.pdfPageWidthPt,
                    pdfPageHeightPt = layer.pdfPageHeightPt,
                    baseWidthPx = layer.width,
                    baseHeightPx = layer.height,
                    baseLeft = lLeft,
                    baseTop = lTop,
                    baseRight = lRight,
                    baseBottom = lBottom,
                    desiredScreenWidthPx = desiredW,
                    desiredScreenHeightPx = desiredH,
                    maxTileDim = maxSubDim,
                )
                if (rawSub != null) {
                    val tinted = MapImageProcessor.extractTintedInkBitmap(
                        source = rawSub.bitmap,
                        colorOption = layer.colorOption,
                        settings = inkSettings,
                        isTile = true,
                        referencePaperLum = layer.referencePaperLum,
                        fullBaseWidthPx = layer.width,
                        fullBaseHeightPx = layer.height,
                        tileBaseLeft = lLeft,
                        tileBaseTop = lTop,
                        tileBaseRight = lRight,
                        tileBaseBottom = lBottom,
                    )
                    if (tinted !== rawSub.bitmap) rawSub.bitmap.recycle()
                    try {
                        if (pl.tpsWarp != null) {
                            pl.tpsWarp.drawWarpedBitmap(
                                canvas = canvas,
                                bitmap = tinted,
                                srcLeft = lLeft,
                                srcTop = lTop,
                                srcRight = lRight,
                                srcBottom = lBottom,
                                worldToCanvas = worldToTile,
                                paint = paint,
                                meshCols = 16,
                                meshRows = 16,
                            )
                        } else {
                            val subToTile = Matrix().apply {
                                postScale(
                                    (lRight - lLeft) / tinted.width.toFloat(),
                                    (lBottom - lTop) / tinted.height.toFloat(),
                                )
                                postTranslate(lLeft, lTop)
                                postConcat(layerToTile)
                            }
                            canvas.drawBitmap(tinted, subToTile, paint)
                        }
                        drewAny = true
                    } finally {
                        tinted.recycle()
                    }
                    continue
                }
            }

            // Fallback for gallery image layers (JPG/PNG)
            val fallbackBmp = layer.tintedBitmap ?: continue
            if (pl.tpsWarp != null) {
                pl.tpsWarp.drawWarpedBitmap(
                    canvas = canvas,
                    bitmap = fallbackBmp,
                    srcLeft = 0f,
                    srcTop = 0f,
                    srcRight = fallbackBmp.width.toFloat(),
                    srcBottom = fallbackBmp.height.toFloat(),
                    worldToCanvas = worldToTile,
                    paint = paint,
                    meshCols = 22,
                    meshRows = 22,
                )
            } else {
                canvas.drawBitmap(fallbackBmp, layerToTile, paint)
            }
            drewAny = true
        }
        return drewAny
    }

    private fun isTileBlank(bitmap: Bitmap, transparentBackground: Boolean): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        val row = IntArray(w)
        // Quick strided scan avoids wasting time encoding completely blank margin tiles
        for (y in 0 until h step 2) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w step 2) {
                val px = row[x]
                if (transparentBackground) {
                    if ((px ushr 24) > 8) return false
                } else {
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    if (r < 250 || g < 250 || b < 250) return false
                }
            }
        }
        return true
    }

    private fun isAffineMatrix(matrix: Matrix): Boolean {
        val v = FloatArray(9)
        matrix.getValues(v)
        return abs(v[6]) < 1e-5f && abs(v[7]) < 1e-5f && abs(v[8] - 1f) < 1e-5f
    }

    /**
     * Distinguishes true CAD/digital vector PDFs from scanned raster PDFs wrapped in a single image XObject.
     */
    private fun isVectorPdfPage(pdfPath: String?, pageIndex: Int): Boolean {
        if (pdfPath.isNullOrBlank()) return false
        val file = File(pdfPath)
        if (!file.exists()) return false
        return try {
            PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.numberOfPages <= pageIndex) return false
                val page = doc.getPage(pageIndex)
                val parser = PDFStreamParser(page)
                parser.parse()
                val tokens = parser.tokens
                var vectorOps = 0
                var imageOps = 0
                for (tok in tokens) {
                    if (tok is Operator) {
                        when (tok.name) {
                            "m", "l", "c", "v", "y", "re", "S", "s", "f", "F", "f*", "B", "b", "Tj", "TJ" -> vectorOps++
                            "Do" -> imageOps++
                        }
                        if (vectorOps >= 250) return true
                    }
                }
                vectorOps >= 40 && imageOps <= 1
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun computeExportDpiAndTile(
        context: Context,
        pageW: Float,
        pageH: Float,
    ): Pair<Int, Int> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memClass = am?.memoryClass ?: 128
        val inchW = (pageW / 72f).coerceAtLeast(1f)
        val inchH = (pageH / 72f).coerceAtLeast(1f)
        val areaSqIn = inchW * inchH
        val baseDpi = when {
            areaSqIn <= 220f -> 300 // A4/A3 sheets → full 300 DPI
            memClass >= 256 -> 250  // A1 sheet on modern phones → crisp ~5850x8275 px
            memClass >= 160 -> 210
            else -> 180
        }
        val maxLongSide = 9600f
        val maxDpiByCap = (maxLongSide / max(inchW, inchH)).roundToInt().coerceAtLeast(100)
        val finalDpi = min(baseDpi, maxDpiByCap)
        val tileSize = if (memClass >= 160) 1280 else 1024
        return finalDpi to tileSize
    }

    private fun saveCopyToDownloads(context: Context, sourceFile: File, filename: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return "শেয়ারের জন্য প্রস্তুত ($filename)"
        }
        return try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Pantograph")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return "শেয়ারের জন্য প্রস্তুত"
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/Pantograph/$filename"
        } catch (_: Exception) {
            "শেয়ারের জন্য প্রস্তুত"
        }
    }

    private fun cleanupOldCachedExports(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(3).forEach {
            try { it.delete() } catch (_: Exception) {}
        }
    }

    fun sharePdfToWhatsApp(context: Context, uri: Uri) {
        val needsNewTask = context !is android.app.Activity
        val waIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.whatsapp")
        }
        try {
            context.startActivity(waIntent)
            return
        } catch (_: ActivityNotFoundException) {
            // Try WhatsApp Business
        }
        val waBizIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.whatsapp.w4b")
        }
        try {
            context.startActivity(waBizIntent)
        } catch (_: ActivityNotFoundException) {
            sharePdfGeneric(context, uri)
        }
    }

    fun sharePdfGeneric(context: Context, uri: Uri) {
        val needsNewTask = context !is android.app.Activity
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(sendIntent, "PDF নকশা শেয়ার করুন").apply {
            if (needsNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            // No compatible share target installed on device
        }
    }
}
