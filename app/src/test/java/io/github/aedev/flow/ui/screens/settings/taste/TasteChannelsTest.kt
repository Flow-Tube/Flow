/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.settings.taste

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.ContentVector
import io.github.aedev.flow.data.recommendation.NeuroClusters
import io.github.aedev.flow.data.recommendation.UserBrain
import org.junit.Test

/** Your taste lists no channel's name, and no word beside the watched phrase that holds it (#907). */
class TasteChannelsTest {
    private val weights =
        mapOf(
            "orbit fabl" to 0.3,
            "fabl" to 0.25,
            "grillhous" to 0.2,
            "platter challenge" to 0.15,
            "kimi" to 0.1,
            "kimi deck" to 0.05,
            "fabl night" to 0.04,
        )
    private val brain = UserBrain(globalVector = ContentVector(topics = weights))
    private val watched =
        mapOf("orbit fabl" to 3, "fabl" to 8, "grillhous" to 9, "platter challenge" to 4, "kimi" to 5, "kimi deck" to 1, "fabl night" to 2)

    private fun groups(
        vararg clusters: NeuroClusters.TopicCluster,
        channels: Set<String> = setOf("grillhous"),
        bound: Map<String, String> = emptyMap(),
    ) = tasteGroups(
        brain,
        clusters.toList(),
        emptySet(),
        { 1.0 },
        count = 8,
        naming = TasteNaming(setOf("orbit fabl"), watched, emptyMap(), bound = bound, channels = channels),
    ).map { group -> group.members.map { it.id } }

    private val models = NeuroClusters.TopicCluster("orbit fabl", listOf("orbit fabl", "fabl", "kimi", "kimi deck"), 0.7)
    private val food = NeuroClusters.TopicCluster("grillhous", listOf("grillhous", "platter challenge"), 0.35)

    @Test
    fun `a channel's name is not listed, what was watched with it is`() {
        assertThat(groups(food).single()).containsExactly("platter challenge")
    }

    @Test
    fun `a group that was only a channel's name is not shown`() {
        val only = NeuroClusters.TopicCluster("grillhous", listOf("grillhous"), 0.2)

        assertThat(groups(models, only)).hasSize(1)
    }

    @Test
    fun `a word bound to a channel's name is not listed as it`() {
        val named = NeuroClusters.TopicCluster("platter challenge", listOf("platter challenge", "kimi"), 0.3)

        assertThat(groups(named, bound = mapOf("kimi" to "grillhous")).single()).containsExactly("platter challenge")
    }

    @Test
    fun `a channel's name names no group`() {
        val mixed = NeuroClusters.TopicCluster("grillhous", listOf("grillhous", "platter challenge", "kimi"), 0.4)

        assertThat(groups(mixed).single()).containsExactly("platter challenge", "kimi").inOrder()
    }

    @Test
    fun `a word is not listed beside the phrase of its group the viewer keeps watching`() {
        val members = groups(models).single()

        assertThat(members).contains("orbit fabl")
        assertThat(members).doesNotContain("fabl")
    }

    @Test
    fun `a phrase one video held hides no word`() {
        assertThat(groups(models).single()).containsAtLeast("kimi", "kimi deck")
    }

    @Test
    fun `a phrase of another group hides no word`() {
        val stories = NeuroClusters.TopicCluster("fabl", listOf("fabl", "kimi"), 0.4)
        val nights = NeuroClusters.TopicCluster("fabl night", listOf("fabl night"), 0.1)

        assertThat(groups(stories, nights).first()).containsExactly("fabl", "kimi")
    }

    @Test
    fun `with no channels read every watched key is listed as before`() {
        assertThat(groups(food, channels = emptySet()).single()).containsExactly("grillhous", "platter challenge")
    }
}
