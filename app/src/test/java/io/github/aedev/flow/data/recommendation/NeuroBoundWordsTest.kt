/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A word only ever watched inside phrases is no interest alone, and a word counts by how close a card is to its titles (#907). */
class NeuroBoundWordsTest {
    private fun watch(
        vararg words: String,
        share: Float = 0.9f,
    ) = NeuroContentStore.StoredWatch(emptyList(), share, 1L, words.toList())

    private val watched =
        mapOf(
            "a" to watch("engineering tool", "engineering", "tool"),
            "b" to watch("open tool", "open", "tool"),
            "c" to watch("open tool", "open", "tool", "kimi"),
            "d" to watch("kimi"),
            "e" to watch("life"),
            "f" to watch("life"),
            "g" to watch("life"),
        )
    private val contexts = NeuroTopicContexts.of(watched, emptyMap())

    @Test
    fun `a word is counted alone only where no phrase of the title holds it`() {
        assertThat(contexts.alone).containsExactly("kimi", 2, "life", 3)
        assertThat(contexts.videos).containsAtLeast("tool", 3, "open tool", 2, "kimi", 2)
    }

    @Test
    fun `a word only watched inside phrases is bound, one watched alone is not`() {
        assertThat(contexts.isBound("tool")).isTrue()
        assertThat(contexts.isBound("open")).isTrue()
        assertThat(contexts.isBound("kimi")).isFalse()
        assertThat(contexts.isBound("open tool")).isFalse()
        assertThat(contexts.isBound("chess")).isFalse()
    }

    @Test
    fun `a bound word stands for the phrase most videos used`() {
        assertThat(
            NeuroTopicContexts.bound(contexts, emptySet()),
        ).containsExactly("tool", "open tool", "open", "open tool", "engineering", "engineering tool")
    }

    @Test
    fun `of two phrases as watched the shorter one the word ends stands for it`() {
        val tied =
            NeuroTopicContexts.of(
                mapOf("a" to watch("tool shed", "tool", "shed"), "b" to watch("garden tool", "old garden tool", "garden", "tool", "old")),
                emptyMap(),
            )

        assertThat(NeuroTopicContexts.bound(tied, emptySet()).getValue("tool")).isEqualTo("garden tool")
    }

    @Test
    fun `a subject word is never bound`() {
        assertThat(NeuroTopicContexts.bound(contexts, setOf("tool")).keys).doesNotContain("tool")
    }

    @Test
    fun `a video sampled and left binds nothing`() {
        val sampled = NeuroTopicContexts.of(mapOf("a" to watch("open tool", "open", "tool", share = 0.1f)), emptyMap())

        assertThat(NeuroTopicContexts.bound(sampled, emptySet())).isEmpty()
    }

    @Test
    fun `a word counts in full for a card close to its titles and for a part of itself far from them`() {
        assertThat(NeuroTopicContexts.inContext(0.9)).isEqualTo(1.0)
        assertThat(NeuroTopicContexts.inContext(NeuroTopicContexts.CLOSE)).isWithin(1e-9).of(1.0)
        assertThat(NeuroTopicContexts.inContext(NeuroTopicContexts.FAR)).isWithin(1e-9).of(NeuroTopicContexts.OUT_OF_CONTEXT)
        assertThat(NeuroTopicContexts.inContext(-0.4)).isEqualTo(NeuroTopicContexts.OUT_OF_CONTEXT)
    }

    @Test
    fun `between far and close a word counts more the closer the card`() {
        val shares = listOf(0.25, 0.3, 0.35, 0.4, 0.45).map(NeuroTopicContexts::inContext)

        assertThat(shares).isInStrictOrder()
        assertThat(shares.first()).isGreaterThan(NeuroTopicContexts.OUT_OF_CONTEXT)
        assertThat(shares.last()).isLessThan(1.0)
    }

    @Test
    fun `the lexicon knows the words the viewer keeps watching alone`() {
        val lexicon = NeuroSubjects.lexicon(watched.values, now = 1L)

        assertThat(lexicon.alone).containsExactly("life")
    }

    @Test
    fun `a lexicon given no alone words has none`() {
        assertThat(SubjectLexicon(emptyList()).alone).isEmpty()
        assertThat(SubjectLexicon.EMPTY.alone).isEmpty()
    }
}
