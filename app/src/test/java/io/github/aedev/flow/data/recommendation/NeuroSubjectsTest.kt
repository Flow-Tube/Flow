/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The subjects of a watch history are what several watched titles are about, not the words they share. */
class NeuroSubjectsTest {
    private val subjects = NeuroSubjects(NeuroTokenizer())

    private fun watch(
        vararg keys: String,
        share: Float = 0.9f,
        at: Long = NOW,
    ) = NeuroContentStore.StoredWatch(keys.toList(), share, at)

    private fun keys(lexicon: SubjectLexicon) = lexicon.interests.map { it.key }

    @Test
    fun `a title gives the runs of its noun groups`() {
        assertThat(subjects.keysOf("Sourdough Bread in a Dutch Oven")).containsExactly("sourdough bread", "dutch oven")
        assertThat(subjects.keysOf("Elite Gen Episode 4 Review")).containsExactly("elit gen")
    }

    @Test
    fun `a title that is one word gives that word`() {
        assertThat(subjects.keysOf("Bouldering")).containsExactly("boulder")
    }

    @Test
    fun `a title the rules cannot read gives nothing`() {
        assertThat(subjects.keysOf("")).isEmpty()
        assertThat(subjects.keysOf("!!! ???")).isEmpty()
    }

    @Test
    fun `a phrase two watched videos share is a subject and one video's is not`() {
        val lexicon = NeuroSubjects.lexicon(listOf(watch("elit gen"), watch("elit gen"), watch("kayak fishing")), NOW)

        assertThat(keys(lexicon)).containsExactly("elit gen")
        assertThat(lexicon.interests.single().videos).isEqualTo(2)
        assertThat(lexicon.phrases).containsExactly("elit gen")
        assertThat(lexicon.words).isEmpty()
    }

    @Test
    fun `one word takes three videos`() {
        assertThat(keys(NeuroSubjects.lexicon(List(2) { watch("boulder") }, NOW))).isEmpty()

        val lexicon = NeuroSubjects.lexicon(List(3) { watch("boulder") }, NOW)
        assertThat(keys(lexicon)).containsExactly("boulder")
        assertThat(lexicon.words).containsExactly("boulder")
        assertThat(lexicon.phrases).isEmpty()
    }

    @Test
    fun `a video left early is not counted`() {
        val sampled = NeuroSubjects.WATCHED_SHARE - 0.01f
        assertThat(keys(NeuroSubjects.lexicon(listOf(watch("elit gen"), watch("elit gen", share = sampled)), NOW))).isEmpty()
        assertThat(keys(NeuroSubjects.lexicon(listOf(watch("elit gen"), watch("elit gen", share = NeuroSubjects.WATCHED_SHARE)), NOW)))
            .containsExactly("elit gen")
    }

    @Test
    fun `a key repeated in one title counts once`() {
        assertThat(keys(NeuroSubjects.lexicon(listOf(watch("elit gen", "elit gen")), NOW))).isEmpty()
    }

    @Test
    fun `a shorter run gives way to the longer one all its videos hold`() {
        val both = List(2) { watch("home server", "home server rack", "server rack") }

        assertThat(keys(NeuroSubjects.lexicon(both, NOW))).containsExactly("home server rack")
    }

    @Test
    fun `a shorter run stays when a video holds it without the longer one`() {
        val watched = List(2) { watch("home server", "home server rack") } + watch("home server")

        assertThat(keys(NeuroSubjects.lexicon(watched, NOW))).containsExactly("home server", "home server rack").inOrder()
    }

    @Test
    fun `subjects come strongest first and an old watch counts less`() {
        val old = NOW - 90 * DAY
        val lexicon =
            NeuroSubjects.lexicon(
                listOf(watch("kayak fishing", at = old), watch("kayak fishing", at = old), watch("elit gen"), watch("elit gen")),
                NOW,
            )

        assertThat(keys(lexicon)).containsExactly("elit gen", "kayak fishing").inOrder()
        val (recent, faded) = lexicon.interests
        assertThat(recent.weight).isWithin(1e-6).of(1.8)
        assertThat(faded.weight).isWithin(1e-6).of(1.8 / 4)
        assertThat(faded.newest).isEqualTo(old)
    }

    @Test
    fun `a watch dated after now counts in full`() {
        val lexicon = NeuroSubjects.lexicon(List(2) { watch("elit gen", share = 1f, at = NOW + DAY) }, NOW)

        assertThat(lexicon.interests.single().weight).isWithin(1e-6).of(2.0)
    }

    @Test
    fun `a word is answered with the strongest phrase that holds it`() {
        val lexicon =
            NeuroSubjects.lexicon(
                List(3) { watch("elit gen") } + List(2) { watch("elit danger") } + List(3) { watch("boulder") },
                NOW,
            )

        assertThat(lexicon.phraseHolding("elit")).isEqualTo("elit gen")
        assertThat(lexicon.phraseHolding("gen")).isEqualTo("elit gen")
        assertThat(lexicon.phraseHolding("danger")).isEqualTo("elit danger")
    }

    @Test
    fun `a word watched as a subject of its own and a word no subject holds have no phrase`() {
        val lexicon = NeuroSubjects.lexicon(List(3) { watch("boulder") } + List(2) { watch("boulder techniqu") }, NOW)

        assertThat(lexicon.phraseHolding("boulder")).isNull()
        assertThat(lexicon.phraseHolding("kayak")).isNull()
        assertThat(lexicon.phraseHolding("eli")).isNull()
    }

    @Test
    fun `nothing watched is an empty lexicon`() {
        assertThat(NeuroSubjects.lexicon(emptyList(), NOW).isEmpty).isTrue()
        assertThat(SubjectLexicon.EMPTY.phraseHolding("elit")).isNull()
    }

    private companion object {
        const val DAY = 86_400_000L
        const val NOW = 1_000 * DAY
    }
}
