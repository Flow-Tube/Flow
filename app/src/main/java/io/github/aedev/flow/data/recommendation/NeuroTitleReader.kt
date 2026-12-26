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

/** A noun group of a title and what it is to the subject: "maker", "purpose", "versus" and so on. */
internal data class TitlePart(
    val role: String,
    val text: String,
)

/** What a title says besides its subject. */
internal data class TitleFacets(
    val format: Set<String>,
    val year: Set<String>,
    val intent: Set<String>,
    val action: Set<String>,
)

/**
 * A title as [NeuroTitleReader] reads it. [phrase] is the subject with its parts put back in reading
 * order, [parts] are the noun groups it was made of, [also] the groups of the other stretches, and
 * [groups] every noun group in title order, those outside the subject's stretch under [NeuroTitleReader.ALSO].
 * All are empty for a title with no subject or in another language.
 */
internal data class TitleReading(
    val phrase: String,
    val parts: List<TitlePart>,
    val also: List<String>,
    val facets: TitleFacets,
    val groups: List<TitlePart>,
)

/**
 * Reads an English title by grammar rules (#907): the frame it opens with comes off ("Why I ...",
 * "The best ... you can buy"), the rest is cut into noun groups, and the words between them decide
 * each group's role. "Engines built by Rolls Royce for Fighter Jets" reads "rolls royce fighter jet
 * engines", with the maker and the purpose as parts. No state: every call reads one title.
 */
internal class NeuroTitleReader(
    private val tokenizer: NeuroTokenizer,
) {
    private val rules = NeuroTitleRules.shared
    private val common: Map<String, Int> = NeuroSpecificity.words("en")
    private val grammar = NeuroTitleGrammar(rules, tokenizer, common)
    private val segments = NeuroTitleSegments(rules, grammar)
    private val protectedWords = tokenizer.protectedWords
    private val mediaFirst: Set<Char> = rules.media.mapTo(HashSet()) { it[0] }
    private val englishStop: Set<String> = NeuroLanguages.stopList("en")
    private val otherLanguages = NeuroLanguages.STOP_LIST_LANGUAGES.filter { it != "en" }

    /** Every other language's stop words, each with a bit per language that lists it. */
    private val otherStop: Map<String, Int> by lazy {
        HashMap<String, Int>().also { words ->
            otherLanguages.forEachIndexed { bit, language ->
                NeuroLanguages.stopList(language).forEach { word -> words[word] = (words[word] ?: 0) or (1 shl bit) }
            }
        }
    }

    private class Entry(
        val stretch: TitleStretch,
        /** The stretch holds a format that says the title names a product ("review", "unboxing"). */
        val format: Boolean,
        val separator: String,
    ) {
        var last = false
        var skip = false
        val groups: MutableList<TitleGroup> get() = stretch.groups
    }

    fun read(title: String): TitleReading {
        val notes = TitleNotes(nameMode = isMedia(title))
        val clean = NeuroTitleText.clean(title, rules)
        val pieces = NeuroTitleText.split(clean)
        val entries = ArrayList<Entry>()
        var separator = ""
        var stretches = 0
        var lastStretch = -1
        var previousHasWord = false
        pieces.forEachIndexed { index, piece ->
            if (index % 2 == 1) {
                separator = if (previousHasWord) piece else separator + piece
                return@forEachIndexed
            }
            previousHasWord = NeuroTitleText.hasWord(piece)
            if (previousHasWord) {
                stretches++
                lastStretch = index
            }
            val formatsBefore = notes.format.size
            val stretch = segments.read(piece, notes)
            if (stretch.groups.isNotEmpty() || stretch.addressed) {
                entries +=
                    Entry(
                        stretch,
                        notes.format
                            .asSequence()
                            .drop(formatsBefore)
                            .any { it in rules.productFormats },
                        separator,
                    )
            }
        }
        // The last of three or more stretches is usually the channel or platform.
        if (entries.isNotEmpty() && stretches >= 3 && pieces.indexOf(pieces[lastStretch]) == lastStretch) {
            val last = pieces[lastStretch].lowercase()
            val entry = entries.last()
            if (entry.groups.isNotEmpty() && entry.groups[0].words.all { it.lowercase() in last }) entry.last = true
        }
        // "Coffee addicts, you need this": a stretch before a comma and "you" speaks to the viewer.
        for (i in 1 until entries.size) {
            val following = entries[i]
            if (following.stretch.addressed && ',' in following.separator && following.groups.isNotEmpty()) entries[i - 1].skip = true
        }
        val candidates = entries.filter { it.groups.isNotEmpty() && !it.skip }
        val facets = TitleFacets(notes.format, notes.year, notes.intent, notes.action)
        // No subject, or a title in another script or language: the English rules do not apply.
        if (candidates.isEmpty() || !mostlyLatin(clean) || otherLanguage(clean)) {
            return TitleReading("", emptyList(), emptyList(), facets, emptyList())
        }
        val main = subjectStretch(candidates, entries)
        attachFollowing(main, candidates)
        val groups = main.groups
        return TitleReading(
            phrase = compose(groups),
            parts = groups.map { TitlePart(it.role, text(it)) },
            also = entries.filter { it !== main }.flatMap { entry -> entry.groups.map(::text) },
            facets = facets,
            groups = entries.flatMap { entry -> entry.groups.map { TitlePart(if (entry === main) it.role else ALSO, text(it)) } },
        )
    }

    private fun text(group: TitleGroup): String = group.words.joinToString(" ").lowercase()

    /**
     * The stretch that names the subject. It is the first one, unless the first names nothing, or it
     * is a teaser question and a later one is the review, or a later one is the review of something
     * clearly more specific ("Windows laptops can't compete - MacBook Pro M5 review").
     */
    private fun subjectStretch(
        candidates: List<Entry>,
        entries: List<Entry>,
    ): Entry {
        val first = candidates[0]
        val later = candidates.drop(1).filter { !it.stretch.list && !it.last }
        val reviews = later.filter { it.format }
        val teaser = candidates.size > 1 && '?' in candidates[1].separator
        // "Title | Official Trailer | Netflix": the title leads.
        val piped = entries.count { '|' in it.separator } >= 2
        if (weight(first) < 1 && !piped) {
            val chosen = later.filter { weight(it) >= NAMED_WEIGHT }.maxByOrNull(::weight) ?: return first
            // "Batman: Gargoyle of Gotham": a short name, a colon and the rest are one title.
            if (chosen === candidates[1] && isColon(chosen.separator) && first.groups.sumOf { it.words.size } <= SHORT_NAME_WORDS) {
                chosen.groups[0].role = TITLE
                first.groups += chosen.groups
                chosen.stretch.groups = ArrayList()
                return first
            }
            return chosen
        }
        if (reviews.isNotEmpty() && !piped && !first.format &&
            (teaser || first.stretch.clausal || weight(reviews[0]) >= weight(first) + 1)
        ) {
            return reviews[0]
        }
        // "Biggest downgrade? OnePlus 15 vs 13".
        if (teaser && candidates[1].stretch.compares && !first.stretch.compares) return candidates[1]
        return first
    }

    /** Adds what the next stretch says about a one-group subject: an aspect of it, or the work of a named artist. */
    private fun attachFollowing(
        main: Entry,
        candidates: List<Entry>,
    ) {
        val groups = main.groups
        val next = candidates.getOrNull(candidates.indexOfFirst { it === main } + 1) ?: return
        if (groups.size != 1 || next.groups.isEmpty()) return
        val words = next.groups[0].words
        val subject = groups[0].words
        if (words.size <= SHORT_NAME_WORDS && words.all { it in rules.aspects }) {
            // "Pixel 10 Pro review: battery life": an aspect right after the subject belongs to it.
            groups += TitleGroup(words, ASPECT, null)
            next.stretch.groups = next.groups.drop(1).toMutableList()
        } else if (main === candidates[0] && isDash(next.separator) && subject.size <= 2 && !next.format && next.stretch.stripped == 0) {
            val rest = next.groups.flatMap { it.words }
            val named = subject.all { NeuroTitleText.hasDigit(it) || !grammar.isCommon(it.lowercase()) }
            // "Kehlani - Folded": a bare name, a dash and a short title are artist and work.
            if (named && rest.size <= SHORT_NAME_WORDS && rest.none(NeuroTitleText::hasDigit)) {
                groups += TitleGroup(rest, TITLE, null)
                next.stretch.groups = ArrayList()
            }
        }
    }

    /** How much a stretch names something: a name or model counts 1, a word the engine lists as a topic a half. */
    private fun weight(entry: Entry): Double {
        var total = if (entry.format) FORMAT_WEIGHT else 0.0
        entry.groups.forEach { group ->
            group.words.forEach { raw ->
                val word = raw.lowercase()
                total +=
                    when {
                        NeuroTitleText.hasDigit(word) || !grammar.isCommon(word) -> 1.0
                        word in protectedWords || tokenizer.normalizeLemma(word) in protectedWords -> TOPIC_WEIGHT
                        else -> 0.0
                    }
            }
        }
        return total
    }

    private fun isColon(separator: String): Boolean =
        separator.length >= 2 && separator[0] == ':' && (1 until separator.length).all { NeuroTitleText.isSpace(separator[it]) }

    // One dash with space on both sides.
    private fun isDash(separator: String): Boolean {
        val dash = separator.indexOfFirst { !NeuroTitleText.isSpace(it) }
        if (dash < 1 || dash == separator.length - 1) return false
        val c = separator[dash]
        return (c == '-' || c == '–' || c == '—') && (dash + 1 until separator.length).all { NeuroTitleText.isSpace(separator[it]) }
    }

    private class Head(
        val text: String,
        val role: String,
    ) {
        val front = ArrayList<Pair<Int, String>>()
        val back = ArrayList<String>()
    }

    /** Puts a stretch's noun groups back together as one phrase; a modifier goes in front of the group it follows. */
    private fun compose(groups: List<TitleGroup>): String {
        val heads = ArrayList<Head>()
        groups.forEach { group ->
            val text = group.words.joinToString(" ")
            val head = heads.lastOrNull()
            when {
                head == null || group.role in rules.heads -> {
                    heads += Head(text, group.role)
                }

                group.role == NeuroTitleSegments.AGENT -> {
                    head.front += -1 to "$text ${group.verb ?: NO_VERB}"
                }

                group.role == LIKE || group.role == WITHOUT -> {
                    head.back += "${group.role} $text"
                }

                group.role == PLACE && head.role == NeuroTitleSegments.OBJECT -> {
                    head.back += text
                }

                group.role in rules.premodifiers -> {
                    head.front += rules.premodifiers.indexOf(group.role) to
                        (group.words.dropLast(1) + singular(group.words.last())).joinToString(" ")
                }
            }
        }
        val out = StringBuilder()
        heads.forEach { head ->
            if (out.isNotEmpty()) out.append(if (head.role == NeuroTitleGrammar.VERSUS) " vs " else " ")
            (head.front.sortedBy { it.first }.map { it.second } + head.text + head.back).joinTo(out, " ")
        }
        return out.toString().lowercase()
    }

    private fun singular(word: String): String {
        val keeps =
            word.length <= 3 || !word.endsWith("s") || word.endsWith("ss") || word.endsWith("us") || word.endsWith("is") ||
                word in rules.noSingular || NeuroTitleText.hasDigit(word)
        return when {
            keeps -> word
            word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
            word.endsWith("ches") || word.endsWith("shes") || word.endsWith("xes") || word.endsWith("sses") -> word.dropLast(2)
            else -> word.dropLast(1)
        }
    }

    // A film, show or song title is a name.
    private fun isMedia(title: String): Boolean {
        for (i in title.indices) {
            if (title[i].lowercaseChar() !in mediaFirst || (i > 0 && NeuroTitleText.isWord(title.codePointBefore(i)))) continue
            val found =
                rules.media.any { phrase ->
                    val end = i + phrase.length
                    title.regionMatches(i, phrase, 0, phrase.length, ignoreCase = true) &&
                        (end == title.length || !NeuroTitleText.isWord(title.codePointAt(end)))
                }
            if (found) return true
        }
        return false
    }

    private fun mostlyLatin(clean: String): Boolean {
        var letters = 0
        var latin = 0
        var i = 0
        while (i < clean.length) {
            val codePoint = clean.codePointAt(i)
            i += Character.charCount(codePoint)
            if (Character.isLetter(codePoint)) {
                letters++
                if (codePoint < LATIN_END) latin++
            }
        }
        return latin >= letters * LATIN_SHARE
    }

    /** True when the title's small words belong to another language's stop list more than to English. */
    private fun otherLanguage(clean: String): Boolean {
        val words = HashSet<String>()
        val folded = foldSmallWords(clean)
        var start = -1
        var length = 0
        var i = 0
        while (i <= folded.length) {
            val codePoint = if (i < folded.length) folded.codePointAt(i) else -1
            if (codePoint >= 0 && isLetterLike(codePoint)) {
                if (start < 0) {
                    start = i
                    length = 0
                }
                length++
            } else {
                if (start >= 0 && length > 1) words += folded.substring(start, i)
                start = -1
            }
            i += if (codePoint >= 0) Character.charCount(codePoint) else 1
        }
        if (words.size < MIN_FOREIGN_WORDS) return false
        var english = 0
        val counts = IntArray(otherLanguages.size)
        words.forEach { word ->
            when {
                word in englishStop -> {
                    english++
                }

                word !in NeuroKeySpec.NEVER_ALONE && word !in rules.anyLanguage -> {
                    var languages = otherStop[word] ?: 0
                    while (languages != 0) {
                        counts[Integer.numberOfTrailingZeros(languages)]++
                        languages = languages and (languages - 1)
                    }
                }
            }
        }
        val best = counts.maxOrNull() ?: 0
        return best >= MIN_FOREIGN_WORDS && best > english
    }

    // A letter, or a number that is not a digit (a fraction, a Roman numeral).
    private fun isLetterLike(codePoint: Int): Boolean =
        Character.isLetter(codePoint) ||
            Character.getType(codePoint).let { it == Character.LETTER_NUMBER.toInt() || it == Character.OTHER_NUMBER.toInt() }

    // The fold of the stop lists, without the Han and small-capital steps that say nothing about small words.
    private fun foldSmallWords(clean: String): String {
        if (clean.all { it.code < 0x80 }) return clean.lowercase()
        val marks = StringBuilder(clean.length)
        clean.forEach { c ->
            when (c) {
                'İ' -> marks.append('i')
                '‐', '‑' -> marks.append('-')
                '️', '‍' -> Unit
                else -> marks.append(c)
            }
        }
        return Normalizer.normalize(marks, Normalizer.Form.NFKC).lowercase()
    }

    companion object {
        /** The role of a noun group outside the stretch that names the subject. */
        const val ALSO = "also"
        const val TITLE = "title"
        const val ASPECT = "aspect"
        private const val LIKE = "like"
        private const val WITHOUT = "without"
        private const val PLACE = "place"

        // What the rules print for an agent that lost its verb to a quantity ("by millions of fans").
        private const val NO_VERB = "None"
        private const val NAMED_WEIGHT = 1.5
        private const val FORMAT_WEIGHT = 0.5
        private const val TOPIC_WEIGHT = 0.5
        private const val SHORT_NAME_WORDS = 3
        private const val LATIN_END = 0x250
        private const val LATIN_SHARE = 0.7
        private const val MIN_FOREIGN_WORDS = 3
    }
}
