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
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * The first page starts with the first related lists to answer and does not wait for the others, which
 * are returned once they have answered (#907).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeRelatedFirstListsTest {
    private val takes = HashMap<String, Long>()
    private val released = ArrayList<Set<String>>()
    private val noted = ArrayList<Set<String>>()

    private val repository: YouTubeRepository =
        mockk {
            coEvery { getRelatedCandidates(any(), any()) } coAnswers {
                val seed = firstArg<String>()
                delay(takes.getValue(seed))
                list(seed)
            }
        }
    private val cache: HomeFeedCacheRepository = mockk(relaxed = true) { coEvery { loadRelated(any(), any(), any()) } returns emptyList() }
    private val engine: FlowNeuroEngine =
        mockk(relaxed = true) {
            coEvery { releaseRelatedSeeds(any()) } coAnswers { released += firstArg<Collection<String>>().toSet() }
            coEvery { noteSeedResults(any(), any(), any()) } coAnswers { noted += firstArg<Map<String, *>>().keys.toSet() }
        }
    private val filters: suspend () -> HomeFeedCacheFilters = { HomeFeedCacheFilters() }

    private fun list(seed: String) =
        List(10) {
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

    private val six = listOf("s1", "s2", "s3", "s4", "s5", "s6")

    @Test
    fun `the page has the first four lists after two turns and does not wait for the last two`() =
        runTest {
            six.forEach { takes[it] = 1_000 }
            takes["s5"] = 3_000
            takes["s6"] = 3_000
            val first = FirstRelatedLists(enough = 4)

            val rest = async { sources().fetchRelatedGraph(emptyList(), six, filters, within = RELATED_FIRST_PAGE_MS, first = first) }
            val page = first.ready.await()

            assertThat(currentTime).isEqualTo(2_000)
            assertThat(page.seedIds).containsExactly("s1", "s2", "s3", "s4").inOrder()
            assertThat(page.candidates).hasSize(40)
            assertThat(rest.await().seedIds).containsExactly("s5", "s6").inOrder()
            assertThat(currentTime).isEqualTo(4_000)
        }

    @Test
    fun `a slow list among the first picked does not hold the page`() =
        runTest {
            six.forEach { takes[it] = 1_000 }
            takes["s1"] = 5_000
            val first = FirstRelatedLists(enough = 4)

            val rest = async { sources().fetchRelatedGraph(emptyList(), six, filters, within = RELATED_FIRST_PAGE_MS, first = first) }
            val page = first.ready.await()

            assertThat(currentTime).isEqualTo(2_000)
            assertThat(page.seedIds).containsExactly("s2", "s3", "s4", "s5").inOrder()
            assertThat(rest.await().seedIds).containsExactly("s1", "s6").inOrder()
            assertThat(rest.await().fetchedPerSeed).containsExactly("s1", 10, "s6", 10)
        }

    @Test
    fun `the engine hears of each list once, with the batch it came in`() =
        runTest {
            six.forEach { takes[it] = 1_000 }
            takes["s1"] = 5_000
            val first = FirstRelatedLists(enough = 4)

            sources().fetchRelatedGraph(emptyList(), six, filters, within = RELATED_FIRST_PAGE_MS, first = first)

            assertThat(noted).containsExactly(setOf("s2", "s3", "s4", "s5"), setOf("s1", "s6")).inOrder()
            assertThat(released).containsExactly(emptySet<String>(), emptySet<String>())
        }

    @Test
    fun `lists that never answer end the wait at the page's deadline and are not used up`() =
        runTest {
            six.forEach { takes[it] = 30_000 }
            takes["s1"] = 1_000
            takes["s2"] = 1_000
            val first = FirstRelatedLists(enough = 4)

            val rest = async { sources().fetchRelatedGraph(emptyList(), six, filters, within = RELATED_FIRST_PAGE_MS, first = first) }
            val page = first.ready.await()

            assertThat(currentTime).isEqualTo(RELATED_FIRST_PAGE_MS)
            assertThat(page.fetchedPerSeed.values.count { it == 10 }).isEqualTo(2)
            assertThat(rest.await().candidates).isEmpty()
            assertThat(released.flatten()).containsExactly("s3", "s4", "s5", "s6")
        }

    @Test
    fun `fewer seeds than the page waits for are all in the first batch`() =
        runTest {
            takes["s1"] = 1_000
            takes["s2"] = 1_500
            val first = FirstRelatedLists(enough = 4)

            val rest = sources().fetchRelatedGraph(emptyList(), listOf("s1", "s2"), filters, within = RELATED_FIRST_PAGE_MS, first = first)

            assertThat(first.ready.await().seedIds).containsExactly("s1", "s2").inOrder()
            assertThat(rest.seedIds).isEmpty()
            assertThat(rest.candidates).isEmpty()
            assertThat(noted).hasSize(1)
        }

    @Test
    fun `no seeds end the wait at once`() =
        runTest {
            val first = FirstRelatedLists(enough = 4)

            sources().fetchRelatedGraph(emptyList(), emptyList(), filters, within = RELATED_FIRST_PAGE_MS, first = first)

            assertThat(first.ready.await().candidates).isEmpty()
            assertThat(currentTime).isEqualTo(0)
        }

    @Test
    fun `a fetch that stopped early can still end the wait`() =
        runTest {
            val first = FirstRelatedLists(enough = 4)

            first.close()

            assertThat(first.ready.await().seedIds).isEmpty()
        }

    @Test
    fun `without a first batch every list is waited for, in the order the seeds were picked`() =
        runTest {
            six.forEach { takes[it] = 1_000 }
            takes["s1"] = 3_000

            val fetch = sources().fetchRelatedGraph(emptyList(), six, filters, within = RELATED_FIRST_PAGE_MS)

            assertThat(fetch.seedIds).containsExactlyElementsIn(six).inOrder()
            assertThat(fetch.candidates.first().seedId).isEqualTo("s1")
            assertThat(noted).hasSize(1)
        }
}
