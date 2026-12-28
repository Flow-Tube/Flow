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
 * The keys the viewer's blocked topics stand for. Blocking took a topic out of the interests once,
 * and the next watched title that held the word taught it again; these keys are what learning
 * leaves out. A key is read whole: "art" holds "art" and "street art", never "startup".
 */
internal class NeuroBlockedKeys private constructor(
    private val words: Set<String>,
    private val phrases: Set<String>,
) {
    val isEmpty: Boolean get() = words.isEmpty() && phrases.isEmpty()

    fun holds(key: String): Boolean {
        val base = NeuroScoring.stripDomainTag(key)
        if (base in words || base in phrases) return true
        if (' ' !in base) return false
        return base.split(' ').any { it in words } || phrases.any { " $base ".contains(" $it ") }
    }

    /** [vector] without the blocked keys; [vector] itself when it holds none. */
    fun strip(vector: ContentVector): ContentVector =
        if (isEmpty || vector.topics.keys.none(::holds)) vector else vector.copy(topics = vector.topics.filterKeys { !holds(it) })

    companion object {
        val NONE = NeuroBlockedKeys(emptySet(), emptySet())

        /** A topic that is blocked and picked is blocked: the pick stays in the viewer's list and is not learned. */
        fun of(
            brain: UserBrain,
            tokenizer: NeuroTokenizer,
        ): NeuroBlockedKeys {
            if (brain.blockedTopics.isEmpty()) return NONE
            val keys =
                brain.blockedTopics
                    .flatMapTo(HashSet()) { topic -> keysOf(topic, tokenizer) }
                    .filterTo(HashSet()) { it.isNotBlank() }
            val (phrases, words) = keys.partition { ' ' in it }
            return NeuroBlockedKeys(words.toSet(), phrases.toSet())
        }

        /**
         * The keys [topic] is blocked under. A phrase stays a phrase: reading "ultra tutorial" as
         * titles are read drops the everyday word and leaves "ultra", which would block "ultra wide" too.
         */
        private fun keysOf(
            topic: String,
            tokenizer: NeuroTokenizer,
        ): List<String> {
            val folded = tokenizer.fold(topic).trim()
            val written = folded.split(Whitespace).filter { it.isNotBlank() }
            val read = tokenizer.tokenize(topic)
            if (written.size <= 1) return listOf(tokenizer.keyOf(folded), read.joinToString(" "))
            return listOfNotNull(
                written.joinToString(" ") { tokenizer.keyOf(it) },
                read.takeIf { it.size == written.size }?.joinToString(" "),
            )
        }

        private val Whitespace = Regex("\\s+")

        /** [brain] without the blocked keys it learned before learning left them out; [brain] itself when it holds none. */
        fun scrub(
            brain: UserBrain,
            tokenizer: NeuroTokenizer,
        ): UserBrain {
            val keys = of(brain, tokenizer)
            val global = keys.strip(brain.globalVector)
            val recent = keys.strip(brain.recentVector)
            val byTime = brain.timeVectors.mapValues { (_, vector) -> keys.strip(vector) }
            val unchanged =
                global === brain.globalVector && recent === brain.recentVector &&
                    byTime.all { (bucket, vector) -> vector === brain.timeVectors[bucket] }
            return if (unchanged) brain else brain.copy(globalVector = global, recentVector = recent, timeVectors = byTime)
        }
    }
}
