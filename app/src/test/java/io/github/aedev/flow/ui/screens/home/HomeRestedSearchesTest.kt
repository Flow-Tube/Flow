/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Not interested on a search card rests the search that brought it (#2735). */
class HomeRestedSearchesTest {
    private val forgotten = mutableListOf<String>()
    private val stale = mutableListOf<Pair<String, Boolean>>()
    private val rested = HomeRestedSearches({ forgotten += it }, { query, on -> stale += query to on })

    @Test
    fun `a turned-down search card rests its search and drops its next page`() =
        runTest {
            rested.onTurnedDown("v1", HomeCardOrigin.search("regatta"))

            assertThat(forgotten).containsExactly("regatta")
            assertThat(stale).containsExactly("regatta" to true)
        }

    @Test
    fun `cards from other lanes rest nothing`() =
        runTest {
            rested.onTurnedDown("v1", HomeCardOrigin.related("A watched video"))
            rested.onTurnedDown("v2", HomeCardOrigin.subscription)
            rested.onTurnedDown("v3", HomeCardOrigin.search(null))
            rested.onTurnedDown("v4", null)

            assertThat(forgotten).isEmpty()
            assertThat(stale).isEmpty()
        }

    @Test
    fun `undo brings the search back`() =
        runTest {
            rested.onTurnedDown("v1", HomeCardOrigin.search("regatta"))
            rested.onRestored("v1")

            assertThat(stale).containsExactly("regatta" to true, "regatta" to false).inOrder()
        }

    @Test
    fun `restoring a card that rested nothing does nothing`() =
        runTest {
            rested.onRestored("v9")

            assertThat(stale).isEmpty()
        }

    @Test
    fun `undo lifts a rest once`() =
        runTest {
            rested.onTurnedDown("v1", HomeCardOrigin.search("regatta"))
            rested.onRestored("v1")
            rested.onRestored("v1")

            assertThat(stale).hasSize(2)
        }
}
