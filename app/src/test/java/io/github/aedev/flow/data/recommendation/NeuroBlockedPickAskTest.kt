/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** What the engine tells the screen that asks before a blocked topic is picked. */
class NeuroBlockedPickAskTest {
    private suspend fun blocking(vararg topics: String) = SyntheticViewer(SyntheticViewer.brain(blocked = topics.toSet())).started()

    @Test
    fun `a topic a block hides is told, however it is written`() =
        runBlocking<Unit> {
            val engine = blocking("pottery")

            assertThat(engine.isTopicBlocked("Pottery")).isTrue()
            assertThat(engine.isTopicBlocked("  pottery ")).isTrue()
            engine.shutdown()
        }

    @Test
    fun `a topic that holds a blocked word is told`() =
        runBlocking<Unit> {
            val engine = blocking("pottery")

            assertThat(engine.isTopicBlocked("Pottery Wheel")).isTrue()
            engine.shutdown()
        }

    @Test
    fun `a topic no block hides is not`() =
        runBlocking<Unit> {
            val engine = blocking("pottery")

            assertThat(engine.isTopicBlocked("Chess")).isFalse()
            assertThat(SyntheticViewer().started().isTopicBlocked("Pottery")).isFalse()
            engine.shutdown()
        }

    @Test
    fun `asking changes neither the picks nor the blocks`() =
        runBlocking<Unit> {
            val engine = blocking("pottery")
            val before = engine.getBrainSnapshot()

            engine.isTopicBlocked("Pottery")

            val after = engine.getBrainSnapshot()
            assertThat(after.preferredTopics).isEqualTo(before.preferredTopics)
            assertThat(after.blockedTopics).isEqualTo(before.blockedTopics)
            engine.shutdown()
        }
}
