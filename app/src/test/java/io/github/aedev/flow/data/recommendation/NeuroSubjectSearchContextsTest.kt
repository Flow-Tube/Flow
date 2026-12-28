/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The subject searches go out with their context, and no channel's name goes out (#907). */
class NeuroSubjectSearchContextsTest {
    private fun watch(vararg keys: String) = NeuroContentStore.StoredWatch(keys.toList(), 0.9f, NOW)

    private val lexicon =
        NeuroSubjects.lexicon(
            List(6) { watch("orbit nine") } + List(5) { watch("fabl") } + List(4) { watch("grillhous") } + List(3) { watch("crush") },
            NOW,
        )
    private val searches =
        NeuroSearchContexts.Searches(
            mapOf("fabl" to "orbit fabl", "kimi" to "kimi ai"),
            setOf("crush"),
            listOf("kimi ai"),
        )
    private val channels = setOf("grillhous")

    private fun alone(text: String) =
        NeuroSubjectSearches
            .alone(
                DiscoveryQuery(text, QueryStrategy.DEEP_DIVE, 0.8, "test"),
                lexicon,
                emptySet(),
                searches,
                channels,
            )?.query

    @Test
    fun `the subjects go out strongest first, each as its context says it`() {
        assertThat(
            NeuroSubjectSearches.texts(lexicon, emptyMap(), searches, channels),
        ).containsExactly("orbit nine", "orbit fabl", "kimi ai").inOrder()
    }

    @Test
    fun `without contexts every subject goes out as it is`() {
        assertThat(NeuroSubjectSearches.texts(lexicon, emptyMap())).containsExactly("orbit nine", "fabl", "grillhous", "crush").inOrder()
    }

    @Test
    fun `two subjects with one search go out once`() {
        val same = NeuroSearchContexts.Searches(mapOf("fabl" to "orbit nine"), emptySet(), listOf("orbit nine"))

        assertThat(NeuroSubjectSearches.texts(lexicon, emptyMap(), same, channels)).containsExactly("orbit nine", "crush").inOrder()
    }

    @Test
    fun `no subjects, no searches`() {
        assertThat(NeuroSubjectSearches.texts(null, emptyMap(), searches, channels)).isNull()
    }

    @Test
    fun `a search of one word goes out with its context, subject or not`() {
        assertThat(alone("fabl")).isEqualTo("orbit fabl")
        assertThat(alone("kimi")).isEqualTo("kimi ai")
    }

    @Test
    fun `a word with no context that says too little is not searched`() {
        assertThat(alone("crush")).isNull()
    }

    @Test
    fun `a search that holds a channel's name does not go out`() {
        assertThat(alone("grillhous")).isNull()
        assertThat(alone("grillhous rib")).isNull()
    }

    @Test
    fun `a subject that holds a channel's name does not go out`() {
        val signed = NeuroSubjects.lexicon(List(3) { watch("grillhous kitchen tour") } + List(2) { watch("orbit nine") }, NOW)

        assertThat(
            NeuroSubjectSearches.texts(signed, emptyMap(), NeuroSearchContexts.Searches.NONE, channels),
        ).containsExactly("orbit nine")
    }

    @Test
    fun `a search of several words that names no channel is left as it is`() {
        assertThat(alone("crush depth")).isEqualTo("crush depth")
        assertThat(alone("orbit nine")).isEqualTo("orbit nine")
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
