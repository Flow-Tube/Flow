/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

/**
 * A pick nobody watched outweighed subjects watched fourteen times in the searches, and went out
 * on every refresh, several at a time. Among the searches it is one bare anchor a refresh; what it
 * weighs where videos are ranked is in [NeuroPickWeightTest].
 */
class NeuroUnwatchedPickTest {
    private val picks = linkedSetOf("Astronomy", "Pottery", "Chess", "Sailing", "Origami", "Falconry", "Beekeeping")
    private val tokenizer = NeuroTokenizer()

    private fun key(pick: String) = tokenizer.keysOf(pick).single()

    private fun says(
        search: String,
        pick: String,
    ) = search.split(' ').any { tokenizer.keyOf(it) == key(pick) }

    @Test
    fun `a pick never watched is one bare search a refresh at most, and still goes out`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(picks), live = true).rebuilt()

            val refreshes = withTimeout(60_000) { List(12) { engine.generateDiscoveryQueries(resetDepth = it % 3 != 2) } }

            refreshes.forEach { searches ->
                val ofPicks = searches.filter { search -> picks.any { says(search, it) } }
                assertThat(ofPicks.size).isAtMost(1)
                assertThat(picks).containsAtLeastElementsIn(ofPicks)
            }
            assertThat(refreshes.flatten().filter { it in picks }).isNotEmpty()
            engine.shutdown()
        }

    @Test
    fun `it takes no search place from the subjects that were watched`() =
        runBlocking<Unit> {
            suspend fun searched(picked: Set<String>): Set<String> {
                val engine = SyntheticViewer(SyntheticViewer.brain(picked), live = true).rebuilt()
                val searches = withTimeout(60_000) { List(6) { engine.generateDiscoveryQueries(resetDepth = true) } }.flatten()
                engine.shutdown()
                return searches.filterNot { it in picked }.toSet()
            }

            assertThat(searched(picks)).containsAtLeastElementsIn(searched(emptySet()))
        }

    @Test
    fun `a pick is never watched when no watched video, like or search held it`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(setOf("Astronomy", "Server", "Kite Flying")), live = true).rebuilt()

            val unwatched = engine.unwatchedPickKeys(engine.getBrainSnapshot())

            assertThat(unwatched).containsAtLeastElementsIn(tokenizer.keysOf("Astronomy") + tokenizer.keysOf("Kite Flying"))
            assertThat(unwatched).containsNoneIn(tokenizer.keysOf("Server"))
            engine.shutdown()
        }

    @Test
    fun `no pick counts as never watched before the watch history was read`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(picks)).started()

            assertThat(engine.unwatchedPickKeys(engine.getBrainSnapshot())).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a viewer who has watched little yet is searched all their picks`() =
        runBlocking<Unit> {
            val fresh = SyntheticViewer.brain(picks).copy(totalInteractions = 0)
            val engine = SyntheticViewer(fresh, live = true).rebuilt(SyntheticViewer.history().take(6))

            val searches = withTimeout(60_000) { List(3) { engine.generateDiscoveryQueries(resetDepth = true) } }

            searches.forEach { refresh -> assertThat(refresh.filter { it in picks }.size).isAtLeast(2) }
            engine.shutdown()
        }

    @Test
    fun `a blocked topic can be picked, and learning the interests again gives it no weight`() =
        runBlocking<Unit> {
            val viewer = SyntheticViewer(SyntheticViewer.brain(picks = setOf("Chess"), blocked = setOf("pottery")))
            viewer.started().addPreferredTopic("Pottery")

            val engine = viewer.rebuilt()
            val brain = engine.getBrainSnapshot()
            val searches = withTimeout(60_000) { List(4) { engine.generateDiscoveryQueries(resetDepth = true) } }.flatten()

            assertThat(brain.preferredTopics).contains("Pottery")
            assertThat(brain.blockedTopics).contains("pottery")
            assertThat(brain.globalVector.topics).doesNotContainKey("pottery")
            assertThat(brain.globalVector.topics).containsKey("chess")
            assertThat(searches.map { it.lowercase() }).doesNotContain("pottery")
            engine.shutdown()
        }
}
