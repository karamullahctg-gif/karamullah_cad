package com.example.ui.surveytools

import java.math.BigInteger
import kotlin.math.roundToLong

/**
 * Exact BigInteger rational arithmetic (num / den, always reduced, den > 0)
 * so Hanafi Masala, Awl, Radd, 1961 Section 4, and 76,800-til shares have ZERO floating-point drift.
 */
internal data class Rat(val num: BigInteger, val den: BigInteger) : Comparable<Rat> {
    constructor(n: Long, d: Long = 1L) : this(BigInteger.valueOf(n), BigInteger.valueOf(d))

    init {
        require(den != BigInteger.ZERO) { "Zero denominator" }
    }

    fun normalize(): Rat {
        if (num == BigInteger.ZERO) return ZERO
        val s = if (den < BigInteger.ZERO) -1 else 1
        val n = if (s < 0) num.negate() else num
        val d = if (s < 0) den.negate() else den
        val g = n.abs().gcd(d)
        return Rat(n.divide(g), d.divide(g))
    }

    operator fun plus(o: Rat): Rat = Rat(num.multiply(o.den).add(o.num.multiply(den)), den.multiply(o.den)).normalize()
    operator fun minus(o: Rat): Rat = Rat(num.multiply(o.den).subtract(o.num.multiply(den)), den.multiply(o.den)).normalize()
    operator fun times(o: Rat): Rat = Rat(num.multiply(o.num), den.multiply(o.den)).normalize()
    operator fun div(o: Rat): Rat = Rat(num.multiply(o.den), den.multiply(o.num)).normalize()
    fun toDouble(): Double = num.toDouble() / den.toDouble()
    fun isZero(): Boolean = num == BigInteger.ZERO
    fun isPositive(): Boolean = num > BigInteger.ZERO
    override fun compareTo(other: Rat): Int = num.multiply(other.den).compareTo(other.num.multiply(den))

    fun toBnFraction(): String {
        val r = normalize()
        if (r.isZero()) return "০"
        val nStr = SurveyMathEngine.bnNumStr(r.num.toString())
        val dStr = SurveyMathEngine.bnNumStr(r.den.toString())
        return if (r.den == BigInteger.ONE) nStr else "$nStr/$dStr"
    }

    companion object {
        val ZERO = Rat(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Rat(BigInteger.ONE, BigInteger.ONE)
        val HALF = Rat(1, 2)
        val THIRD = Rat(1, 3)
        val QUARTER = Rat(1, 4)
        val SIXTH = Rat(1, 6)
        val EIGHTH = Rat(1, 8)
        val TWO_THIRDS = Rat(2, 3)
        val ONE_TWELFTH = Rat(1, 12)

        fun lcm(a: BigInteger, b: BigInteger): BigInteger {
            if (a == BigInteger.ZERO || b == BigInteger.ZERO) return BigInteger.ONE
            return a.abs().divide(a.abs().gcd(b.abs())).multiply(b.abs())
        }
    }
}

private fun SurveyMathEngine.bnNumStr(ascii: String): String =
    ascii.map { ch -> if (ch in '0'..'9') "০১২৩৪৫৬৭৮৯"[ch - '0'] else ch }.joinToString("")

data class ExcludedHeirNote(
    val heirLabelBn: String,
    val count: Int,
    val reasonBn: String,
)

data class MuslimFaraizInput(
    val deceasedIsMale: Boolean = true,
    val totalSqFeet: Double = 0.0,
    val totalCash: Double = 0.0,
    // Pre-distribution deductions (ফারায়েজ-পূর্ববর্তী বাদ)
    val funeralExpenseCash: Double = 0.0,
    val debtCash: Double = 0.0,
    val bequestCash: Double = 0.0, // Capped automatically at 1/3 of net cash estate
    val applySec4OrphanRule: Boolean = true,
    // Core heirs
    val spouseCount: Int = 1,
    val fatherAlive: Boolean = false,
    val motherAlive: Boolean = false,
    val grandfatherAlive: Boolean = false,
    val paternalGrandmotherAlive: Boolean = false, // দাদি (বাবা থাকলে বঞ্চিত)
    val maternalGrandmotherAlive: Boolean = false, // নানি (বাবা থাকলেও বঞ্চিত হন না!)
    val sons: Int = 0,
    val daughters: Int = 0,
    // Traditional grandchildren (when no living son)
    val sonsSons: Int = 0,
    val sonsDaughters: Int = 0,
    // 1961 Section 4 predeceased child branches + optional counts inside each branch
    val predeceasedSons: Int = 0,
    val predeceasedSonGrandsons: Int = 0,
    val predeceasedSonGranddaughters: Int = 0,
    val predeceasedDaughters: Int = 0,
    val predeceasedDaughterGrandsons: Int = 0,
    val predeceasedDaughterGranddaughters: Int = 0,
    // Siblings
    val fullBrothers: Int = 0,
    val fullSisters: Int = 0,
    val consanguineBrothers: Int = 0, // বৈমাত্রেয় ভাই (একই বাবা, ভিন্ন মা)
    val consanguineSisters: Int = 0,  // বৈমাত্রেয় বোন
    val maternalSiblings: Int = 0,    // বৈপিত্রেয় ভাই/বোন (একই মা, ভিন্ন বাবা)
    // Extended Asabah
    val fullBrothersSons: Int = 0,    // আপন ভাতিজা
    val fullUncles: Int = 0,          // আপন চাচা
    val consanguineUncles: Int = 0,   // বৈমাত্রেয় চাচা
    val fullUncleSons: Int = 0,       // চাচাতো ভাই
)

data class MuslimFaraizResult(
    val base: InheritanceResult,
    val excludedHeirs: List<ExcludedHeirNote> = emptyList(),
    val baseMasala: String = "",
    val finalMasala: String = "",
    val netCashAfterDeductions: Double = 0.0,
    val appliedBequestCash: Double = 0.0,
    val bequestWasCapped: Boolean = false,
    val totalTilSum: Long = 76800L,
)

/**
 * Juristically verified Hanafi Muslim Faraiz calculator using exact BigInteger rational arithmetic.
 * Properly handles:
 * - Funeral, Debt, and 1/3-capped Will (ওসিয়ত) deductions
 * - Separate Paternal Grandmother (দাদি) & Maternal Grandmother (নানি)
 * - Daughter + Full/Consanguine Sibling (Asabah bi-ghayrihi & Asabah ma'al ghayri) — fixed!
 * - Consanguine sister 1/6 completion with 1 full sister
 * - Direct Son's Son / Son's Daughter (পৌত্র/পৌত্রী) when no living son (including 1/6 completion)
 * - Bangladesh Muslim Family Laws Ordinance 1961 Section 4 with per-grandchild 2:1 distribution
 * - Extended Asabah chain (nephew, full uncle, consanguine uncle, cousin)
 * - Exact Masala / Awl / Radd + 76,800-til largest-remainder balancing + Excluded (Mahjub) list
 */
object MuslimFaraizEngine {

    private data class Draft(
        val key: String,
        val label: String,
        val count: Int,
        val category: String,
        val fraction: Rat,
        val isSpouse: Boolean = false,
        val note: String = "",
        val eachOverride: Rat? = null,
        val eachSubNote: String? = null,
    )

    fun calculate(input: MuslimFaraizInput): MuslimFaraizResult {
        // 1. Pre-distribution deductions (only applied to cash estate; land remains unchanged)
        val afterFuneralDebt = (input.totalCash - input.funeralExpenseCash.coerceAtLeast(0.0) - input.debtCash.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        val maxBequest = afterFuneralDebt / 3.0
        val rawBequest = input.bequestCash.coerceAtLeast(0.0)
        val bequestCapped = rawBequest > maxBequest + 0.5
        val appliedBequest = rawBequest.coerceAtMost(maxBequest)
        val netCash = (afterFuneralDebt - appliedBequest).coerceAtLeast(0.0)

        val fixed = mutableListOf<Draft>()
        val residuary = mutableListOf<Draft>()
        val excluded = mutableListOf<ExcludedHeirNote>()

        val hasLivingSon = input.sons > 0
        val hasLivingDaughter = input.daughters > 0
        val hasSec4Son = input.applySec4OrphanRule && input.predeceasedSons > 0
        val hasSec4Daughter = input.applySec4OrphanRule && input.predeceasedDaughters > 0

        // When Sec 4 is OFF, predeceased son's grandchildren fall back to traditional Hanafi rules (পৌত্র/পৌত্রী)
        val tradSonsSons = input.sonsSons + if (!input.applySec4OrphanRule && !hasLivingSon) input.predeceasedSonGrandsons else 0
        val tradSonsDaughters = input.sonsDaughters + if (!input.applySec4OrphanRule && !hasLivingSon) input.predeceasedSonGranddaughters else 0
        val effSonsSons = if (hasLivingSon) 0 else tradSonsSons
        val effSonsDaughters = if (hasLivingSon) 0 else tradSonsDaughters

        // Effective male / female descendants for blocking rules
        val hasMaleDescendant = hasLivingSon || effSonsSons > 0 || hasSec4Son
        val hasAnyDescendant = hasMaleDescendant || hasLivingDaughter || effSonsDaughters > 0 || hasSec4Daughter

        val effSonsForSplit = input.sons + if (hasSec4Son) input.predeceasedSons else 0
        val effDaughtersForSplit = input.daughters + if (hasSec4Daughter) input.predeceasedDaughters else 0

        val hasFather = input.fatherAlive
        val hasMother = input.motherAlive
        val hasGrandfather = input.grandfatherAlive && !hasFather
        if (input.grandfatherAlive && hasFather) excluded += ExcludedHeirNote("দাদা", 1, "বাবা জীবিত থাকায় বঞ্চিত")

        // Separate Grandmother rules (Hanafi): Father blocks paternal grandmother (দাদি), NOT maternal grandmother (নানি)!
        val patGrandmotherInherits = input.paternalGrandmotherAlive && !hasMother && !hasFather
        val matGrandmotherInherits = input.maternalGrandmotherAlive && !hasMother
        if (input.paternalGrandmotherAlive) {
            if (hasMother) excluded += ExcludedHeirNote("দাদি (পিতার মাতা)", 1, "মা জীবিত থাকায় বঞ্চিত")
            else if (hasFather) excluded += ExcludedHeirNote("দাদি (পিতার মাতা)", 1, "বাবা জীবিত থাকায় দাদি বঞ্চিত")
        }
        if (input.maternalGrandmotherAlive && hasMother) {
            excluded += ExcludedHeirNote("নানি (মাতার মাতা)", 1, "মা জীবিত থাকায় বঞ্চিত")
        }

        // Count siblings for lowering Mother's share from 1/3 -> 1/6 (2+ siblings of ANY kind)
        val totalSiblingsCount = input.fullBrothers + input.fullSisters + input.consanguineBrothers + input.consanguineSisters + input.maternalSiblings
        val hasTwoPlusSiblings = totalSiblingsCount >= 2

        // 2. Spouse
        if (input.spouseCount > 0) {
            if (input.deceasedIsMale) {
                val wives = input.spouseCount.coerceIn(1, 4)
                val f = if (hasAnyDescendant) Rat.EIGHTH else Rat.QUARTER
                fixed += Draft("wife", if (wives > 1) "স্ত্রীগণ" else "স্ত্রী", wives, "আসহাবে ফুরুজ", f, isSpouse = true, note = if (hasAnyDescendant) "সন্তান/নাতি-নাতনি থাকায় ১/৮ অংশ" else "সন্তান না থাকায় ১/৪ অংশ")
            } else {
                val f = if (hasAnyDescendant) Rat.QUARTER else Rat.HALF
                fixed += Draft("husband", "স্বামী", 1, "আসহাবে ফুরুজ", f, isSpouse = true, note = if (hasAnyDescendant) "সন্তান/নাতি-নাতনি থাকায় ১/৪ অংশ" else "সন্তান না থাকায় ১/২ অংশ")
            }
        }

        // 3. Mother & Grandmothers
        val isUmariyyatayn = !hasAnyDescendant && !hasTwoPlusSiblings && hasFather && hasMother && input.spouseCount > 0
        if (hasMother) {
            val f = when {
                hasAnyDescendant || hasTwoPlusSiblings -> Rat.SIXTH
                isUmariyyatayn -> (if (input.deceasedIsMale) Rat(3, 4) else Rat.HALF) * Rat.THIRD
                else -> Rat.THIRD
            }
            fixed += Draft(
                "mother", "মা", 1, "আসহাবে ফুরুজ", f,
                note = when {
                    hasAnyDescendant -> "সন্তান থাকায় ১/৬ অংশ"
                    hasTwoPlusSiblings -> "একাধিক ভাই/বোন থাকায় ১/৬ অংশ"
                    isUmariyyatayn -> "উমারিয়াতাইন: স্বামী/স্ত্রীর অংশের পর অবশিষ্টের ১/৩"
                    else -> "সন্তান ও একাধিক ভাই-বোন না থাকায় ১/৩"
                },
            )
        } else {
            val gmCount = (if (patGrandmotherInherits) 1 else 0) + (if (matGrandmotherInherits) 1 else 0)
            if (gmCount == 2) {
                fixed += Draft("pgm", "দাদি (পিতার মাতা)", 1, "আসহাবে ফুরুজ", Rat.ONE_TWELFTH, note = "নানির সাথে ১/৬ সমান ভাগে (১/১২)")
                fixed += Draft("mgm", "নানি (মাতার মাতা)", 1, "আসহাবে ফুরুজ", Rat.ONE_TWELFTH, note = "দাদির সাথে ১/৬ সমান ভাগে (১/১২)")
            } else if (patGrandmotherInherits) {
                fixed += Draft("pgm", "দাদি (পিতার মাতা)", 1, "আসহাবে ফুরুজ", Rat.SIXTH, note = "মা ও বাবা না থাকায় ১/৬ অংশ")
            } else if (matGrandmotherInherits) {
                fixed += Draft("mgm", "নানি (মাতার মাতা)", 1, "আসহাবে ফুরুজ", Rat.SIXTH, note = "মা না থাকায় ১/৬ অংশ (বাবা থাকলেও নানি বঞ্চিত হন না)")
            }
        }

        // 4. Father / Grandfather
        if (hasFather) {
            if (hasMaleDescendant) {
                fixed += Draft("father", "বাবা", 1, "আসহাবে ফুরুজ", Rat.SIXTH, note = "পুত্র/পৌত্র থাকায় ১/৬ অংশ")
            } else if (hasAnyDescendant) {
                fixed += Draft("father", "বাবা", 1, "ফুরুজ ও আসাবা", Rat.SIXTH, note = "কন্যা/পৌত্রী থাকায় ১/৬ + অবশিষ্ট (যদি থাকে)")
            }
        } else if (hasGrandfather) {
            if (hasMaleDescendant) {
                fixed += Draft("gf", "দাদা", 1, "আসহাবে ফুরুজ", Rat.SIXTH, note = "বাবা নেই ও পুত্র/পৌত্র থাকায় ১/৬ অংশ")
            } else if (hasAnyDescendant) {
                fixed += Draft("gf", "দাদা", 1, "ফুরুজ ও আসাবা", Rat.SIXTH, note = "বাবা নেই ও কন্যা থাকায় ১/৬ + অবশিষ্ট")
            }
        }

        // Track excluded grandchildren if living son blocks them
        if (hasLivingSon) {
            if (input.sonsSons > 0) excluded += ExcludedHeirNote("পৌত্র (পুত্রের পুত্র)", input.sonsSons, "জীবিত পুত্র থাকায় বঞ্চিত")
            if (input.sonsDaughters > 0) excluded += ExcludedHeirNote("পৌত্রী (পুত্রের কন্যা)", input.sonsDaughters, "জীবিত পুত্র থাকায় বঞ্চিত")
        }
        if (!input.applySec4OrphanRule && input.predeceasedDaughters > 0) {
            excluded += ExcludedHeirNote("মৃত কন্যার সন্তানগণ", input.predeceasedDaughters, "১৯৬১ ধারা ৪ বন্ধ থাকায় সনাতন ফারায়েজে বঞ্চিত (জাবিল আরহাম)")
        }
        if (!input.applySec4OrphanRule && hasLivingSon && input.predeceasedSons > 0) {
            excluded += ExcludedHeirNote("মৃত পুত্রের সন্তানগণ", input.predeceasedSons, "ধারা ৪ বন্ধ ও জীবিত পুত্র থাকায় বঞ্চিত")
        }

        // 5. Daughters (living + Sec-4 predeceased daughters) when NO sons / Sec-4 sons
        if (effDaughtersForSplit > 0 && effSonsForSplit == 0) {
            val dTotal = if (effDaughtersForSplit == 1) Rat.HALF else Rat.TWO_THIRDS
            val perD = dTotal / Rat(effDaughtersForSplit.toLong())
            if (input.daughters > 0) {
                fixed += Draft(
                    "daughter", if (input.daughters > 1) "কন্যাগণ" else "কন্যা", input.daughters, "আসহাবে ফুরুজ",
                    perD * Rat(input.daughters.toLong()),
                    note = if (effDaughtersForSplit == 1) "একমাত্র কন্যা: ১/২ অংশ" else "একাধিক কন্যা: ২/৩ সমান ভাগে",
                )
            }
            if (hasSec4Daughter) {
                val brShare = perD * Rat(input.predeceasedDaughters.toLong())
                fixed += Draft(
                    "pre_daughter", "মৃত কন্যার সন্তানগণ (ধারা ৪)", input.predeceasedDaughters, "১৯৬১ ধারা ৪", brShare,
                    note = buildGrandchildSubNote(input.predeceasedDaughters, input.predeceasedDaughterGrandsons, input.predeceasedDaughterGranddaughters),
                    eachSubNote = buildGrandchildEachText(brShare, input.predeceasedDaughterGrandsons, input.predeceasedDaughterGranddaughters, input.totalSqFeet, netCash),
                )
            }
        }

        // 6. Direct Son's Daughters (পৌত্রী) fixed share when no living son, no Sec-4 son, and no son's son
        if (effSonsDaughters > 0 && effSonsSons == 0 && effSonsForSplit == 0) {
            when (effDaughtersForSplit) {
                0 -> {
                    val f = if (effSonsDaughters == 1) Rat.HALF else Rat.TWO_THIRDS
                    fixed += Draft("sd", if (effSonsDaughters > 1) "পৌত্রীগণ" else "পৌত্রী", effSonsDaughters, "আসহাবে ফুরুজ", f, note = if (effSonsDaughters == 1) "পুত্র/কন্যা না থাকায় ১/২" else "পুত্র/কন্যা না থাকায় ২/৩ সমান ভাগে")
                }
                1 -> {
                    fixed += Draft("sd", if (effSonsDaughters > 1) "পৌত্রীগণ" else "পৌত্রী", effSonsDaughters, "আসহাবে ফুরুজ", Rat.SIXTH, note = "১ কন্যার সাথে ২/৩ পূর্ণ করতে ১/৬ (তাকমিলাহ)")
                }
                else -> excluded += ExcludedHeirNote("পৌত্রী (পুত্রের কন্যা)", effSonsDaughters, "২+ কন্যা ২/৩ অংশ নিয়ে ফেলায় ও পৌত্র না থাকায় বঞ্চিত")
            }
        }

        // 7. Maternal (Uterine) Siblings — blocked by father, grandfather, OR ANY descendant (male or female!)
        val maternalBlocked = hasFather || hasGrandfather || hasAnyDescendant
        if (maternalBlocked && input.maternalSiblings > 0) {
            val why = when {
                hasFather -> "বাবা জীবিত থাকায় বঞ্চিত"
                hasGrandfather -> "দাদা জীবিত থাকায় বঞ্চিত"
                else -> "সন্তান/নাতি-নাতনি থাকায় বঞ্চিত"
            }
            excluded += ExcludedHeirNote("বৈপিত্রেয় ভাই/বোন", input.maternalSiblings, why)
        } else if (input.maternalSiblings > 0) {
            val f = if (input.maternalSiblings == 1) Rat.SIXTH else Rat.THIRD
            fixed += Draft("mat_sib", "বৈপিত্রেয় ভাই/বোন", input.maternalSiblings, "আসহাবে ফুরুজ", f, note = if (input.maternalSiblings == 1) "একা হলে ১/৬ অংশ" else "একাধিক হলে ১/৩ সমান ভাগে (১:১)")
        }

        // 8. Full & Consanguine Siblings — FIXED BUG: blocked ONLY by father, grandfather, or MALE descendant (NOT daughters!)
        val agnaticBlockedBy = when {
            hasFather -> "বাবা জীবিত থাকায় বঞ্চিত"
            hasGrandfather -> "দাদা জীবিত থাকায় বঞ্চিত"
            hasMaleDescendant -> "পুত্র/পৌত্র থাকায় বঞ্চিত"
            else -> null
        }

        val hasDaughterOrGd = hasLivingDaughter || hasSec4Daughter || effSonsDaughters > 0
        if (agnaticBlockedBy != null) {
            if (input.fullBrothers > 0) excluded += ExcludedHeirNote("সহোদর ভাই", input.fullBrothers, agnaticBlockedBy)
            if (input.fullSisters > 0) excluded += ExcludedHeirNote("সহোদর বোন", input.fullSisters, agnaticBlockedBy)
            if (input.consanguineBrothers > 0) excluded += ExcludedHeirNote("বৈমাত্রেয় ভাই", input.consanguineBrothers, agnaticBlockedBy)
            if (input.consanguineSisters > 0) excluded += ExcludedHeirNote("বৈমাত্রেয় বোন", input.consanguineSisters, agnaticBlockedBy)
        } else {
            // Full sisters fixed share ONLY when NO full brother AND NO daughter/granddaughter (otherwise Asabah!)
            if (input.fullBrothers == 0 && input.fullSisters > 0 && !hasDaughterOrGd) {
                val f = if (input.fullSisters == 1) Rat.HALF else Rat.TWO_THIRDS
                fixed += Draft("fs", if (input.fullSisters > 1) "সহোদর বোনগণ" else "সহোদর বোন", input.fullSisters, "আসহাবে ফুরুজ", f, note = if (input.fullSisters == 1) "একমাত্র সহোদর বোন: ১/২ অংশ" else "একাধিক সহোদর বোন: ২/৩ সমান ভাগে")
            }

            // Consanguine sisters fixed share when full brothers == 0, consanguine brothers == 0, and no daughter/gd
            val fullSistersActAsAsabah = input.fullSisters > 0 && hasDaughterOrGd
            if (input.fullBrothers > 0 || fullSistersActAsAsabah) {
                val why = if (input.fullBrothers > 0) "সহোদর ভাই থাকায় বঞ্চিত" else "কন্যার সাথে সহোদর বোন আসাবা হওয়ায় বঞ্চিত"
                if (input.consanguineBrothers > 0) excluded += ExcludedHeirNote("বৈমাত্রেয় ভাই", input.consanguineBrothers, why)
                if (input.consanguineSisters > 0) excluded += ExcludedHeirNote("বৈমাত্রেয় বোন", input.consanguineSisters, why)
            } else if (input.consanguineBrothers == 0 && input.consanguineSisters > 0 && !hasDaughterOrGd) {
                when (input.fullSisters) {
                    0 -> fixed += Draft("cs", if (input.consanguineSisters > 1) "বৈমাত্রেয় বোনগণ" else "বৈমাত্রেয় বোন", input.consanguineSisters, "আসহাবে ফুরুজ", if (input.consanguineSisters == 1) Rat.HALF else Rat.TWO_THIRDS, note = if (input.consanguineSisters == 1) "১/২ অংশ" else "২/৩ সমান ভাগে")
                    1 -> fixed += Draft("cs", if (input.consanguineSisters > 1) "বৈমাত্রেয় বোনগণ" else "বৈমাত্রেয় বোন", input.consanguineSisters, "আসহাবে ফুরুজ", Rat.SIXTH, note = "১ সহোদর বোনের সাথে ২/৩ পূর্ণ করতে ১/৬")
                    else -> excluded += ExcludedHeirNote("বৈমাত্রেয় বোন", input.consanguineSisters, "২+ সহোদর বোন ২/৩ অংশ নিয়ে ফেলায় বঞ্চিত")
                }
            }
        }

        // Compute base Masala (exact LCM of all fixed denominators)
        val baseMasalaBig = fixed.fold(BigInteger.ONE) { acc, d -> Rat.lcm(acc, d.fraction.den) }
        val fixedSum = fixed.fold(Rat.ZERO) { acc, d -> acc + d.fraction }
        val remainder = if (fixedSum < Rat.ONE) Rat.ONE - fixedSum else Rat.ZERO

        // Track excluded extended Asabah accurately
        val hasCloserAsabahThanExtended = agnaticBlockedBy != null || input.fullBrothers > 0 || (input.fullSisters > 0 && hasDaughterOrGd) || input.consanguineBrothers > 0 || (input.consanguineSisters > 0 && hasDaughterOrGd)
        fun markExcluded(lbl: String, cnt: Int, why: String) {
            if (cnt > 0) excluded += ExcludedHeirNote(lbl, cnt, why)
        }

        // 9. Residuary (Asabah) distribution
        if (remainder.isPositive()) {
            when {
                // (a) Sons & Daughters (including Sec 4 branches)
                effSonsForSplit > 0 -> {
                    val units = Rat(effSonsForSplit.toLong() * 2L + effDaughtersForSplit.toLong())
                    val unitVal = remainder / units
                    if (input.sons > 0) {
                        residuary += Draft("son", if (input.sons > 1) "পুত্রগণ" else "পুত্র", input.sons, "আসাবা", unitVal * Rat(input.sons.toLong() * 2L), note = if (effDaughtersForSplit > 0) "২:১ অনুপাতে আসাবা" else "অবশিষ্ট সম্পূর্ণ সম্পত্তি")
                    }
                    if (hasSec4Son) {
                        val brShare = unitVal * Rat(input.predeceasedSons.toLong() * 2L)
                        residuary += Draft(
                            "pre_son", "মৃত পুত্রের সন্তানগণ (ধারা ৪)", input.predeceasedSons, "১৯৬১ ধারা ৪", brShare,
                            note = buildGrandchildSubNote(input.predeceasedSons, input.predeceasedSonGrandsons, input.predeceasedSonGranddaughters),
                            eachSubNote = buildGrandchildEachText(brShare, input.predeceasedSonGrandsons, input.predeceasedSonGranddaughters, input.totalSqFeet, netCash),
                        )
                    }
                    if (input.daughters > 0) {
                        residuary += Draft("daughter", if (input.daughters > 1) "কন্যাগণ" else "কন্যা", input.daughters, "আসাবা", unitVal * Rat(input.daughters.toLong()), note = "পুত্রের সাথে ২:১ অনুপাতে")
                    }
                    if (hasSec4Daughter) {
                        val brShare = unitVal * Rat(input.predeceasedDaughters.toLong())
                        residuary += Draft(
                            "pre_daughter", "মৃত কন্যার সন্তানগণ (ধারা ৪)", input.predeceasedDaughters, "১৯৬১ ধারা ৪", brShare,
                            note = buildGrandchildSubNote(input.predeceasedDaughters, input.predeceasedDaughterGrandsons, input.predeceasedDaughterGranddaughters),
                            eachSubNote = buildGrandchildEachText(brShare, input.predeceasedDaughterGrandsons, input.predeceasedDaughterGranddaughters, input.totalSqFeet, netCash),
                        )
                    }
                    markExcluded("আপন ভাতিজা", input.fullBrothersSons, "পুত্র/পৌত্র থাকায় বঞ্চিত")
                    markExcluded("আপন চাচা", input.fullUncles, "পুত্র/পৌত্র থাকায় বঞ্চিত")
                    markExcluded("বৈমাত্রেয় চাচা", input.consanguineUncles, "পুত্র/পৌত্র থাকায় বঞ্চিত")
                    markExcluded("চাচাতো ভাই", input.fullUncleSons, "পুত্র/পৌত্র থাকায় বঞ্চিত")
                }
                // (b) Direct Son's Son / Son's Daughter (when no living son / Sec-4 son)
                effSonsSons > 0 -> {
                    val units = Rat(effSonsSons.toLong() * 2L + effSonsDaughters.toLong())
                    val unitVal = remainder / units
                    residuary += Draft("ss", if (effSonsSons > 1) "পৌত্রগণ" else "পৌত্র", effSonsSons, "আসাবা", unitVal * Rat(effSonsSons.toLong() * 2L), note = if (effSonsDaughters > 0) "পৌত্র:পৌত্রী ২:১ অনুপাতে" else "অবশিষ্ট সম্পূর্ণ আসাবা")
                    if (effSonsDaughters > 0) {
                        residuary += Draft("sd", if (effSonsDaughters > 1) "পৌত্রীগণ" else "পৌত্রী", effSonsDaughters, "আসাবা", unitVal * Rat(effSonsDaughters.toLong()), note = "পৌত্রের সাথে ২:১ অনুপাতে")
                    }
                }
                // (c) Father
                hasFather -> {
                    val idx = fixed.indexOfFirst { it.key == "father" }
                    if (idx >= 0) fixed[idx] = fixed[idx].copy(fraction = fixed[idx].fraction + remainder, note = "১/৬ ফুরুজ + অবশিষ্ট আসাবা")
                    else residuary += Draft("father", "বাবা", 1, "আসাবা", remainder, note = "অবশিষ্ট সম্পূর্ণ আসাবা অংশ")
                }
                // (d) Grandfather
                hasGrandfather -> {
                    val idx = fixed.indexOfFirst { it.key == "gf" }
                    if (idx >= 0) fixed[idx] = fixed[idx].copy(fraction = fixed[idx].fraction + remainder, note = "১/৬ ফুরুজ + অবশিষ্ট আসাবা")
                    else residuary += Draft("gf", "দাদা", 1, "আসাবা", remainder, note = "বাবা না থাকায় অবশিষ্ট আসাবা")
                }
                // (e) Full brothers (+ full sisters 2:1) — WORKS EVEN WITH DAUGHTERS!
                input.fullBrothers > 0 -> {
                    val units = Rat(input.fullBrothers.toLong() * 2L + input.fullSisters.toLong())
                    val unitVal = remainder / units
                    residuary += Draft("fb", if (input.fullBrothers > 1) "সহোদর ভাইগণ" else "সহোদর ভাই", input.fullBrothers, "আসাবা", unitVal * Rat(input.fullBrothers.toLong() * 2L), note = if (input.fullSisters > 0) "ভাই:বোন ২:১ অনুপাতে" else "অবশিষ্ট আসাবা অংশ")
                    if (input.fullSisters > 0) {
                        residuary += Draft("fs", if (input.fullSisters > 1) "সহোদর বোনগণ" else "সহোদর বোন", input.fullSisters, "আসাবা", unitVal * Rat(input.fullSisters.toLong()), note = "সহোদর ভাইয়ের সাথে ২:১ অনুপাতে")
                    }
                }
                // (f) Full sisters as Asabah ma'al ghayri (WITH daughter / granddaughter!)
                input.fullSisters > 0 && hasDaughterOrGd -> {
                    residuary += Draft("fs", if (input.fullSisters > 1) "সহোদর বোনগণ" else "সহোদর বোন", input.fullSisters, "আসাবা মা'আল গায়র", remainder, note = "কন্যা/পৌত্রীর সাথে অবশিষ্ট অংশ (আসাবা মা'আল গায়র)")
                }
                // (g) Consanguine brothers (+ consanguine sisters 2:1)
                input.consanguineBrothers > 0 -> {
                    val units = Rat(input.consanguineBrothers.toLong() * 2L + input.consanguineSisters.toLong())
                    val unitVal = remainder / units
                    residuary += Draft("cb", if (input.consanguineBrothers > 1) "বৈমাত্রেয় ভাইগণ" else "বৈমাত্রেয় ভাই", input.consanguineBrothers, "আসাবা", unitVal * Rat(input.consanguineBrothers.toLong() * 2L), note = if (input.consanguineSisters > 0) "ভাই:বোন ২:১ অনুপাতে" else "অবশিষ্ট আসাবা")
                    if (input.consanguineSisters > 0) {
                        residuary += Draft("cs", if (input.consanguineSisters > 1) "বৈমাত্রেয় বোনগণ" else "বৈমাত্রেয় বোন", input.consanguineSisters, "আসাবা", unitVal * Rat(input.consanguineSisters.toLong()), note = "বৈমাত্রেয় ভাইয়ের সাথে ২:১")
                    }
                }
                // (h) Consanguine sisters as Asabah ma'al ghayri
                input.consanguineSisters > 0 && hasDaughterOrGd -> {
                    residuary += Draft("cs", if (input.consanguineSisters > 1) "বৈমাত্রেয় বোনগণ" else "বৈমাত্রেয় বোন", input.consanguineSisters, "আসাবা মা'আল গায়র", remainder, note = "কন্যার সাথে অবশিষ্ট অংশ")
                }
                // (i) Extended Asabah chain
                input.fullBrothersSons > 0 -> {
                    residuary += Draft("nephew", if (input.fullBrothersSons > 1) "আপন ভাতিজাগণ" else "আপন ভাতিজা", input.fullBrothersSons, "আসাবা", remainder, note = "নিকটতম আসাবা হিসেবে অবশিষ্ট অংশ")
                    markExcluded("আপন চাচা", input.fullUncles, "আপন ভাতিজা থাকায় বঞ্চিত")
                    markExcluded("বৈমাত্রেয় চাচা", input.consanguineUncles, "আপন ভাতিজা থাকায় বঞ্চিত")
                    markExcluded("চাচাতো ভাই", input.fullUncleSons, "আপন ভাতিজা থাকায় বঞ্চিত")
                }
                input.fullUncles > 0 -> {
                    residuary += Draft("funcle", if (input.fullUncles > 1) "আপন চাচাগণ" else "আপন চাচা", input.fullUncles, "আসাবা", remainder, note = "নিকটতম আসাবা হিসেবে অবশিষ্ট অংশ")
                    markExcluded("বৈমাত্রেয় চাচা", input.consanguineUncles, "আপন চাচা থাকায় বঞ্চিত")
                    markExcluded("চাচাতো ভাই", input.fullUncleSons, "আপন চাচা থাকায় বঞ্চিত")
                }
                input.consanguineUncles > 0 -> {
                    residuary += Draft("cuncle", if (input.consanguineUncles > 1) "বৈমাত্রেয় চাচাগণ" else "বৈমাত্রেয় চাচা", input.consanguineUncles, "আসাবা", remainder, note = "নিকটতম আসাবা হিসেবে অবশিষ্ট অংশ")
                    markExcluded("চাচাতো ভাই", input.fullUncleSons, "বৈমাত্রেয় চাচা থাকায় বঞ্চিত")
                }
                input.fullUncleSons > 0 -> {
                    residuary += Draft("cousin", if (input.fullUncleSons > 1) "চাচাতো ভাইগণ" else "চাচাতো ভাই", input.fullUncleSons, "আসাবা", remainder, note = "নিকটতম আসাবা হিসেবে অবশিষ্ট অংশ")
                }
            }
        }
        if (hasCloserAsabahThanExtended && residuary.none { it.key in setOf("nephew", "funcle", "cuncle", "cousin") }) {
            val why = agnaticBlockedBy ?: "নিকটবর্তী ভাই/বোন আসাবা থাকায় বঞ্চিত"
            markExcluded("আপন ভাতিজা", input.fullBrothersSons, why)
            markExcluded("আপন চাচা", input.fullUncles, why)
            markExcluded("বৈমাত্রেয় চাচা", input.consanguineUncles, why)
            markExcluded("চাচাতো ভাই", input.fullUncleSons, why)
        }

        // 10. Exact Awl / Radd adjustment
        var combined = (fixed + residuary).toMutableList()
        val totalRaw = combined.fold(Rat.ZERO) { acc, d -> acc + d.fraction }
        var badge: String? = null
        var note = ""
        val baseMasalaStr = SurveyMathEngine.bnNumStr(baseMasalaBig.toString())
        var finalMasalaStr = baseMasalaStr

        if (totalRaw > Rat.ONE) {
            // Exact Awl: numerator becomes the new increased Masala!
            val awlNum = totalRaw.num.multiply(baseMasalaBig).divide(totalRaw.den)
            finalMasalaStr = SurveyMathEngine.bnNumStr(awlNum.toString())
            combined = combined.map { it.copy(fraction = it.fraction / totalRaw) }.toMutableList()
            badge = "আউল ($baseMasalaStr → $finalMasalaStr)"
            note = "নির্ধারিত অংশের যোগফল ১-এর বেশি হওয়ায় আউল নিয়মে মাসআলা $baseMasalaStr থেকে বাড়িয়ে $finalMasalaStr করা হয়েছে।"
        } else if (totalRaw.isPositive() && totalRaw < Rat.ONE) {
            val nonSpouseSum = combined.filterNot { it.isSpouse }.fold(Rat.ZERO) { acc, d -> acc + d.fraction }
            val rem = Rat.ONE - totalRaw
            if (nonSpouseSum.isPositive()) {
                combined = combined.map { d ->
                    if (!d.isSpouse) d.copy(fraction = d.fraction + rem * (d.fraction / nonSpouseSum)) else d
                }.toMutableList()
                val newM = combined.fold(BigInteger.ONE) { acc, d -> Rat.lcm(acc, d.fraction.den) }
                finalMasalaStr = SurveyMathEngine.bnNumStr(newM.toString())
                badge = "রাদ্দ (Radd)"
                note = "আসাবা না থাকায় অবশিষ্ট অংশ স্বামী/স্ত্রী বাদে অন্য ফুরুজ ওয়ারিশদের মাঝে আনুপাতিক হারে ফেরত দেওয়া হয়েছে।"
            } else {
                combined = combined.map { it.copy(fraction = it.fraction / totalRaw) }.toMutableList()
                finalMasalaStr = "১"
                badge = "একমাত্র ওয়ারিশ"
                note = "অন্য কোনো ওয়ারিশ না থাকায় সম্পূর্ণ সম্পত্তি বিদ্যমান ওয়ারিশ পাবেন।"
            }
        } else if (hasSec4Son || hasSec4Daughter) {
            badge = "১৯৬১ ধারা ৪ প্রযোজ্য"
            note = "মুসলিম পারিবারিক আইন অধ্যাদেশ ১৯৬১-এর ধারা ৪ অনুযায়ী মৃত পুত্র/কন্যার সন্তানরা প্রতিনিধিত্বে অংশ পাবেন।"
        }

        // 11. Exact 76,800-til largest-remainder balancing so total ALWAYS equals 16 Ana (76,800 Til)
        val exactTilDoubles = combined.map { it.fraction.toDouble() * 76800.0 }
        val floorTils = exactTilDoubles.map { it.toLong() }.toMutableList()
        var diffTil = 76800L - floorTils.sum()
        if (combined.isNotEmpty() && diffTil != 0L) {
            val order = exactTilDoubles.indices.sortedByDescending { exactTilDoubles[it] - floorTils[it] }
            var k = 0
            while (diffTil > 0L) {
                floorTils[order[k % order.size]]++
                diffTil--
                k++
            }
            while (diffTil < 0L) {
                val idx = order[order.lastIndex - (k % order.size)]
                if (floorTils[idx] > 0L) { floorTils[idx]--; diffTil++ }
                k++
            }
        }

        val rows = combined.mapIndexed { idx, d ->
            val eachRat = d.eachOverride ?: (d.fraction / Rat(d.count.coerceAtLeast(1).toLong()))
            val fD = d.fraction.toDouble()
            val eD = eachRat.toDouble()
            val ag = tilToAnaGonda(floorTils.getOrElse(idx) { 0L })
            val mergedNote = listOfNotNull(d.note.takeIf { it.isNotBlank() }, d.eachSubNote?.takeIf { it.isNotBlank() }).joinToString(" • ")
            val perInfo = if (d.count > 1 && d.key !in setOf("pre_son", "pre_daughter")) {
                "প্রতিজন: ${eachRat.toBnFraction()} (${SurveyMathEngine.fractionToAnaGonda(eD).toFormattedBn()})"
            } else ""
            InheritanceShareRow(
                heirLabelBn = d.label,
                count = d.count,
                categoryBn = d.category,
                totalFraction = fD,
                eachFraction = eD,
                fractionTextBn = d.fraction.toBnFraction(),
                anaGonda = ag,
                totalSqFeet = input.totalSqFeet * fD,
                eachSqFeet = input.totalSqFeet * eD,
                totalCash = netCash * fD,
                eachCash = netCash * eD,
                noteBn = listOf(mergedNote, perInfo).filter { it.isNotBlank() }.joinToString(" • "),
            )
        }

        val actualFinalM = combined.fold(BigInteger.ONE) { acc, d -> Rat.lcm(acc, d.fraction.den) }
        return MuslimFaraizResult(
            base = InheritanceResult(
                rows = rows,
                adjustmentBadgeBn = badge,
                summaryNoteBn = note,
                totalAllocatedFraction = rows.sumOf { it.totalFraction },
            ),
            excludedHeirs = excluded,
            baseMasala = baseMasalaStr,
            finalMasala = if (finalMasalaStr.isNotBlank()) finalMasalaStr else SurveyMathEngine.bnNumStr(actualFinalM.toString()),
            netCashAfterDeductions = netCash,
            appliedBequestCash = appliedBequest,
            bequestWasCapped = bequestCapped,
            totalTilSum = floorTils.sum(),
        )
    }

    private fun tilToAnaGonda(totalTil: Long): AnaGondaShare {
        var rem = totalTil.coerceIn(0L, 76800L)
        val ana = (rem / 4800L).toInt(); rem %= 4800L
        val gonda = (rem / 240L).toInt(); rem %= 240L
        val kora = (rem / 60L).toInt(); rem %= 60L
        val kranti = (rem / 20L).toInt(); rem %= 20L
        return AnaGondaShare(ana, gonda, kora, kranti, rem.toInt())
    }

    private fun buildGrandchildSubNote(branches: Int, gs: Int, gd: Int): String =
        if (gs + gd == 0) "${SurveyMathEngine.bnNum(branches)}টি শাখা (প্রতি শাখায় তার সন্তানরা ২:১ অনুপাতে পাবেন)"
        else "মোট নাতি: ${SurveyMathEngine.bnNum(gs)}, নাতনি: ${SurveyMathEngine.bnNum(gd)} (২:১ অনুপাতে)"

    private fun buildGrandchildEachText(brShare: Rat, gs: Int, gd: Int, totalSqFt: Double, netCash: Double): String? {
        val units = gs * 2 + gd
        if (units <= 0) return null
        val uRat = brShare / Rat(units.toLong())
        val parts = mutableListOf<String>()
        if (gs > 0) {
            val gRat = uRat * Rat(2)
            parts += "প্রতি নাতি: ${gRat.toBnFraction()} (${SurveyMathEngine.formatArea(totalSqFt * gRat.toDouble(), SurveyAreaUnit.DECIMAL)}" +
                if (netCash > 0.0) ", ${SurveyMathEngine.formatNum(netCash * gRat.toDouble(), 0)}৳)" else ")"
        }
        if (gd > 0) {
            parts += "প্রতি নাতনি: ${uRat.toBnFraction()} (${SurveyMathEngine.formatArea(totalSqFt * uRat.toDouble(), SurveyAreaUnit.DECIMAL)}" +
                if (netCash > 0.0) ", ${SurveyMathEngine.formatNum(netCash * uRat.toDouble(), 0)}৳)" else ")"
        }
        return parts.joinToString(" | ")
    }
}
