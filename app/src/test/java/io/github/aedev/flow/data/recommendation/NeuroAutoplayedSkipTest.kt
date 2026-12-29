/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** What leaving a video the player started by itself teaches: more the longer it played, and never boredom. */
class NeuroAutoplayedSkipTest {
    private val store = NeuroContentStore(mockk(relaxed = true))

    private fun engine(followingLive: Boolean = false): FlowNeuroEngine {
        val brain = UserBrain(schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION, languageProfile = "en")
        val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
        return FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { followingLive },
        )
    }

    private fun video(
        id: String,
        title: String,
    ) = Video(
        id = id,
        title = title,
        channelName = "Clay Corner",
        channelId = "ch-clay",
        thumbnailUrl = "",
        duration = 900,
        viewCount = 40_000,
        uploadDate = "3 days ago",
        timestamp = 0L,
    )

    private val watched = listOf("Pottery wheel basics", "Pottery wheel bowls", "Pottery wheel mugs", "Pottery wheel tall walls")
    private val left = video("left", "Pottery wheel glazing")

    private class Outcome(
        val before: UserBrain,
        val after: UserBrain,
    ) {
        val topic =
            before.globalVector.topics
                .maxByOrNull { it.value }!!
                .key

        fun lost(vector: (UserBrain) -> ContentVector = UserBrain::globalVector) =
            vector(before).topics.getValue(topic) - (vector(after).topics[topic] ?: 0.0)

        val channelLost = before.channelScores.getValue("ch-clay") - after.channelScores.getValue("ch-clay")
    }

    private suspend fun leaving(
        fraction: Float,
        viewerChose: Boolean?,
    ): Outcome {
        val engine = engine()
        watched.forEachIndexed { index, title -> engine.onVideoInteraction(video("w$index", title), InteractionType.WATCHED, 0.9f) }
        val before = engine.getBrainSnapshot()
        if (viewerChose == null) {
            engine.onVideoInteraction(left, InteractionType.SKIPPED, fraction)
        } else {
            engine.onVideoInteraction(left, InteractionType.SKIPPED, fraction, viewerChose)
        }
        val after = engine.getBrainSnapshot()
        engine.shutdown()
        return Outcome(before, after)
    }

    @Test
    fun `a skip of a picked video is whole, and of an autoplayed one grows up to where a watch begins`() {
        assertThat(NeuroEvidence.skipShare(0.02f, viewerChose = true)).isEqualTo(1.0)
        assertThat(NeuroEvidence.skipShare(0f, viewerChose = false)).isEqualTo(0.0)
        assertThat(NeuroEvidence.skipShare(0.05f, viewerChose = false)).isWithin(TOLERANCE).of(0.25)
        assertThat(NeuroEvidence.skipShare(0.1f, viewerChose = false)).isWithin(TOLERANCE).of(0.5)
        assertThat(NeuroEvidence.skipShare(0.2f, viewerChose = false)).isWithin(TOLERANCE).of(1.0)
        assertThat(NeuroEvidence.skipShare(0.9f, viewerChose = false)).isEqualTo(1.0)
    }

    @Test
    fun `an autoplayed video left later takes more back, never more than a picked one`() =
        runBlocking<Unit> {
            val early = leaving(0.03f, viewerChose = false)
            val later = leaving(0.1f, viewerChose = false)
            val picked = leaving(0.1f, viewerChose = true)

            assertThat(early.lost()).isGreaterThan(0.0)
            assertThat(later.lost()).isGreaterThan(early.lost())
            assertThat(picked.lost()).isGreaterThan(later.lost())
            assertThat(later.lost(UserBrain::recentVector)).isLessThan(picked.lost(UserBrain::recentVector))
            assertThat(early.channelLost).isGreaterThan(0.0)
            assertThat(later.channelLost).isWithin(TOLERANCE).of(picked.channelLost / 2)
        }

    @Test
    fun `at a fifth of the video an autoplayed skip costs what a picked one does`() =
        runBlocking<Unit> {
            val autoplayed = leaving(0.2f, viewerChose = false)
            val picked = leaving(0.2f, viewerChose = true)

            assertThat(autoplayed.lost()).isWithin(TOLERANCE).of(picked.lost())
            assertThat(autoplayed.channelLost).isWithin(TOLERANCE).of(picked.channelLost)
        }

    @Test
    fun `it is no boredom and no turn-down of the subject, where a picked one is both`() =
        runBlocking<Unit> {
            val autoplayed = leaving(0.15f, viewerChose = false)
            val picked = leaving(0.15f, viewerChose = true)

            fun turnDowns(brain: UserBrain) = brain.topicEvidence.values.sumOf { it.negativeSignals }
            assertThat(autoplayed.after.consecutiveSkips).isEqualTo(0)
            assertThat(turnDowns(autoplayed.after)).isEqualTo(0)
            assertThat(picked.after.consecutiveSkips).isEqualTo(1)
            assertThat(turnDowns(picked.after)).isGreaterThan(0)
        }

    @Test
    fun `it does not end a run of skips the viewer did make`() =
        runBlocking<Unit> {
            val engine = engine()
            repeat(3) { engine.onVideoInteraction(video("s$it", "Pottery wheel fails $it"), InteractionType.SKIPPED, 0.05f) }
            engine.onVideoInteraction(left, InteractionType.SKIPPED, 0.15f, viewerChose = false)
            val skips = engine.getBrainSnapshot().consecutiveSkips
            engine.shutdown()

            assertThat(skips).isEqualTo(3)
        }

    @Test
    fun `a skip nobody describes is a picked one, as before`() =
        runBlocking<Unit> {
            val undescribed = leaving(0.04f, viewerChose = null)
            val picked = leaving(0.04f, viewerChose = true)

            assertThat(undescribed.lost()).isEqualTo(picked.lost())
            assertThat(undescribed.channelLost).isEqualTo(picked.channelLost)
            assertThat(undescribed.after.consecutiveSkips).isEqualTo(1)
        }

    @Test
    fun `an autoplayed video left early is not one the viewer played`() =
        runBlocking<Unit> {
            val engine = engine(followingLive = true)
            engine.onVideoInteraction(left, InteractionType.SKIPPED, 0.1f, viewerChose = false)
            assertThat(store.plays()).isEmpty()

            engine.onVideoInteraction(left, InteractionType.WATCHED, 0.6f, viewerChose = false)
            assertThat(store.plays()).hasSize(1)
            engine.shutdown()
        }

    @Test
    fun `a video is known as learned from once a watch of it was taught`() =
        runBlocking<Unit> {
            val engine = engine()
            engine.onVideoInteraction(video("s", "Pottery wheel fails"), InteractionType.SKIPPED, 0.1f)
            engine.onVideoInteraction(left, InteractionType.WATCHED, 0.3f)

            assertThat(engine.hasLearnedWatch("s")).isFalse()
            assertThat(engine.hasLearnedWatch("never")).isFalse()
            assertThat(engine.hasLearnedWatch(left.id)).isTrue()
            engine.shutdown()
        }

    private companion object {
        const val TOLERANCE = 0.000001
    }
}
