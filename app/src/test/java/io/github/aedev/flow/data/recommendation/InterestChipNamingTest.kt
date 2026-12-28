/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Two groups about one maker were both named after their most-watched word and read alike on
 * Home ("Loaf", "Loaf Oven"). A chip takes the first name its group has on Your taste.
 */
class InterestChipNamingTest {
    private val now = 1_800_000_000_000L
    private val starter = NeuroClusters.TopicCluster("sourdough starter", listOf("sourdough starter", "loaf", "rye flour"), 1.0)
    private val ovens = NeuroClusters.TopicCluster("loaf oven", listOf("loaf oven", "loaf", "steam"), 0.8)
    private val clusters = listOf(starter, ovens)
    private val groups = InterestChips.groups(clusters, { true })
    private val set = InterestChips.stable(InterestChipSet(), groups, now)
    private val watched = mapOf("loaf" to 9, "sourdough starter" to 4, "loaf oven" to 3, "rye flour" to 2, "steam" to 1)

    private val naming =
        InterestGroupNaming(
            subjects = setOf("sourdough starter", "loaf oven"),
            watched = watched,
            pickLabels = emptyMap(),
        )

    @Test
    fun `without title reading both chips read as their most watched word`() {
        val chips = InterestChips.chips(set, groups) { watched[it] ?: 0 }

        assertThat(chips.map { it.label }).containsExactly("Loaf", "Loaf")
    }

    @Test
    fun `a chip reads as the first name of its group on Your taste`() {
        val names = naming.firstNames(clusters.map { it.representative to it.topics }) { true }
        val chips =
            InterestChips.chips(set, groups, labelOf = { names[it.representative]?.let { key -> naming.label(emptyMap(), key) } }) {
                watched[it]
                    ?: 0
            }

        assertThat(chips.map { it.label }).containsExactly("Sourdough Starter", "Loaf Oven").inOrder()
    }

    @Test
    fun `a group title reading names nothing in keeps the name it had`() {
        val chips = InterestChips.chips(set, groups, labelOf = { null }) { watched[it] ?: 0 }

        assertThat(chips.map { it.label }).containsExactly("Loaf", "Loaf")
    }

    @Test
    fun `the first name of a group is the one its row on Your taste starts with`() {
        val ordered = naming.ordered(starter.topics) { true }

        assertThat(naming.firstNames(listOf("group" to starter.topics)) { true }).containsExactly("group", ordered.members.first())
        assertThat(naming.firstNames(listOf("empty" to emptyList<String>())) { true }).isEmpty()
    }
}
