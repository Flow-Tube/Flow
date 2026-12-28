/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The words the viewer's watched titles hold inside a noun group, and subjects as titles wrote them (#907). */
class NeuroHeldWordsTest {
    private fun watch(
        vararg words: String,
        share: Float = 0.9f,
    ) = NeuroContentStore.StoredWatch(emptyList(), share, NOW, words.toList())

    @Test
    fun `a word two watched titles hold is held, a word of one is not`() {
        val lexicon = NeuroSubjects.lexicon(listOf(watch("linux tool", "linux", "tool"), watch("terminal tool", "terminal", "tool")), NOW)

        assertThat(lexicon.held).containsExactly("tool")
    }

    @Test
    fun `a subject word counts like any other word of the title`() {
        val rows = listOf(NeuroContentStore.StoredWatch(listOf("kimi"), 0.9f, NOW), watch("kimi deck", "kimi", "deck"))

        assertThat(NeuroSubjects.lexicon(rows, NOW).held).containsExactly("kimi")
    }

    @Test
    fun `a video sampled and left holds nothing`() {
        val lexicon = NeuroSubjects.lexicon(listOf(watch("linux", "tool"), watch("terminal", "tool", share = 0.05f)), NOW)

        assertThat(lexicon.held).isEmpty()
    }

    @Test
    fun `the same word twice in one title is one title`() {
        assertThat(NeuroSubjects.lexicon(listOf(watch("tool", "tool")), NOW).held).isEmpty()
    }

    @Test
    fun `no history holds nothing`() {
        assertThat(SubjectLexicon.EMPTY.held).isEmpty()
        assertThat(SubjectLexicon(emptyList()).held).isEmpty()
    }

    @Test
    fun `a subject is what the title wrote`() {
        val subjects = NeuroSubjects(NeuroTokenizer())

        assertThat(subjects.keysOf("The World's Best Sandwich")).doesNotContain("world sandwich")
        assertThat(subjects.keysOf("Home Server Rack Tour")).containsAtLeast("home server", "server rack")
        assertThat(subjects.keysOf("iPhone 17 Pro Max Review")).contains("pro max")
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
