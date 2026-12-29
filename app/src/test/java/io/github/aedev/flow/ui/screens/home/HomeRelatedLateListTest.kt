/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.HomeFeedCacheFilters
import io.github.aedev.flow.data.local.HomeFeedCacheRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * A related list the page stopped waiting for is not thrown away, a seed whose list never came is not used
 * up, and the first page gives its whole related lane one deadline (#907).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeRelatedLateListTest {
    private val takes = HashMap<String, Long>()
    private val asked = HashMap<String, Int>()
    private val released = ArrayList<Set<String>>()

    private val repository: YouTubeRepository =
        mockk {
            coEvery { getRelatedCandidates(any(), any()) } coAnswers {
                val seed = firstArg<String>()
                asked.merge(seed, 1, Int::plus)
                delay(takes.getValue(seed))
                if (seed.startsWith("empty")) emptyList() else list(seed)
            }
        }
    private val cache: HomeFeedCacheRepository = mockk(relaxed = true) { coEvery { loadRelated(any(), any(), any()) } returns emptyList() }
    private val engine: FlowNeuroEngine =
        mockk(relaxed = true) {
            coEvery { releaseRelatedSeeds(any()) } coAnswers { released += firstArg<Collection<String>>().toSet() }
        }
    private val filters: suspend () -> HomeFeedCacheFilters = { HomeFeedCacheFilters() }

    private fun list(seed: String) =
        List(12) {
            Video(
                id = "$seed-result-$it",
                title = "Result $it of $seed",
                channelName = "Channel $it",
                channelId = "channel-$seed-$it",
                thumbnailUrl = "",
                duration = 900,
                viewCount = 0L,
                uploadDate = "2 days ago",
            )
        }

    private fun TestScope.sources() = HomeFeedSources(repository, cache, mockk(), mockk(), mockk(), engine, backgroundScope)

    private suspend fun HomeFeedSources.ask(
        vararg seeds: String,
        within: Long? = null,
    ) = fetchRelatedGraph(emptyList(), seeds.toList(), filters, within = within)

    @Test
    fun `a list in time is returned as before`() =
        runTest {
            takes["quick"] = 1_500

            val fetch = sources().ask("quick")

            assertThat(fetch.fetchedPerSeed).containsExactly("quick", 12)
            assertThat(currentTime).isEqualTo(1_500)
        }

    @Test
    fun `the page stops waiting after four seconds`() =
        runTest {
            takes["slow"] = 5_000

            val fetch = sources().ask("slow")

            assertThat(fetch.candidates).isEmpty()
            assertThat(currentTime).isEqualTo(4_000)
        }

    @Test
    fun `a list that comes after the wait is there for the next load without a request`() =
        runTest {
            takes["slow"] = 5_000
            val sources = sources()
            sources.ask("slow")
            advanceTimeBy(30_000)

            val next = sources.ask("slow")

            assertThat(next.fetchedPerSeed).containsExactly("slow", 12)
            assertThat(asked).containsExactly("slow", 1)
            coVerify(exactly = 1) { cache.saveRelated("slow", any(), any()) }
        }

    @Test
    fun `only one late list goes on at a time`() =
        runTest {
            takes["slow-a"] = 5_000
            takes["slow-b"] = 5_000
            val sources = sources()
            sources.ask("slow-a", "slow-b")
            advanceTimeBy(30_000)

            val next = sources.ask("slow-a", "slow-b")

            assertThat(next.fetchedPerSeed.values).containsExactly(12, 0)
            assertThat(asked.values.sum()).isEqualTo(3)
        }

    @Test
    fun `a late list that never answers is given up`() =
        runTest {
            takes["stuck"] = 60_000
            takes["quick"] = 1_000
            val sources = sources()
            sources.ask("stuck")
            advanceTimeBy(30_000)

            val next = sources.ask("quick")

            assertThat(next.fetchedPerSeed).containsExactly("quick", 12)
            coVerify(exactly = 0) { cache.saveRelated("stuck", any(), any()) }
        }

    @Test
    fun `a seed whose list never came is taken off its rest`() =
        runTest {
            takes["slow"] = 5_000
            takes["quick"] = 1_000

            sources().ask("slow", "quick")

            assertThat(released).containsExactly(setOf("slow"))
        }

    @Test
    fun `a seed that answered with nothing stays on its rest`() =
        runTest {
            takes["empty"] = 1_000

            val fetch = sources().ask("empty")

            assertThat(fetch.candidates).isEmpty()
            assertThat(released).containsExactly(emptySet<String>())
        }

    @Test
    fun `the first page keeps a list that needs five seconds`() =
        runTest {
            takes["slow"] = 5_000

            val fetch = sources().ask("slow", within = RELATED_FIRST_PAGE_MS)

            assertThat(fetch.fetchedPerSeed).containsExactly("slow", 12)
            assertThat(currentTime).isEqualTo(5_000)
        }

    @Test
    fun `the first page waits six seconds for six seeds and no longer`() =
        runTest {
            val seeds = List(6) { "seed-$it" }
            seeds.forEach { takes[it] = 4_500 }

            val fetch = sources().ask(*seeds.toTypedArray(), within = RELATED_FIRST_PAGE_MS)

            assertThat(currentTime).isEqualTo(RELATED_FIRST_PAGE_MS)
            assertThat(fetch.fetchedPerSeed.values.count { it == 12 }).isEqualTo(3)
            assertThat(released.single()).hasSize(3)
        }

    @Test
    fun `six quick seeds are all on the first page`() =
        runTest {
            val seeds = List(6) { "seed-$it" }
            seeds.forEach { takes[it] = 1_800 }

            val fetch = sources().ask(*seeds.toTypedArray(), within = RELATED_FIRST_PAGE_MS)

            assertThat(fetch.fetchedPerSeed.values).containsExactly(12, 12, 12, 12, 12, 12)
            assertThat(currentTime).isEqualTo(3_600)
            assertThat(released).containsExactly(emptySet<String>())
        }

    @Test
    fun `no more than three lists are asked at once, a late one included`() =
        runTest {
            var running = 0
            var most = 0
            coEvery { repository.getRelatedCandidates(any(), any()) } coAnswers {
                running++
                most = maxOf(most, running)
                delay(takes.getValue(firstArg()))
                running--
                list(firstArg())
            }
            takes["slow"] = 9_000
            val quick = List(5) { "quick-$it" }
            quick.forEach { takes[it] = 1_000 }
            val sources = sources()
            sources.ask("slow")

            sources.ask(*quick.toTypedArray())

            assertThat(most).isEqualTo(3)
        }
}
