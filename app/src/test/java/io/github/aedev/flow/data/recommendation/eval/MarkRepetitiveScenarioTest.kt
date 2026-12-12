/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation.eval

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.GraphSeedInput
import io.github.aedev.flow.data.recommendation.GraphSeedSource
import io.github.aedev.flow.data.recommendation.NeuroCooldown
import io.github.aedev.flow.data.recommendation.eval.NeuroLearningBenchmark.longHistory
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** "Mark as repetitive" on the real engine, for a viewer with months of comedy, tech and cooking (#1388). */
class MarkRepetitiveScenarioTest {
    private fun withViewer(block: suspend FlowNeuroEngine.() -> Unit) {
        runBlocking {
            val engine = NeuroLearningBenchmark.engine(random = NeuroLearningBenchmark.NO_JITTER)
            engine.longHistory()
            engine.block()
            engine.shutdown()
        }
    }

    private val card = NeuroLearningBenchmark.comedy(3)

    @Test
    fun `the subject is cooled and nothing the engine learned changes`() =
        withViewer {
            val before = getBrainSnapshot()

            markRepetitive(card)
            val after = getBrainSnapshot()

            assertThat(after.cooledSubjects).hasSize(1)
            assertThat(after.copy(cooledSubjects = emptyMap())).isEqualTo(before)
        }

    @Test
    fun `the cooled subject is the one the title names, so every card on it rests`() =
        withViewer {
            val marked = markRepetitive(card)
            val cooled = cooledSubjects()

            assertThat(marked.subject).isEqualTo("Stand-up comedy special")
            assertThat(getBrainSnapshot().cooledSubjects.keys).containsExactly("standup comedy special")
            assertThat(cooled.isResting(card.title)).isTrue()
            assertThat(cooled.isResting(NeuroLearningBenchmark.comedy(4).title)).isTrue()
            assertThat(cooled.isResting("Bill Burr live at the arena")).isFalse()
            assertThat(cooled.isResting(NeuroLearningBenchmark.tech(3).title)).isFalse()
            assertThat(cooled.isResting(NeuroLearningBenchmark.cooking(3).title)).isFalse()
        }

    @Test
    fun `a phone review rests that phone, not the angle of the review`() =
        withViewer {
            val review = NeuroLearningBenchmark.tech(3)
            val marked = markRepetitive(review)
            val cooled = cooledSubjects()
            val phone = review.title.substringBefore(" review")

            assertThat(marked.subject).isEqualTo(phone)
            assertThat(cooled.isResting("$phone camera test after a month")).isTrue()
            assertThat(cooled.isResting(NeuroLearningBenchmark.tech(4).title)).isFalse()
        }

    @Test
    fun `searches skip the subject while it rests`() =
        withViewer {
            val before = generateDiscoveryQueries(resetDepth = true)
            val searched = card.copy(id = "searched", title = before.first())
            markRepetitive(searched)
            val cooled = cooledSubjects()

            val after = generateDiscoveryQueries(resetDepth = true)

            assertWithMessage("searches before $before, cooled ${getBrainSnapshot().cooledSubjects.keys}")
                .that(cooled.isResting(before.first()))
                .isTrue()
            assertWithMessage("searches after $after").that(after.filter(cooled::isResting)).isEmpty()
            assertThat(after.size).isAtLeast(3)
        }

    @Test
    fun `a related seed on the subject is passed over while another is there`() =
        withViewer {
            markRepetitive(card)
            val now = System.currentTimeMillis()
            val seeds =
                listOf(card, NeuroLearningBenchmark.tech(3), NeuroLearningBenchmark.cooking(3)).mapIndexed { i, video ->
                    GraphSeedInput(
                        video.id,
                        video.title,
                        video.channelId,
                        GraphSeedSource.WATCH_HISTORY,
                        1.0,
                        now - i * 60_000L,
                        720,
                        100.0,
                    )
                }

            val picked = selectRelatedSeeds(seeds, maxSeeds = 2)

            assertThat(picked).doesNotContain(card.id)
            assertThat(picked).isNotEmpty()
        }

    @Test
    fun `a viewer left with only that seed still gets it`() =
        withViewer {
            markRepetitive(card)
            val only =
                listOf(
                    GraphSeedInput(
                        card.id,
                        card.title,
                        card.channelId,
                        GraphSeedSource.WATCH_HISTORY,
                        1.0,
                        System.currentTimeMillis(),
                        720,
                        100.0,
                    ),
                )

            assertThat(selectRelatedSeeds(only, maxSeeds = 2).single()).isEqualTo(card.id)
        }

    @Test
    fun `undo lifts the cooldown`() =
        withViewer {
            val before = getBrainSnapshot()

            revert(markRepetitive(card).revision)

            assertThat(getBrainSnapshot()).isEqualTo(before)
            assertThat(cooledSubjects().isEmpty).isTrue()
        }

    @Test
    fun `the cooldown ends by itself`() =
        withViewer {
            markRepetitive(card)
            val cooledAt = getBrainSnapshot().cooledSubjects.values.single()

            assertThat(NeuroCooldown.active(getBrainSnapshot().cooledSubjects, cooledAt + NeuroCooldown.WINDOW_MS)).isEmpty()
        }
}
