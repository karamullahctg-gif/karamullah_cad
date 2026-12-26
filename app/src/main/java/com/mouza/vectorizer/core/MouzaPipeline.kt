package com.mouza.vectorizer.core

import android.content.Context
import android.net.Uri
import com.mouza.vectorizer.ocr.DagValidator
import com.mouza.vectorizer.ocr.DigitRecognizer
import com.mouza.vectorizer.training.HardNegativeMiner
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * পুরো প্রক্রিয়া এক জায়গায়:
 *  0. ছবি/PDF লোড (কাজের রেজোলিউশনে)
 *  1. কালি আলাদা (Lab + পটভূমি অনুপাত + নীল কালি বাদ)
 *  2. রেখা বনাম লেখা ভাগ (connected components)
 *  3. রেখা → স্কেলেটন → পলিলাইন → জোড়া → সরলীকরণ → ROI ফিল্টার
 *  4. লেখা → কনট্যুর (ভেক্টর আকৃতি)
 *  5. লেখা → শব্দ-বক্স → অঙ্ক আলাদা → TFLite দিয়ে দাগ নম্বর পড়া
 *  5খ. দাগ নম্বরের যৌক্তিক যাচাই (DagValidator)
 *  ★ স্কেলেটনের আগে কঠিন নেগেটিভ সংগ্রহ (প্রশিক্ষণ ডেটার জন্য, HardNegativeMiner)
 *  6. ভেক্টর রেখা → বদ্ধ অংশ → প্লট বহুভুজ → বাহু, কর্ণ, ক্ষেত্রফল
 */
class MouzaPipeline(private val ctx: Context) {

    class Output(val result: MapResult, val textMask: Mat, val gray: Mat, val negatives: HardNegativeMiner.Result?)

    fun run(
        uri: Uri, cfg: PipelineConfig,
        confirmThreshold: Float? = null, maxDag: Int? = null, mineNegatives: Boolean = true,
        onPreview: (android.graphics.Bitmap) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        progress: (String, Float) -> Unit,
    ): Output {
        fun check() { if (isCancelled()) throw kotlinx.coroutines.CancellationException("বাতিল করা হয়েছে") }

        progress("নকশা খোলা হচ্ছে…", 0.02f)
        val loaded = ImageLoader.load(ctx, uri, cfg.workLongSide)
        check()
        val bgr = loaded.bgr
        val w = bgr.cols(); val h = bgr.rows()
        val pageWidthMm = loaded.pageWidthMm ?: cfg.pageWidthMm
        val mmPerPx = pageWidthMm / w

        // প্রসেসিং অ্যানিমেশন ও আগে-পরে তুলনার জন্য রঙিন ছোট কপি
        runCatching {
            val maxSide = 2000.0
            val s = minOf(1.0, maxSide / maxOf(w, h))
            val small = Mat()
            if (s < 1.0) {
                Imgproc.resize(bgr, small, org.opencv.core.Size(w * s, h * s), 0.0, 0.0, Imgproc.INTER_AREA)
            } else {
                bgr.copyTo(small)
            }
            val rgba = Mat()
            Imgproc.cvtColor(small, rgba, Imgproc.COLOR_BGR2RGBA)
            small.release()
            val bmp = android.graphics.Bitmap.createBitmap(rgba.cols(), rgba.rows(), android.graphics.Bitmap.Config.ARGB_8888)
            org.opencv.android.Utils.matToBitmap(rgba, bmp)
            rgba.release()
            onPreview(bmp)
        }

        progress("কাগজ থেকে কালি আলাদা করা হচ্ছে…", 0.08f)
        val seg = InkSegmenter(cfg)
        val ink = seg.inkMask(bgr)
        val gray = Mat(); Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
        bgr.release()
        check()

        progress("রেখা ও লেখা ভাগ করা হচ্ছে…", 0.18f)
        val masks = seg.split(ink); ink.release()
        check()

        // রেখা পাতলা হওয়ার আগেই কঠিন নেগেটিভ নেওয়া হয় (মডেল মোটা রেখার টুকরোই দেখে)
        val boxes = TextExtractor.wordBoxes(masks.text, cfg)
        val negatives = if (mineNegatives) {
            progress("প্রশিক্ষণের জন্য কঠিন নেগেটিভ সংগ্রহ…", 0.22f)
            HardNegativeMiner.mine(masks.lines, masks.text, boxes, cfg, tag = System.currentTimeMillis().toString(36))
        } else null
        check()

        progress("লাইন খোঁজা হচ্ছে…", 0.25f)
        Skeletonizer.thin(masks.lines, w, h) { it ->
            check()
            progress("লাইন খোঁজা হচ্ছে… ধাপ $it", (0.25f + it * 0.03f).coerceAtMost(0.45f))
        }

        progress("ভেক্টর রেখায় রূপান্তর হচ্ছে…", 0.48f)
        val raw = SkeletonTracer.trace(masks.lines, w, h, cfg.spurMinLen, cfg.traceSimplify)
        check()
        progress("রেখা জোড়া ও টপোলজি পরিষ্কার হচ্ছে (${raw.size}টি টুকরো)…", 0.58f)
        val merged = Geometry.mergeLines(raw)
            .map { Geometry.simplify(it, cfg.mergeSimplify) }
            .filter { Geometry.insideFraction(it, w, h, cfg.roi) }
        val topo = LineTopology.clean(merged)
        val bridged = MapCleanup.bridge(topo)
        val cleaned = MapCleanup.mainNetworks(LineTopology.clean(bridged))
        val lines = cleaned.map { Polyline(it) }
        check()

        progress("দাগ নম্বরের আকৃতি বের করা হচ্ছে…", 0.66f)
        val shapes = TextExtractor.contours(masks.text, cfg)
        check()

        val nearLine = MapCleanup.nearMask(lines, reach = 100)
        val mapBoxes = boxes.filter { nearLine(it.cx, it.cy) }
        val ocrBoxes = if (mapBoxes.isNotEmpty()) mapBoxes else boxes
        progress("দাগ নম্বর পড়া হচ্ছে (${ocrBoxes.size}টি বক্স)…", 0.72f)
        val dags = ArrayList<DagNumber>()
        var threshold = 0.90f
        DigitRecognizer(ctx, confirmOverride = confirmThreshold).use { rec ->
            threshold = rec.confirmThreshold
            ocrBoxes.forEachIndexed { i, b ->
                if (i % 25 == 0) check()
                rec.read(masks.text, b)?.let { dags.add(it) }
                if (i % 100 == 0) progress("দাগ নম্বর পড়া হচ্ছে… ${i}/${ocrBoxes.size}", 0.72f + 0.24f * i / ocrBoxes.size)
            }
        }
        check()
        progress("দাগ নম্বরের নিয়ম যাচাই…", 0.96f)
        val checked = DagValidator.validate(dags, maxDag, threshold).first
        progress("প্লট শনাক্ত ও মাপা হচ্ছে…", 0.96f)
        val rawPlots = PlotExtractor.extract(lines, w, h, checked)
        progress("পুকুর, বাড়ি ও রাস্তা আলাদা করা হচ্ছে…", 0.985f)
        val (plots, _) = PlotClassifier.classifyAll(ctx, rawPlots, gray, masks.text)
        val pondCount = plots.count { it.kind == PlotKind.POND }
        val houseCount = plots.count { it.kind == PlotKind.HOUSE }
        progress("সম্পন্ন: ${plots.size}টি প্লট (পুকুর $pondCount, বাড়ি $houseCount)", 1f)
        return Output(MapResult(w, h, mmPerPx, lines, shapes, checked, plots), masks.text, gray, negatives)
    }
}
