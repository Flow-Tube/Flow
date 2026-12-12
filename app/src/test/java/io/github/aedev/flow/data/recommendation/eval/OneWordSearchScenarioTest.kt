/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation.eval

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.FlowPersona
import io.github.aedev.flow.data.recommendation.NeuroDiscovery
import io.github.aedev.flow.data.recommendation.NeuroTokenizer
import io.github.aedev.flow.data.recommendation.NeuroTopicCatalog
import io.github.aedev.flow.data.recommendation.UserBrain
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark.longHistory
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark.watch
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * #2735 on the real engine: a viewer with months of history watches one video whose title uses a
 * word in passing. Every title here is invented.
 */
class OneWordSearchScenarioTest {
    private val tokenizer = NeuroTokenizer()
    private val word = tokenizer.keysOf("regatta").single()
    private val discovery = NeuroDiscovery(NeuroTopicCatalog.TOPIC_CATEGORIES, tokenizer)

    private fun regattaVideo(
        id: String,
        title: String,
    ) = Video(
        id = id,
        title = title,
        channelName = "Blockworld $id",
        channelId = "ch-$id",
        thumbnailUrl = "",
        duration = 720,
        viewCount = 400_000,
        uploadDate = "3 days ago",
    )

    private val first = regattaVideo("regatta-1", "DOMINATING THIS REGATTA")
    private val second = regattaVideo("regatta-2", "The regatta nobody expected to win")

    /** Every search of a week of Home loads, four hours apart, each load served in turn as the engine rotates them. */
    private fun searchesOverAWeek(brain: UserBrain): List<String> {
        var rotation = brain.clusterRotation
        var clock = System.currentTimeMillis()
        val searches = mutableListOf<String>()
        repeat(WEEK_OF_LOADS) { load ->
            val queries =
                discovery.generateQueries(
                    brain.copy(clusterRotation = rotation),
                    clock,
                    depth = load % 3,
                ) { FlowPersona.EXPLORER }
            searches += queries.map { it.query.lowercase() }
            val served = queries.mapNotNull { it.clusterKey }.distinct()
            if (served.isNotEmpty()) rotation = rotation + served.associateWith { clock }
            clock += LOAD_GAP_MS
        }
        return searches + discovery.explorationQueries(brain, 6).map { it.lowercase() }
    }

    private fun String.searchesTheWord() = split(' ').any { it == word }

    private fun viewerAfter(
        history: suspend FlowNeuroEngine.() -> Unit = { longHistory() },
        watch: suspend FlowNeuroEngine.() -> Unit,
    ): UserBrain =
        runBlocking {
            val engine = NeuroLearningBenchmark.engine(random = NeuroLearningBenchmark.NO_JITTER)
            engine.history()
            engine.watch()
            engine.getBrainSnapshot().also { engine.shutdown() }
        }

    private val oneSubject: suspend FlowNeuroEngine.() -> Unit = { repeat(ONE_SUBJECT_WATCHES) { watch(NeuroLearningBenchmark.tech(it)) } }

    @Test
    fun `one watched video does not turn a word of its title into a search`() {
        val brain = viewerAfter { watch(first, 1f) }
        val evidence = brain.topicEvidence[word]

        assertWithMessage("the word is recorded from one video").that(evidence?.videoIds).containsExactly(first.id)
        // What made it a search before: a click and a full watch pass the score of 1.2 on their own.
        assertThat(evidence!!.positiveScore).isAtLeast(1.2)
        assertThat(searchesOverAWeek(brain).filter { it.searchesTheWord() }).isEmpty()
    }

    @Test
    fun `a viewer of one subject does not get the word either`() {
        val brain = viewerAfter(oneSubject) { watch(first, 1f) }

        assertThat(searchesOverAWeek(brain).filter { it.searchesTheWord() }).isEmpty()
    }

    @Test
    fun `the rest of the viewer's searches are still there`() {
        val before = searchesOverAWeek(viewerAfter { })
        val after = searchesOverAWeek(viewerAfter { watch(first, 1f) })

        assertThat(before).isNotEmpty()
        assertThat(after.toSet()).containsAtLeastElementsIn(before.toSet().filterNot { it.searchesTheWord() })
    }

    @Test
    fun `a second video with the word makes it an interest the engine may search`() {
        val brain =
            viewerAfter {
                watch(first, 1f)
                watch(second, 1f)
            }

        assertThat(brain.topicEvidence[word]?.videoIds).containsExactly(first.id, second.id)
    }

    @Test
    fun `not interested counts against the word`() {
        val brain =
            viewerAfter {
                watch(first, 1f)
                markNotInterested(second)
            }

        assertThat(brain.topicEvidence[word]?.negativeSignals).isEqualTo(1)
    }

    private companion object {
        const val LOAD_GAP_MS = 4L * 60L * 60L * 1000L
        const val WEEK_OF_LOADS = 42
        const val ONE_SUBJECT_WATCHES = 120
    }
}
