package com.example.ui.planning

import com.example.model.toBengaliDigits
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Helper object for polygon synthesis from side lengths, templates, and mitered road strips.
 * Delegated to by [PlotGeometryEngine] so public callers stay unchanged.
 */
internal object PlotShapeBuilder {

    fun buildPolygonFromSidesDetailed(
        sides: List<Double>,
        label: String,
        diagonalFt: Double? = null,
        offsetX: Double = 0.0,
        offsetY: Double = 0.0,
    ): SideDesignResult {
        val clean = sides.filter { it > 0.0 }
        if (clean.size < 3) {
            return SideDesignResult(null, messageBn = "কমপক্ষে ৩টি সঠিক বাহুর মাপ দিন")
        }
        val maxSide = clean.maxOrNull() ?: 0.0
        val restSum = clean.sum() - maxSide
        if (maxSide >= restSum - 1e-4) {
            return SideDesignResult(
                null,
                messageBn = "একটি বাহু (${toBengaliDigits("%.1f".format(maxSide))}') বাকি বাহুগুলোর যোগফলের চেয়ে ছোট হতে হবে",
            )
        }

        val pts: List<PlanningPoint>
        var isApprox = false
        var note = "বাহু দিয়ে তৈরি (নিখুঁত)"

        when (clean.size) {
            3 -> {
                val (a, b, c) = clean
                val cosA = ((a * a + c * c - b * b) / (2.0 * a * c)).coerceIn(-1.0, 1.0)
                val sinA = sqrt((1.0 - cosA * cosA).coerceAtLeast(0.0))
                pts = listOf(
                    PlanningPoint(0.0, 0.0),
                    PlanningPoint(a, 0.0),
                    PlanningPoint(c * cosA, c * sinA),
                )
                note = "ত্রিভুজ (হিরোন সূত্র — নিখুঁত)"
            }
            4 -> {
                val (ab, bc, cd, da) = clean
                if (diagonalFt != null && diagonalFt > 0.0) {
                    val d = diagonalFt
                    if (ab + bc <= d || ab + d <= bc || bc + d <= ab) {
                        return SideDesignResult(null, messageBn = "কর্ণ (${toBengaliDigits("%.1f".format(d))}') প্রথম দুই বাহুর সাথে ত্রিভুজ গঠন করতে পারে না")
                    }
                    if (cd + da <= d || cd + d <= da || da + d <= cd) {
                        return SideDesignResult(null, messageBn = "কর্ণ (${toBengaliDigits("%.1f".format(d))}') শেষ দুই বাহুর সাথে ত্রিভুজ গঠন করতে পারে না")
                    }
                    val cosAngleB = ((ab * ab + bc * bc - d * d) / (2.0 * ab * bc)).coerceIn(-1.0, 1.0)
                    val sinAngleB = sqrt((1.0 - cosAngleB * cosAngleB).coerceAtLeast(0.0))
                    val pA = PlanningPoint(0.0, 0.0)
                    val pB = PlanningPoint(ab, 0.0)
                    val pC = PlanningPoint(ab - bc * cosAngleB, bc * sinAngleB)
                    val ux = pC.x / d
                    val uy = pC.y / d
                    val proj = (da * da + d * d - cd * cd) / (2.0 * d)
                    val h = sqrt((da * da - proj * proj).coerceAtLeast(0.0))
                    val nx = -uy
                    val ny = ux
                    val pD1 = PlanningPoint(pA.x + ux * proj + nx * h, pA.y + uy * proj + ny * h)
                    val pD2 = PlanningPoint(pA.x + ux * proj - nx * h, pA.y + uy * proj - ny * h)
                    val sideCheck1 = (pB.x - pA.x) * (pC.y - pA.y) - (pB.y - pA.y) * (pC.x - pA.x)
                    val dSide1 = (pD1.x - pA.x) * (pC.y - pA.y) - (pD1.y - pA.y) * (pC.x - pA.x)
                    val pD = if (sideCheck1 * dSide1 < 0) pD1 else pD2
                    pts = listOf(pA, pB, pC, pD)
                    note = "৪-বাহু (কর্ণ ${toBengaliDigits("%.1f".format(d))}' — নিখুঁত)"
                } else {
                    val cyclic = solveCyclicPolygon(clean)
                        ?: return SideDesignResult(null, messageBn = "এই ৪টি বাহু দিয়ে আবদ্ধ আকৃতি তৈরি সম্ভব নয়")
                    pts = cyclic
                    isApprox = true
                    note = "৪-বাহু (কর্ণ ছাড়া সর্বোচ্চ ক্ষেত্রফল)"
                }
            }
            else -> {
                val cyclic = solveCyclicPolygon(clean)
                    ?: return SideDesignResult(null, messageBn = "এই বাহুগুলো দিয়ে বৃত্তস্থ আকৃতি সমাধান করা যায়নি")
                pts = cyclic
                isApprox = true
                note = "${toBengaliDigits(clean.size)}-বাহু (বৃত্তস্থ নিখুঁত কর্ড)"
            }
        }

        val c = PlotGeometryEngine.centroid(pts)
        val centered = PlotGeometryEngine.ensureConsistentWinding(
            pts.map { PlanningPoint(it.x - c.x + offsetX, it.y - c.y + offsetY) }
        )
        val palette = PLANNING_FILL_PALETTE[1]
        val plot = PlanningPlot(
            label = label.ifBlank { "নতুন প্লট" },
            subLabel = note,
            colorArgb = palette.first,
            strokeArgb = palette.second,
            points = centered,
        )
        return SideDesignResult(
            plot = plot,
            isApproximate = isApprox,
            messageBn = if (isApprox && clean.size == 4) {
                "‘${plot.label}’ তৈরি হয়েছে (সর্বোচ্চ ক্ষেত্রফল ধরে — আসল জমির জন্য কর্ণ দিলে ১০০% নিখুঁত হবে)"
            } else {
                "‘${plot.label}’ নিখুঁতভাবে তৈরি হয়েছে"
            },
        )
    }

    private fun solveCyclicPolygon(sides: List<Double>): List<PlanningPoint>? {
        val maxSide = sides.maxOrNull() ?: return null
        val rMin = maxSide * 0.5 + 1e-7

        fun angleSumInside(r: Double): Double =
            sides.sumOf { 2.0 * asin((it / (2.0 * r)).coerceIn(-1.0, 1.0)) }

        val sumAtMin = angleSumInside(rMin)
        val rSolved: Double
        val maxIdx = sides.indexOfFirst { it == maxSide }

        if (sumAtMin >= 2.0 * PI) {
            var lo = rMin
            var hi = rMin * 2.0
            while (angleSumInside(hi) > 2.0 * PI && hi < 1e9) hi *= 2.0
            repeat(60) {
                val mid = (lo + hi) * 0.5
                if (angleSumInside(mid) > 2.0 * PI) lo = mid else hi = mid
            }
            rSolved = (lo + hi) * 0.5
            var theta = -PI * 0.5
            return sides.map { s ->
                val p = PlanningPoint(cos(theta) * rSolved, sin(theta) * rSolved)
                theta += 2.0 * asin((s / (2.0 * rSolved)).coerceIn(-1.0, 1.0))
                p
            }
        } else {
            fun diffOutside(r: Double): Double {
                val others = sides.withIndex().filter { it.index != maxIdx }.sumOf {
                    2.0 * asin((it.value / (2.0 * r)).coerceIn(-1.0, 1.0))
                }
                val big = 2.0 * asin((maxSide / (2.0 * r)).coerceIn(-1.0, 1.0))
                return others - big
            }
            var lo = rMin
            var hi = rMin * 2.0
            if (diffOutside(lo) < 0.0) return null
            while (diffOutside(hi) > 0.0 && hi < 1e9) hi *= 2.0
            repeat(60) {
                val mid = (lo + hi) * 0.5
                if (diffOutside(mid) > 0.0) lo = mid else hi = mid
            }
            rSolved = (lo + hi) * 0.5
            var theta = 0.0
            val out = MutableList(sides.size) { PlanningPoint(0.0, 0.0) }
            val order = (1 until sides.size).map { (maxIdx + it) % sides.size }
            out[maxIdx] = PlanningPoint(cos(theta) * rSolved, sin(theta) * rSolved)
            for (edgeIdx in order) {
                val s = sides[edgeIdx]
                theta += 2.0 * asin((s / (2.0 * rSolved)).coerceIn(-1.0, 1.0))
                val nextVert = (edgeIdx + 1) % sides.size
                out[nextVert] = PlanningPoint(cos(theta) * rSolved, sin(theta) * rSolved)
            }
            return out
        }
    }

    fun buildTemplate(template: PlotTemplate, plotNumber: Int, offsetX: Double, offsetY: Double): PlanningPlot {
        val label = if (template == PlotTemplate.ROAD) "রাস্তা ${toBengaliDigits(plotNumber)}" else "প্লট ${toBengaliDigits(plotNumber)}"
        val palette = if (template == PlotTemplate.ROAD) {
            ROAD_FILL_COLOR to ROAD_STROKE_COLOR
        } else {
            PLANNING_FILL_PALETTE[(plotNumber - 1) % PLANNING_FILL_PALETTE.size]
        }
        val rawPts = when (template) {
            PlotTemplate.RECTANGLE -> listOf(
                PlanningPoint(-15.0, -20.0), PlanningPoint(15.0, -20.0),
                PlanningPoint(15.0, 20.0), PlanningPoint(-15.0, 20.0),
            )
            PlotTemplate.SQUARE -> listOf(
                PlanningPoint(-15.0, -15.0), PlanningPoint(15.0, -15.0),
                PlanningPoint(15.0, 15.0), PlanningPoint(-15.0, 15.0),
            )
            PlotTemplate.ROAD -> listOf(
                PlanningPoint(-25.0, -5.0), PlanningPoint(25.0, -5.0),
                PlanningPoint(25.0, 5.0), PlanningPoint(-25.0, 5.0),
            )
            PlotTemplate.L_SHAPE -> listOf(
                PlanningPoint(-20.0, -20.0), PlanningPoint(0.0, -20.0),
                PlanningPoint(0.0, 0.0), PlanningPoint(20.0, 0.0),
                PlanningPoint(20.0, 20.0), PlanningPoint(-20.0, 20.0),
            )
            PlotTemplate.TRIANGLE -> listOf(
                PlanningPoint(0.0, -20.0), PlanningPoint(22.0, 16.0), PlanningPoint(-22.0, 16.0),
            )
            PlotTemplate.PENTAGON -> List(5) { i ->
                val a = -PI * 0.5 + i * (2.0 * PI / 5.0)
                PlanningPoint(cos(a) * 20.0, sin(a) * 20.0)
            }
        }
        return PlanningPlot(
            label = label,
            subLabel = template.titleBn,
            colorArgb = palette.first,
            strokeArgb = palette.second,
            points = PlotGeometryEngine.ensureConsistentWinding(rawPts.map { PlanningPoint(it.x + offsetX, it.y + offsetY) }),
            isRoad = template == PlotTemplate.ROAD,
        )
    }

    fun buildRoadStripFromPolyline(points: List<PlanningPoint>, widthFt: Double = 8.0, label: String): PlanningPlot? {
        if (points.size < 2) return null
        val hw = widthFt * 0.5
        val left = mutableListOf<PlanningPoint>()
        val right = mutableListOf<PlanningPoint>()

        fun segNormal(a: PlanningPoint, b: PlanningPoint): Pair<Double, Double> {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy).coerceAtLeast(1e-6)
            return (-dy / len) to (dx / len)
        }

        for (i in points.indices) {
            val offsetVec = when (i) {
                0 -> {
                    val (nx, ny) = segNormal(points[0], points[1])
                    (nx * hw) to (ny * hw)
                }
                points.lastIndex -> {
                    val (nx, ny) = segNormal(points[i - 1], points[i])
                    (nx * hw) to (ny * hw)
                }
                else -> {
                    val (n1x, n1y) = segNormal(points[i - 1], points[i])
                    val (n2x, n2y) = segNormal(points[i], points[i + 1])
                    val bx = n1x + n2x
                    val by = n1y + n2y
                    val blen = hypot(bx, by)
                    if (blen < 1e-4) {
                        (n1x * hw) to (n1y * hw)
                    } else {
                        val ux = bx / blen
                        val uy = by / blen
                        val denom = (ux * n1x + uy * n1y).coerceAtLeast(0.45)
                        val miter = min(hw / denom, hw * 2.2)
                        (ux * miter) to (uy * miter)
                    }
                }
            }
            left.add(PlanningPoint(points[i].x + offsetVec.first, points[i].y + offsetVec.second))
            right.add(PlanningPoint(points[i].x - offsetVec.first, points[i].y - offsetVec.second))
        }

        return PlanningPlot(
            label = label,
            subLabel = "প্রস্তাবিত রাস্তা (${toBengaliDigits("%.0f".format(widthFt))}')",
            colorArgb = ROAD_FILL_COLOR,
            strokeArgb = ROAD_STROKE_COLOR,
            points = PlotGeometryEngine.ensureConsistentWinding(left + right.reversed()),
            isRoad = true,
        )
    }
}
