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

/** What a card is about: [key] finds it in other titles by its words, [label] names it to the viewer. */
internal class CardSubject(
    val key: String,
    val label: String?,
)

/** What "Mark as repetitive" did to the brain, and the subject it rests when that has a name. */
class RepetitiveMark internal constructor(
    val revision: BrainRevision,
    val subject: String?,
)

/**
 * Names the subject "Mark as repetitive" rests (#1388): the one the title is about as
 * [NeuroTitleReader] reads it, so "OnePlus 14 review: worth upgrading" rests "OnePlus 14" and not
 * the side phrase a topic score happens to rank first. A title the reader cannot read falls back
 * to the video's strongest topic, which has no name fit to show.
 */
internal class NeuroCardSubjects(
    private val tokenizer: NeuroTokenizer,
) {
    private val reader by lazy { NeuroTitleReader(tokenizer) }
    private val frequency by lazy { NeuroSpecificity.words("en") }

    inline fun of(
        title: String,
        strongestTopic: () -> String?,
    ): CardSubject? = fromTitle(title) ?: strongestTopic()?.let { CardSubject(it, label = null) }

    fun fromTitle(title: String): CardSubject? {
        val parts = reader.read(title).parts
        val subject = parts.firstOrNull { it.role == NeuroTitleSegments.SUBJECT }?.text ?: return null
        val named =
            if (isEveryday(subject)) {
                // "Life", "engines": one everyday word would rest half of Home, so it takes the group it belongs to.
                val belongsTo = parts.firstOrNull { it.role != NeuroTitleSegments.SUBJECT && it.text != subject } ?: return null
                "${belongsTo.text} $subject"
            } else {
                subject
            }
        // A word read alone can get a key the whole title does not have; the card must match its own subject.
        val inTitle = keysIn(title)
        val keys = LinkedHashSet<String>()
        val label = ArrayList<String>()
        for (word in named.split(' ')) {
            if (keys.size >= MAX_WORDS) break
            val added = keysIn(word).filter { it in inTitle }
            if (added.isEmpty() && label.isEmpty()) continue
            label += word
            keys += added
        }
        if (keys.isEmpty()) return null
        return CardSubject(keys.take(MAX_WORDS).joinToString(" "), asWritten(label.joinToString(" "), title))
    }

    /**
     * The words a subject is matched by in [text]. The tokenizer drops numbers and keeps some names
     * as one token; a subject needs its number ("OnePlus 14" is not every OnePlus) and single words.
     */
    fun keysIn(text: String): Set<String> {
        val keys = LinkedHashSet<String>()
        tokenizer.tokenize(text).forEach { token -> keys += tokenizer.keyOf(token).split(' ') }
        WORD.findAll(text).forEach { word -> if (word.value.all(Char::isDigit)) keys += word.value }
        keys.remove("")
        return keys
    }

    private fun isEveryday(subject: String): Boolean {
        if (' ' in subject) return false
        val forms = listOf(subject, tokenizer.normalizeLemma(subject), subject.removeSuffix("s"))
        return forms.maxOf { frequency[it] ?: 0 } >= EVERYDAY_ZIPF
    }

    /** The reader lowercases what it reads; the viewer sees each word the way the title wrote it. */
    private fun asWritten(
        label: String,
        title: String,
    ): String {
        val written = HashMap<String, String>()
        WORD.findAll(title).forEach { word ->
            written.putIfAbsent(word.value.lowercase(), word.value)
            val bare = word.value.replace(POSSESSIVE, "")
            written.putIfAbsent(bare.lowercase(), bare)
        }
        return label.split(' ').joinToString(" ") { written[it] ?: it }
    }

    private companion object {
        /** More words than this and no other title would match. */
        const val MAX_WORDS = 3

        /** Zipf frequency ×10 from which a single word is too everyday to be a subject by itself. */
        const val EVERYDAY_ZIPF = 45
        val WORD = Regex("""[\p{L}\p{N}][\p{L}\p{N}'’-]*""")
        val POSSESSIVE = Regex("['’]s$", RegexOption.IGNORE_CASE)
    }
}
