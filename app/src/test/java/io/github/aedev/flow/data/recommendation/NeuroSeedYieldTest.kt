/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.NeuroContentStore.StoredSeedYield
import org.junit.Test

/** A related seed is judged by what its list brought, and only for a while (#907). */
class NeuroSeedYieldTest {
    private val now = 100L * 24 * 60 * 60 * 1000
    private val day = 24L * 60 * 60 * 1000

    private fun found(
        judged: Int,
        passed: Int,
        daysAgo: Int = 0,
        best: Int = passed,
    ): StoredSeedYield = NeuroSeedYield.next(null, judged, passed, passed, now - daysAgo * day)!!.copy(best = best)

    private val working = "working" to found(20, 6)

    @Test
    fun `a whole list with nothing past the floor spends its seed`() {
        assertThat(NeuroSeedYield.isSpent(found(judged = 20, passed = 0), now)).isTrue()
        assertThat(NeuroSeedYield.isSpent(found(judged = 13, passed = 0), now)).isTrue()
    }

    @Test
    fun `a list that brought two results or more does not`() {
        assertThat(NeuroSeedYield.isSpent(found(judged = 20, passed = 2), now)).isFalse()
        assertThat(NeuroSeedYield.isSpent(found(judged = 15, passed = 7), now)).isFalse()
    }

    @Test
    fun `a list cut short is no verdict`() {
        assertThat(NeuroSeedYield.isSpent(found(judged = NeuroSeedYield.MIN_JUDGED - 1, passed = 0), now)).isFalse()
        assertThat(NeuroSeedYield.isSpent(found(judged = NeuroSeedYield.MIN_JUDGED, passed = 0), now)).isTrue()
    }

    @Test
    fun `a spent seed may be asked again after a week`() {
        assertThat(NeuroSeedYield.isSpent(found(judged = 20, passed = 0, daysAgo = 6), now)).isTrue()
        assertThat(NeuroSeedYield.isSpent(found(judged = 20, passed = 0, daysAgo = 7), now)).isFalse()
    }

    @Test
    fun `only the spent seeds are listed`() {
        val yields = mapOf("dead" to found(20, 0), "working" to found(20, 9), "short" to found(4, 0), "old" to found(20, 0, daysAgo = 40))

        assertThat(NeuroSeedYield.spent(yields, now)).containsExactly("dead")
    }

    @Test
    fun `two spent seeds of one interest and none that worked rest it`() {
        val groups = mapOf("a" to "defence", "b" to "defence", "c" to "coding", "working" to "baking")
        val yields = mapOf("a" to found(20, 0), "b" to found(19, 0), "c" to found(20, 0), working)

        assertThat(NeuroSeedYield.restingGroups(groups, yields, now)).containsExactly("defence")
    }

    @Test
    fun `one spent seed leaves the interest its next seed`() {
        val groups = mapOf("a" to "defence", "b" to "defence", "working" to "baking")

        assertThat(NeuroSeedYield.restingGroups(groups, mapOf("a" to found(20, 0), working), now)).isEmpty()
    }

    @Test
    fun `an interest one of whose seeds brought something is not rested`() {
        val groups = mapOf("a" to "coding", "b" to "coding", "c" to "coding")
        val yields = mapOf("a" to found(20, 0), "b" to found(20, 0), "c" to found(20, 8))

        assertThat(NeuroSeedYield.restingGroups(groups, yields, now)).isEmpty()
    }

    @Test
    fun `a seed that worked before it ran dry still speaks for its interest`() {
        val groups = mapOf("a" to "coding", "b" to "coding", "c" to "coding", "working" to "baking")
        val yields = mapOf("a" to found(20, 0), "b" to found(20, 0), "c" to found(20, 0, best = 6), working)

        assertThat(NeuroSeedYield.restingGroups(groups, yields, now)).isEmpty()
    }

    @Test
    fun `verdicts whose rest is over rest nothing`() {
        val groups = mapOf("a" to "defence", "b" to "defence", "working" to "baking")
        val yields = mapOf("a" to found(20, 0, daysAgo = 8), "b" to found(20, 0), working)

        assertThat(NeuroSeedYield.restingGroups(groups, yields, now)).isEmpty()
    }

    @Test
    fun `the seeds no interest holds are never rested together`() {
        val groups =
            mapOf(
                "a" to NeuroSeedGroups.UNFILED,
                "b" to NeuroSeedGroups.UNFILED,
                "c" to NeuroSeedGroups.UNFILED,
                "working" to "baking",
            )
        val yields = mapOf("a" to found(20, 0), "b" to found(20, 0), "c" to found(20, 0), working)

        assertThat(NeuroSeedYield.restingGroups(groups, yields, now)).isEmpty()
    }

    @Test
    fun `a judged seed that is no candidate any more counts for no interest`() {
        val yields = mapOf("gone1" to found(20, 0), "gone2" to found(20, 0), working)

        assertThat(NeuroSeedYield.restingGroups(emptyMap(), yields, now)).isEmpty()
    }
}
