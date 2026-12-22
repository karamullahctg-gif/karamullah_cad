package com.example.ui.surveytools

import kotlin.math.abs

/**
 * Shared exact share row produced by Muslim Faraiz or Hindu Dayabhag inheritance engines.
 */
data class InheritanceShareRow(
    val heirLabelBn: String,
    val count: Int,
    val categoryBn: String,
    val totalFraction: Double,
    val eachFraction: Double,
    val fractionTextBn: String,
    val anaGonda: AnaGondaShare,
    val totalSqFeet: Double,
    val eachSqFeet: Double,
    val totalCash: Double,
    val eachCash: Double,
    val noteBn: String = "",
)

data class InheritanceResult(
    val rows: List<InheritanceShareRow>,
    val adjustmentBadgeBn: String? = null,
    val summaryNoteBn: String = "",
    val totalAllocatedFraction: Double = 0.0,
)

private object ExactFrac {
    fun gcd(a: Long, b: Long): Long {
        var x = abs(a)
        var y = abs(b)
        while (y != 0L) {
            val t = x % y
            x = y
            y = t
        }
        return if (x == 0L) 1L else x
    }

    fun formatBn(value: Double, maxDenom: Long = 2880L): String {
        if (value <= 1e-9) return "০"
        if (abs(value - 1.0) <= 1e-6) return "১/১"
        var bestNum = 0L
        var bestDen = 1L
        var bestErr = Double.MAX_VALUE
        val common = longArrayOf(2, 3, 4, 6, 8, 9, 10, 12, 16, 18, 24, 32, 36, 48, 60, 72, 96, 120, 144, 192, 240, 288, 360, 480, 720, 1440)
        for (d in common) {
            if (d > maxDenom) continue
            val n = Math.round(value * d)
            val err = abs(value - n.toDouble() / d.toDouble())
            if (err < bestErr) {
                bestErr = err
                bestNum = n
                bestDen = d
                if (err < 1e-7) break
            }
        }
        if (bestNum <= 0L) return "${SurveyMathEngine.formatNum(value * 100.0, 2)}%"
        val g = gcd(bestNum, bestDen)
        return "${SurveyMathEngine.bnNum((bestNum / g).toInt())}/${SurveyMathEngine.bnNum((bestDen / g).toInt())}"
    }
}

/**
 * Hanafi Muslim Faraiz calculator with optional Bangladesh Muslim Family Laws Ordinance 1961,
 * Section 4 representation for orphaned grandchildren (predeceased son / daughter).
 */
data class MuslimFaraizInput(
    val deceasedIsMale: Boolean = true,
    val totalSqFeet: Double = 0.0,
    val totalCash: Double = 0.0,
    val applySec4OrphanRule: Boolean = true,
    val spouseCount: Int = 1, // Husband (max 1) if female deceased; Wives (max 4) if male deceased
    val fatherAlive: Boolean = false,
    val motherAlive: Boolean = false,
    val grandfatherAlive: Boolean = false,
    val grandmotherAlive: Boolean = false,
    val sons: Int = 0,
    val daughters: Int = 0,
    val predeceasedSons: Int = 0,
    val predeceasedDaughters: Int = 0,
    val fullBrothers: Int = 0,
    val fullSisters: Int = 0,
    val maternalSiblings: Int = 0,
)

object MuslimFaraizEngine {

    private data class DraftShare(
        val label: String,
        val count: Int,
        val category: String,
        val fraction: Double,
        val isSpouse: Boolean = false,
        val note: String = "",
    )

    fun calculate(input: MuslimFaraizInput): InheritanceResult {
        val effSons = input.sons + if (input.applySec4OrphanRule) input.predeceasedSons else 0
        val effDaughters = input.daughters + if (input.applySec4OrphanRule) input.predeceasedDaughters else 0
        val hasDirectChild = (input.sons + input.daughters) > 0
        val hasEffectiveChild = (effSons + effDaughters) > 0
        val hasMaleDescendant = effSons > 0
        val hasFather = input.fatherAlive
        val hasMother = input.motherAlive
        val hasGrandfather = input.grandfatherAlive && !hasFather
        val hasGrandmother = input.grandmotherAlive && !hasMother
        val siblingCount = input.fullBrothers + input.fullSisters + input.maternalSiblings
        val hasMultipleSiblings = siblingCount >= 2

        val fixed = mutableListOf<DraftShare>()
        val residuary = mutableListOf<DraftShare>()

        // 1. Spouse
        if (input.spouseCount > 0) {
            if (input.deceasedIsMale) {
                val wives = input.spouseCount.coerceIn(1, 4)
                val f = if (hasEffectiveChild) 1.0 / 8.0 else 1.0 / 4.0
                fixed += DraftShare(
                    label = if (wives > 1) "স্ত্রীগণ" else "স্ত্রী",
                    count = wives,
                    category = "আসহাবে ফুরুজ",
                    fraction = f,
                    isSpouse = true,
                    note = if (hasEffectiveChild) "সন্তান থাকায় ১/৮ অংশ" else "সন্তান না থাকায় ১/৪ অংশ",
                )
            } else {
                val f = if (hasEffectiveChild) 1.0 / 4.0 else 1.0 / 2.0
                fixed += DraftShare(
                    label = "স্বামী",
                    count = 1,
                    category = "আসহাবে ফুরুজ",
                    fraction = f,
                    isSpouse = true,
                    note = if (hasEffectiveChild) "সন্তান থাকায় ১/৪ অংশ" else "সন্তান না থাকায় ১/২ অংশ",
                )
            }
        }

        // 2. Mother & Father / Grandparents
        val isUmariyyatayn = !hasEffectiveChild && !hasMultipleSiblings && hasFather && hasMother && input.spouseCount > 0
        if (hasMother) {
            val f = when {
                hasEffectiveChild || hasMultipleSiblings -> 1.0 / 6.0
                isUmariyyatayn -> {
                    val afterSpouse = if (input.deceasedIsMale) 3.0 / 4.0 else 1.0 / 2.0
                    afterSpouse / 3.0
                }
                else -> 1.0 / 3.0
            }
            fixed += DraftShare(
                label = "মা",
                count = 1,
                category = "আসহাবে ফুরুজ",
                fraction = f,
                note = when {
                    hasEffectiveChild -> "সন্তান থাকায় ১/৬ অংশ"
                    hasMultipleSiblings -> "একাধিক ভাই/বোন থাকায় ১/৬ অংশ"
                    isUmariyyatayn -> "উমারিয়াতাইন: স্বামীর/স্ত্রীর অংশের পর অবশিষ্টের ১/৩"
                    else -> "সন্তান না থাকায় ১/৩ অংশ"
                },
            )
        } else if (hasGrandmother) {
            fixed += DraftShare("দাদি / নানি", 1, "আসহাবে ফুরুজ", 1.0 / 6.0, note = "মা না থাকায় ১/৬ অংশ")
        }

        if (hasFather) {
            when {
                hasMaleDescendant -> fixed += DraftShare("বাবা", 1, "আসহাবে ফুরুজ", 1.0 / 6.0, note = "পুত্র সন্তান থাকায় ১/৬ অংশ")
                hasEffectiveChild -> fixed += DraftShare("বাবা", 1, "ফুরুজ ও আসাবা", 1.0 / 6.0, note = "১/৬ + অবশিষ্ট (যদি থাকে)")
                else -> { /* pure residuary handled below */ }
            }
        } else if (hasGrandfather) {
            when {
                hasMaleDescendant -> fixed += DraftShare("দাদা", 1, "আসহাবে ফুরুজ", 1.0 / 6.0, note = "বাবা না থাকায় ১/৬ অংশ")
                hasEffectiveChild -> fixed += DraftShare("দাদা", 1, "ফুরুজ ও আসাবা", 1.0 / 6.0, note = "১/৬ + অবশিষ্ট (যদি থাকে)")
                else -> { /* pure residuary handled below */ }
            }
        }

        // 3. Daughters if no sons (alive or Sec-4 represented)
        if (effDaughters > 0 && effSons == 0) {
            val dShare = if (effDaughters == 1) 1.0 / 2.0 else 2.0 / 3.0
            val perD = dShare / effDaughters
            if (input.daughters > 0) {
                fixed += DraftShare(
                    label = if (input.daughters > 1) "কন্যাগণ" else "কন্যা",
                    count = input.daughters,
                    category = "আসহাবে ফুরুজ",
                    fraction = perD * input.daughters,
                    note = if (effDaughters == 1) "একমাত্র কন্যা: ১/২" else "একাধিক কন্যা: ২/৩ অংশের সমান ভাগ",
                )
            }
            if (input.applySec4OrphanRule && input.predeceasedDaughters > 0) {
                fixed += DraftShare(
                    label = "মৃত কন্যার সন্তানগণ (ধারা ৪)",
                    count = input.predeceasedDaughters,
                    category = "১৯৬১ ধারা ৪",
                    fraction = perD * input.predeceasedDaughters,
                    note = "জীবিত কন্যার ন্যায় প্রতি শাখার প্রতিনিধিত্ব",
                )
            }
        }

        // 4. Maternal siblings (only if no father, no grandfather, no descendants)
        val blockedByRootOrBranch = hasFather || hasGrandfather || hasEffectiveChild
        if (!blockedByRootOrBranch && input.maternalSiblings > 0) {
            val f = if (input.maternalSiblings == 1) 1.0 / 6.0 else 1.0 / 3.0
            fixed += DraftShare(
                label = if (input.maternalSiblings > 1) "বৈপিত্রেয় ভাই/বোন" else "বৈপিত্রেয় ভাই/বোন",
                count = input.maternalSiblings,
                category = "আসহাবে ফুরুজ",
                fraction = f,
                note = if (input.maternalSiblings == 1) "একা হলে ১/৬" else "একাধিক হলে ১/৩ সমান ভাগে",
            )
        }

        // 5. Full sisters fixed share (only if no male branch, no father/grandfather, no full brother)
        if (!blockedByRootOrBranch && input.fullBrothers == 0 && input.fullSisters > 0 && effDaughters == 0) {
            val f = if (input.fullSisters == 1) 1.0 / 2.0 else 2.0 / 3.0
            fixed += DraftShare(
                label = if (input.fullSisters > 1) "সহোদর বোনগণ" else "সহোদর বোন",
                count = input.fullSisters,
                category = "আসহাবে ফুরুজ",
                fraction = f,
                note = if (input.fullSisters == 1) "১/২ অংশ" else "২/৩ অংশ সমান ভাগে",
            )
        }

        var fixedSum = fixed.sumOf { it.fraction }
        var remainder = (1.0 - fixedSum).coerceAtLeast(0.0)
        var badge: String? = null
        var note = ""

        // 6. Residuary (Asabah) distribution
        if (remainder > 1e-6) {
            when {
                effSons > 0 -> {
                    val units = effSons * 2.0 + effDaughters * 1.0
                    val unitVal = remainder / units
                    if (input.sons > 0) {
                        residuary += DraftShare(
                            label = if (input.sons > 1) "পুত্রগণ" else "পুত্র",
                            count = input.sons,
                            category = "আসাবা",
                            fraction = unitVal * 2.0 * input.sons,
                            note = if (effDaughters > 0) "২:১ অনুপাতে আসাবা" else "অবশিষ্ট সম্পূর্ণ সম্পত্তি",
                        )
                    }
                    if (input.applySec4OrphanRule && input.predeceasedSons > 0) {
                        residuary += DraftShare(
                            label = "মৃত পুত্রের সন্তানগণ (ধারা ৪)",
                            count = input.predeceasedSons,
                            category = "১৯৬১ ধারা ৪",
                            fraction = unitVal * 2.0 * input.predeceasedSons,
                            note = "১৯৬১ সালের অধ্যাদেশ ধারা ৪ অনুযায়ী মৃত পুত্রের অংশ",
                        )
                    }
                    if (input.daughters > 0) {
                        residuary += DraftShare(
                            label = if (input.daughters > 1) "কন্যাগণ" else "কন্যা",
                            count = input.daughters,
                            category = "আসাবা",
                            fraction = unitVal * 1.0 * input.daughters,
                            note = "পুত্রের সাথে ২:১ অনুপাতে",
                        )
                    }
                    if (input.applySec4OrphanRule && input.predeceasedDaughters > 0) {
                        residuary += DraftShare(
                            label = "মৃত কন্যার সন্তানগণ (ধারা ৪)",
                            count = input.predeceasedDaughters,
                            category = "১৯৬১ ধারা ৪",
                            fraction = unitVal * 1.0 * input.predeceasedDaughters,
                            note = "১৯৬১ ধারা ৪ অনুযায়ী মৃত কন্যার অংশ",
                        )
                    }
                    remainder = 0.0
                }
                hasFather -> {
                    val existingIdx = fixed.indexOfFirst { it.label == "বাবা" }
                    if (existingIdx >= 0) {
                        val old = fixed[existingIdx]
                        fixed[existingIdx] = old.copy(fraction = old.fraction + remainder, note = "১/৬ ফুরুজ + অবশিষ্ট আসাবা")
                    } else {
                        residuary += DraftShare("বাবা", 1, "আসাবা", remainder, note = "অবশিষ্ট সম্পূর্ণ আসাবা অংশ")
                    }
                    remainder = 0.0
                }
                hasGrandfather -> {
                    val existingIdx = fixed.indexOfFirst { it.label == "দাদা" }
                    if (existingIdx >= 0) {
                        val old = fixed[existingIdx]
                        fixed[existingIdx] = old.copy(fraction = old.fraction + remainder, note = "১/৬ ফুরুজ + অবশিষ্ট আসাবা")
                    } else {
                        residuary += DraftShare("দাদা", 1, "আসাবা", remainder, note = "বাবা না থাকায় অবশিষ্ট আসাবা")
                    }
                    remainder = 0.0
                }
                !blockedByRootOrBranch && input.fullBrothers > 0 -> {
                    val units = input.fullBrothers * 2.0 + input.fullSisters * 1.0
                    val unitVal = remainder / units
                    residuary += DraftShare(
                        label = if (input.fullBrothers > 1) "সহোদর ভাইগণ" else "সহোদর ভাই",
                        count = input.fullBrothers,
                        category = "আসাবা",
                        fraction = unitVal * 2.0 * input.fullBrothers,
                        note = if (input.fullSisters > 0) "ভাই:বোন ২:১ অনুপাতে" else "অবশিষ্ট আসাবা অংশ",
                    )
                    if (input.fullSisters > 0) {
                        residuary += DraftShare(
                            label = if (input.fullSisters > 1) "সহোদর বোনগণ" else "সহোদর বোন",
                            count = input.fullSisters,
                            category = "আসাবা",
                            fraction = unitVal * input.fullSisters,
                            note = "সহোদর ভাইয়ের সাথে ২:১ অনুপাতে",
                        )
                    }
                    remainder = 0.0
                }
                !blockedByRootOrBranch && effDaughters > 0 && input.fullSisters > 0 -> {
                    residuary += DraftShare(
                        label = if (input.fullSisters > 1) "সহোদর বোনগণ" else "সহোদর বোন",
                        count = input.fullSisters,
                        category = "আসাবা মা'আল গায়র",
                        fraction = remainder,
                        note = "কন্যার সাথে অবশিষ্ট অংশ",
                    )
                    remainder = 0.0
                }
            }
        }

        // 7. Awl (sum > 1) or Radd (sum < 1 and no residuary)
        var combined = (fixed + residuary).toMutableList()
        val totalRaw = combined.sumOf { it.fraction }

        if (totalRaw > 1.0001) {
            // Awl: proportionally scale down all shares
            combined = combined.map { it.copy(fraction = it.fraction / totalRaw) }.toMutableList()
            badge = "আউল (Awl) প্রযোজ্য"
            note = "নির্ধারিত অংশের যোগফল ১-এর বেশি হওয়ায় আনুপাতিক হারে কমানো হয়েছে (আউল নিয়ম)।"
        } else if (totalRaw in 0.0001..0.9999) {
            // Radd: Hanafi rule — return remainder to non-spouse fixed heirs first
            val nonSpouseSum = combined.filterNot { it.isSpouse }.sumOf { it.fraction }
            val rem = 1.0 - totalRaw
            if (nonSpouseSum > 1e-6) {
                combined = combined.map { d ->
                    if (!d.isSpouse) d.copy(fraction = d.fraction + rem * (d.fraction / nonSpouseSum)) else d
                }.toMutableList()
                badge = "রাদ্দ (Radd) প্রযোজ্য"
                note = "আসাবা না থাকায় অবশিষ্ট সম্পত্তি স্বামী/স্ত্রী বাদে অন্য ওয়ারিশদের মাঝে আনুপাতিক হারে বণ্টন করা হয়েছে।"
            } else {
                // Only spouse exists
                combined = combined.map { it.copy(fraction = it.fraction / totalRaw) }.toMutableList()
                badge = "একমাত্র ওয়ারিশ"
                note = "অন্য কোনো ওয়ারিশ না থাকায় সম্পূর্ণ সম্পত্তি বিদ্যমান ওয়ারিশ পাবেন।"
            }
        } else if (input.applySec4OrphanRule && (input.predeceasedSons > 0 || input.predeceasedDaughters > 0)) {
            badge = "১৯৬১ ধারা ৪ প্রযোজ্য"
            note = "মুসলিম পারিবারিক আইন অধ্যাদেশ ১৯৬১-এর ধারা ৪ অনুযায়ী মৃত পুত্র/কন্যার সন্তানরা তাদের পিতা/মাতার অংশ পাবেন।"
        } else if (!hasDirectChild && (input.predeceasedSons > 0 || input.predeceasedDaughters > 0) && !input.applySec4OrphanRule) {
            note = "ধারা ৪ বন্ধ থাকায় সনাতন ফারায়েজ অনুযায়ী মৃত পুত্র/কন্যার সন্তানগণ বঞ্চিত হিসেবে গণ্য হয়েছেন।"
        }

        val rows = combined.map { d ->
            val eachFrac = if (d.count > 0) d.fraction / d.count else d.fraction
            InheritanceShareRow(
                heirLabelBn = d.label,
                count = d.count,
                categoryBn = d.category,
                totalFraction = d.fraction,
                eachFraction = eachFrac,
                fractionTextBn = ExactFrac.formatBn(d.fraction),
                anaGonda = SurveyMathEngine.fractionToAnaGonda(d.fraction),
                totalSqFeet = input.totalSqFeet * d.fraction,
                eachSqFeet = input.totalSqFeet * eachFrac,
                totalCash = input.totalCash * d.fraction,
                eachCash = input.totalCash * eachFrac,
                noteBn = d.note,
            )
        }
        return InheritanceResult(
            rows = rows,
            adjustmentBadgeBn = badge,
            summaryNoteBn = note,
            totalAllocatedFraction = rows.sumOf { it.totalFraction },
        )
    }
}

enum class HinduEstateMode(val labelBn: String, val descBn: String) {
    GENERAL_DAYABHAG("সাধারণ দায়ভাগ", "পিতা/স্বামীর সাধারণ স্থাবর-অস্থাবর সম্পত্তি"),
    ACT_1937_WIDOW("১৯৩৭ বিধবা আইন", "হিন্দু নারীর সম্পত্তি অধিকার আইন ১৯৩৭ অনুযায়ী"),
    STRIDHAN("স্ত্রীধন", "নারীর নিজস্ব অর্জিত বা প্রাপ্ত স্ত্রীধন সম্পত্তি"),
}

data class HinduDayabhagInput(
    val mode: HinduEstateMode = HinduEstateMode.GENERAL_DAYABHAG,
    val totalSqFeet: Double = 0.0,
    val totalCash: Double = 0.0,
    val widowAlive: Boolean = true,
    val sons: Int = 1,
    val predeceasedSons: Int = 0, // Each predeceased son represented by his widow/sons
    val unmarriedDaughters: Int = 0,
    val marriedDaughters: Int = 0,
    val fatherAlive: Boolean = false,
    val motherAlive: Boolean = false,
)

/**
 * Bangladesh Hindu Dayabhag inheritance calculator supporting general Dayabhag,
 * the Hindu Women's Rights to Property Act 1937, and Stridhan rules.
 */
object HinduDayabhagEngine {

    fun calculate(input: HinduDayabhagInput): InheritanceResult {
        val raw = mutableListOf<Triple<String, Int, Double>>()
        val notes = mutableMapOf<String, String>()
        val categories = mutableMapOf<String, String>()
        var badge: String? = null
        var summary = ""

        when (input.mode) {
            HinduEstateMode.STRIDHAN -> {
                badge = "স্ত্রীধন অগ্রাধিকার"
                val totalDaughters = input.unmarriedDaughters + input.marriedDaughters
                when {
                    input.unmarriedDaughters > 0 -> {
                        raw += Triple("অবিবাহিতা কন্যা", input.unmarriedDaughters, 1.0)
                        notes["অবিবাহিতা কন্যা"] = "স্ত্রীধনে অবিবাহিতা কন্যা প্রথম অগ্রাধিকার পান"
                        categories["অবিবাহিতা কন্যা"] = "প্রথম শ্রেণি"
                        summary = "দায়ভাগ মতে অবিবাহিতা কন্যা স্ত্রীধনের প্রথম উত্তরাধিকারী।"
                    }
                    input.sons > 0 || input.marriedDaughters > 0 -> {
                        val parts = input.sons + input.marriedDaughters
                        if (input.sons > 0) {
                            raw += Triple("পুত্রগণ", input.sons, input.sons.toDouble() / parts)
                            notes["পুত্রগণ"] = "বিবাহিতা কন্যা ও পুত্র সমান অংশ পান"
                            categories["পুত্রগণ"] = "সপিণ্ড"
                        }
                        if (input.marriedDaughters > 0) {
                            raw += Triple("বিবাহিতা কন্যা (পুত্রবতী/যোগ্য)", input.marriedDaughters, input.marriedDaughters.toDouble() / parts)
                            notes["বিবাহিতা কন্যা (পুত্রবতী/যোগ্য)"] = "পুত্র ও বিবাহিতা কন্যা সমান অংশীদার"
                            categories["বিবাহিতা কন্যা (পুত্রবতী/যোগ্য)"] = "সপিণ্ড"
                        }
                        summary = "অবিবাহিতা কন্যা না থাকায় পুত্র ও পুত্রবতী বিবাহিতা কন্যা সমান অংশে স্ত্রীধন পাবেন।"
                    }
                    input.widowAlive -> {
                        raw += Triple("স্বামী", 1, 1.0)
                        notes["স্বামী"] = "সন্তান না থাকায় স্বামী সম্পূর্ণ স্ত্রীধন পান"
                        categories["স্বামী"] = "স্বামী"
                    }
                    input.motherAlive -> {
                        raw += Triple("মা", 1, 1.0)
                        categories["মা"] = "মাতা"
                    }
                    input.fatherAlive -> {
                        raw += Triple("বাবা", 1, 1.0)
                        categories["বাবা"] = "পিতা"
                    }
                }
                if (totalDaughters == 0 && input.sons == 0 && !input.widowAlive && !input.motherAlive && !input.fatherAlive) {
                    summary = "অনুগ্রহ করে অন্তত একজন ওয়ারিশ নির্বাচন করুন।"
                }
            }

            HinduEstateMode.GENERAL_DAYABHAG, HinduEstateMode.ACT_1937_WIDOW -> {
                val includeWidowWithSons = input.mode == HinduEstateMode.ACT_1937_WIDOW
                val sonBranches = input.sons + input.predeceasedSons
                badge = if (includeWidowWithSons) "১৯৩৭ আইন (বিধবা অংশ)" else "বাংলাদেশ দায়ভাগ"

                when {
                    sonBranches > 0 -> {
                        val widowSlots = if (input.widowAlive && includeWidowWithSons) 1 else 0
                        val denom = (sonBranches + widowSlots).toDouble()
                        if (widowSlots == 1) {
                            raw += Triple("বিধবা স্ত্রী (জীবনস্বত্ব)", 1, 1.0 / denom)
                            notes["বিধবা স্ত্রী (জীবনস্বত্ব)"] = "১৯৩৭ আইন অনুযায়ী এক পুত্রের সমান জীবনস্বত্ব"
                            categories["বিধবা স্ত্রী (জীবনস্বত্ব)"] = "১৯৩৭ আইন"
                        }
                        if (input.sons > 0) {
                            raw += Triple(if (input.sons > 1) "পুত্রগণ" else "পুত্র", input.sons, input.sons / denom)
                            val lbl = if (input.sons > 1) "পুত্রগণ" else "পুত্র"
                            notes[lbl] = "সকল পুত্র শাখা সমান অংশ পান"
                            categories[lbl] = "সপিণ্ড"
                        }
                        if (input.predeceasedSons > 0) {
                            val lbl = "মৃত পুত্রের শাখা (পৌত্র/পুত্রবধূ)"
                            raw += Triple(lbl, input.predeceasedSons, input.predeceasedSons / denom)
                            notes[lbl] = "মৃত পুত্রের অংশ তার স্ত্রী ও পুত্রগণ প্রতিনিধিত্বে পান"
                            categories[lbl] = "প্রতিনিধিত্ব"
                        }
                        summary = if (includeWidowWithSons && input.widowAlive) {
                            "হিন্দু নারীর সম্পত্তি অধিকার আইন ১৯৩৭ অনুযায়ী বিধবা স্ত্রী এক পুত্রের সমান জীবনস্বত্ব (সীমিত মালিকানা) পাবেন। কন্যা সন্তানগণ পুত্র বিদ্যমান থাকায় সরাসরি অংশ পান না।"
                        } else {
                            "দায়ভাগ মতে পুত্রগণ (ও মৃত পুত্রের শাখা) সমান ভাগে পিতার সম্পত্তি পান। বিধবা স্ত্রী ভরণপোষণের অধিকারী হন।"
                        }
                    }
                    input.widowAlive -> {
                        raw += Triple("বিধবা স্ত্রী (জীবনস্বত্ব)", 1, 1.0)
                        notes["বিধবা স্ত্রী (জীবনস্বত্ব)"] = "পুত্র না থাকায় সম্পূর্ণ সম্পত্তিতে জীবনস্বত্ব"
                        categories["বিধবা স্ত্রী (জীবনস্বত্ব)"] = "সপিণ্ড"
                        summary = "পুত্র সন্তান না থাকায় বিধবা স্ত্রী সম্পূর্ণ সম্পত্তির জীবনস্বত্ব (হিন্দু বিধবার সীমিত মালিকানা) ভোগ করবেন।"
                    }
                    input.unmarriedDaughters > 0 -> {
                        raw += Triple("অবিবাহিতা কন্যাগণ", input.unmarriedDaughters, 1.0)
                        notes["অবিবাহিতা কন্যাগণ"] = "বিধবা ও পুত্র না থাকায় অবিবাহিতা কন্যা অগ্রাধিকার পান"
                        categories["অবিবাহিতা কন্যাগণ"] = "কন্যা"
                    }
                    input.marriedDaughters > 0 -> {
                        raw += Triple("বিবাহিতা কন্যাগণ", input.marriedDaughters, 1.0)
                        notes["বিবাহিতা কন্যাগণ"] = "অবিবাহিতা কন্যা না থাকায় সমান ভাগে"
                        categories["বিবাহিতা কন্যাগণ"] = "কন্যা"
                    }
                    input.fatherAlive -> {
                        raw += Triple("বাবা", 1, 1.0)
                        notes["বাবা"] = "দায়ভাগ মতে মাতার আগে পিতা অগ্রাধিকার পান"
                        categories["বাবা"] = "পিতা"
                    }
                    input.motherAlive -> {
                        raw += Triple("মা", 1, 1.0)
                        notes["মা"] = "পিতা ও সন্তান না থাকায় মাতা উত্তরাধিকারী"
                        categories["মা"] = "মাতা"
                    }
                }
            }
        }

        val rows = raw.map { (label, count, frac) ->
            val each = if (count > 0) frac / count else frac
            InheritanceShareRow(
                heirLabelBn = label,
                count = count,
                categoryBn = categories[label] ?: "ওয়ারিশ",
                totalFraction = frac,
                eachFraction = each,
                fractionTextBn = ExactFrac.formatBn(frac),
                anaGonda = SurveyMathEngine.fractionToAnaGonda(frac),
                totalSqFeet = input.totalSqFeet * frac,
                eachSqFeet = input.totalSqFeet * each,
                totalCash = input.totalCash * frac,
                eachCash = input.totalCash * each,
                noteBn = notes[label] ?: "",
            )
        }
        return InheritanceResult(
            rows = rows,
            adjustmentBadgeBn = badge,
            summaryNoteBn = summary,
            totalAllocatedFraction = rows.sumOf { it.totalFraction },
        )
    }
}
