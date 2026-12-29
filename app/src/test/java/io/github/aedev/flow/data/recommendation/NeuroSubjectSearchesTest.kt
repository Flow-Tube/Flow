/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** One word is searched alone only when the viewer picked it or watched it as a subject of its own (#907). */
class NeuroSubjectSearchesTest {
    private fun watch(vararg keys: String) = NeuroContentStore.StoredWatch(keys.toList(), 0.9f, NOW)

    private val lexicon = NeuroSubjects.lexicon(List(4) { watch("elit gen") } + List(3) { watch("boulder") }, NOW)

    private fun query(text: String) = DiscoveryQuery(text, QueryStrategy.DEEP_DIVE, 0.8, "test")

    private fun alone(
        text: String,
        picks: Set<String> = emptySet(),
    ) = NeuroSubjectSearches.alone(query(text), lexicon, picks)?.query

    @Test
    fun `a word that is part of a watched subject is searched as that subject`() {
        assertThat(alone("elit")).isEqualTo("elit gen")
        assertThat(alone("gen")).isEqualTo("elit gen")
    }

    @Test
    fun `a word watched as a subject of its own is searched alone`() {
        assertThat(alone("boulder")).isEqualTo("boulder")
    }

    @Test
    fun `a word the viewer picked is searched alone`() {
        assertThat(alone("elit", picks = setOf("elit"))).isEqualTo("elit")
        assertThat(alone("fitness", picks = setOf("health", "fitness"))).isEqualTo("fitness")
    }

    @Test
    fun `a word no watched subject holds is not searched`() {
        assertThat(alone("factory")).isNull()
    }

    @Test
    fun `a search of several words is left as it is`() {
        assertThat(alone("factory tour")).isEqualTo("factory tour")
        assertThat(alone("elit danger")).isEqualTo("elit danger")
    }

    @Test
    fun `a word with a domain tag is judged without it`() {
        assertThat(alone("boulder:sports")).isEqualTo("boulder:sports")
        assertThat(alone("elit:tv")).isEqualTo("elit gen")
    }

    @Test
    fun `the rest of the query is kept`() {
        val asked = query("elit")
        val searched = NeuroSubjectSearches.alone(asked, lexicon, emptySet())

        assertThat(searched?.strategy).isEqualTo(asked.strategy)
        assertThat(searched?.confidence).isEqualTo(asked.confidence)
    }

    @Test
    fun `subjects are search texts strongest first, written as titles write them`() {
        val forms = mapOf("elit gen" to DisplayForm("Elite Gen"), "boulder" to DisplayForm("Bouldering"))

        assertThat(NeuroSubjectSearches.texts(lexicon, forms)).containsExactly("Elite Gen", "Bouldering").inOrder()
        assertThat(NeuroSubjectSearches.texts(lexicon, emptyMap())).containsExactly("elit gen", "boulder").inOrder()
    }

    @Test
    fun `no lexicon is no search texts`() {
        assertThat(NeuroSubjectSearches.texts(null, emptyMap())).isNull()
    }

    private companion object {
        const val NOW = 1_000L * 86_400_000L
    }
}
