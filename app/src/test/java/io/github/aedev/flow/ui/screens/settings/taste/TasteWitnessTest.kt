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

/** Your taste lists no phrase that only one watched title bears out (#907). */
class TasteWitnessTest {
    private val weights = mapOf("orbit nine" to 0.3, "model incom" to 0.2, "groovebox" to 0.15, "kimi" to 0.1, "final nail" to 0.05)
    private val brain = UserBrain(globalVector = ContentVector(topics = weights))
    private val watched =
        mapOf(
            "orbit nine" to 4,
            "model incom" to 1,
            "groovebox" to 1,
            "custom groovebox" to 1,
            "kimi" to 3,
            "final nail" to 1,
        )

    private fun groups(
        vararg clusters: NeuroClusters.TopicCluster,
        unwitnessed: Set<String> = setOf("model incom", "custom groovebox"),
        bound: Map<String, String> = mapOf("groovebox" to "custom groovebox"),
    ) = tasteGroups(
        brain,
        clusters.toList(),
        emptySet(),
        { 1.0 },
        count = 8,
        naming = TasteNaming(setOf("orbit nine"), watched, emptyMap(), bound = bound, unwitnessed = unwitnessed),
    ).map { group -> group.members.map { it.id } }

    private val models =
        NeuroClusters.TopicCluster(
            "orbit nine",
            listOf("orbit nine", "model incom", "groovebox", "kimi", "final nail"),
            0.8,
        )

    @Test
    fun `a phrase one title wrote and nothing else bears out is not listed`() {
        assertThat(groups(models).single()).doesNotContain("model incom")
    }

    @Test
    fun `a phrase with a second witness is listed`() {
        assertThat(groups(models).single()).containsExactly("orbit nine", "kimi", "final nail")
    }

    @Test
    fun `a word bound to such a phrase is listed neither as the phrase nor alone`() {
        assertThat(groups(models).single()).containsNoneOf("groovebox", "custom groovebox")
    }

    @Test
    fun `a group of nothing else is not shown`() {
        val wording = NeuroClusters.TopicCluster("model incom", listOf("model incom", "groovebox"), 0.3)

        assertThat(groups(models, wording)).hasSize(1)
    }

    @Test
    fun `with every phrase borne out the list is as before`() {
        assertThat(groups(models, unwitnessed = emptySet()).single())
            .containsExactly("orbit nine", "kimi", "model incom", "custom groovebox", "final nail")
    }
}
