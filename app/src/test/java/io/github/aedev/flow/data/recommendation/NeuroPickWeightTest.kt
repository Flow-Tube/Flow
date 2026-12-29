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
 * One pick weighed 0.55, 0.40 or 0.30 by the order it was tapped in at first run, 0.5 when it was
 * added later and 0.40 after the interests were learned again. A pick weighs the same by every
 * route, and less while nothing the viewer watched holds it.
 */
class NeuroPickWeightTest {
    private val picks = linkedSetOf("Astronomy", "Pottery", "Chess", "Sailing", "Origami", "Falconry", "Beekeeping")
    private val tokenizer = NeuroTokenizer()

    private fun key(pick: String) = tokenizer.keysOf(pick).single()

    private suspend fun FlowNeuroEngine.weight(pick: String) = getBrainSnapshot().globalVector.topics.getValue(key(pick))

    @Test
    fun `picks chosen at first run weigh the same whatever order they were tapped in`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()

            engine.completeOnboarding(picks)

            assertThat(picks.map { engine.weight(it) }.distinct()).containsExactly(FlowNeuroEngine.PICK_WEIGHT)
            engine.shutdown()
        }

    @Test
    fun `a pick added later weighs what a first run pick weighs`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()
            engine.completeOnboarding(setOf("Astronomy"))

            engine.addPreferredTopic("Pottery")

            assertThat(engine.weight("Pottery")).isEqualTo(engine.weight("Astronomy"))
            engine.shutdown()
        }

    @Test
    fun `a pick that comes back from a backup weighs the same`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()

            engine.restoreContentPreferences(setOf("Chess"), emptySet(), emptySet())

            assertThat(engine.weight("Chess")).isEqualTo(FlowNeuroEngine.PICK_WEIGHT)
            engine.shutdown()
        }

    @Test
    fun `learned again, a pick never watched weighs less than one that was watched`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(SyntheticViewer.brain(setOf("Astronomy", "Pottery", "Server"))).rebuilt()

            assertThat(engine.weight("Astronomy")).isEqualTo(FlowNeuroEngine.UNWATCHED_PICK_WEIGHT)
            assertThat(engine.weight("Pottery")).isEqualTo(FlowNeuroEngine.UNWATCHED_PICK_WEIGHT)
            assertThat(engine.weight("Server")).isAtLeast(FlowNeuroEngine.PICK_WEIGHT)
            engine.shutdown()
        }

    @Test
    fun `added once the history was read, a pick weighs by whether it was watched`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().rebuilt()

            engine.addPreferredTopic("Astronomy")
            engine.addPreferredTopic("Server")

            assertThat(engine.weight("Astronomy")).isEqualTo(FlowNeuroEngine.UNWATCHED_PICK_WEIGHT)
            assertThat(engine.weight("Server")).isAtLeast(FlowNeuroEngine.PICK_WEIGHT)
            engine.shutdown()
        }

    @Test
    fun `before the history was read no pick is planted lower`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer().started()

            engine.addPreferredTopic("Astronomy")

            assertThat(engine.weight("Astronomy")).isEqualTo(FlowNeuroEngine.PICK_WEIGHT)
            engine.shutdown()
        }

    @Test
    fun `a never watched pick a brain still holds higher is lowered when the app next starts`() =
        runBlocking<Unit> {
            val first = SyntheticViewer(SyntheticViewer.brain(setOf("Astronomy", "Pottery", "Server")))
            val learned = first.rebuilt().getBrainSnapshot()
            val server = learned.globalVector.topics.getValue(key("Server"))
            val held = learned.globalVector.topics + mapOf(key("Astronomy") to 0.38, key("Pottery") to 0.15)
            val next = SyntheticViewer(learned.copy(globalVector = learned.globalVector.copy(topics = held)))
            next.store.replaceWatched(first.store.watchedById(), first.store.watchedReadAt)

            val engine = next.rebuilt()

            assertThat(engine.weight("Astronomy")).isEqualTo(FlowNeuroEngine.UNWATCHED_PICK_WEIGHT)
            assertThat(engine.weight("Pottery")).isEqualTo(0.15)
            assertThat(engine.weight("Server")).isEqualTo(server)
            engine.shutdown()
        }

    @Test
    fun `a pick never watched still counts as a strong interest`() {
        assertThat(FlowNeuroEngine.UNWATCHED_PICK_WEIGHT).isAtLeast(NeuroStrongInterest.INTEREST)
        assertThat(FlowNeuroEngine.UNWATCHED_PICK_WEIGHT).isLessThan(FlowNeuroEngine.PICK_WEIGHT)
    }
}
