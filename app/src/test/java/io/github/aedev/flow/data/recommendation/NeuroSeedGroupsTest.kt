/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A related seed is filed under the interest group its watched title belongs to (#907). */
class NeuroSeedGroupsTest {
    private val groups =
        mapOf("zig server" to "systems", "zig" to "systems", "sourdough" to "baking", "review" to "tech", "better" to "odd")
    private val weights = mapOf("zig server" to 0.2, "zig" to 0.6, "sourdough" to 0.4, "review" to 0.3, "better" to 0.01)

    private fun groupOf(
        subjectKeys: List<String>,
        words: List<String>,
    ) = NeuroSeedGroups.groupOf(subjectKeys, words, groups::get) { weights[it] ?: 0.0 }

    @Test
    fun `the subject of the title files the seed before any other word`() {
        assertThat(groupOf(listOf("sourdough"), listOf("zig", "review"))).isEqualTo("baking")
    }

    @Test
    fun `of two subjects the one the viewer knows best decides`() {
        assertThat(groupOf(listOf("sourdough", "zig"), emptyList())).isEqualTo("systems")
    }

    @Test
    fun `a subject no group holds leaves it to the title's other words`() {
        assertThat(groupOf(listOf("fountain pen"), listOf("review", "ink"))).isEqualTo("tech")
    }

    @Test
    fun `a word the viewer barely knows files nothing`() {
        assertThat(groupOf(emptyList(), listOf("better"))).isEqualTo(NeuroSeedGroups.UNFILED)
    }

    @Test
    fun `a title no interest holds goes to the one lot of unfiled seeds`() {
        assertThat(groupOf(listOf("together forever"), listOf("official", "video"))).isEqualTo(NeuroSeedGroups.UNFILED)
        assertThat(groupOf(emptyList(), emptyList())).isEqualTo(NeuroSeedGroups.UNFILED)
    }
}
