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
