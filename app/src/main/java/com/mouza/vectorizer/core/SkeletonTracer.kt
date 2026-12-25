package com.mouza.vectorizer.core

/**
 * ১-পিক্সেল কঙ্কালকে গ্রাফ হিসেবে ধরে পলিলাইন বের করে।
 * নোড = যে পিক্সেলের প্রতিবেশী সংখ্যা ২ নয় (প্রান্তবিন্দু বা সংযোগস্থল)।
 * প্রতিটি নোড থেকে ২-প্রতিবেশী পিক্সেল ধরে হেঁটে পরের নোড পর্যন্ত একটি রেখা।
 */
object SkeletonTracer {

    fun trace(sk: ByteArray, w: Int, h: Int, spurMinLen: Double, simplifyTol: Double): List<FloatArray> {
        val offs = intArrayOf(-w - 1, -w, -w + 1, -1, 1, w - 1, w, w + 1)
        // কিনারা খালি (Skeletonizer আগেই করেছে, তবু নিরাপত্তার জন্য)
        for (x in 0 until w) { sk[x] = 0; sk[(h - 1) * w + x] = 0 }
        for (y in 0 until h) { sk[y * w] = 0; sk[y * w + w - 1] = 0 }

        val deg = ByteArray(sk.size)
        val fgList = ArrayList<Int>()
        for (i in sk.indices) if (sk[i].toInt() != 0) {
            var d = 0
            for (o in offs) if (sk[i + o].toInt() != 0) d++
            deg[i] = d.toByte(); fgList.add(i)
        }
        val visited = BooleanArray(sk.size)
        val paths = ArrayList<IntArray>()
        val buf = IntArrayList()

        fun walk(s: Int, first: Int): IntArray {
            buf.clear(); buf.add(s); buf.add(first)
            visited[first] = true
            var prev = s; var cur = first
            while (true) {
                var nxt = -1
                for (o in offs) {
                    val q = cur + o
                    if (sk[q].toInt() != 0 && q != prev) { nxt = q; break }
                }
                if (nxt < 0) break
                buf.add(nxt)
                if (deg[nxt].toInt() != 2) break      // নোডে পৌঁছেছি
                if (visited[nxt]) break               // লুপ বন্ধ হলো
                visited[nxt] = true
                prev = cur; cur = nxt
            }
            return buf.toArray()
        }

        // ১) নোড থেকে শুরু হওয়া রেখা
        for (i in fgList) {
            if (deg[i].toInt() == 2) continue
            for (o in offs) {
                val q = i + o
                if (sk[q].toInt() == 0) continue
                if (deg[q].toInt() != 2) {
                    if (i < q) paths.add(intArrayOf(i, q))  // দুই নোড পাশাপাশি
                } else if (!visited[q]) {
                    paths.add(walk(i, q))
                }
            }
        }
        // ২) নোডবিহীন বদ্ধ লুপ (যেমন পুকুরের সীমানা)
        for (i in fgList) {
            if (deg[i].toInt() != 2 || visited[i]) continue
            visited[i] = true
            for (o in offs) {
                val q = i + o
                if (sk[q].toInt() != 0 && !visited[q]) { paths.add(walk(i, q)); break }
            }
        }

        val out = ArrayList<FloatArray>(paths.size)
        for (p in paths) {
            if (p.size < 2) continue
            val xy = FloatArray(p.size * 2)
            for (k in p.indices) { xy[2 * k] = (p[k] % w).toFloat(); xy[2 * k + 1] = (p[k] / w).toFloat() }
            val openEnd = deg[p[0]].toInt() == 1 || deg[p[p.size - 1]].toInt() == 1
            if (openEnd && Geometry.length(xy) < spurMinLen) continue   // ছোট শাখা/কাঁটা বাদ
            out.add(Geometry.simplify(xy, simplifyTol))
        }
        return out
    }
}

/** বক্সিং ছাড়া Int তালিকা। */
class IntArrayList(cap: Int = 256) {
    private var a = IntArray(cap); var size = 0; private set
    fun add(v: Int) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = v }
    fun clear() { size = 0 }
    fun toArray(): IntArray = a.copyOf(size)
}
