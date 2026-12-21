package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.FineTuneAdjust
import com.example.model.MapLayer
import com.example.model.TransformMode
import com.example.processing.PantographTransform
import com.example.processing.ThinPlateSplineWarp
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports the crisp superimposed Pantograph output to Pictures/Pantograph via MediaStore.
 */
object MapExportHelper {

    fun exportSuperimposedPng(
        context: Context,
        map1: MapLayer,
        map2: MapLayer?,
        extraLayers: List<MapLayer>,
        mode: TransformMode,
        fineTune: FineTuneAdjust,
        rubberSheetEnabled: Boolean = false,
        ransacProtectionEnabled: Boolean = true,
    ): String {
        val base = map1.tintedBitmap ?: throw IllegalStateException("নকশা ১ লোড করা নেই")
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = BlendMode.MULTIPLY
            } else {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DARKEN)
            }
        }

        if (map1.isVisible) {
            paint.alpha = (map1.opacity * 255f).toInt().coerceIn(0, 255)
            canvas.drawBitmap(base, 0f, 0f, paint)
        }

        if (map2 != null && map2.isVisible && map2.tintedBitmap != null) {
            paint.alpha = (map2.opacity * 255f).toInt().coerceIn(0, 255)
            val filtered = PantographTransform.filterInlierPairs(
                srcPoints = map2.points,
                dstPoints = map1.points,
                mode = mode,
                refWidthPx = map1.width,
                refHeightPx = map1.height,
                ransacProtectionEnabled = ransacProtectionEnabled,
            )
            val tps = if (
                rubberSheetEnabled &&
                mode == TransformMode.MULTI_POINT &&
                filtered.src.size >= ThinPlateSplineWarp.MIN_POINTS
            ) {
                ThinPlateSplineWarp.fit(filtered.src, filtered.dst, fineTune)
            } else null
            if (tps != null) {
                tps.drawWarpedBitmap(
                    canvas = canvas,
                    bitmap = map2.tintedBitmap,
                    srcLeft = 0f,
                    srcTop = 0f,
                    srcRight = map2.tintedBitmap.width.toFloat(),
                    srcBottom = map2.tintedBitmap.height.toFloat(),
                    worldToCanvas = null,
                    paint = paint,
                    meshCols = 24,
                    meshRows = 24,
                )
            } else {
                val matrix = PantographTransform.buildAlignmentMatrix(
                    srcPoints = map2.points,
                    dstPoints = map1.points,
                    mode = mode,
                    fineTune = fineTune,
                    ransacProtectionEnabled = ransacProtectionEnabled,
                    refWidthPx = map1.width,
                    refHeightPx = map1.height,
                )
                if (matrix != null) {
                    canvas.drawBitmap(map2.tintedBitmap, matrix, paint)
                } else {
                    canvas.drawBitmap(map2.tintedBitmap, 0f, 0f, paint)
                }
            }
        }

        for (layer in extraLayers) {
            if (!layer.isVisible || layer.tintedBitmap == null) continue
            paint.alpha = (layer.opacity * 255f).toInt().coerceIn(0, 255)
            val extraFiltered = PantographTransform.filterInlierPairs(
                srcPoints = layer.points,
                dstPoints = map1.points,
                mode = mode,
                refWidthPx = map1.width,
                refHeightPx = map1.height,
                ransacProtectionEnabled = ransacProtectionEnabled,
            )
            val extraTps = if (
                rubberSheetEnabled &&
                mode == TransformMode.MULTI_POINT &&
                extraFiltered.src.size >= ThinPlateSplineWarp.MIN_POINTS
            ) {
                ThinPlateSplineWarp.fit(extraFiltered.src, extraFiltered.dst)
            } else null
            if (extraTps != null) {
                extraTps.drawWarpedBitmap(
                    canvas = canvas,
                    bitmap = layer.tintedBitmap,
                    srcLeft = 0f,
                    srcTop = 0f,
                    srcRight = layer.tintedBitmap.width.toFloat(),
                    srcBottom = layer.tintedBitmap.height.toFloat(),
                    worldToCanvas = null,
                    paint = paint,
                    meshCols = 20,
                    meshRows = 20,
                )
            } else {
                val m = PantographTransform.buildAlignmentMatrix(
                    srcPoints = layer.points,
                    dstPoints = map1.points,
                    mode = mode,
                    ransacProtectionEnabled = ransacProtectionEnabled,
                    refWidthPx = map1.width,
                    refHeightPx = map1.height,
                )
                if (m != null) {
                    canvas.drawBitmap(layer.tintedBitmap, m, paint)
                } else {
                    canvas.drawBitmap(layer.tintedBitmap, 0f, 0f, paint)
                }
            }
        }

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "Pantograph_$stamp.png"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Pantograph")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("ফাইল সেভ করা যায়নি")
        try {
            resolver.openOutputStream(uri)?.use { stream ->
                if (!out.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IOException("PNG তৈরি করা যায়নি")
                }
            } ?: throw IOException("আউটপুট স্ট্রিম খোলা যায়নি")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
        } finally {
            out.recycle()
        }
        return filename
    }
}
