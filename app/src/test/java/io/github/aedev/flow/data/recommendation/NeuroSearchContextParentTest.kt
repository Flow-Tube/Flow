/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A name that already says its parent takes no other context (#907). */
class NeuroSearchContextParentTest {
    private fun searches(parent: String?) =
        NeuroSearchContexts.of(
            groups = listOf(listOf("openai", "orbit nine")),
            weights = mapOf("orbit nine" to 0.9, "openai" to 0.5),
            picks = emptySet(),
            subjects = setOf("openai", "orbit nine"),
            videos = emptyMap(),
            common = { false },
            named = { false },
        ) { parent }

    @Test
    fun `a name that spells its parent out is searched as it is`() {
        assertThat(searches("ai").said).isEmpty()
        assertThat(searches("ai").unsaid).isEmpty()
        assertThat(searches("open").said).isEmpty()
    }

    @Test
    fun `with no parent at all the strongest other subject gives the context`() {
        assertThat(searches(null).said).containsExactly("openai", "openai orbit nine")
    }

    @Test
    fun `any other parent goes beside the name`() {
        assertThat(searches("code").said).containsExactly("openai", "openai code")
    }
}
