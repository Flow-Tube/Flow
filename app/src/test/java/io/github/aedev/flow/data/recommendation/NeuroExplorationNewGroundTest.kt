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
 * The exploration place goes to new ground. A weak phrase that holds a word of the viewer's main
 * interests ("pixel rumors" for a viewer of "pixel") is that interest again: its results all
 * rank on the shared word, and a feed that searched it every few loads filled with one phrase.
 */
class NeuroExplorationNewGroundTest {
    private val ownWord = "pixel rumor"
    private val newGround = "fold hinge"

    private fun taught(vararg topics: String): UserBrain {
        val brain = Issue907Scenarios.techBrain
        return brain.copy(
            channelScores = brain.channelScores + ("UCteacher" to 0.8),
            channelTopicProfiles = brain.channelTopicProfiles + ("UCteacher" to topics.associateWith { 0.5 }),
        )
    }

    private suspend fun loads(brain: UserBrain): List<String> {
        val engine = NeuroLearningBenchmark.engine(brain, NeuroLearningBenchmark.NO_JITTER)
        val searches = withTimeout(60_000) { List(40) { engine.generateDiscoveryQueries(resetDepth = true) } }.flatten()
        engine.shutdown()
        return searches.map { it.lowercase() }
    }

    @Test
    fun `a guess that holds a word of the viewer's own interest is not searched while there is new ground`() =
        runBlocking<Unit> {
            val searches = loads(taught(ownWord, newGround))

            assertThat(searches.count { ownWord in it }).isEqualTo(0)
            assertThat(searches.count { newGround in it }).isGreaterThan(0)
        }

    @Test
    fun `the explore list puts new ground before a guess that holds the viewer's own word`() =
        runBlocking<Unit> {
            val engine = NeuroLearningBenchmark.engine(taught(ownWord, newGround), NeuroLearningBenchmark.NO_JITTER)

            val exploring = engine.explorationQueries(6).map { it.lowercase() }

            assertThat(exploring.first()).contains(newGround)
            assertThat(exploring.indexOfFirst { ownWord in it }).isNotEqualTo(0)
            engine.shutdown()
        }

    @Test
    fun `with no new ground the place is still used`() =
        runBlocking<Unit> {
            val searches = loads(taught(ownWord))

            assertThat(searches.count { ownWord in it }).isGreaterThan(0)
        }
}
