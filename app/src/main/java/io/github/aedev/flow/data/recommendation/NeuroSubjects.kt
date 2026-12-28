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

import kotlin.math.pow

/** A subject several watched videos share, as [NeuroSubjects] found it in their titles. */
internal class SubjectInterest(
    val key: String,
    val videos: Int,
    val weight: Double,
    val newest: Long,
)

/**
 * The subjects of a watch history (#907): [phrases] are keys of two or three words, [words] the
 * single words titles use as their whole subject. A title's run that is one of [phrases] is learned
 * and ranked as that phrase and not as its words, so "elite gen" stops standing for every "elite".
 */
internal class SubjectLexicon(
    val interests: List<SubjectInterest>,
    /** Single words the viewer keeps watching as a whole noun group; an everyday one stays a topic only then ([TitleKeys.plain]). */
    val alone: Set<String> = emptySet(),
    /** Single words inside a noun group of [MIN_HELD] watched titles: a name wherever a title writes them ([TitleKeys.others]). */
    val held: Set<String> = emptySet(),
) {
    val phrases: Set<String> = interests.mapNotNullTo(HashSet()) { it.key.takeIf { key -> ' ' in key } }
    val words: Set<String> = interests.mapNotNullTo(HashSet()) { it.key.takeIf { key -> ' ' !in key } }

    val isEmpty: Boolean get() = interests.isEmpty()

    /** The strongest phrase [word] is part of, when the viewer never watched the word as a subject of its own. */
    fun phraseHolding(word: String): String? {
        if (word in words) return null
        return interests.firstOrNull { ' ' in it.key && word in it.key.split(' ') }?.key
    }

    companion object {
        const val MIN_HELD = 2
        val EMPTY = SubjectLexicon(emptyList())
    }
}

/**
 * Reads what watched titles are about with the title rules, and keeps the subjects two videos share.
 * A subject is a run of two or three key words inside one noun group of the title's main stretch, or
 * the one word that is all of its subject ("Minecraft") unless every subject uses that word.
 */
internal class NeuroSubjects(
    private val tokenizer: NeuroTokenizer,
) {
    private val reader by lazy { NeuroTitleReader(tokenizer) }
    private val frequency by lazy { NeuroSpecificity.words("en") }

    /** The subject keys of [title], none when the rules cannot read it. */
    fun keysOf(title: String): List<String> {
        val keys = LinkedHashSet<String>()
        val standing by lazy { NeuroStandingRuns.of(title, tokenizer) }
        reader.read(title).parts.forEach { part ->
            val chunks = tokenizer.chunk(part.text)
            // A subject is what the title wrote: words the rules joined from two places name nothing.
            chunks.runs().forEach { if (it.key in standing) keys += it.key }
            if (part.role == NeuroTitleSegments.SUBJECT) {
                chunks.words
                    .singleOrNull()
                    ?.takeIf { it !in NeuroKeySpec.NEVER_ALONE && !isEveryday(it) && tokenizer.specificity(it) >= ALONE_MIN_SPECIFICITY }
                    ?.let { keys += it }
            }
        }
        return keys.toList()
    }

    private fun isEveryday(word: String): Boolean =
        maxOf(frequency[word] ?: 0, frequency[tokenizer.normalizeLemma(word)] ?: 0) >= EVERYDAY_ZIPF

    companion object {
        /** A subject is an interest from this many different watched videos. */
        const val MIN_VIDEOS = 2

        /** One word can name several things, so it takes more videos to be a subject alone. */
        const val MIN_VIDEOS_ALONE = 3

        /** A video left before this share was sampled, not watched ([NeuroEvidence]). */
        const val WATCHED_SHARE = 0.2f

        /** Days after which a watch counts half toward a subject's weight. */
        const val HALF_LIFE_DAYS = 45.0

        /** Below this a word many subjects use names none alone ([NeuroSpecificity]). */
        private const val ALONE_MIN_SPECIFICITY = 0.65

        /** Zipf frequency x10 from which a single word is too everyday to be a subject alone ([NeuroCardSubjects]). */
        const val EVERYDAY_ZIPF = 45
        private const val DAY_MS = 86_400_000.0

        /**
         * The interests in [watched], strongest first. A video counts once per subject and only when
         * it was watched; a shorter run every one of whose videos also holds a longer one gives way to it.
         */
        fun lexicon(
            watched: Collection<NeuroContentStore.StoredWatch>,
            now: Long,
        ): SubjectLexicon {
            val holders = LinkedHashMap<String, MutableList<NeuroContentStore.StoredWatch>>()
            watched.forEach { watch ->
                if (watch.share >= WATCHED_SHARE) watch.keys.distinct().forEach { key -> holders.getOrPut(key) { ArrayList() } += watch }
            }
            val shared = holders.filter { (key, videos) -> videos.size >= if (' ' in key) MIN_VIDEOS else MIN_VIDEOS_ALONE }
            val kept =
                shared.filter { (key, videos) ->
                    shared.none { (other, others) -> other.length > key.length && holds(other, key) && others.size == videos.size }
                }
            val aloneIn = HashMap<String, Int>()
            val heldIn = HashMap<String, Int>()
            watched.forEach { watch ->
                if (watch.share < WATCHED_SHARE) return@forEach
                val all = watch.keys + watch.words
                all.filterTo(HashSet()) { ' ' !in it }.forEach { heldIn.merge(it, 1, Int::plus) }
                val inPhrase = all.filter { ' ' in it }.flatMapTo(HashSet()) { it.split(' ') }
                all.filterTo(HashSet()) { ' ' !in it && it !in inPhrase }.forEach { aloneIn.merge(it, 1, Int::plus) }
            }
            return SubjectLexicon(
                kept
                    .map { (key, videos) ->
                        SubjectInterest(
                            key = key,
                            videos = videos.size,
                            weight = videos.sumOf { it.share * 0.5.pow(((now - it.at).coerceAtLeast(0L)) / DAY_MS / HALF_LIFE_DAYS) },
                            newest = videos.maxOf { it.at },
                        )
                    }.sortedWith(compareByDescending<SubjectInterest> { it.weight }.thenBy { it.key }),
                aloneIn.filterValues { it >= MIN_VIDEOS_ALONE }.keys,
                heldIn.filterValues { it >= SubjectLexicon.MIN_HELD }.keys,
            )
        }

        private fun holds(
            longer: String,
            shorter: String,
        ): Boolean = " $longer ".contains(" $shorter ")
    }
}
