/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.GraphSeedInput
import io.github.aedev.flow.data.recommendation.UserBrain
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** A first load's seeds are picked from a brain read ahead, out of the same history, likes and playlists (#907). */
class HomeSeedPickTest {
    private val brain = UserBrain(totalInteractions = 300)
    private val asked = ArrayList<List<String>>()
    private val engine: FlowNeuroEngine =
        mockk(relaxed = true) {
            coEvery { seedPickBrain() } returns brain
            coEvery { selectRelatedSeedsFrom(any(), any(), any(), any()) } coAnswers {
                val recent = secondArg<List<GraphSeedInput>>()
                val lasting = arg<List<GraphSeedInput>>(3)
                asked += recent.map { it.id }
                asked += lasting.map { it.id }
                (recent + lasting).take(thirdArg<Int>()).map { it.id }
            }
        }

    private fun entry(index: Int) =
        VideoHistoryEntry(
            videoId = "watched-$index",
            position = 0L,
            duration = 600_000L,
            timestamp = 1_000_000L - index,
            title = "Watched $index",
            thumbnailUrl = "",
            channelName = "Channel $index",
            channelId = "channel-$index",
        )

    private fun sources(watched: Int): HomeFeedSources {
        val history: ViewHistory =
            mockk {
                coEvery { getRecentVideoHistory(any(), any()) } answers { List(watched, ::entry).take(firstArg()) }
            }
        return HomeFeedSources(
            mockk(),
            mockk(),
            history,
            mockk {
                every { getLikedVideosFlow() } returns flowOf(emptyList())
                coEvery { dislikedVideoIds() } returns emptySet()
            },
            mockk { coEvery { getSavedVideoPlaylistVideos() } returns emptyList() },
            engine,
        )
    }

    @Test
    fun `the brain to pick from is the engine's, read ahead`() =
        runTest {
            assertThat(sources(watched = 3).seedPickBrain()).isSameInstanceAs(brain)
        }

    @Test
    fun `the pick is made from that brain and asks for as many seeds as the load wants`() =
        runTest {
            val picked = sources(watched = 10).pickSeeds(6, brain)

            assertThat(picked.ids).hasSize(6)
            coVerify(exactly = 1) { engine.selectRelatedSeedsFrom(brain, any(), 6, any()) }
            coVerify(exactly = 0) { engine.selectRelatedSeeds(any(), any(), any()) }
        }

    @Test
    fun `recent history is offered first and the older history as lasting seeds`() =
        runTest {
            sources(watched = 60).pickSeeds(4, brain)

            assertThat(asked[0]).hasSize(HISTORY_SEED_MAX)
            assertThat(asked[0].first()).isEqualTo("watched-0")
            assertThat(asked[1]).containsExactlyElementsIn((HISTORY_SEED_MAX until 60).map { "watched-$it" })
        }

    @Test
    fun `the inputs the lists are fetched with are everything that was offered`() =
        runTest {
            val picked = sources(watched = 60).pickSeeds(4, brain)

            assertThat(picked.inputs.map { it.id }).containsExactlyElementsIn(asked[0] + asked[1]).inOrder()
            assertThat(picked.inputs.map { it.id }).containsAtLeastElementsIn(picked.ids)
        }

    @Test
    fun `with no history nothing is picked`() =
        runTest {
            val picked = sources(watched = 0).pickSeeds(6, brain)

            assertThat(picked.ids).isEmpty()
            assertThat(picked.inputs).isEmpty()
        }
}
