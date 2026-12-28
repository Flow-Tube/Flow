/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A blocked topic hides the searches that say it, and only those: it used to be looked for inside other words. */
class NeuroBlockedSearchesTest {
    private val tokenizer = NeuroTokenizer()

    private fun blocked(vararg topics: String) = NeuroBlockedSearches(topics.toSet(), tokenizer)

    @Test
    fun `a blocked word hides a search that says it, in any form titles write`() {
        val searches = blocked("game", "owl")

        assertThat(searches.hides("Board Game Night")).isTrue()
        assertThat(searches.hides("new games 2027")).isTrue()
        assertThat(searches.hides("OWL sighting")).isTrue()
    }

    @Test
    fun `a blocked word leaves the searches that only hold its letters`() {
        val searches = blocked("tin", "car", "art")

        assertThat(searches.hides("tiny house tour")).isFalse()
        assertThat(searches.hides("scarf pattern")).isFalse()
        assertThat(searches.hides("startup advice")).isFalse()
    }

    @Test
    fun `a blocked phrase hides a search that says the whole phrase`() {
        val searches = blocked("pasta sauce")

        assertThat(searches.hides("easy pasta sauce recipe")).isTrue()
        assertThat(searches.hides("Pasta-Sauce basics")).isTrue()
        assertThat(searches.hides("pasta shapes")).isFalse()
        assertThat(searches.hides("sauce pan review")).isFalse()
    }

    @Test
    fun `a block that is one letter and signs is read as typed`() {
        val searches = blocked("q++")

        assertThat(searches.hides("learn Q++ fast")).isTrue()
        assertThat(searches.hides("vitamin q benefits")).isFalse()
        assertThat(blocked("q").hides("vitamin q benefits")).isTrue()
    }

    @Test
    fun `no blocked topic hides nothing`() {
        assertThat(blocked().hides("anything at all")).isFalse()
        assertThat(blocked("  ").hides("anything at all")).isFalse()
    }
}
