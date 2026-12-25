package com.mouza.vectorizer.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.mouza.vectorizer.core.MapResult

/** পর্দায় দেখানোর জন্য ভেক্টর থেকে একবার বিটম্যাপ আঁকা (প্রতি ফ্রেমে হাজারো রেখা আঁকা ধীর)। */
object PreviewRenderer {
    fun render(r: MapResult, maxSide: Int): Bitmap {
        val s = maxSide.toFloat() / maxOf(r.width, r.height)
        val bmp = Bitmap.createBitmap((r.width * s).toInt(), (r.height * s).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.WHITE); c.scale(s, s)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f / s; color = Color.BLACK }
        val p = Path()
        for (pl in r.lines) {
            val xy = pl.xy; if (xy.size < 4) continue
            p.moveTo(xy[0], xy[1]); for (i in 1 until xy.size / 2) p.lineTo(xy[2 * i], xy[2 * i + 1])
        }
        c.drawPath(p, line)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY }
        val tp = Path().apply { fillType = Path.FillType.EVEN_ODD }
        for (pl in r.textShapes) {
            val xy = pl.xy; tp.moveTo(xy[0], xy[1]); for (i in 1 until xy.size / 2) tp.lineTo(xy[2 * i], xy[2 * i + 1]); tp.close()
        }
        c.drawPath(tp, fill)
        // শনাক্ত প্লটের সীমানা হালকা নীলে (ট্যাপ করলে এডিটর খুলবে)
        val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f / s; color = Color.argb(140, 30, 110, 230) }
        val plotPath = Path()
        for (pl in r.plots) {
            val xy = pl.pts; if (xy.size < 6) continue
            plotPath.moveTo(xy[0], xy[1]); for (i in 1 until xy.size / 2) plotPath.lineTo(xy[2 * i], xy[2 * i + 1]); plotPath.close()
        }
        c.drawPath(plotPath, pp)
        return bmp
    }
}
