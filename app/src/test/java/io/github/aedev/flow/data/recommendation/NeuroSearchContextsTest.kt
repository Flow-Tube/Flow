/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** An interest that says too little alone is searched with what it was watched beside (#907). */
class NeuroSearchContextsTest {
    private val common = setOf("fabl", "orbit", "pro", "max", "small", "wonder", "crush")
    private val weights = mapOf("orbit nine" to 0.9, "kimi" to 0.5, "glm" to 0.4, "fabl" to 0.3, "lathe" to 0.2)

    private fun searches(
        vararg groups: List<String>,
        picks: Set<String> = emptySet(),
        subjects: Set<String> = emptySet(),
        videos: Map<String, Int> = emptyMap(),
        named: Set<String> = emptySet(),
        parents: Map<String, String> = emptyMap(),
    ) = NeuroSearchContexts.of(groups.toList(), weights, picks, subjects, videos, common::contains, named::contains, parents::get)

    @Test
    fun `a word goes out as the phrase of its group that holds it`() {
        val found = searches(listOf("fabl", "orbit fabl", "kimi"), subjects = setOf("fabl"), videos = mapOf("orbit fabl" to 2))

        assertThat(found.said).containsExactly("fabl", "orbit fabl")
        assertThat(found.unsaid).isEmpty()
    }

    @Test
    fun `a phrase one video held gives no context`() {
        val found = searches(listOf("fabl", "orbit fabl"), subjects = setOf("fabl"), videos = mapOf("orbit fabl" to 1))

        assertThat(found.said).isEmpty()
        assertThat(found.unsaid).containsExactly("fabl")
    }

    @Test
    fun `a phrase of another group gives no context`() {
        val found = searches(listOf("fabl"), listOf("orbit fabl"), subjects = setOf("fabl"), videos = mapOf("orbit fabl" to 3))

        assertThat(found.said).isEmpty()
    }

    @Test
    fun `with no phrase the word goes out beside its parent`() {
        val found = searches(listOf("kimi", "glm"), subjects = setOf("kimi"), parents = mapOf("kimi" to "ai"))

        assertThat(found.said).containsExactly("kimi", "kimi ai")
    }

    @Test
    fun `a parent the word already spells out is not said twice`() {
        val found = searches(listOf("openai"), subjects = setOf("openai"), parents = mapOf("openai" to "ai"))

        assertThat(found.said).isEmpty()
        assertThat(found.unsaid).isEmpty()
    }

    @Test
    fun `with no parent the word goes out beside the strongest other subject of its group`() {
        val found = searches(listOf("lathe", "glm", "kimi", "orbit nine"), subjects = setOf("lathe", "kimi", "orbit nine"))

        assertThat(found.said).containsEntry("lathe", "lathe orbit nine")
        assertThat(found.said).containsEntry("kimi", "kimi orbit nine")
    }

    @Test
    fun `a member that is no subject gives no context`() {
        val found = searches(listOf("lathe", "glm"), subjects = setOf("lathe"))

        assertThat(found.said).isEmpty()
        assertThat(found.unsaid).isEmpty()
    }

    @Test
    fun `an everyday word with no context is not searched, a rare one is searched as it is`() {
        val found = searches(listOf("crush"), listOf("lathe"), subjects = setOf("crush", "lathe"))

        assertThat(found.unsaid).containsExactly("crush")
        assertThat(found.said).isEmpty()
    }

    @Test
    fun `a phrase of everyday words needs a context too`() {
        val found =
            searches(
                listOf("pro max"),
                listOf("small wonder"),
                subjects = setOf("pro max", "small wonder"),
                parents = mapOf("pro max" to "smartphones"),
            )

        assertThat(found.said).containsExactly("pro max", "pro max smartphones")
        assertThat(found.unsaid).containsExactly("small wonder")
    }

    @Test
    fun `a phrase with a rare word says enough`() {
        val found = searches(listOf("orbit nine"), subjects = setOf("orbit nine"), parents = mapOf("orbit nine" to "ai"))

        assertThat(found.said).isEmpty()
        assertThat(found.unsaid).isEmpty()
    }

    @Test
    fun `a pick is searched as picked`() {
        val found =
            searches(
                listOf("fabl", "kimi"),
                picks = setOf("fabl", "kimi"),
                subjects = setOf("fabl", "kimi"),
                parents =
                    mapOf("kimi" to "ai"),
            )

        assertThat(found.said).isEmpty()
        assertThat(found.unsaid).isEmpty()
    }

    @Test
    fun `a word that is no subject is searched only when titles used it as a name`() {
        val parents = mapOf("kimi" to "ai", "glm" to "ai", "crush" to "ai")

        val found = searches(listOf("kimi", "glm", "crush"), named = setOf("glm", "crush"), parents = parents)

        assertThat(found.said).containsExactly("glm", "glm ai")
        assertThat(found.unsaid).isEmpty()
    }

    @Test
    fun `the names that are no subject follow the subjects, strongest first`() {
        val parents = mapOf("kimi" to "ai", "glm" to "ai", "lathe" to "workshop")

        val found =
            searches(listOf("kimi", "glm"), listOf("lathe"), subjects = setOf("lathe"), named = setOf("kimi", "glm"), parents = parents)

        assertThat(found.names).containsExactly("kimi ai", "glm ai").inOrder()
    }

    @Test
    fun `nothing to read gives nothing`() {
        assertThat(searches().said).isEmpty()
        assertThat(NeuroSearchContexts.Searches.NONE.names).isEmpty()
    }
}
