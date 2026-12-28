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

/**
 * The words of a title that name something (#907). [words] sit inside its noun groups, [plain] are
 * the everyday ones that are a whole group ("home", "life"), and [phrases] say what a word was
 * watched as: "open source tools", not "tools". "Built", "better" and "instead" are in none.
 * [written] are the phrases the title wrote ([NeuroStandingRuns]): only those are learned and
 * kept, since words the rules joined from two places name nothing. [others] are the words outside
 * every group that are not everyday ones: the rules miss a name at times, and the viewer's other
 * titles can say that it is one.
 */
internal class TitleKeys(
    val words: Set<String>,
    val plain: Set<String>,
    val phrases: List<String>,
    val others: Set<String> = emptySet(),
    val written: List<String> = phrases,
) {
    private val parts: Set<String> = words.flatMapTo(HashSet()) { it.split(' ') }

    /** [word] stays a topic of the title; an everyday word that is a group alone only when [named] lets it stand. */
    fun keeps(
        word: String,
        named: (String) -> Boolean,
    ): Boolean {
        val held = word in words || (' ' in word && word.split(' ').all { it in parts })
        return held && (word !in plain || named(word))
    }
}

/** Reads [TitleKeys] with the title rules and remembers the last titles it read. */
internal class NeuroTitleKeys(
    private val tokenizer: NeuroTokenizer,
) {
    private val reader by lazy { NeuroTitleReader(tokenizer) }
    private val frequency by lazy { NeuroSpecificity.words("en") }
    private val byTitle =
        object : LinkedHashMap<String, TitleKeys>(CACHE_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TitleKeys>?): Boolean = size > CACHE_SIZE
        }

    /** The keys of [title]; null when the rules cannot read it, and all of its words stay as they were. */
    @Synchronized
    fun of(title: String): TitleKeys? {
        byTitle[title]?.let { return it.takeIf { keys -> keys !== UNREADABLE } }
        val keys = read(title)
        byTitle[title] = keys ?: UNREADABLE
        return keys
    }

    /** What a watched row keeps of [title]: the phrases it wrote, then its words ([NeuroContentStore.StoredWatch.words]). */
    fun stored(title: String): List<String> {
        val keys = of(title)
        val all = if (keys == null) tokenizer.tokenize(title) else keys.written + keys.words
        return all
            .asSequence()
            .map { NeuroScoring.stripDomainTag(it) }
            .filter(NeuroText::isTopicSized)
            .distinct()
            .take(MAX_STORED)
            .toList()
    }

    private fun read(title: String): TitleKeys? {
        val reading = reader.read(title)
        if (reading.groups.isEmpty()) return null
        val words = LinkedHashSet<String>()
        val plain = HashSet<String>()
        val phrases = LinkedHashSet<String>()
        reading.groups.forEach { group ->
            val chunks = tokenizer.chunk(group.text)
            val keys = chunks.words
            words += keys
            keys.singleOrNull()?.takeIf { isEveryday(group.text, it) }?.let { plain += it }
            val runs = chunks.runs()
            chunks.chunks.forEachIndexed { index, chunk ->
                // English puts the thing last: of a long group the phrase is its end.
                runs.filter { it.chunk == index && it.to == chunk.size }.maxByOrNull { it.to - it.from }?.let { phrases += it.key }
            }
        }
        composed(reading.phrase)?.let { phrases += it }
        plain -= phrases.flatMapTo(HashSet()) { it.split(' ') }
        val others = others(title, words)
        val standing = NeuroStandingRuns.of(title, tokenizer)
        return TitleKeys(words, plain, phrases.toList(), others, phrases.filter { it in standing })
    }

    /** The subject as one key when its groups make two or three words together: "nova scotia" and "sandwich". */
    private fun composed(phrase: String): String? {
        val keys = tokenizer.chunk(phrase).words
        if (keys.size < 2 || keys.sumOf { key -> key.count { it == ' ' } + 1 } > NeuroKeySpec.MAX_RUN_WORDS) return null
        return keys.joinToString(" ").takeIf { it.length <= NeuroKeySpec.MAX_KEY_LENGTH }
    }

    /** The words of [title] outside [words] that are no everyday ones. */
    private fun others(
        title: String,
        words: Set<String>,
    ): Set<String> {
        val found = HashSet<String>()
        title.split(Whitespace).forEach { piece ->
            val raw = piece.trim { !NeuroText.isWordChar(it) }.lowercase()
            if (raw.isEmpty()) return@forEach
            val common = maxOf(frequency[raw] ?: 0, frequency[tokenizer.normalizeLemma(raw)] ?: 0)
            tokenizer.tokenize(raw).forEach { key ->
                if (key !in words && maxOf(common, frequency[key] ?: 0) < NeuroSubjects.EVERYDAY_ZIPF) found += key
            }
        }
        return found
    }

    private fun isEveryday(
        text: String,
        key: String,
    ): Boolean =
        text.split(' ').any { word ->
            tokenizer.keyOf(word) == key &&
                maxOf(frequency[word] ?: 0, frequency[tokenizer.normalizeLemma(word)] ?: 0) >= NeuroSubjects.EVERYDAY_ZIPF
        } ||
            (frequency[key] ?: 0) >= NeuroSubjects.EVERYDAY_ZIPF

    private companion object {
        val Whitespace = Regex("\\s+")
        const val CACHE_SIZE = 512
        const val MAX_STORED = 16
        val UNREADABLE = TitleKeys(emptySet(), emptySet(), emptyList())
    }
}
