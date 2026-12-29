/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.eval.Issue907Scenarios
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

/**
 * An exploration search is a guess at something next to the viewer's interests. The words of a
 * phrase they watch used to count as such guesses and went out as the phrase itself: the main
 * interest twice in a list of five, and the exploration place of two loads in five spent on a
 * repeat of the main search, which was then dropped.
 */
class NeuroExplorationGuessTest {
    private val brain = Issue907Scenarios.techBrain
    private val main = "galaxi s26"

    private fun known(search: String) = (brain.globalVector.topics[search] ?: 0.0) >= NeuroScoring.EXPLORATION_SCORE_THRESHOLD

    @Test
    fun `the exploration list holds no search twice`() =
        runBlocking<Unit> {
            val engine = NeuroLearningBenchmark.engine(brain, NeuroLearningBenchmark.NO_JITTER)

            val exploring = engine.explorationQueries(6)

            assertThat(exploring).isNotEmpty()
            assertThat(exploring).containsNoDuplicates()
            assertThat(exploring.count { it == main }).isAtMost(1)
            engine.shutdown()
        }

    @Test
    fun `a guess at something new comes before the viewer's own interests`() =
        runBlocking<Unit> {
            val taught =
                brain.copy(
                    channelScores = brain.channelScores + ("UCfoldables" to 0.8),
                    channelTopicProfiles = brain.channelTopicProfiles + ("UCfoldables" to mapOf("fold hinge" to 0.5)),
                )
            val engine = NeuroLearningBenchmark.engine(taught, NeuroLearningBenchmark.NO_JITTER)

            val exploring = engine.explorationQueries(3)

            assertThat(known(exploring.first())).isFalse()
            assertThat(exploring.first()).contains("fold hinge")
            assertThat(exploring).hasSize(3)
            assertThat(exploring).containsNoDuplicates()
            engine.shutdown()
        }

    @Test
    fun `every load spends its exploration place on a search it has not made`() =
        runBlocking<Unit> {
            val engine = NeuroLearningBenchmark.engine(brain, NeuroLearningBenchmark.NO_JITTER)

            val loads = withTimeout(60_000) { List(20) { engine.generateDiscoveryQueries(resetDepth = true) } }

            loads.forEach { searches ->
                assertThat(searches.map { it.lowercase() }).containsNoDuplicates()
                assertThat(searches).hasSize(2)
            }
            engine.shutdown()
        }
}
