/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A word is grouped with the phrase that holds it (#907). */
class NeuroBesidePhrasesTest {
    private val east = floatArrayOf(1f, 0f)
    private val northEast = floatArrayOf(0.8f, 0.6f)
    private val north = floatArrayOf(0f, 1f)

    private fun contexts(
        vectors: Map<String, FloatArray>,
        videos: Map<String, Int>,
    ) = NeuroTopicContexts.Contexts(vectors, videos)

    @Test
    fun `a word joins the group of the phrase that holds it`() {
        val known = contexts(mapOf("fabl" to east, "orbit fabl" to northEast, "tale" to east), mapOf("orbit fabl" to 2))

        val groups = NeuroTopicContexts.besidePhrases(known, listOf(listOf("fabl", "tale"), listOf("orbit fabl", "kimi")))

        assertThat(groups).containsExactly(listOf("tale"), listOf("orbit fabl", "kimi", "fabl"))
    }

    @Test
    fun `a word watched far from the phrase stays where it is`() {
        val known = contexts(mapOf("fabl" to east, "orbit fabl" to north), mapOf("orbit fabl" to 2))
        val groups = listOf(listOf("fabl"), listOf("orbit fabl"))

        assertThat(NeuroTopicContexts.besidePhrases(known, groups)).isEqualTo(groups)
    }

    @Test
    fun `a phrase of one video takes no word`() {
        val known = contexts(mapOf("fabl" to east, "orbit fabl" to east), mapOf("orbit fabl" to 1))
        val groups = listOf(listOf("fabl"), listOf("orbit fabl"))

        assertThat(NeuroTopicContexts.besidePhrases(known, groups)).isEqualTo(groups)
    }

    @Test
    fun `of several phrases the one most videos held takes the word`() {
        val known =
            contexts(
                mapOf("fabl" to east, "orbit fabl" to east, "fabl deck" to east),
                mapOf("orbit fabl" to 2, "fabl deck" to 5),
            )

        val groups = NeuroTopicContexts.besidePhrases(known, listOf(listOf("fabl"), listOf("orbit fabl"), listOf("fabl deck")))

        assertThat(groups).containsExactly(listOf("orbit fabl"), listOf("fabl deck", "fabl"))
    }

    @Test
    fun `a group left empty is dropped and one already holding both is unchanged`() {
        val known = contexts(mapOf("fabl" to east, "orbit fabl" to east), mapOf("orbit fabl" to 2))

        assertThat(
            NeuroTopicContexts.besidePhrases(known, listOf(listOf("fabl"), listOf("orbit fabl"))),
        ).containsExactly(listOf("orbit fabl", "fabl"))
        assertThat(
            NeuroTopicContexts.besidePhrases(known, listOf(listOf("fabl", "orbit fabl"))),
        ).containsExactly(listOf("fabl", "orbit fabl"))
    }

    @Test
    fun `a word no title was read for stays where it is`() {
        val known = contexts(mapOf("orbit fabl" to east), mapOf("orbit fabl" to 2))
        val groups = listOf(listOf("fabl"), listOf("orbit fabl"))

        assertThat(NeuroTopicContexts.besidePhrases(known, groups)).isEqualTo(groups)
    }
}
