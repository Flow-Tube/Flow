/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * An interest is written as people write it: one title that shouted a word made "MONSTERS" its
 * name, and two words a title joined with dots made "HARBOR...THE" the name of one of them.
 */
class NeuroDisplaySpellingTest {
    private val tokenizer = NeuroTokenizer()

    private fun spellings(title: String) = NeuroDisplayForms.spellingsIn(title, tokenizer.tokenize(title), tokenizer)

    private suspend fun FlowNeuroEngine.watch(
        id: String,
        title: String,
    ) {
        val video = SyntheticViewer.card(id, title, "UCsynthetic", "Synthetic")
        onVideoInteraction(video, InteractionType.CLICK)
        onVideoInteraction(video, InteractionType.WATCHED, 0.95f)
    }

    @Test
    fun `a shouted title names its interests as words`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()

            engine.watch("nightheron1", "NIGHT HERON PLAYLIST")

            val forms = engine.getBrainSnapshot().displayForms
            assertThat(forms.getValue("night").form).isEqualTo("Night")
            assertThat(forms.getValue("heron").form).isEqualTo("Heron")
            assertThat(forms.getValue("playlist").form).isEqualTo("Playlist")
            engine.shutdown()
        }

    @Test
    fun `initials stay as titles write them`() {
        val found = spellings("New RTX GPU from NASA and MKBHD on iPhone")

        assertThat(found.values).containsAtLeast("RTX", "GPU", "NASA", "MKBHD", "iPhone")
    }

    @Test
    fun `words joined by dots or a bracket are read apart`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()

            engine.watch("coral000001", "CORAL HARBOR...THE Longest Pier | Tide Notes")
            engine.watch("lantern0001", "Lantern Style(Official Video)")

            val forms = engine.getBrainSnapshot().displayForms
            assertThat(forms.getValue(tokenizer.keyOf("harbor")).form).isEqualTo("Harbor")
            assertThat(forms.getValue("coral").form).isEqualTo("Coral")
            assertThat(forms.getValue(tokenizer.keyOf("style")).form).isEqualTo("Style")
            assertThat(forms.values.map { it.form }.filter { "..." in it || "(" in it }).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `marks inside a word stay`() {
        assertThat(spellings("Lo-Fi beats for C++ on Claude 5.5").values).containsAtLeast("Lo-Fi", "C++")
        assertThat(spellings("UFC 300: MMA's best KOs")).containsAtLeast("mma", "MMA", "kos", "KOs")
    }

    @Test
    fun `spellings kept from before are written as they are now`() {
        val forms =
            mapOf(
                "night" to DisplayForm("NIGHT", votes = 3),
                "harbor" to DisplayForm("HARBOR...THE", votes = 2),
                "night heron" to DisplayForm("NIGHT HERON"),
                "mma" to DisplayForm("MMA", votes = 4),
                "machine learn" to DisplayForm("Machine Learning", votes = 5),
            )

        val repaired = NeuroDisplayForms.repaired(forms, tokenizer)

        assertThat(repaired).containsExactly(
            "night",
            DisplayForm("Night", votes = 3),
            "harbor",
            DisplayForm("Harbor", votes = 2),
            "night heron",
            DisplayForm("Night Heron"),
            "mma",
            DisplayForm("MMA", votes = 4),
            "machine learn",
            DisplayForm("Machine Learning", votes = 5),
        )
        assertThat(NeuroDisplayForms.repaired(repaired, tokenizer)).isSameInstanceAs(repaired)
    }

    @Test
    fun `a brain that kept such spellings shows them repaired once it is loaded`() =
        runBlocking<Unit> {
            val held =
                SyntheticViewer.brain().copy(
                    globalVector = ContentVector(topics = mapOf("monster" to 0.08, "kimi deck" to 0.4)),
                    displayForms =
                        mapOf(
                            "monster" to DisplayForm("MONSTERS", votes = 2),
                            "kimi deck" to DisplayForm("Kimi Deck", votes = 6),
                        ),
                )

            val engine = SyntheticViewer(held).started()

            val forms = engine.getBrainSnapshot().displayForms
            assertThat(NeuroDisplayForms.label(forms, "monster")).isEqualTo("Monsters")
            assertThat(NeuroDisplayForms.label(forms, "kimi deck")).isEqualTo("Kimi Deck")
            engine.shutdown()
        }
}
