package com.mouza.vectorizer.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.roundToInt

/** ধাপ ০: JPG/PNG/PDF থেকে ছবি পড়া, কাজের রেজোলিউশনে নামানো, BGR Mat হিসেবে ফেরত। */
object ImageLoader {

    class Loaded(val bgr: Mat, val pageWidthMm: Double?)

    fun load(ctx: Context, uri: Uri, longSide: Int): Loaded {
        val mime = ctx.contentResolver.getType(uri) ?: ""
        return if (mime == "application/pdf" || uri.toString().lowercase().endsWith(".pdf"))
            loadPdf(ctx, uri, longSide) else Loaded(loadImage(ctx, uri, longSide), null)
    }

    private fun loadImage(ctx: Context, uri: Uri, longSide: Int): Mat {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, o) }
        val srcLong = max(o.outWidth, o.outHeight)
        var sample = 1
        while (srcLong / (sample * 2) >= longSide) sample *= 2   // মেমরি বাঁচাতে ডিকোডের সময়ই ছোট
        val o2 = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bmp = ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, o2) }
            ?: error("ছবি পড়া যায়নি")
        return bitmapToBgr(bmp, longSide)
    }

    private fun loadPdf(ctx: Context, uri: Uri, longSide: Int): Loaded {
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: error("PDF খোলা যায়নি")
        pfd.use {
            PdfRenderer(it).use { r ->
                r.openPage(0).use { page ->
                    val s = longSide.toDouble() / max(page.width, page.height)
                    val bw = (page.width * s).roundToInt(); val bh = (page.height * s).roundToInt()
                    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    val widthMm = page.width / 72.0 * 25.4   // PDF পয়েন্ট → mm
                    return Loaded(bitmapToBgr(bmp, longSide), widthMm)
                }
            }
        }
    }

    private fun bitmapToBgr(bmp: Bitmap, longSide: Int): Mat {
        val rgba = Mat(); Utils.bitmapToMat(bmp, rgba); bmp.recycle()
        val bgr = Mat(); Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR); rgba.release()
        val cur = max(bgr.cols(), bgr.rows())
        if (cur > longSide) {
            val s = longSide.toDouble() / cur
            Imgproc.resize(bgr, bgr, Size(), s, s, Imgproc.INTER_AREA)
        }
        return bgr
    }
}
