package com.mouza.vectorizer.ocr

object BanglaDigits {
    private const val BN = "০১২৩৪৫৬৭৮৯"

    /** "1086" → "১০৮৬" */
    fun toBn(s: String): String = buildString {
        for (c in s) append(if (c in '0'..'9') BN[c - '0'] else c)
    }

    /** "১০৮৬" বা "1086" → "1086"; অঙ্ক ছাড়া অন্য সব বাদ। */
    fun toEn(s: String): String = buildString {
        for (c in s) {
            val i = BN.indexOf(c)
            when {
                i >= 0 -> append('0' + i)
                c in '0'..'9' -> append(c)
            }
        }
    }
}
