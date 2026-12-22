package com.example.ui.surveytools

import com.example.model.toBengaliDigits
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Pure Kotlin double-precision land survey math engine:
 * - Heron triangle area, Base-Height area, Quad Average & Diagonal area
 * - Angle & closure accuracy check for Exact Quad
 * - Auto-diagonal calculation for rectangular / parallelogram plots
 * - Ratio, fraction/equal, road-deduction & frontage division
 * - Bidirectional Bangladeshi Ana-Gonda-Kora-Kranti-Til <-> Decimal conversion
 */
object SurveyMathEngine {

    const val TOTAL_TIL_IN_TAKA = 76800.0
    const val SQFT_PER_DECIMAL = 435.6
    const val SQFT_PER_KATHA = 720.0
    const val SQFT_PER_BIGHA = 14400.0
    const val SQFT_PER_ACRE = 43560.0
    const val SQFT_PER_SQM = 10.7639104

    data class TriangleResult(val valid: Boolean, val sqFeet: Double, val errorBn: String? = null)

    data class QuadCheckResult(
        val valid: Boolean,
        val diagSqFeet: Double,
        val avgSqFeet: Double,
        val diffSqFeet: Double,
        val diffPercent: Double,
        val angleDegA: Double,
        val angleDegC: Double,
        val isRightAngled: Boolean,
        val errorBn: String? = null,
    )

    data class AutoDiagonalResult(
        val valid: Boolean,
        val sqFeet: Double,
        val diagAC: Double,
        val diagBD: Double,
        val diagDiffFt: Double,
        val avgLength: Double,
        val avgWidth: Double,
        val isSquareCorner: Boolean,
    )

    data class DivisionRowResult(
        val name: String,
        val shareLabel: String,
        val fraction: Double,
        val sqFeet: Double,
        val decimal: Double,
        val katha: Double,
        val frontageFt: Double = 0.0,
    )

    fun heronTriangle(a: Double, b: Double, c: Double): TriangleResult {
        if (a <= 0.0 || b <= 0.0 || c <= 0.0) return TriangleResult(false, 0.0)
        if (a + b <= c + 1e-6 || a + c <= b + 1e-6 || b + c <= a + 1e-6) {
            return TriangleResult(
                valid = false,
                sqFeet = 0.0,
                errorBn = "এই ৩টি বাহু দিয়ে ত্রিভুজ গঠন সম্ভব নয় (যে কোনো ২ বাহুর যোগফল ৩য় বাহুর চেয়ে বড় হতে হবে)",
            )
        }
        val s = (a + b + c) * 0.5
        val rad = (s * (s - a) * (s - b) * (s - c)).coerceAtLeast(0.0)
        return TriangleResult(true, sqrt(rad))
    }

    fun baseHeightTriangle(base: Double, height: Double): TriangleResult {
        if (base <= 0.0 || height <= 0.0) return TriangleResult(false, 0.0)
        return TriangleResult(true, 0.5 * base * height)
    }

    fun quadAverageArea(north: Double, south: Double, east: Double, west: Double): Double {
        if (north <= 0.0 || south <= 0.0 || east <= 0.0 || west <= 0.0) return 0.0
        return ((north + south) * 0.5) * ((east + west) * 0.5)
    }

    /**
     * Exact quadrilateral split by diagonal between NW (north/west) and SE (south/east) corners.
     */
    fun quadWithDiagonal(north: Double, east: Double, south: Double, west: Double, diag: Double): QuadCheckResult {
        val avg = quadAverageArea(north, east, south, west)
        if (north <= 0.0 || east <= 0.0 || south <= 0.0 || west <= 0.0 || diag <= 0.0) {
            return QuadCheckResult(false, 0.0, avg, 0.0, 0.0, 0.0, 0.0, false)
        }
        val t1 = heronTriangle(north, east, diag)
        val t2 = heronTriangle(south, west, diag)
        if (!t1.valid || !t2.valid) {
            return QuadCheckResult(
                valid = false,
                diagSqFeet = 0.0,
                avgSqFeet = avg,
                diffSqFeet = 0.0,
                diffPercent = 0.0,
                angleDegA = 0.0,
                angleDegC = 0.0,
                isRightAngled = false,
                errorBn = "কর্ণের দৈর্ঘ্য বাহুগুলোর সাথে মিলছে না — সঠিক কর্ণ দিন",
            )
        }
        val total = t1.sqFeet + t2.sqFeet
        val diff = abs(total - avg)
        val diffPct = if (total > 0.0) (diff / total) * 100.0 else 0.0
        val angleNE = lawOfCosinesAngleDeg(north, east, diag)
        val angleSW = lawOfCosinesAngleDeg(south, west, diag)
        val rightOk = abs(angleNE - 90.0) <= 2.5 && abs(angleSW - 90.0) <= 2.5
        return QuadCheckResult(true, total, avg, diff, diffPct, angleNE, angleSW, rightOk)
    }

    fun autoDiagonal(north: Double, south: Double, east: Double, west: Double): AutoDiagonalResult {
        if (north <= 0.0 || south <= 0.0 || east <= 0.0 || west <= 0.0) {
            return AutoDiagonalResult(false, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false)
        }
        val avgL = (north + south) * 0.5
        val avgW = (east + west) * 0.5
        val d1 = sqrt(avgL * avgL + avgW * avgW)
        val d2 = sqrt(north * north + east * east)
        val dAlt = sqrt(south * south + west * west)
        val diff = abs(d2 - dAlt)
        return AutoDiagonalResult(
            valid = true,
            sqFeet = avgL * avgW,
            diagAC = d1,
            diagBD = (d2 + dAlt) * 0.5,
            diagDiffFt = diff,
            avgLength = avgL,
            avgWidth = avgW,
            isSquareCorner = abs(north - south) <= 0.5 && abs(east - west) <= 0.5,
        )
    }

    private fun lawOfCosinesAngleDeg(a: Double, b: Double, opp: Double): Double {
        val denom = 2.0 * a * b
        if (denom <= 1e-6) return 0.0
        val cosVal = ((a * a + b * b - opp * opp) / denom).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(cosVal))
    }

    fun fractionToAnaGonda(fraction: Double): AnaGondaShare {
        val clamped = fraction.coerceIn(0.0, 1.0)
        var rem = (clamped * TOTAL_TIL_IN_TAKA).roundToLong().coerceIn(0L, TOTAL_TIL_IN_TAKA.toLong())
        val ana = (rem / 4800L).toInt(); rem %= 4800L
        val gonda = (rem / 240L).toInt(); rem %= 240L
        val kora = (rem / 60L).toInt(); rem %= 60L
        val kranti = (rem / 20L).toInt(); rem %= 20L
        val til = rem.toInt()
        return AnaGondaShare(ana, gonda, kora, kranti, til)
    }

    fun divideByRatios(totalSqFt: Double, entries: List<Pair<String, Double>>): List<DivisionRowResult> {
        val sum = entries.sumOf { it.second.coerceAtLeast(0.0) }
        if (totalSqFt <= 0.0 || sum <= 0.0) return emptyList()
        return entries.map { (name, ratio) ->
            val r = ratio.coerceAtLeast(0.0)
            val frac = r / sum
            val sq = totalSqFt * frac
            DivisionRowResult(
                name = name,
                shareLabel = "${formatNum(r, if (r % 1.0 == 0.0) 0 else 2)} (${formatNum(frac * 100.0, 1)}%)",
                fraction = frac,
                sqFeet = sq,
                decimal = sq / SQFT_PER_DECIMAL,
                katha = sq / SQFT_PER_KATHA,
            )
        }
    }

    fun divideWithRoad(
        totalLengthFt: Double,
        totalWidthFt: Double,
        roadLengthFt: Double,
        roadWidthFt: Double,
        weights: List<Pair<String, Double>>,
        deductRoad: Boolean,
    ): Pair<Double, List<DivisionRowResult>> {
        val grossSqFt = (totalLengthFt * totalWidthFt).coerceAtLeast(0.0)
        val roadSqFt = if (deductRoad) (roadLengthFt * roadWidthFt).coerceAtLeast(0.0).coerceAtMost(grossSqFt) else 0.0
        val netSqFt = (grossSqFt - roadSqFt).coerceAtLeast(0.0)
        val sum = weights.sumOf { it.second.coerceAtLeast(0.0) }
        if (netSqFt <= 0.0 || sum <= 0.0) return roadSqFt to emptyList()
        val usableFront = if (deductRoad) totalLengthFt else totalLengthFt
        val rows = weights.map { (name, w) ->
            val frac = w.coerceAtLeast(0.0) / sum
            val sq = netSqFt * frac
            DivisionRowResult(
                name = name,
                shareLabel = "${formatNum(frac * 100.0, 1)}%",
                fraction = frac,
                sqFeet = sq,
                decimal = sq / SQFT_PER_DECIMAL,
                katha = sq / SQFT_PER_KATHA,
                frontageFt = usableFront * frac,
            )
        }
        return roadSqFt to rows
    }

    fun bnNum(value: Int): String = toBengaliDigits(value.toString())

    fun formatNum(value: Double, decimals: Int = 2): String =
        toBengaliDigits(String.format(Locale.US, "%.${decimals}f", value))

    fun formatFeetInch(feet: Double): String {
        val totalInches = (feet.coerceAtLeast(0.0) * 12.0).roundToLong()
        val ft = totalInches / 12L
        val inch = totalInches % 12L
        return "${toBengaliDigits(ft.toString())}' ${toBengaliDigits(inch.toString())}\""
    }

    fun formatArea(sqFeet: Double, unit: SurveyAreaUnit): String =
        "${formatNum(sqFeet / unit.sqFtDivisor, unit.decimals)} ${unit.labelBn}"

    fun formatLength(feet: Double, unit: SurveyLengthUnit): String = when (unit) {
        SurveyLengthUnit.FEET_INCH -> formatFeetInch(feet)
        SurveyLengthUnit.DECIMAL_FEET -> "${formatNum(feet, 2)} ফুট"
        SurveyLengthUnit.LINK -> "${formatNum(feet / 0.66, 1)} লি."
        SurveyLengthUnit.METER -> "${formatNum(feet * 0.3048, 2)} মি."
    }
}
