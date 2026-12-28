/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.NeuroContentStore.StoredSeedYield
import org.junit.Test

/** Where hardly any seed brings anything, the floor is what fails and no seed is held back for it (#907). */
class NeuroSeedBreakerTest {
    private val now = 100L * 24 * 60 * 60 * 1000

    private fun found(
        passed: Int,
        judged: Int = 20,
    ): StoredSeedYield = NeuroSeedYield.next(null, judged, passed, passed, now)!!

    private fun yields(
        dead: Int,
        working: Int,
    ) = (List(dead) { "dead-$it" to found(0) } + List(working) { "working-$it" to found(7) }).toMap()

    @Test
    fun `with no seed that brings anything no seed is called spent`() {
        assertThat(NeuroSeedYield.spent(yields(dead = 3, working = 0), now)).isEmpty()
        assertThat(NeuroSeedYield.spent(yields(dead = 1, working = 0), now)).isEmpty()
    }

    @Test
    fun `one seed in five that works is enough`() {
        assertThat(NeuroSeedYield.spent(yields(dead = 4, working = 1), now)).hasSize(4)
    }

    @Test
    fun `one in six is not`() {
        assertThat(NeuroSeedYield.spent(yields(dead = 5, working = 1), now)).isEmpty()
    }

    @Test
    fun `lists cut short count for neither side`() {
        val yields = yields(dead = 4, working = 1) + List(6) { "short-$it" to found(passed = 0, judged = 4) }

        assertThat(NeuroSeedYield.spent(yields, now)).hasSize(4)
    }

    @Test
    fun `a seed whose one result still waits for its second look counts as not working`() {
        val yields = yields(dead = 4, working = 1) + ("edge" to found(1))

        assertThat(NeuroSeedYield.spent(yields, now)).isEmpty()
    }

    @Test
    fun `no interest is rested either while the seeds cannot be told from the floor`() {
        val groups = mapOf("dead-0" to "defence", "dead-1" to "defence", "working-0" to "baking")

        assertThat(NeuroSeedYield.restingGroups(groups, yields(dead = 2, working = 1), now)).containsExactly("defence")
        assertThat(NeuroSeedYield.restingGroups(groups, yields(dead = 2, working = 0), now)).isEmpty()
    }

    @Test
    fun `nor is a seed kept from the chips`() {
        assertThat(NeuroSeedYield.spentAtAnyAge(yields(dead = 4, working = 1), now)).hasSize(4)
        assertThat(NeuroSeedYield.spentAtAnyAge(yields(dead = 5, working = 1), now)).isEmpty()
    }
}
