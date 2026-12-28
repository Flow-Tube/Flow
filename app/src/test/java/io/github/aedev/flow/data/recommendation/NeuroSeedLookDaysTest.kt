/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test

/**
 * The day counters also say what the looks that test the memory's own rules brought: a second look after
 * one low list, a seed back from a rest, a seed asked while it rested, and lists too short to judge.
 */
class NeuroSeedLookDaysTest {
    private val now = 1_800_000_000_000L
    private val hour = 60L * 60L * 1000L
    private val day = 24L * hour

    private fun store() = NeuroContentStore(mockk(relaxed = true), persisted = false)

    private fun NeuroContentStore.total() =
        seedDays().values.fold(NeuroContentStore.StoredSeedDay()) { sum, one ->
            sum.copy(
                lists = sum.lists + one.lists,
                short = sum.short + one.short,
                second = sum.second + one.second,
                secondWorked = sum.secondWorked + one.secondWorked,
                back = sum.back + one.back,
                backWorked = sum.backWorked + one.backWorked,
                early = sum.early + one.early,
                earlyWorked = sum.earlyWorked + one.earlyWorked,
            )
        }

    @Test
    fun `a first look at a seed is no test of the rules`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 6, now = now)

        val total = store.total()
        assertThat(total.lists).isEqualTo(1)
        assertThat(total.second + total.back + total.early).isEqualTo(0)
    }

    @Test
    fun `a second look that brings more is counted as one that worked`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 1, now = now)
        store.putSeedYield("seed", judged = 20, passed = 4, now = now + 7 * hour)

        val total = store.total()
        assertThat(total.second).isEqualTo(1)
        assertThat(total.secondWorked).isEqualTo(1)
    }

    @Test
    fun `a second look that brings one again is counted as one that did not work`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 1, now = now)
        store.putSeedYield("seed", judged = 20, passed = 1, now = now + 7 * hour)

        val total = store.total()
        assertThat(total.second).isEqualTo(1)
        assertThat(total.secondWorked).isEqualTo(0)
    }

    @Test
    fun `a seed back from its rest is counted with what it then brought`() {
        val store = store()
        store.putSeedYield("dead", judged = 20, passed = 0, now = now)
        store.putSeedYield("alive", judged = 20, passed = 0, now = now)
        store.putSeedYield("dead", judged = 20, passed = 0, now = now + 8 * day)
        store.putSeedYield("alive", judged = 20, passed = 5, now = now + 8 * day)

        val total = store.total()
        assertThat(total.back).isEqualTo(2)
        assertThat(total.backWorked).isEqualTo(1)
        assertThat(total.early).isEqualTo(0)
    }

    @Test
    fun `a seed asked while it rests is counted apart`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 0, now = now)
        store.putSeedYield("seed", judged = 20, passed = 3, now = now + 2 * day)

        val total = store.total()
        assertThat(total.early).isEqualTo(1)
        assertThat(total.earlyWorked).isEqualTo(1)
        assertThat(total.back).isEqualTo(0)
    }

    @Test
    fun `a look after a list that worked is a plain look again`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 0, now = now)
        store.putSeedYield("seed", judged = 20, passed = 5, now = now + 8 * day)
        store.putSeedYield("seed", judged = 20, passed = 5, now = now + 9 * day)

        assertThat(store.total().back).isEqualTo(1)
    }

    @Test
    fun `the same list read twice within its cache life counts no second look`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 1, now = now)
        store.putSeedYield("seed", judged = 20, passed = 1, now = now + hour)

        val total = store.total()
        assertThat(total.lists).isEqualTo(1)
        assertThat(total.second).isEqualTo(0)
    }

    @Test
    fun `lists too short to judge are counted and judge nothing`() {
        val store = store()
        store.countShortSeedLists(2, now)
        store.countShortSeedLists(0, now)

        val total = store.total()
        assertThat(total.short).isEqualTo(2)
        assertThat(total.lists).isEqualTo(0)
        assertThat(store.seedYields(now)).isEmpty()
    }

    @Test
    fun `days written before these counters read as days without such looks`() {
        val old = NeuroContentStore.StoredSeedDay(lists = 3, passed = 9, dead = 1)

        val counted = NeuroSeedYield.counted(mapOf("2026-01-01" to old), passed = 4, now = now, look = NeuroSeedYield.Look.BACK)

        assertThat(counted.getValue("2026-01-01")).isEqualTo(old)
        assertThat(counted.values.sumOf { it.back }).isEqualTo(1)
    }
}
