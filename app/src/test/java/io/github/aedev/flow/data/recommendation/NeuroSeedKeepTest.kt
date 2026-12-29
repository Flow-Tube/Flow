/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test

/** The store keeps a seed's verdict over the rows of seeds that simply worked, and what a chip could show beside what Home could (#907). */
class NeuroSeedKeepTest {
    private val now = 100L * 24 * 60 * 60 * 1000
    private val day = 24L * 60 * 60 * 1000

    private fun store() = NeuroContentStore(mockk(relaxed = true), persisted = false)

    @Test
    fun `when the rows are too many a resting seed's verdict outlives newer rows of working seeds`() {
        val store = store()
        store.putSeedYield("spent", judged = 20, passed = 0, now = now)

        repeat(
            NeuroSeedYield.MAX_KEPT + 40,
        ) { index -> store.putSeedYield("working-$index", judged = 20, passed = 6, now = now + 1 + index) }

        val kept = store.seedYields(now + 1_000)
        assertThat(kept).hasSize(NeuroSeedYield.MAX_KEPT)
        assertThat(kept).containsKey("spent")
        assertThat(kept).doesNotContainKey("working-0")
        assertThat(kept).containsKey("working-${NeuroSeedYield.MAX_KEPT + 39}")
    }

    @Test
    fun `so does the row of a seed whose one result waits for a second look`() {
        val store = store()
        store.putSeedYield("edge", judged = 20, passed = 1, now = now)

        repeat(
            NeuroSeedYield.MAX_KEPT + 40,
        ) { index -> store.putSeedYield("working-$index", judged = 20, passed = 6, now = now + 1 + index) }

        assertThat(store.seedYields(now + 1_000).getValue("edge").lows).isEqualTo(1)
    }

    @Test
    fun `a verdict whose rest is over goes before one still resting`() {
        val store = store()
        store.putSeedYield("rested", judged = 20, passed = 0, now = now)
        val later = now + 10 * day

        repeat(NeuroSeedYield.MAX_KEPT + 1) { index -> store.putSeedYield("resting-$index", judged = 20, passed = 0, now = later + index) }

        assertThat(store.seedYields(later + 1_000)).doesNotContainKey("rested")
    }

    @Test
    fun `what a list held of any age is kept beside what Home could show`() {
        val store = store()

        store.putSeedYield("seed", judged = 20, passed = 0, now = now, ofAnyAge = 9)

        val kept = store.seedYields(now).getValue("seed")
        assertThat(kept.passed).isEqualTo(0)
        assertThat(kept.ofAnyAge).isEqualTo(9)
    }

    @Test
    fun `a seed spent for Home whose list is on the subject but old is not spent for a chip`() {
        val store = store()
        store.putSeedYield("old-list", judged = 20, passed = 0, now = now, ofAnyAge = 9)
        store.putSeedYield("dead", judged = 20, passed = 0, now = now, ofAnyAge = 1)
        store.putSeedYield("working", judged = 20, passed = 7, now = now)

        val yields = store.seedYields(now)
        assertThat(NeuroSeedYield.spent(yields, now)).containsExactly("old-list", "dead")
        assertThat(NeuroSeedYield.spentAtAnyAge(yields, now)).containsExactly("dead")
    }

    @Test
    fun `a list read again within two hours changes nothing kept`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 1, now = now)

        store.putSeedYield("seed", judged = 20, passed = 1, now = now + 60_000)

        val kept = store.seedYields(now + 60_000).getValue("seed")
        assertThat(kept.lows).isEqualTo(1)
        assertThat(kept.at).isEqualTo(now)
    }
}
