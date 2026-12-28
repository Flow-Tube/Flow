/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The first load asks six seeds where the heap has room, so more of the viewer's interests reach the page (#907). */
class HomeFirstRoundSeedsTest {
    @Test
    fun `a roomy heap asks six seeds, two full rounds of three`() {
        assertThat(HomeFirstRound.forHeap(isSmallHeap = false).seedsAsked).isEqualTo(6)
    }

    @Test
    fun `a small heap still asks two`() {
        assertThat(HomeFirstRound.forHeap(isSmallHeap = true).seedsAsked).isEqualTo(2)
    }

    @Test
    fun `a neutral lane mix leaves the six seeds and three searches as they are`() {
        val round = HomeFirstRound.forHeap(isSmallHeap = false)

        assertThat(HomeLaneMix.NEUTRAL.fetches(round.queryCount, round.seedsAsked)).isEqualTo(3 to 6)
    }
}
