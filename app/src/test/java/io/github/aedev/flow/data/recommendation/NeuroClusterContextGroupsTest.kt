/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Interests grouped by their watched titles keep that group; the topic graph sorts out only the rest (#907). */
class NeuroClusterContextGroupsTest {
    private val scores =
        mapOf(
            "orbit nine" to 0.4,
            "lumen four" to 0.3,
            "model" to 0.2,
            "rye loaf" to 0.25,
            "chess" to 0.5,
            "openings" to 0.1,
        )
    private val affinities = mapOf("chess|openings" to 0.5, "model|rye loaf" to 0.9)

    private fun clusters(groups: List<List<String>> = emptyList()) =
        NeuroClusters.buildClusters(
            topicScores = scores,
            affinities = affinities,
            channelTopicProfiles = emptyMap(),
            categories = emptyList(),
            normalizeLemma = { it },
            contextGroups = groups,
        )

    @Test
    fun `a context group is a cluster as it stands, whatever the links say`() {
        val built = clusters(listOf(listOf("orbit nine", "lumen four", "model"), listOf("rye loaf")))

        assertThat(built.map { it.topics.toSet() }).containsAtLeast(setOf("orbit nine", "lumen four", "model"), setOf("rye loaf"))
    }

    @Test
    fun `a group is led by its strongest interest and weighs what its interests weigh`() {
        val group = clusters(listOf(listOf("model", "lumen four", "orbit nine"))).first { "model" in it.topics }

        assertThat(group.representative).isEqualTo("orbit nine")
        assertThat(group.topics).containsExactly("orbit nine", "lumen four", "model").inOrder()
        assertThat(group.mass).isWithin(1e-9).of(0.9)
    }

    @Test
    fun `interests outside every group are still joined by their links`() {
        val built = clusters(listOf(listOf("orbit nine", "lumen four")))

        assertThat(built.map { it.topics.toSet() }).contains(setOf("chess", "openings"))
    }

    @Test
    fun `clusters come strongest first, groups among them`() {
        val built = clusters(listOf(listOf("orbit nine", "lumen four", "model")))

        assertThat(built.map { it.mass }).isInOrder(Comparator.reverseOrder<Double>())
    }

    @Test
    fun `an interest the brain no longer holds drops out of its group`() {
        val built = clusters(listOf(listOf("orbit nine", "forgotten"), listOf("gone")))

        assertThat(built.flatMap { it.topics }).containsNoneOf("forgotten", "gone")
        assertThat(built.flatMap { it.topics }).containsExactlyElementsIn(scores.keys)
    }

    @Test
    fun `every interest is in exactly one cluster`() {
        val built = clusters(listOf(listOf("orbit nine", "lumen four", "model"), listOf("rye loaf")))

        assertThat(built.flatMap { it.topics }).containsExactlyElementsIn(scores.keys)
    }

    @Test
    fun `without context groups the clusters are the ones the links alone give`() {
        val plain =
            NeuroClusters.buildClusters(
                topicScores = scores,
                affinities = affinities,
                channelTopicProfiles = emptyMap(),
                categories = emptyList(),
                normalizeLemma = { it },
            )

        assertThat(clusters()).isEqualTo(plain)
        assertThat(plain.map { it.topics.toSet() }).contains(setOf("model", "rye loaf"))
    }
}
