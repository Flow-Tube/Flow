/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** Interests are grouped by the titles they were watched in, not by how they are spelled (#907). */
class NeuroTopicContextsTest {
    /** A title vector at [degrees] from the first axis, so the closeness of two is the cosine of their angle. */
    private fun at(degrees: Double) =
        NeuroContentStore.StoredPlay(
            NeuroTitleVectors.pack(
                FloatArray(NeuroTitleVectors.DIMENSIONS).also {
                    it[0] = cos(Math.toRadians(degrees)).toFloat()
                    it[1] = sin(Math.toRadians(degrees)).toFloat()
                },
            ),
            1L,
        )

    private fun watch(
        keys: List<String> = emptyList(),
        words: List<String> = emptyList(),
        share: Float = 0.9f,
    ) = NeuroContentStore.StoredWatch(keys, share, 1L, words)

    private fun closeness(
        contexts: NeuroTopicContexts.Contexts,
        a: String,
        b: String,
    ) = NeuroTitleVectors.cosine(contexts.vectors.getValue(a), contexts.vectors.getValue(b))

    private val watched =
        mapOf(
            "model-1" to watch(listOf("orbit nine"), listOf("model", "benchmark")),
            "model-2" to watch(listOf("lumen four"), listOf("model", "tested")),
            "bread-1" to watch(listOf("rye loaf"), listOf("oven")),
            "bread-2" to watch(listOf("rye loaf"), listOf("starter")),
        )
    private val plays = mapOf("model-1" to at(0.0), "model-2" to at(20.0), "bread-1" to at(90.0), "bread-2" to at(100.0))
    private val contexts = NeuroTopicContexts.of(watched, plays)

    @Test
    fun `an interest's context is where the titles it was watched in point`() {
        assertThat(closeness(contexts, "orbit nine", "benchmark")).isWithin(0.01).of(1.0)
        assertThat(closeness(contexts, "model", "orbit nine")).isWithin(0.02).of(cos(Math.toRadians(10.0)))
        assertThat(closeness(contexts, "orbit nine", "rye loaf")).isLessThan(0.2)
    }

    @Test
    fun `each interest knows how many watched videos held it`() {
        assertThat(contexts.videos).containsAtLeast("model", 2, "rye loaf", 2, "orbit nine", 1, "oven", 1)
    }

    @Test
    fun `a video sampled and left gives no context`() {
        val sampled = NeuroTopicContexts.of(mapOf("a" to watch(listOf("orbit nine"), share = 0.1f)), mapOf("a" to at(0.0)))

        assertThat(sampled.vectors).isEmpty()
        assertThat(sampled.videos).isEmpty()
    }

    @Test
    fun `a watched video whose title has no vector is counted without one`() {
        val unread = NeuroTopicContexts.of(mapOf("a" to watch(listOf("orbit nine"))), emptyMap())

        assertThat(unread.videos).containsExactly("orbit nine", 1)
        assertThat(unread.vectors).isEmpty()
    }

    @Test
    fun `nothing watched gives no contexts`() {
        assertThat(NeuroTopicContexts.of(emptyMap(), emptyMap()).vectors).isEmpty()
    }

    @Test
    fun `interests watched in titles about the same thing form one group`() {
        val groups = NeuroTopicContexts.groups(contexts, listOf("orbit nine", "lumen four", "model", "rye loaf", "oven", "starter"))

        assertThat(
            groups.map { it.toSet() },
        ).containsExactly(setOf("orbit nine", "lumen four", "model"), setOf("rye loaf", "oven", "starter"))
    }

    @Test
    fun `two names that share no word still meet when their titles do`() {
        val groups = NeuroTopicContexts.groups(contexts, listOf("orbit nine", "lumen four"))

        assertThat(groups.single()).containsExactly("orbit nine", "lumen four")
    }

    @Test
    fun `an interest watched in titles about nothing else stays alone`() {
        val groups = NeuroTopicContexts.groups(contexts, listOf("orbit nine", "rye loaf"))

        assertThat(groups).containsExactly(listOf("orbit nine"), listOf("rye loaf"))
    }

    @Test
    fun `an interest never watched is in no group`() {
        assertThat(NeuroTopicContexts.groups(contexts, listOf("orbit nine", "chess")).flatten()).containsExactly("orbit nine")
        assertThat(NeuroTopicContexts.groups(contexts, listOf("chess"))).isEmpty()
    }

    @Test
    fun `groups join by their average closeness, so a chain of neighbours does not pull the ends together`() {
        val chain =
            NeuroTopicContexts.of(
                (0..4).associate { "v$it" to watch(listOf("step $it")) },
                (0..4).associate { "v$it" to at(it * 40.0) },
            )

        val groups = NeuroTopicContexts.groups(chain, (0..4).map { "step $it" })

        assertThat(groups.none { "step 0" in it && "step 4" in it }).isTrue()
    }

    @Test
    fun `a closer bar keeps apart what a looser one joins`() {
        val topics = listOf("orbit nine", "lumen four")

        assertThat(NeuroTopicContexts.groups(contexts, topics, near = 0.99)).hasSize(2)
        assertThat(NeuroTopicContexts.groups(contexts, topics, near = 0.5)).hasSize(1)
    }

    @Test
    fun `the groups do not depend on the order the interests come in`() {
        val topics = listOf("orbit nine", "lumen four", "model", "rye loaf", "oven", "starter", "benchmark", "tested")

        val forward = NeuroTopicContexts.groups(contexts, topics).map { it.toSet() }.toSet()
        val backward = NeuroTopicContexts.groups(contexts, topics.reversed() + topics).map { it.toSet() }.toSet()

        assertThat(backward).isEqualTo(forward)
    }

    @Test
    fun `the pick watched closest to a group heads it`() {
        val picked = NeuroTopicContexts.nearest(contexts, listOf("orbit nine", "lumen four"), listOf("model", "oven"))

        assertThat(picked).isEqualTo("model")
    }

    @Test
    fun `no pick heads a group it was not watched near`() {
        assertThat(NeuroTopicContexts.nearest(contexts, listOf("orbit nine"), listOf("oven", "chess"))).isNull()
        assertThat(NeuroTopicContexts.nearest(contexts, listOf("chess"), listOf("model"))).isNull()
    }
}
