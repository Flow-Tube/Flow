/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** A view given up early costs less than a watch gives, and a subject opened again and again is kept. */
class NeuroSampledViewTest {
    private val pottery =
        listOf(
            "Pottery wheel throwing for beginners",
            "Pottery wheel trimming a bowl",
            "Pottery wheel centering clay",
            "Pottery wheel pulling tall walls",
            "Pottery wheel glazing basics",
            "Pottery wheel mistakes to avoid",
            "Pottery wheel making a mug",
            "Pottery wheel studio tour",
        )

    private fun video(
        index: Int,
        title: String,
        channel: String = "Clay Corner",
    ) = Video(
        id = "pottery-$index",
        title = title,
        channelName = channel,
        channelId = "ch-${channel.lowercase().replace(' ', '-')}",
        thumbnailUrl = "",
        duration = 900,
        viewCount = 40_000,
        uploadDate = "3 days ago",
        timestamp = 0L,
    )

    private fun brain() = UserBrain(schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION, languageProfile = "en")

    private fun weightOf(
        brain: UserBrain,
        word: String,
    ) = brain.globalVector.topics.entries
        .filter { word in NeuroScoring.stripDomainTag(it.key).split(' ') }
        .maxOfOrNull { it.value } ?: 0.0

    @Test
    fun `unlearn takes back a share of what the same watch gave`() {
        val video = ContentVector(topics = mapOf("pottery" to 0.6, "wheel" to 0.4))
        val learned = NeuroVectorMath.learn(ContentVector(), video, strength = 1.0, NeuroVectorMath.LONG_TERM, scalarRate = 0.0)
        val after = NeuroEvidence.unlearn(learned, video, strength = NeuroEvidence.SKIP_SHARE, NeuroVectorMath.LONG_TERM)
        val gave = learned.topics.getValue("pottery")
        val left = after.topics.getValue("pottery")
        assertThat(left).isLessThan(gave)
        assertThat(left).isGreaterThan(gave * 0.5)
        assertThat(NeuroEvidence.unlearn(learned, video, strength = 1.0, NeuroVectorMath.LONG_TERM).topics["pottery"]).isNull()
    }

    @Test
    fun `unlearn leaves other topics and absent ones alone`() {
        val current = ContentVector(topics = mapOf("pottery" to 0.3, "chess" to 0.2))
        val after =
            NeuroEvidence.unlearn(
                current,
                ContentVector(topics = mapOf("pottery" to 0.5, "sailing" to 0.5)),
                0.3,
                NeuroVectorMath.LONG_TERM,
            )
        assertThat(after.topics.getValue("chess")).isEqualTo(0.2)
        assertThat(after.topics["sailing"]).isNull()
        assertThat(after.topics.getValue("pottery")).isLessThan(0.3)
        assertThat(NeuroEvidence.unlearn(current, ContentVector(topics = mapOf("pottery" to 0.5)), 0.0, NeuroVectorMath.LONG_TERM))
            .isSameInstanceAs(current)
    }

    @Test
    fun `a viewer who samples as often as they watch keeps the subject`() =
        runBlocking<Unit> {
            val engine = NeuroLearningBenchmark.engine(brain(), NeuroLearningBenchmark.NO_JITTER)
            pottery.forEachIndexed { index, title ->
                val video = video(index, title)
                engine.onVideoInteraction(video, InteractionType.CLICK)
                if (index % 2 == 0) {
                    engine.onVideoInteraction(video, InteractionType.WATCHED, 0.9f)
                } else {
                    engine.onVideoInteraction(video, InteractionType.SKIPPED, 0.05f)
                }
            }
            val learned = engine.getBrainSnapshot()
            engine.shutdown()
            assertThat(
                weightOf(learned, "potteri").coerceAtLeast(weightOf(learned, "pottery")),
            ).isAtLeast(NeuroVectorMath.TOPIC_PRUNE_THRESHOLD)
        }

    @Test
    fun `a sampled view after watches costs less than one watch gave`() =
        runBlocking<Unit> {
            val engine = NeuroLearningBenchmark.engine(brain(), NeuroLearningBenchmark.NO_JITTER)
            pottery.take(4).forEachIndexed { index, title -> engine.onVideoInteraction(video(index, title), InteractionType.WATCHED, 0.9f) }
            val before = engine.getBrainSnapshot()
            engine.onVideoInteraction(video(6, pottery[6]), InteractionType.SKIPPED, 0.05f)
            val after = engine.getBrainSnapshot()
            engine.shutdown()
            val key =
                before.globalVector.topics
                    .maxByOrNull { it.value }!!
                    .key
            val had = before.globalVector.topics.getValue(key)
            assertThat(after.globalVector.topics.getValue(key)).isLessThan(had)
            assertThat(after.globalVector.topics.getValue(key)).isAtLeast(had * 0.75)
        }

    @Test
    fun `a thumbs-down still removes more than a sampled view`() =
        runBlocking<Unit> {
            suspend fun after(type: InteractionType): Double {
                val engine = NeuroLearningBenchmark.engine(brain(), NeuroLearningBenchmark.NO_JITTER)
                pottery.take(4).forEachIndexed {
                    index,
                    title,
                    ->
                    engine.onVideoInteraction(video(index, title), InteractionType.WATCHED, 0.9f)
                }
                val key =
                    engine
                        .getBrainSnapshot()
                        .globalVector.topics
                        .maxByOrNull { it.value }!!
                        .key
                engine.onVideoInteraction(video(6, pottery[6]), type, 0.05f)
                return (engine.getBrainSnapshot().globalVector.topics[key] ?: 0.0).also { engine.shutdown() }
            }
            assertThat(after(InteractionType.DISLIKED)).isLessThan(after(InteractionType.SKIPPED))
        }

    @Test
    fun `a subject several videos brought is raised back when it is opened again`() =
        runBlocking<Unit> {
            val probe = NeuroLearningBenchmark.engine(brain(), NeuroLearningBenchmark.NO_JITTER)
            val next = video(7, pottery[7])
            val topic = NeuroScoring.stripDomainTag(probe.topTopicsFor(next, 1).single())
            probe.shutdown()
            val evidence =
                TopicEvidence(
                    positiveSignals = 40,
                    positiveScore = 30.0,
                    videoIds = setOf("a", "b", "c", "d"),
                    channelIds = setOf("x", "y"),
                    firstSeenAt = 1L,
                    lastSeenAt = 2L,
                )

            suspend fun weightAfterOpen(seen: TopicEvidence): Double {
                val engine =
                    NeuroLearningBenchmark.engine(
                        brain().copy(topicEvidence = mapOf(topic to seen)),
                        NeuroLearningBenchmark.NO_JITTER,
                    )
                engine.onVideoInteraction(next, InteractionType.CLICK)
                return (engine.getBrainSnapshot().globalVector.topics[topic] ?: 0.0).also { engine.shutdown() }
            }
            val raised = weightAfterOpen(evidence)
            assertThat(raised).isAtLeast(NeuroVectorMath.TOPIC_PRUNE_THRESHOLD)
            assertThat(raised).isAtMost(NeuroEvidence.weightOf(evidence.positiveScore, NeuroVectorMath.LONG_TERM))
            // One video played again and again is not a recurring subject.
            assertThat(weightAfterOpen(evidence.copy(videoIds = setOf("a")))).isLessThan(NeuroVectorMath.TOPIC_PRUNE_THRESHOLD)
        }

    @Test
    fun `the evidence floor never lowers a weight learning already built`() =
        runBlocking<Unit> {
            val probe = NeuroLearningBenchmark.engine(brain(), NeuroLearningBenchmark.NO_JITTER)
            val next = video(7, pottery[7])
            val key = probe.topTopicsFor(next, 1).single()
            probe.shutdown()
            val start =
                brain().copy(
                    globalVector = ContentVector(topics = mapOf(key to 0.6)),
                    topicEvidence =
                        mapOf(
                            NeuroScoring.stripDomainTag(key) to
                                TopicEvidence(positiveSignals = 5, positiveScore = 4.0, videoIds = setOf("a", "b", "c"), lastSeenAt = 2L),
                        ),
                )
            val engine = NeuroLearningBenchmark.engine(start, NeuroLearningBenchmark.NO_JITTER)
            engine.onVideoInteraction(next, InteractionType.CLICK)
            val after =
                engine
                    .getBrainSnapshot()
                    .globalVector.topics
                    .getValue(key)
            engine.shutdown()
            assertThat(after).isAtLeast(0.6)
        }

    @Test
    fun `a blocked subject is not raised back`() {
        val video = ContentVector(topics = mapOf("pottery" to 0.6, "wheel:craft" to 0.4))
        val seen = TopicEvidence(positiveSignals = 40, positiveScore = 30.0, videoIds = setOf("a", "b", "c"), lastSeenAt = 2L)
        val evidence = mapOf("pottery" to seen, "wheel" to seen)
        val open = NeuroEvidence.raiseToEvidence(ContentVector(), video, evidence)
        assertThat(open.topics.keys).containsExactly("pottery", "wheel:craft")
        val blocked = NeuroEvidence.raiseToEvidence(ContentVector(), video, evidence, blocked = setOf("pottery", "wheel"))
        assertThat(blocked.topics).isEmpty()
    }

    @Test
    fun `a thumbs-down keeps the subject down when it is opened once more`() =
        runBlocking<Unit> {
            val engine = NeuroLearningBenchmark.engine(brain(), NeuroLearningBenchmark.NO_JITTER)
            pottery.take(5).forEachIndexed { index, title ->
                engine.onVideoInteraction(video(index, title), InteractionType.CLICK)
                engine.onVideoInteraction(video(index, title), InteractionType.WATCHED, 0.9f)
            }
            val key =
                engine
                    .getBrainSnapshot()
                    .globalVector.topics
                    .maxByOrNull { it.value }!!
                    .key
            repeat(3) { engine.onVideoInteraction(video(it, pottery[it]), InteractionType.DISLIKED) }
            val down = engine.getBrainSnapshot().globalVector.topics[key] ?: 0.0
            engine.onVideoInteraction(video(7, pottery[7]), InteractionType.CLICK)
            val after = engine.getBrainSnapshot().globalVector.topics[key] ?: 0.0
            engine.shutdown()
            assertThat(after - down).isLessThan(NeuroVectorMath.TOPIC_PRUNE_THRESHOLD)
        }
}
