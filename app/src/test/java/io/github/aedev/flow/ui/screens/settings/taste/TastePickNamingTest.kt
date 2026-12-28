/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.settings.taste

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.DisplayForm
import io.github.aedev.flow.data.recommendation.NeuroTitleRebuild
import io.github.aedev.flow.data.recommendation.SyntheticViewer
import io.github.aedev.flow.data.recommendation.UserBrain
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * Your taste lists a pick under the name the viewer chose, with the watched videos its group
 * counts: a pick in sixty watched titles read "Not watched yet", and "Coding" was listed as "Code"
 * above a group headed "Coding".
 */
class TastePickNamingTest {
    private fun rows(titles: List<String>) =
        NeuroTitleRebuild.rows(List(60) { SyntheticViewer.entry("c$it", titles[it % titles.size], "Workbench", 200 - it) })

    @Test
    fun `a pick is listed with the watched videos that held it`() =
        runBlocking<Unit> {
            val titles =
                listOf(
                    "Kimi Deck Review and Home Server Rack Tour for Chess Players",
                    "Elite Gen Finale Explained by Trail Running Chess Players",
                    "Home Server Rack Tour with Kimi Deck and Chess Clock",
                    "Trail Running Shoes Compared at the Elite Gen Chess Open",
                )
            val engine = SyntheticViewer(SyntheticViewer.brain(picks = setOf("Chess")), live = true).rebuilt(rows(titles))
            val brain = engine.getBrainSnapshot()

            val pick = tastePicks(brain, engine.pickKeysByLabel(brain), engine.watchedVideos()).single()

            assertThat(brain.topicEvidence).doesNotContainKey("chess")
            assertThat(pick.evidence).isEqualTo(60)
            engine.shutdown()
        }

    @Test
    fun `a pick never watched is listed as never watched`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(picks = setOf("Falconry")), live = true).rebuilt()
            val brain = engine.getBrainSnapshot()

            val pick = tastePicks(brain, engine.pickKeysByLabel(brain), engine.watchedVideos()).single()

            assertThat(pick.evidence).isEqualTo(0)
            engine.shutdown()
        }

    @Test
    fun `a pick is listed under the name the viewer chose, however titles write its word`() =
        runBlocking<Unit> {
            val titles = listOf("Clean Code Review", "Code Golf Tricks", "Reading Old Code", "Code Review Mistakes")
            val engine = SyntheticViewer(SyntheticViewer.brain(picks = setOf("Coding")), live = true).rebuilt(rows(titles))
            val brain = engine.getBrainSnapshot()

            val pick = tastePicks(brain, engine.pickKeysByLabel(brain), engine.watchedVideos()).single()

            assertThat(brain.displayForms.getValue("code").form).isEqualTo("Code")
            assertThat(pick.id).isEqualTo("Coding")
            assertThat(pick.label).isEqualTo("Coding")
            engine.shutdown()
        }

    @Test
    fun `a pick kept in lower case from before is written as titles write it`() {
        val brain = UserBrain(preferredTopics = setOf("lofi"), displayForms = mapOf("lofi" to DisplayForm("Lo-Fi")))

        assertThat(tastePicks(brain, mapOf("lofi" to listOf("lofi"))).single().label).isEqualTo("Lo-Fi")
    }

    @Test
    fun `the query memory is written as titles write it`() {
        val brain =
            UserBrain(
                recentQueryTokens = listOf(linkedSetOf("kimi", "deck"), linkedSetOf("machine", "learn", "cours")),
                displayForms = mapOf("kimi deck" to DisplayForm("Kimi Deck"), "machine learn" to DisplayForm("Machine Learning")),
            )

        assertThat(EngineDetails.of(brain).recentQueries).containsExactly("Machine Learning cours", "Kimi Deck").inOrder()
    }
}
