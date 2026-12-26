package io.github.aedev.flow.data.music.match

import java.text.Normalizer

/**
 * Folds the spellings of one Arabic-script word together, so a Pashto, Persian or Urdu title
 * matches a catalogue that typed it with Arabic letters (#2750). NFKC turns presentation forms back
 * into letters; then the regional yeh, kaf and heh forms, hamza seats and Eastern digits become one
 * letter each, and vowel marks, tatweel and the zero-width non-joiner go.
 */
internal object ArabicScriptFolding {
    private val ARABIC = Regex("""[؀-ۿݐ-ݿﭐ-﷿ﹰ-﻿]""")
    private val MARKS = Regex("""[ؐ-ًؚ-ٰٟۖ-ۭـ‌]""")

    private val LETTERS =
        mapOf(
            'ی' to 'ي',
            'ى' to 'ي',
            'ې' to 'ي',
            'ۍ' to 'ي',
            'ئ' to 'ي',
            'ک' to 'ك',
            'ګ' to 'گ',
            'ہ' to 'ه',
            'ۀ' to 'ه',
            'ة' to 'ه',
            'ھ' to 'ه',
            'أ' to 'ا',
            'إ' to 'ا',
            'آ' to 'ا',
            'ٱ' to 'ا',
            'ؤ' to 'و',
        )

    fun fold(text: String): String {
        if (!ARABIC.containsMatchIn(text)) return text
        val composed = Normalizer.normalize(text, Normalizer.Form.NFKC).replace(MARKS, "")
        return buildString(composed.length) {
            composed.forEach { char ->
                append(
                    when (char) {
                        in '٠'..'٩' -> '0' + (char - '٠')
                        in '۰'..'۹' -> '0' + (char - '۰')
                        else -> LETTERS[char] ?: char
                    },
                )
            }
        }
    }
}
