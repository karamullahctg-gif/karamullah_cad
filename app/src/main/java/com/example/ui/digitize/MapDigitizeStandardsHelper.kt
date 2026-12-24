package com.example.ui.digitize

import com.example.model.PointFData
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * International GIS / OGC Simple Features / CAD / CSV compliance helpers
 * exclusively for Map Digitize (`ui/digitize/`).
 */
internal object MapDigitizeStandardsHelper {

    val UTF8_BOM: ByteArray = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    /**
     * Signed polygon area in image Y-down coordinate space.
     * - Positive => CW on screen (which is CW in Y-up? No: Y-down CW == Y-up CCW wait: check below!)
     * Verify: triangle (0,0)->(10,0)->(0,10) in Y-up has cross=+100 (CCW in Y-up).
     * Mapped to Y-down: (0,H)->(10,H)->(0,H-10) has signedAreaYDown = -100 (< 0).
     * Therefore: Y-up CCW (ISO/KML/RFC 7946 outer ring) <=> signedAreaYDown < 0.
     * And Y-up CW (hole / inner ring) <=> signedAreaYDown > 0.
     */
    fun signedAreaYDown(pts: List<PointFData>): Double {
        if (pts.size < 3) return 0.0
        var sum = 0.0
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            sum += pts[i].x.toDouble() * pts[j].y.toDouble() -
                pts[j].x.toDouble() * pts[i].y.toDouble()
        }
        return sum * 0.5
    }

    /** Ensures outer ring is CCW in Y-up CAD / KML / GeoJSON coordinates. */
    fun ensureCcwYUp(pts: List<PointFData>): List<PointFData> {
        if (pts.size < 3) return pts
        return if (signedAreaYDown(pts) > 0.0) pts.reversed() else pts
    }

    /** Ensures inner ring (hole / enclave) is CW in Y-up CAD / KML / GeoJSON coordinates. */
    fun ensureCwYUp(pts: List<PointFData>): List<PointFData> {
        if (pts.size < 3) return pts
        return if (signedAreaYDown(pts) < 0.0) pts.reversed() else pts
    }

    /** Removes consecutive duplicate vertices (including closing duplicate matching index 0). */
    fun removeDuplicateVertices(pts: List<PointFData>, tolPx: Float = 0.05f): List<PointFData> {
        if (pts.isEmpty()) return pts
        val out = ArrayList<PointFData>(pts.size)
        for (p in pts) {
            val prev = out.lastOrNull()
            if (prev == null || hypot(p.x - prev.x, p.y - prev.y) > tolPx) {
                out.add(p)
            }
        }
        while (out.size > 1 && hypot(out.last().x - out.first().x, out.last().y - out.first().y) <= tolPx) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    /** Returns true if a closed ring self-intersects (bowtie / figure-8 / overlapping non-adjacent edges). */
    fun hasSelfIntersection(pts: List<PointFData>): Boolean {
        val n = pts.size
        if (n < 4) return false
        for (i in 0 until n) {
            val a1 = pts[i]
            val a2 = pts[(i + 1) % n]
            for (j in i + 2 until n) {
                // Skip adjacent wrap-around pair (last edge sharing vertex 0 with first edge)
                if (i == 0 && j == n - 1) continue
                val b1 = pts[j]
                val b2 = pts[(j + 1) % n]
                if (segmentsIntersect(a1, a2, b1, b2)) return true
            }
        }
        return false
    }

    /** Validates ring geometry (duplicate cleanup + CCW winding + self-intersection check). */
    fun normalizeAndValidatePlot(plot: DigitizePlot): DigitizePlot {
        val cleaned = removeDuplicateVertices(plot.points)
        val oriented = if (cleaned.size >= 3) ensureCcwYUp(cleaned) else cleaned
        val cleanedHoles = plot.holes
            .map { ensureCwYUp(removeDuplicateVertices(it)) }
            .filter { it.size >= 3 }
        val isInvalid = oriented.size < 3 ||
            abs(signedAreaYDown(oriented)) < 1e-2 ||
            hasSelfIntersection(oriented)
        return if (isInvalid) {
            plot.copy(
                points = oriented,
                holes = cleanedHoles,
                needsReview = true,
                reviewReasonBn = if (plot.reviewReasonBn.contains("ক্রস")) {
                    plot.reviewReasonBn
                } else {
                    "সীমানা নিজেকে ক্রস করেছে — যাচাই করুন"
                },
            )
        } else {
            plot.copy(points = oriented, holes = cleanedHoles)
        }
    }

    /** Clears stale self-intersection warnings once a user fixes a polygon manually. */
    fun revalidateEditedPlot(plot: DigitizePlot): DigitizePlot {
        val cleaned = removeDuplicateVertices(plot.points)
        val oriented = if (cleaned.size >= 3) ensureCcwYUp(cleaned) else cleaned
        val invalid = oriented.size < 3 ||
            abs(signedAreaYDown(oriented)) < 1e-2 ||
            hasSelfIntersection(oriented)
        return if (invalid) {
            plot.copy(
                points = oriented,
                needsReview = true,
                reviewReasonBn = "সীমানা নিজেকে ক্রস করেছে — যাচাই করুন",
            )
        } else {
            val clearedReason = plot.reviewReasonBn.startsWith("সীমানা নিজেকে ক্রস")
            plot.copy(
                points = oriented,
                needsReview = if (clearedReason) false else plot.needsReview,
                reviewReasonBn = if (clearedReason) "" else plot.reviewReasonBn,
            )
        }
    }

    /**
     * Neutralizes spreadsheet formula injection (`=`, `+`, `-`, `@`, `\t`, `\r`)
     * and applies RFC 4180 quote escaping.
     */
    fun csvEscapeSafe(raw: String): String {
        val trimmed = raw.replace("\r", " ").replace("\n", " ")
        val first = trimmed.firstOrNull()
        val formulaSafe = if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t') {
            "'$trimmed"
        } else {
            trimmed
        }
        return "\"${formulaSafe.replace("\"", "\"\"")}\""
    }

    /** Concatenates UTF-8 BOM + text bytes so Windows Excel renders Bengali cleanly. */
    fun toUtf8WithBom(text: String): ByteArray {
        val body = text.toByteArray(Charsets.UTF_8)
        val out = ByteArray(UTF8_BOM.size + body.size)
        System.arraycopy(UTF8_BOM, 0, out, 0, UTF8_BOM.size)
        System.arraycopy(body, 0, out, UTF8_BOM.size, body.size)
        return out
    }

    private fun segmentsIntersect(a: PointFData, b: PointFData, c: PointFData, d: PointFData): Boolean {
        val eps = 1e-5
        val abMinX = min(a.x, b.x) - eps
        val abMaxX = max(a.x, b.x) + eps
        val cdMinX = min(c.x, d.x) - eps
        val cdMaxX = max(c.x, d.x) + eps
        if (abMaxX < cdMinX || cdMaxX < abMinX) return false
        val abMinY = min(a.y, b.y) - eps
        val abMaxY = max(a.y, b.y) + eps
        val cdMinY = min(c.y, d.y) - eps
        val cdMaxY = max(c.y, d.y) + eps
        if (abMaxY < cdMinY || cdMaxY < abMinY) return false

        val o1 = orientation(a, b, c)
        val o2 = orientation(a, b, d)
        val o3 = orientation(c, d, a)
        val o4 = orientation(c, d, b)

        if (o1 * o2 < 0.0 && o3 * o4 < 0.0) return true
        if (abs(o1) <= eps && onSegment(a, b, c, eps)) return true
        if (abs(o2) <= eps && onSegment(a, b, d, eps)) return true
        if (abs(o3) <= eps && onSegment(c, d, a, eps)) return true
        if (abs(o4) <= eps && onSegment(c, d, b, eps)) return true
        return false
    }

    private fun orientation(p: PointFData, q: PointFData, r: PointFData): Double =
        (q.x - p.x).toDouble() * (r.y - p.y).toDouble() -
            (q.y - p.y).toDouble() * (r.x - p.x).toDouble()

    /** Normalizes Bengali digits (০-৯) to ASCII digits (0-9) for consistent comparisons & CAD exports. */
    fun toAsciiDigits(text: String): String = buildString(text.length) {
        for (ch in text) {
            append(if (ch in '০'..'৯') ('0' + (ch - '০')) else ch)
        }
    }

    /** Returns any other plots whose trimmed normalized plot number matches [candidateNumber]. */
    fun findDuplicatePlotNumberOwners(
        plots: List<DigitizePlot>,
        excludePlotId: String,
        candidateNumber: String,
    ): List<DigitizePlot> {
        val norm = toAsciiDigits(candidateNumber.trim())
        if (norm.isEmpty()) return emptyList()
        return plots.filter { p ->
            p.id != excludePlotId &&
                p.plotNumber.isNotBlank() &&
                toAsciiDigits(p.plotNumber.trim()) == norm
        }
    }

    private fun onSegment(a: PointFData, b: PointFData, p: PointFData, eps: Double): Boolean =
        p.x >= min(a.x, b.x) - eps && p.x <= max(a.x, b.x) + eps &&
            p.y >= min(a.y, b.y) - eps && p.y <= max(a.y, b.y) + eps
}
