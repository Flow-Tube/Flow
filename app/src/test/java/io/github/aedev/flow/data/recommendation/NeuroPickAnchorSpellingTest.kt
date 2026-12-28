/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * With title reading on, a pick's own search was checked against the picks' keys only. A pick
 * typed "Astronomy" is keyed "astronomi", so its search was dropped, while a pick of two words
 * went out: the spelling decided, not the pick.
 */
class NeuroPickAnchorSpellingTest {
    private val tokenizer = NeuroTokenizer()
    private val subjects = SubjectLexicon(listOf(SubjectInterest("kimi deck", 4, 3.0, 0L)))

    private fun search(text: String) = DiscoveryQuery(text, QueryStrategy.DEEP_DIVE, 0.45, "Preferred anchor: $text")

    private fun goesOut(
        text: String,
        picks: Set<String>,
    ) = NeuroSubjectSearches.alone(search(text), subjects, NeuroSubjectSearches.pickWords(picks, tokenizer))?.query

    @Test
    fun `a pick goes out under the spelling the viewer typed`() {
        val picks = setOf("Astronomy", " Pottery ", "chess", "Machine Learning")

        assertThat(tokenizer.keysOf("Astronomy")).doesNotContain("Astronomy")
        assertThat(goesOut("Astronomy", picks)).isEqualTo("Astronomy")
        assertThat(goesOut("Pottery", picks)).isEqualTo("Pottery")
        assertThat(goesOut("chess", picks)).isEqualTo("chess")
        assertThat(goesOut("Machine Learning", picks)).isEqualTo("Machine Learning")
    }

    @Test
    fun `and under its key, the way a group's search is written`() {
        val key = tokenizer.keysOf("Astronomy").single()

        assertThat(goesOut(key, setOf("Astronomy"))).isEqualTo(key)
    }

    @Test
    fun `a word that is no pick and no subject still does not go out alone`() {
        assertThat(goesOut("Sailing", setOf("Astronomy"))).isNull()
        assertThat(goesOut("astronomy", emptySet())).isNull()
    }
}
