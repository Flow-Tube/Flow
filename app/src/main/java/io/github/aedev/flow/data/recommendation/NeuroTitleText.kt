/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

import java.text.Normalizer

/**
 * How [NeuroTitleReader] turns a title into stretches and tokens. Every character class is spelled
 * out, so the JVM and Android (whose regex classes differ) read a title the same way.
 */
internal object NeuroTitleText {
    /** The token left where a format phrase stood: a boundary no noun group crosses. */
    const val BOUNDARY = "\u0000"

    private const val BULLET = " • "
    private const val MAX_BRACKET_DIGITS = 4
    private const val MAX_ASIDE_LENGTH = 40
    private const val BRACKETS = "()[]{}【】「」『』«»\"“”"
    private const val TOKEN_MARKS = "'.+#&-"

    fun isSpace(c: Char): Boolean =
        when (c.code) {
            in 0x09..0x0D, in 0x1C..0x20, 0x85, 0xA0, 0x1680, in 0x2000..0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000 -> true
            else -> false
        }

    /** A letter, a number of any kind or an underscore. */
    fun isWord(codePoint: Int): Boolean {
        if (codePoint < 0x80) {
            return codePoint in 'a'.code..'z'.code || codePoint in 'A'.code..'Z'.code || codePoint in '0'.code..'9'.code ||
                codePoint == '_'.code
        }
        if (Character.isLetter(codePoint)) return true
        return when (Character.getType(codePoint)) {
            Character.DECIMAL_DIGIT_NUMBER.toInt(), Character.LETTER_NUMBER.toInt(), Character.OTHER_NUMBER.toInt() -> true
            else -> false
        }
    }

    fun hasWord(text: CharSequence): Boolean {
        var i = 0
        while (i < text.length) {
            val codePoint = Character.codePointAt(text, i)
            if (isWord(codePoint)) return true
            i += Character.charCount(codePoint)
        }
        return false
    }

    fun hasDigit(word: String): Boolean = word.any(Char::isDigit)

    private fun wordBefore(
        text: CharSequence,
        index: Int,
    ): Boolean = index > 0 && isWord(Character.codePointBefore(text, index))

    private fun wordAt(
        text: CharSequence,
        index: Int,
    ): Boolean = index < text.length && isWord(Character.codePointAt(text, index))

    /**
     * [title] with styled letters made plain, every apostrophe read as ', a symbol or emoji read as the
     * end of a thought, the dot of "vs." and "ft." dropped, "(3)" kept as a number and other bracketed
     * asides inside a name removed.
     */
    fun clean(
        title: String,
        rules: NeuroTitleRules,
    ): String {
        val normalized = if (title.all { it.code < 0x80 }) title else Normalizer.normalize(title, Normalizer.Form.NFKC)
        val marked = StringBuilder(normalized.length + 8)
        var i = 0
        while (i < normalized.length) {
            val codePoint = normalized.codePointAt(i)
            i += Character.charCount(codePoint)
            when {
                isApostrophe(codePoint, rules) -> {
                    marked.append('\'')
                }

                codePoint < 0x80 -> {
                    if (codePoint != '^'.code) marked.append(codePoint.toChar())
                }

                else -> {
                    when (Character.getType(codePoint)) {
                        Character.OTHER_SYMBOL.toInt() -> marked.append(BULLET)

                        Character.MODIFIER_SYMBOL.toInt(), Character.SURROGATE.toInt(), Character.PRIVATE_USE.toInt(),
                        Character.FORMAT.toInt(),
                        -> Unit

                        else -> marked.appendCodePoint(codePoint)
                    }
                }
            }
        }
        return dropAsides(keepBracketNumbers(dropAbbreviationDots(marked, rules.abbreviations))).toString()
    }

    private fun isApostrophe(
        codePoint: Int,
        rules: NeuroTitleRules,
    ): Boolean = (codePoint == '`'.code || codePoint >= 0x80) && codePoint in rules.apostrophes

    private fun dropAbbreviationDots(
        text: CharSequence,
        abbreviations: List<String>,
    ): CharSequence {
        if (!text.contains('.')) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val length = if (wordBefore(text, i)) 0 else abbreviationAt(text, i, abbreviations)
            if (length > 0) {
                out.append(text, i, i + length)
                i += length + 1
            } else {
                out.append(text[i])
                i++
            }
        }
        return out
    }

    private fun abbreviationAt(
        text: CharSequence,
        index: Int,
        abbreviations: List<String>,
    ): Int {
        abbreviations.forEach { abbreviation ->
            val end = index + abbreviation.length
            if (end < text.length && text[end] == '.' &&
                text.regionMatches(index, abbreviation, 0, abbreviation.length, ignoreCase = true)
            ) {
                return abbreviation.length
            }
        }
        return 0
    }

    // "Nothing Phone (3)": a short number in brackets is a model, not an aside.
    private fun keepBracketNumbers(text: CharSequence): CharSequence {
        if (!text.contains('(') && !text.contains('[')) return text
        val out = StringBuilder(text.length + 4)
        var i = 0
        while (i < text.length) {
            val end = if (text[i] == '(' || text[i] == '[') bracketNumberEnd(text, i, out) else -1
            if (end < 0) {
                out.append(text[i])
                i++
            } else {
                i = end
            }
        }
        return out
    }

    /** Appends the number of the bracket at [open] to [out] and returns where the bracket ends, or -1. */
    private fun bracketNumberEnd(
        text: CharSequence,
        open: Int,
        out: StringBuilder,
    ): Int {
        var i = skipSpaces(text, open + 1)
        val start = i
        while (i < text.length && i - start < MAX_BRACKET_DIGITS && text[i].isDigit()) i++
        if (i == start) return -1
        if (i < text.length && isBracketLetter(text[i])) i++
        val end = i
        i = skipSpaces(text, i)
        if (i >= text.length || (text[i] != ')' && text[i] != ']')) return -1
        out.append(' ').append(text, start, end).append(' ')
        return i + 1
    }

    // Dotted and dotless i match "i" without regard to case, as they do in a case-insensitive pattern.
    private fun isBracketLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c == 'İ' || c == 'ı'

    // "Framework [Next Gen] Event": an aside between two words of a name goes.
    private fun dropAsides(text: CharSequence): CharSequence {
        if (!text.contains('(') && !text.contains('[')) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val codePoint = Character.codePointAt(text, i)
            val next = i + Character.charCount(codePoint)
            val end = if (isWord(codePoint)) asideEnd(text, next) else -1
            out.appendCodePoint(codePoint)
            if (end < 0) {
                i = next
            } else {
                out.append(' ')
                i = end
            }
        }
        return out
    }

    /** Where the word after a bracketed aside starts, when one stands at [from], or -1. */
    private fun asideEnd(
        text: CharSequence,
        from: Int,
    ): Int {
        var i = skipSpaces(text, from)
        if (i >= text.length || (text[i] != '(' && text[i] != '[')) return -1
        i++
        var count = 0
        while (i < text.length && count < MAX_ASIDE_LENGTH && text[i] != ')' && text[i] != ']') {
            i += Character.charCount(Character.codePointAt(text, i))
            count++
        }
        if (count == 0 || i >= text.length || (text[i] != ')' && text[i] != ']')) return -1
        i = skipSpaces(text, i + 1)
        return if (wordAt(text, i)) i else -1
    }

    private fun skipSpaces(
        text: CharSequence,
        from: Int,
    ): Int {
        var i = from
        while (i < text.length && isSpace(text[i])) i++
        return i
    }

    /**
     * [text] cut at the marks that end a thought: a spaced dash, a bar, a colon, a full stop, a comma,
     * brackets and quotes. Stretches sit at even indexes, the marks between them at odd ones.
     */
    fun split(text: String): List<String> {
        val pieces = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val end = separatorEnd(text, i)
            if (end < 0) {
                i++
            } else {
                pieces += text.substring(start, i)
                pieces += text.substring(i, end)
                start = end
                i = end
            }
        }
        pieces += text.substring(start)
        return pieces
    }

    private fun isDash(c: Char): Boolean = c == '-' || c == '–' || c == '—' || c == '~'

    private fun isBar(c: Char): Boolean = c == '|' || c == '•' || c == '·'

    private fun isStop(c: Char): Boolean = c == '!' || c == '?' || c == '…'

    private fun separatorEnd(
        text: String,
        at: Int,
    ): Int {
        val c = text[at]
        return when {
            isSpace(c) -> spacedSeparatorEnd(text, skipSpaces(text, at))
            isBar(c) -> runEnd(text, at, ::isBar)
            isStop(c) -> runEnd(text, at, ::isStop)
            c == ':' || c == ';' || c == ',' -> if (at + 1 < text.length && isSpace(text[at + 1])) skipSpaces(text, at + 1) else -1
            c == '.' -> dotsEnd(text, at)
            c in BRACKETS -> at + 1
            else -> -1
        }
    }

    // A dash or "//" with space on both sides; [at] is the first character after the leading space.
    private fun spacedSeparatorEnd(
        text: String,
        at: Int,
    ): Int {
        val markEnd =
            when {
                at < text.length && isDash(text[at]) -> runEnd(text, at, ::isDash)
                text.startsWith("//", at) -> at + 2
                else -> return -1
            }
        return if (markEnd < text.length && isSpace(text[markEnd])) skipSpaces(text, markEnd) else -1
    }

    private fun dotsEnd(
        text: String,
        at: Int,
    ): Int {
        val end = runEnd(text, at) { it == '.' }
        return when {
            end - at >= 2 -> end
            end < text.length && isSpace(text[end]) -> skipSpaces(text, end)
            else -> -1
        }
    }

    private inline fun runEnd(
        text: String,
        from: Int,
        matches: (Char) -> Boolean,
    ): Int {
        var i = from
        while (i < text.length && matches(text[i])) i++
        return i
    }

    /**
     * The words of [segment], lowercase. A word may hold ' . + # & and - ("c++", "r&b"); hashtags and
     * mentions are dropped, and so is 's unless the word is a contraction.
     */
    fun tokens(
        segment: String,
        rules: NeuroTitleRules,
    ): ArrayList<String> {
        val found = ArrayList<String>()
        var i = 0
        while (i < segment.length) {
            val c = segment[i]
            val prefixed = (c == '#' || c == '@' || c == '$') && wordAt(segment, i + 1)
            if (!prefixed && !wordAt(segment, i)) {
                i += Character.charCount(segment.codePointAt(i))
                continue
            }
            var end = if (prefixed) i + 1 else i
            while (end < segment.length) {
                val codePoint = segment.codePointAt(end)
                if (!isWord(codePoint) && (codePoint >= 0x80 || codePoint.toChar() !in TOKEN_MARKS)) break
                end += Character.charCount(codePoint)
            }
            found += segment.substring(i, end)
            i = end
        }
        // "US" and "IT" in capitals are names, not the pronouns, unless the whole title shouts.
        val shouting = found.count { it.codePointCount(0, it.length) > 1 && isUpper(it) } > found.size / 3.0
        val out = ArrayList<String>(found.size)
        found.forEach { raw ->
            var token = raw.lowercase().trim { it in ".'-&" }
            if (token.isEmpty() || raw[0] == '#' || raw[0] == '@') return@forEach
            if (!shouting && raw in rules.capsNames) {
                out += raw
                return@forEach
            }
            if (token.endsWith("'s") && token !in rules.aux) token = token.substring(0, token.length - 2)
            if ('\'' in token && token !in rules.aux) token = token.replace("'", "")
            if (token.isNotEmpty()) out += token
        }
        return out
    }

    private fun isUpper(word: String): Boolean {
        var cased = false
        var i = 0
        while (i < word.length) {
            val codePoint = word.codePointAt(i)
            i += Character.charCount(codePoint)
            if (Character.isLowerCase(codePoint) || Character.isTitleCase(codePoint)) return false
            if (Character.isUpperCase(codePoint)) cased = true
        }
        return cased
    }

    private fun digitsEnd(
        token: String,
        from: Int,
    ): Int {
        var i = from
        while (i < token.length && token[i].isDigit()) i++
        return i
    }

    // Digits, then at most one "." or "," followed by digits; returns where that ends, or -1.
    private fun numberEnd(token: String): Int {
        val whole = digitsEnd(token, 0)
        if (whole == 0) return -1
        if (whole < token.length && (token[whole] == '.' || token[whole] == ',')) {
            val fraction = digitsEnd(token, whole + 1)
            if (fraction > whole + 1) return fraction
        }
        return whole
    }

    fun isNumber(token: String): Boolean = token.isNotEmpty() && numberEnd(token) == token.length

    /** "5x", "2.5x", "100%". */
    fun isMultiplier(token: String): Boolean {
        val end = numberEnd(token)
        return end > 0 && end == token.length - 1 && (token[end] == 'x' || token[end] == '%')
    }

    /** 1900 to 2039. */
    fun isYear(token: String): Boolean =
        token.length == 4 && token[3].isDigit() &&
            ((token[0] == '1' && token[1] == '9' && token[2].isDigit()) || (token[0] == '2' && token[1] == '0' && token[2] in '0'..'3'))

    /** "ep5", "pt.2", "day31". */
    fun isCounter(
        token: String,
        prefixes: List<String>,
    ): Boolean =
        prefixes.any { prefix ->
            if (!token.startsWith(prefix)) return@any false
            val digits = if (token.length > prefix.length && token[prefix.length] == '.') prefix.length + 1 else prefix.length
            digits < token.length && digitsEnd(token, digits) == token.length
        }
}
