/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test

/** The content store keeps what each related seed's list brought, on the device only (#907). */
class NeuroSeedYieldStoreTest {
    private val now = 100L * 24 * 60 * 60 * 1000
    private val day = 24L * 60 * 60 * 1000

    private fun store() = NeuroContentStore(mockk(relaxed = true), persisted = false)

    @Test
    fun `what a seed's list brought is kept by its video id`() {
        val store = store()

        store.putSeedYield("seed", judged = 20, passed = 7, now = now)

        val kept = store.seedYields(now).getValue("seed")
        assertThat(kept.judged).isEqualTo(20)
        assertThat(kept.passed).isEqualTo(7)
        assertThat(kept.best).isEqualTo(7)
        assertThat(kept.at).isEqualTo(now)
    }

    @Test
    fun `an empty list is not kept`() {
        val store = store()

        store.putSeedYield("seed", judged = 0, passed = 0, now = now)
        store.putSeedYield("", judged = 20, passed = 3, now = now)

        assertThat(store.seedYields(now)).isEmpty()
    }

    @Test
    fun `the most a seed ever brought stays when a later list brings less`() {
        val store = store()

        store.putSeedYield("seed", judged = 20, passed = 6, now = now)
        store.putSeedYield("seed", judged = 20, passed = 1, now = now + day)

        val kept = store.seedYields(now + day).getValue("seed")
        assertThat(kept.passed).isEqualTo(1)
        assertThat(kept.best).isEqualTo(6)
    }

    @Test
    fun `a seed found spent again rests twice as long`() {
        val store = store()

        store.putSeedYield("seed", judged = 20, passed = 0, now = now)
        store.putSeedYield("seed", judged = 18, passed = 0, now = now + 8 * day)

        val kept = store.seedYields(now + 8 * day).getValue("seed")
        assertThat(kept.spells).isEqualTo(2)
        assertThat(NeuroSeedYield.isSpent(kept, now + 21 * day)).isTrue()
        assertThat(NeuroSeedYield.isSpent(kept, now + 22 * day)).isFalse()
    }

    @Test
    fun `a seed's row leaves eight weeks after its list was last read`() {
        val store = store()

        store.putSeedYield("seed", judged = 20, passed = 0, now = now)

        assertThat(store.seedYields(now + 55 * day)).containsKey("seed")
        assertThat(store.seedYields(now + 56 * day)).isEmpty()
    }

    @Test
    fun `only the newest verdicts are kept`() {
        val store = store()

        repeat(NeuroSeedYield.MAX_KEPT + 40) { index -> store.putSeedYield("seed-$index", judged = 20, passed = 0, now = now + index) }

        val kept = store.seedYields(now + 1_000)
        assertThat(kept).hasSize(NeuroSeedYield.MAX_KEPT)
        assertThat(kept).containsKey("seed-${NeuroSeedYield.MAX_KEPT + 39}")
        assertThat(kept).doesNotContainKey("seed-0")
    }

    @Test
    fun `learning the interests again forgets the verdicts made against the old ones`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 0, now = now)

        store.replaceWatched(mapOf("video" to NeuroContentStore.StoredWatch(keys = listOf("zig server"), share = 1f, at = now)), now)

        assertThat(store.seedYields(now)).isEmpty()
    }

    @Test
    fun `putting the old interests back forgets them too`() {
        val store = store()
        store.putSeedYield("seed", judged = 20, passed = 0, now = now)

        store.replaceWatched(emptyMap(), 0L)

        assertThat(store.seedYields(now)).isEmpty()
    }

    @Test
    fun `a verdict is not a change to the stored videos`() {
        val store = store()
        val before = store.revision

        store.putSeedYield("seed", judged = 20, passed = 0, now = now)

        assertThat(store.revision).isEqualTo(before)
    }
}
