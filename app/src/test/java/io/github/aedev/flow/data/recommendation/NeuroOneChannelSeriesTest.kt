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
 * A series name two videos of one channel share ("Copper Kettle Part 1", "Part 2") became a
 * subject and went out as a search beside subjects watched fourteen times, though nothing but that
 * channel's own videos answers it. It stays an interest; it is searched once a second channel or a
 * fourth video bears it out.
 */
class NeuroOneChannelSeriesTest {
    private val others =
        List(56) { SyntheticViewer.entry("v$it", SyntheticViewer.OTHERS[it % SyntheticViewer.OTHERS.size], "Workbench", 200 - it) }

    private fun kettles(
        count: Int,
        channel: (Int) -> String = { "Tinsmith" },
    ) = List(count) { SyntheticViewer.entry("k$it", "Copper Kettle Part ${it + 1}", channel(it), 12 - it) }

    private suspend fun searched(rows: List<io.github.aedev.flow.data.local.VideoHistoryEntry>): List<String> {
        val engine = SyntheticViewer(live = true).rebuilt(NeuroTitleRebuild.rows(others + rows))
        val searches = withTimeout(60_000) { List(8) { engine.generateDiscoveryQueries(resetDepth = true) } }.flatten()
        engine.shutdown()
        return searches.map { it.lowercase() }
    }

    @Test
    fun `a series name two videos of one channel share stays an interest`() =
        runBlocking<Unit> {
            val engine = SyntheticViewer(live = true).rebuilt(NeuroTitleRebuild.rows(others + kettles(2)))

            assertThat(engine.subjectKeys()).contains("copper kettl")
            assertThat(engine.getBrainSnapshot().globalVector.topics).containsKey("copper kettl")
            engine.shutdown()
        }

    @Test
    fun `it is not searched while only that channel bears it out`() =
        runBlocking<Unit> {
            assertThat(searched(kettles(2)).filter { "kettle" in it }).isEmpty()
            assertThat(searched(kettles(3)).filter { "kettle" in it }).isEmpty()
        }

    @Test
    fun `a second channel makes it a subject to search`() =
        runBlocking<Unit> {
            assertThat(searched(kettles(2) { if (it == 0) "Tinsmith" else "Forge Road" })).contains("copper kettle")
        }

    @Test
    fun `so does a fourth video of the same channel`() =
        runBlocking<Unit> {
            assertThat(searched(kettles(4))).contains("copper kettle")
        }

    @Test
    fun `a phrase of one channel is counted over watched videos only`() {
        fun watch(
            by: String,
            share: Float = 0.9f,
        ) = NeuroContentStore.StoredWatch(keys = listOf("copper kettl"), share = share, by = by)

        assertThat(NeuroTopicContexts.oneChannel(listOf(watch("a"), watch("a")))).containsExactly("copper kettl", 2)
        assertThat(NeuroTopicContexts.oneChannel(listOf(watch("a"), watch("b")))).isEmpty()
        assertThat(NeuroTopicContexts.oneChannel(List(4) { watch("a") })).isEmpty()
        assertThat(NeuroTopicContexts.oneChannel(listOf(watch("a"), watch("b", share = 0.01f)))).containsExactly("copper kettl", 1)
        assertThat(NeuroTopicContexts.oneChannel(listOf(watch(""), watch("")))).isEmpty()
    }
}
