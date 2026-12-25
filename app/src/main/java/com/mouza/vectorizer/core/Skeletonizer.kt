package com.mouza.vectorizer.core

/**
 * Zhang–Suen থিনিং: মোটা রেখাকে ১ পিক্সেল চওড়া "কঙ্কাল"-এ নামায়।
 * img: 0/1 মান, row-major, w×h। ইন-প্লেস পরিবর্তন হয়।
 * শুধু ফোরগ্রাউন্ড পিক্সেলের তালিকা ধরে কাজ করে, তাই বড় ছবিতেও দ্রুত।
 */
object Skeletonizer {

    fun thin(img: ByteArray, w: Int, h: Int, progress: ((Int) -> Unit)? = null) {
        // কিনারার পিক্সেল খালি করা, যাতে প্রতিবেশী দেখার সময় সীমা পার না হয়
        for (x in 0 until w) { img[x] = 0; img[(h - 1) * w + x] = 0 }
        for (y in 0 until h) { img[y * w] = 0; img[y * w + w - 1] = 0 }

        var fg = IntArray(1024); var n = 0
        for (i in img.indices) if (img[i].toInt() != 0) {
            if (n == fg.size) fg = fg.copyOf(n * 2)
            fg[n++] = i
        }
        val del = IntArray(n)
        var iter = 0
        while (true) {
            var changed = false
            for (step in 0..1) {
                var cnt = 0
                for (k in 0 until n) {
                    val i = fg[k]
                    if (img[i].toInt() == 0) continue
                    val p2 = img[i - w].toInt(); val p3 = img[i - w + 1].toInt()
                    val p4 = img[i + 1].toInt(); val p5 = img[i + w + 1].toInt()
                    val p6 = img[i + w].toInt(); val p7 = img[i + w - 1].toInt()
                    val p8 = img[i - 1].toInt(); val p9 = img[i - w - 1].toInt()
                    val b = p2 + p3 + p4 + p5 + p6 + p7 + p8 + p9
                    if (b < 2 || b > 6) continue
                    var a = 0
                    if (p2 == 0 && p3 == 1) a++; if (p3 == 0 && p4 == 1) a++
                    if (p4 == 0 && p5 == 1) a++; if (p5 == 0 && p6 == 1) a++
                    if (p6 == 0 && p7 == 1) a++; if (p7 == 0 && p8 == 1) a++
                    if (p8 == 0 && p9 == 1) a++; if (p9 == 0 && p2 == 1) a++
                    if (a != 1) continue
                    if (step == 0) {
                        if (p2 * p4 * p6 != 0 || p4 * p6 * p8 != 0) continue
                    } else {
                        if (p2 * p4 * p8 != 0 || p2 * p6 * p8 != 0) continue
                    }
                    del[cnt++] = i
                }
                for (k in 0 until cnt) img[del[k]] = 0
                if (cnt > 0) changed = true
            }
            // মুছে যাওয়া পিক্সেল তালিকা থেকে বাদ
            var m = 0
            for (k in 0 until n) if (img[fg[k]].toInt() != 0) fg[m++] = fg[k]
            n = m
            progress?.invoke(++iter)
            if (!changed) break
        }
        removeStaircase(img, w, fg, n)
    }

    /**
     * Zhang–Suen-এর পর তির্যক রেখায় "সিঁড়ি"-র কোণার পিক্সেল থেকে যায় (যেমন N ও E দুই প্রতিবেশী,
     * যারা নিজেরাও তির্যকভাবে যুক্ত)। এগুলো না সরালে প্রতিটি কোণায় ভুয়া সংযোগস্থল তৈরি হয়
     * এবং রেখা শত শত টুকরোয় ভাঙে। সংযোগ না ভেঙে এমন পিক্সেল মুছে ফেলা হয়।
     */
    private fun removeStaircase(img: ByteArray, w: Int, fg: IntArray, n: Int) {
        for (k in 0 until n) {
            val i = fg[k]
            if (img[i].toInt() == 0) continue
            val p2 = img[i - w].toInt(); val p3 = img[i - w + 1].toInt()
            val p4 = img[i + 1].toInt(); val p5 = img[i + w + 1].toInt()
            val p6 = img[i + w].toInt(); val p7 = img[i + w - 1].toInt()
            val p8 = img[i - 1].toInt(); val p9 = img[i - w - 1].toInt()
            // N-E কোণা: N ও E আছে, বিপরীত দিকের (S, W, SW) কিছু নেই
            val ne = p2 == 1 && p4 == 1 && p6 == 0 && p7 == 0 && p8 == 0
            val es = p4 == 1 && p6 == 1 && p8 == 0 && p9 == 0 && p2 == 0
            val sw = p6 == 1 && p8 == 1 && p2 == 0 && p3 == 0 && p4 == 0
            val wn = p8 == 1 && p2 == 1 && p4 == 0 && p5 == 0 && p6 == 0
            if (ne || es || sw || wn) img[i] = 0
        }
    }
}
