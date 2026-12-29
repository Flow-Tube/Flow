/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test

/** The store counts, day by day, the related lists read and how many of them brought next to nothing (#907). */
class NeuroSeedDaysTest {
    private val now = 100L * 24 * 60 * 60 * 1000
    private val day = 24L * 60 * 60 * 1000

    private fun store() = NeuroContentStore(mockk(relaxed = true), persisted = false)

    @Test
    fun `a day counts its lists, what they brought and the ones that brought next to nothing`() {
        val store = store()

        store.putSeedYield("a", judged = 20, passed = 9, now = now)
        store.putSeedYield("b", judged = 20, passed = 0, now = now)
        store.putSeedYield("c", judged = 20, passed = 1, now = now)

        val counted = store.seedDays().values.single()
        assertThat(counted.lists).isEqualTo(3)
        assertThat(counted.passed).isEqualTo(10)
        assertThat(counted.dead).isEqualTo(2)
    }

    @Test
    fun `each day is counted apart`() {
        val store = store()

        store.putSeedYield("a", judged = 20, passed = 9, now = now)
        store.putSeedYield("a", judged = 20, passed = 4, now = now + 2 * day)

        assertThat(store.seedDays()).hasSize(2)
        assertThat(store.seedDays().values.map { it.passed }).containsExactly(9, 4)
    }

    @Test
    fun `a list read again from the cache is not counted twice`() {
        val store = store()

        store.putSeedYield("a", judged = 20, passed = 9, now = now)
        store.putSeedYield("a", judged = 20, passed = 9, now = now + 60_000)

        assertThat(
            store
                .seedDays()
                .values
                .single()
                .lists,
        ).isEqualTo(1)
    }

    @Test
    fun `a list cut short is not counted`() {
        val store = store()

        store.putSeedYield("a", judged = NeuroSeedYield.MIN_JUDGED - 1, passed = 0, now = now)

        assertThat(store.seedDays()).isEmpty()
    }

    @Test
    fun `only the last sixty days are kept`() {
        val store = store()

        repeat(
            NeuroSeedYield.DAYS_KEPT + 5,
        ) { index -> store.putSeedYield("seed-$index", judged = 20, passed = 3, now = now + index * day) }

        assertThat(store.seedDays()).hasSize(NeuroSeedYield.DAYS_KEPT)
    }

    @Test
    fun `the days outlive a rebuild of the interests, which forgets the verdicts`() {
        val store = store()
        store.putSeedYield("a", judged = 20, passed = 0, now = now)

        store.replaceWatched(mapOf("video" to NeuroContentStore.StoredWatch(keys = listOf("zig server"), share = 1f, at = now)), now)

        assertThat(store.seedYields(now)).isEmpty()
        assertThat(store.seedDays()).hasSize(1)
    }
}
