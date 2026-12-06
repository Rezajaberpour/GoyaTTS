package com.example.audio

import com.example.model.ReadingAidInfo

object PersianOfflinePhonetics {

    private val charMap = mapOf(
        'آ' to "ā",
        'ا' to "a",
        'أ' to "a",
        'إ' to "e",
        'ب' to "b",
        'پ' to "p",
        'ت' to "t",
        'ث' to "s",
        'ج' to "j",
        'چ' to "ch",
        'ح' to "h",
        'خ' to "kh",
        'د' to "d",
        'ذ' to "z",
        'ر' to "r",
        'ز' to "z",
        'ژ' to "zh",
        'س' to "s",
        'ش' to "sh",
        'ص' to "s",
        'ض' to "z",
        'ط' to "t",
        'ظ' to "z",
        'ع' to "'",
        'غ' to "gh",
        'ف' to "f",
        'ق' to "gh",
        'ک' to "k",
        'ك' to "k",
        'گ' to "g",
        'ل' to "l",
        'م' to "m",
        'ن' to "n",
        'و' to "o",
        'ه' to "h",
        'ة' to "h",
        'ی' to "y",
        'ي' to "y",
        'ئ' to "'y",
        'ء' to "'",
        'َ' to "a",
        'ِ' to "e",
        'ُ' to "o",
        'ً' to "an",
        'ْ' to "",
        'ّ' to "",
        '‌' to "-",
        '،' to ",",
        '؛' to ";",
        '؟' to "?",
        '۰' to "0",
        '۱' to "1",
        '۲' to "2",
        '۳' to "3",
        '۴' to "4",
        '۵' to "5",
        '۶' to "6",
        '۷' to "7",
        '۸' to "8",
        '۹' to "9"
    )

    fun buildOfflineReadingAid(persianText: String): ReadingAidInfo {
        val transliterated = transliterate(persianText)
        return ReadingAidInfo(
            persianWithEzafeHints = persianText,
            transliteration = transliterated,
            englishTranslation = "Offline mode: Full AI translation appears automatically when connected.",
            pronunciationNote = "Offline phonetic guide generated on-device (consonant-skeleton & ezafe cues)."
        )
    }

    fun transliterate(text: String): String {
        val sb = StringBuilder()
        val words = text.trim().split(Regex("\\s+"))
        words.forEachIndexed { wIndex, word ->
            if (wIndex > 0) sb.append(' ')
            word.forEachIndexed { idx, ch ->
                val mapped = when {
                    ch == 'ا' && idx == 0 -> "a"
                    ch == 'ا' && idx > 0 -> "ā"
                    ch == 'و' && idx == 0 -> "v"
                    ch == 'ه' && idx == word.lastIndex && word.length > 2 -> "eh"
                    ch == 'ی' && idx == word.lastIndex && word.length > 1 -> "i"
                    else -> charMap[ch] ?: ch.toString()
                }
                sb.append(mapped)
            }
        }
        return sb.toString()
    }

    fun toSpeakablePhonetic(persianText: String): String {
        return transliterate(persianText)
            .replace("ā", "aa")
            .replace("kh", "kh")
            .replace("'", " ")
            .replace("-", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
