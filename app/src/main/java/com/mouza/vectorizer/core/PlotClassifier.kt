package com.mouza.vectorizer.core

import android.content.Context
import com.mouza.vectorizer.ml.PlotKindRecognizer
import org.opencv.core.Mat
import org.opencv.core.Rect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * প্রতিটি প্লটের জ্যামিতিক ও টেক্সচার বৈশিষ্ট্য — OpenCV শ্রেণিবিন্যাস এবং
 * অফলাইন TFLite ট্রেনিং ডেটার (plot_labels.jsonl) মেটাডেটা হিসেবে ব্যবহৃত হয়।
 */
data class PlotFeatures(
    val areaPx: Double,
    val perimeterPx: Double,
    val meanWidthPx: Double,
    val compactness: Double,
    val adjSmallCells: Int,
    val edgeHatchScore: Double,
    val hasHomesteadSymbol: Boolean,
    val source: String,
    val confidence: Float,
)

/**
 * প্লটের ধরন শনাক্তকারী (পুকুর, পুকুর পাড়, বাড়ি/ভিটা, রাস্তা/খাল, সাধারণ জমি):
 *  ১. app/src/main/assets/plot_kind_cnn.tflite থাকলে TFLite মডেল দিয়ে আগে যাচাই করে।
 *  ২. মডেল না থাকলে বা আত্মবিশ্বাস কম হলে OpenCV + জ্যামিতিক বিশ্লেষণ ব্যবহার করে:
 *     - পুকুর: চারপাশে ছোট ছোট সমান্তরাল পাড়ের ঘর (ladder ring) ও সীমানার বাইরে হ্যাচ দাগ
 *     - পুকুর পাড়: শনাক্তকৃত পুকুরের সীমানা ঘেঁষে থাকা ছোট সরু ঘর
 *     - বাড়ি/ভিটা: ভেতরের নিচের/মাঝের অংশে চারকোণা ক্রস/স্বস্তিকা ধরনের ঘন প্রতীক
 *     - রাস্তা/খাল: দাগবিহীন সরু লম্বাটে অংশ
 */
object PlotClassifier {

    private class BBox(
        val id: Int,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
        val area: Double,
        val perim: Double,
        val meanWidth: Double,
        val compactness: Double,
    )

    fun classifyAll(
        ctx: Context?,
        plots: List<Plot>,
        gray: Mat?,
        textMask: Mat?,
    ): Pair<List<Plot>, Map<Int, PlotFeatures>> {
        if (plots.isEmpty()) return plots to emptyMap()

        val boxes = plots.map { p -> buildBox(p) }
        val boxById = boxes.associateBy { it.id }

        // ১. প্রতিটি প্লটের প্রতিবেশী ছোট পাড়-সদৃশ ঘর ও সীমানার হ্যাচ স্কোর হিসাব
        val adjSmallMap = HashMap<Int, Int>(plots.size)
        val hatchMap = HashMap<Int, Double>(plots.size)
        val homesteadMap = HashMap<Int, Boolean>(plots.size)

        for (i in plots.indices) {
            val p = plots[i]
            val b = boxes[i]
            var smallAdj = 0
            if (b.area >= 900.0 && b.meanWidth >= 14.0) {
                for (j in plots.indices) {
                    if (i == j) continue
                    val ob = boxes[j]
                    if (ob.area > b.area * 0.28 || ob.area > 3500.0) continue
                    if (ob.meanWidth > 22.0) continue
                    if (bboxClose(b, ob, margin = 12f) && PlotOps.touches(p.pts, plots[j].pts)) {
                        smallAdj++
                    }
                }
            }
            adjSmallMap[p.id] = smallAdj
            hatchMap[p.id] = if (gray != null && b.area >= 900.0 && b.meanWidth >= 14.0) {
                computeEdgeHatchScore(gray, p)
            } else 0.0
            homesteadMap[p.id] = if (textMask != null && b.area >= 700.0 && b.meanWidth >= 14.0) {
                detectHomesteadSymbol(textMask, p, b)
            } else false
        }

        // ২. ঐচ্ছিক TFLite মডেল দিয়ে পূর্বাভাস
        val tflitePreds = HashMap<Int, PlotKindRecognizer.Prediction>()
        if (ctx != null && gray != null) {
            PlotKindRecognizer(ctx).use { rec ->
                if (rec.hasModel) {
                    for (p in plots) {
                        val pred = rec.classifyPlot(gray, p)
                        if (pred != null && pred.confidence >= rec.meta.confirmThreshold) {
                            tflitePreds[p.id] = pred
                        }
                    }
                }
            }
        }

        // ৩. প্রাথমিক শ্রেণিবিন্যাস (পুকুর আগে, যাতে পরে পাড় ধরা যায়)
        val prelimKind = HashMap<Int, PlotKind>(plots.size)
        val features = HashMap<Int, PlotFeatures>(plots.size)
        for (p in plots) {
            val b = boxById[p.id] ?: continue
            val adjSmall = adjSmallMap[p.id] ?: 0
            val hatch = hatchMap[p.id] ?: 0.0
            val hasHouse = homesteadMap[p.id] ?: false
            val tp = tflitePreds[p.id]

            val (kind, source, conf) = when {
                tp != null -> Triple(tp.kind, "tflite", tp.confidence)
                p.dag.isEmpty() && b.meanWidth < 8.5 -> Triple(PlotKind.STRIP, "opencv", 0.80f)
                b.area >= 900.0 && (adjSmall >= 4 || (adjSmall >= 2 && hatch >= 0.14) || hatch >= 0.22) ->
                    Triple(PlotKind.POND, "opencv", (0.62f + minOf(0.32f, adjSmall * 0.05f + hatch.toFloat() * 0.5f)))
                hasHouse -> Triple(PlotKind.HOUSE, "opencv", 0.65f)
                else -> Triple(PlotKind.PLOT, "opencv", 0.60f)
            }
            prelimKind[p.id] = kind
            features[p.id] = PlotFeatures(
                areaPx = b.area,
                perimeterPx = b.perim,
                meanWidthPx = b.meanWidth,
                compactness = b.compactness,
                adjSmallCells = adjSmall,
                edgeHatchScore = hatch,
                hasHomesteadSymbol = hasHouse,
                source = source,
                confidence = conf,
            )
        }

        // ৪. পুকুরের গা ঘেঁষে থাকা ছোট সরু ঘরগুলোকে "পুকুর পাড়" হিসেবে চিহ্নিত করা
        val pondPlots = plots.filter { prelimKind[it.id] == PlotKind.POND }
        if (pondPlots.isNotEmpty()) {
            for (p in plots) {
                if (prelimKind[p.id] != PlotKind.PLOT && prelimKind[p.id] != PlotKind.STRIP) continue
                if (tflitePreds.containsKey(p.id)) continue
                val b = boxById[p.id] ?: continue
                if (b.area > 3000.0 || b.meanWidth > 20.0) continue
                val nearPond = pondPlots.any { pond ->
                    val pb = boxById[pond.id] ?: return@any false
                    b.area < pb.area * 0.28 && bboxClose(b, pb, margin = 12f) && PlotOps.touches(p.pts, pond.pts)
                }
                if (nearPond) {
                    prelimKind[p.id] = PlotKind.POND_BANK
                    features[p.id]?.let { old ->
                        features[p.id] = old.copy(confidence = 0.72f)
                    }
                }
            }
        }

        val updated = plots.map { p ->
            val k = prelimKind[p.id] ?: p.kind
            if (p.edited) p else p.copy(kind = k)
        }
        return updated to features
    }

    /** একক প্লটের OpenCV বৈশিষ্ট্য (ইউজার ম্যানুয়াল লেবেল করার সময় jsonl-এ সেভ করতে)। */
    fun extractSingleFeatures(plot: Plot, gray: Mat?, textMask: Mat?): PlotFeatures {
        val b = buildBox(plot)
        val hatch = if (gray != null) computeEdgeHatchScore(gray, plot) else 0.0
        val house = if (textMask != null) detectHomesteadSymbol(textMask, plot, b) else false
        return PlotFeatures(
            areaPx = b.area,
            perimeterPx = b.perim,
            meanWidthPx = b.meanWidth,
            compactness = b.compactness,
            adjSmallCells = 0,
            edgeHatchScore = hatch,
            hasHomesteadSymbol = house,
            source = "user",
            confidence = 1f,
        )
    }

    private fun buildBox(p: Plot): BBox {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var perim = 0.0
        val n = p.n
        for (i in 0 until n) {
            val x = p.pts[2 * i]
            val y = p.pts[2 * i + 1]
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
            val j = (i + 1) % n
            perim += hypot((p.pts[2 * j] - x).toDouble(), (p.pts[2 * j + 1] - y).toDouble())
        }
        val area = PlotMeasure.shoelacePx(p.pts)
        val meanWidth = if (perim > 1e-3) 2.0 * area / perim else 0.0
        val compactness = if (perim > 1e-3) (4.0 * PI * area) / (perim * perim) else 0.0
        return BBox(p.id, minX, minY, maxX, maxY, area, perim, meanWidth, compactness)
    }

    private fun bboxClose(a: BBox, b: BBox, margin: Float): Boolean =
        a.minX <= b.maxX + margin && a.maxX >= b.minX - margin &&
            a.minY <= b.maxY + margin && a.maxY >= b.minY - margin

    /**
     * পুকুরের সীমানার ঠিক বাইরে লম্বভাবে থাকা সমান্তরাল হ্যাচ/পাড় দাগের ঘনত্ব মাপে।
     * বাহু ধরে ধরে ৬–১৮ px দূরে পিক্সেলের তীব্রতা বদল (কাদা/কালির transition) গোনে।
     */
    private fun computeEdgeHatchScore(gray: Mat, p: Plot): Double {
        if (gray.empty() || p.n < 3) return 0.0
        val cols = gray.cols()
        val rows = gray.rows()
        val (cx, cy) = PlotMeasure.centroid(p.pts)
        val buf = ByteArray(1)
        var hatchedEdges = 0
        var totalEdges = 0

        for (i in 0 until p.n) {
            val j = (i + 1) % p.n
            val ax = p.pts[2 * i]
            val ay = p.pts[2 * i + 1]
            val bx = p.pts[2 * j]
            val by = p.pts[2 * j + 1]
            val len = hypot((bx - ax).toDouble(), (by - ay).toDouble())
            if (len < 24.0) continue
            totalEdges++

            val dx = ((bx - ax) / len).toFloat()
            val dy = ((by - ay) / len).toFloat()
            // বাইরের দিকের normal
            var nx = -dy
            var ny = dx
            val mx = (ax + bx) * 0.5f
            val my = (ay + by) * 0.5f
            if ((mx + nx - cx) * (mx + nx - cx) + (my + ny - cy) * (my + ny - cy) <
                (mx - cx) * (mx - cx) + (my - cy) * (my - cy)
            ) {
                nx = -nx
                ny = -ny
            }

            val samples = (len / 4.0).toInt().coerceIn(6, 40)
            var transitions = 0
            var prevDark = false
            for (s in 1..samples) {
                val t = s.toFloat() / (samples + 1)
                val px = (ax + (bx - ax) * t + nx * 10f).roundToInt()
                val py = (ay + (by - ay) * t + ny * 10f).roundToInt()
                if (px !in 0 until cols || py !in 0 until rows) continue
                gray.get(py, px, buf)
                val dark = (buf[0].toInt() and 0xFF) < 155
                if (s > 1 && dark != prevDark) transitions++
                prevDark = dark
            }
            if (transitions >= 4) hatchedEdges++
        }
        return if (totalEdges == 0) 0.0 else hatchedEdges.toDouble() / totalEdges.toDouble()
    }

    /**
     * বাড়ি/ভিটার প্লটে থাকা চারকোণা ক্রস/স্বস্তিকা ধরনের ঘন প্রতীক খুঁজতে textMask-এর
     * নিচের/মাঝের অংশের কালি ঘনত্ব ও প্রতিসাম্য পরীক্ষা করে (সাধারণ দাগ সংখ্যার চেয়ে আলাদা)।
     */
    private fun detectHomesteadSymbol(textMask: Mat, p: Plot, b: BBox): Boolean {
        if (textMask.empty()) return false
        val rw = (b.maxX - b.minX).toInt()
        val rh = (b.maxY - b.minY).toInt()
        if (rw < 30 || rh < 34) return false

        val x0 = (b.minX + rw * 0.15f).toInt().coerceIn(0, textMask.cols() - 1)
        val x1 = (b.maxX - rw * 0.15f).toInt().coerceIn(x0 + 1, textMask.cols())
        val y0 = (b.minY + rh * 0.35f).toInt().coerceIn(0, textMask.rows() - 1)
        val y1 = (b.maxY - rh * 0.10f).toInt().coerceIn(y0 + 1, textMask.rows())
        val w = x1 - x0
        val h = y1 - y0
        if (w < 16 || h < 16) return false

        val sub = textMask.submat(Rect(x0, y0, w, h))
        val data = ByteArray(w * h)
        sub.get(0, 0, data)
        sub.release()

        var ink = 0
        var minIx = w; var maxIx = 0; var minIy = h; var maxIy = 0
        val q = IntArray(4)
        for (yy in 0 until h) {
            val rowOff = yy * w
            for (xx in 0 until w) {
                if ((data[rowOff + xx].toInt() and 0xFF) > 127) {
                    ink++
                    if (xx < minIx) minIx = xx
                    if (xx > maxIx) maxIx = xx
                    if (yy < minIy) minIy = yy
                    if (yy > maxIy) maxIy = yy
                    val qx = if (xx < w / 2) 0 else 1
                    val qy = if (yy < h / 2) 0 else 2
                    q[qx + qy]++
                }
            }
        }
        if (ink < 35) return false
        val gw = maxIx - minIx + 1
        val gh = maxIy - minIy + 1
        if (gw < 10 || gh < 10) return false
        val aspect = gw.toDouble() / gh.toDouble()
        val fill = ink.toDouble() / (gw * gh).toDouble()
        val activeQuads = q.count { it > ink * 0.10 }
        // স্বস্তিকা/বাড়ি প্রতীক সাধারণত প্রায় বর্গাকার, ৪ কোয়াড্রেন্টেই কালি থাকে এবং fill ০.১৫–০.৫৫
        return aspect in 0.65..1.55 && fill in 0.14..0.58 && activeQuads >= 3 && abs(gw - gh) <= maxOf(gw, gh) * 0.45
    }
}
