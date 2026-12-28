/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.NeuroContentStore.StoredSeedYield
import org.junit.Test

/** One result is not a verdict on a seed, and a spent seed rests a week at first, longer each time in a row (#907). */
class NeuroSeedRestTest {
    private val now = 100L * 24 * 60 * 60 * 1000
    private val day = 24L * 60 * 60 * 1000
    private val hour = 60L * 60 * 1000

    private fun looks(vararg passedAtDay: Pair<Int, Int>): StoredSeedYield {
        var kept: StoredSeedYield? = null
        passedAtDay.forEach { (passed, atDay) -> kept = NeuroSeedYield.next(kept, 20, passed, passed, now + atDay * day) ?: kept }
        return kept!!
    }

    @Test
    fun `a list with nothing spends its seed at the first look`() {
        assertThat(NeuroSeedYield.isSpent(looks(0 to 0), now)).isTrue()
    }

    @Test
    fun `a list with one result does not, on its own`() {
        val kept = looks(1 to 0)

        assertThat(NeuroSeedYield.isSpent(kept, now)).isFalse()
        assertThat(kept.lows).isEqualTo(1)
    }

    @Test
    fun `a second list with one result does`() {
        assertThat(NeuroSeedYield.isSpent(looks(1 to 0, 1 to 1), now + day)).isTrue()
    }

    @Test
    fun `one result and then nothing does too`() {
        assertThat(NeuroSeedYield.isSpent(looks(1 to 0, 0 to 1), now + day)).isTrue()
    }

    @Test
    fun `one result and then two leaves the seed in use and starts the count again`() {
        val kept = looks(1 to 0, 2 to 1, 1 to 2)

        assertThat(NeuroSeedYield.isSpent(kept, now + 2 * day)).isFalse()
        assertThat(kept.lows).isEqualTo(1)
    }

    @Test
    fun `the same list read again within two hours is one look`() {
        val first = looks(1 to 0)

        assertThat(NeuroSeedYield.next(first, 20, 1, 1, now + NeuroSeedYield.LOOK_APART_MS - 1)).isNull()
        assertThat(NeuroSeedYield.next(first, 20, 1, 1, now + NeuroSeedYield.LOOK_APART_MS)).isNotNull()
    }

    @Test
    fun `the first rest is a week`() {
        val kept = looks(0 to 0)

        assertThat(NeuroSeedYield.isSpent(kept, now + 7 * day - hour)).isTrue()
        assertThat(NeuroSeedYield.isSpent(kept, now + 7 * day)).isFalse()
    }

    @Test
    fun `found spent again after it, the seed rests two weeks`() {
        val kept = looks(0 to 0, 0 to 8)

        assertThat(kept.spells).isEqualTo(2)
        assertThat(NeuroSeedYield.isSpent(kept, now + 21 * day)).isTrue()
        assertThat(NeuroSeedYield.isSpent(kept, now + 22 * day)).isFalse()
    }

    @Test
    fun `no rest is longer than four weeks`() {
        val kept = looks(0 to 0, 0 to 8, 0 to 23, 0 to 45, 0 to 74, 0 to 103)

        assertThat(kept.spells).isEqualTo(6)
        assertThat(NeuroSeedYield.isSpent(kept, now + (103 + 27) * day)).isTrue()
        assertThat(NeuroSeedYield.isSpent(kept, now + (103 + 28) * day)).isFalse()
    }

    @Test
    fun `a list that fills a lane clears the rests counted so far`() {
        val kept = looks(0 to 0, 0 to 8, 5 to 23, 0 to 30)

        assertThat(kept.spells).isEqualTo(1)
        assertThat(NeuroSeedYield.isSpent(kept, now + 36 * day)).isTrue()
        assertThat(NeuroSeedYield.isSpent(kept, now + 37 * day)).isFalse()
    }

    @Test
    fun `one result after a rest is weighed again before the seed rests longer`() {
        val pending = looks(0 to 0, 1 to 8)
        val confirmed = looks(0 to 0, 1 to 8, 1 to 9)

        assertThat(NeuroSeedYield.isSpent(pending, now + 8 * day)).isFalse()
        assertThat(confirmed.spells).isEqualTo(2)
        assertThat(NeuroSeedYield.isSpent(confirmed, now + 22 * day)).isTrue()
    }

    @Test
    fun `a list cut short changes no verdict`() {
        val resting = looks(0 to 0)

        val after = NeuroSeedYield.next(resting, NeuroSeedYield.MIN_JUDGED - 1, 0, 0, now + day)!!

        assertThat(after.spells).isEqualTo(1)
        assertThat(NeuroSeedYield.isSpent(after, now + 6 * day)).isTrue()
        assertThat(NeuroSeedYield.isSpent(after, now + 7 * day)).isFalse()
    }

    @Test
    fun `a seed not asked for eight weeks starts over`() {
        val kept = NeuroSeedYield.next(looks(0 to 0, 0 to 8), 20, 0, 0, now + (8 + 56) * day)!!

        assertThat(kept.spells).isEqualTo(1)
    }
}
