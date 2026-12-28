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
import io.github.aedev.flow.data.recommendation.ContentVector
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.GraphSeedInput
import io.github.aedev.flow.data.recommendation.GraphSeedSource
import io.github.aedev.flow.data.recommendation.NeuroCategoryStore
import io.github.aedev.flow.data.recommendation.NeuroContentStore
import io.github.aedev.flow.data.recommendation.NeuroMaintenance
import io.github.aedev.flow.data.recommendation.NeuroStorage
import io.github.aedev.flow.data.recommendation.UserBrain
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Home fetches a related list once per seed, tells the engine what each brought, and never asks a spent seed again (#907). */
class HomeSeedYieldFetchTest {
    private val now = System.currentTimeMillis()
    private val fetches = HashMap<String, Int>()
    private val lists = HashMap<String, List<Video>>()

    private val repository: YouTubeRepository =
        mockk {
            coEvery { getRelatedCandidates(any(), any()) } answers {
                fetches.merge(firstArg(), 1, Int::plus)
                lists[firstArg<String>()].orEmpty()
            }
        }
    private val cache: HomeFeedCacheRepository = mockk(relaxed = true) { coEvery { loadRelated(any(), any(), any()) } returns emptyList() }
    private val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
    private var interactions = 300
    private val brain
        get() =
            UserBrain(
                globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5)),
                totalInteractions = interactions,
                hasCompletedOnboarding = true,
                schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
                languageProfile = "en",
                keyLanguage = "en",
            )
    private val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } answers { brain } }

    private fun engine() =
        FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            NeuroCategoryStore(mockk(relaxed = true)),
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { false },
        )

    private fun sources(engine: FlowNeuroEngine) = HomeFeedSources(repository, cache, mockk(), mockk(), mockk(), engine)

    private fun video(
        id: String,
        title: String,
        uploadDate: String = "2 days ago",
        isShort: Boolean = false,
    ) = Video(
        id = id,
        title = title,
        channelName = "Channel $id",
        channelId = "channel-$id",
        thumbnailUrl = "",
        duration = 900,
        viewCount = 0L,
        uploadDate = uploadDate,
        isShort = isShort,
    )

    private fun onSubject(prefix: String) = List(12) { video("$prefix-$it", "Zig server internals part $it") }

    private fun offSubject(prefix: String) = List(12) { video("$prefix-$it", "Banana bread baking afternoon $it") }

    private fun seed(
        id: String,
        title: String,
        percentWatched: Double = 100.0,
    ) = GraphSeedInput(
        id = id,
        title = title,
        channelId = "",
        source = GraphSeedSource.WATCH_HISTORY,
        engagementWeight = 1.0,
        timestamp = now,
        durationSec = 600,
        percentWatched = percentWatched,
    )

    private val filters: suspend () -> HomeFeedCacheFilters = { HomeFeedCacheFilters() }

    /** Three Home loads with nothing cached between them, as on three different days. */
    private suspend fun threeLoads(engine: FlowNeuroEngine) {
        lists["dead"] = offSubject("dead")
        lists["good"] = onSubject("good")
        val seeds = listOf(seed("dead", "Qworp flumbit handbook"), seed("good", "Zig server internals", 90.0))
        repeat(3) {
            val picked = engine.selectRelatedSeeds(seeds, maxSeeds = 4)
            sources(engine).fetchRelatedGraph(seeds, picked, filters)
        }
    }

    @Test
    fun `a seed whose list brought nothing is fetched once and never again`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            threeLoads(engine)

            assertThat(fetches["dead"]).isEqualTo(1)
            assertThat(fetches["good"]).isEqualTo(3)
            assertThat(engine.spentSeeds()).containsExactly("dead")
            engine.shutdown()
        }

    @Test
    fun `while the relevance floor judges nothing every seed is asked on every load as before`() =
        runBlocking<Unit> {
            interactions = 5
            val engine = engine().apply { initialize() }

            threeLoads(engine)

            assertThat(fetches["dead"]).isEqualTo(3)
            assertThat(fetches["good"]).isEqualTo(3)
            assertThat(engine.spentSeeds()).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `one load asks no more lists than it has seeds`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val sources = sources(engine)
            val seeds = listOf("a", "b", "c", "d", "e", "f").mapIndexed { index, id -> seed(id, "Zig server internals $id", 100.0 - index) }
            seeds.forEach { lists[it.id] = onSubject(it.id) }

            val picked = engine.selectRelatedSeeds(seeds, maxSeeds = 4)
            sources.fetchRelatedGraph(seeds, picked, filters)

            assertThat(fetches.values.sum()).isEqualTo(picked.size)
            assertThat(picked.size).isAtMost(4)
            assertThat(fetches.values.all { it == 1 }).isTrue()
            engine.shutdown()
        }

    @Test
    fun `a seed is judged by its own list though another seed's list holds the same videos`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val sources = sources(engine)
            val shared = onSubject("shared")
            lists["strong"] = shared
            lists["weak"] = shared
            val seeds = listOf(seed("strong", "Zig server internals"), seed("weak", "Zig server tuning", 75.0))

            val fetched = sources.fetchRelatedGraph(seeds, listOf("strong", "weak"), filters)

            assertThat(fetched.candidates.map { it.seedId }.distinct()).containsExactly("strong")
            assertThat(store.seedYields().getValue("weak").passed).isEqualTo(12)
            assertThat(engine.spentSeeds()).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `videos the viewer watched are not what a seed brought`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val sources = sources(engine)
            lists["seed"] = onSubject("seen")
            val seeds = listOf(seed("seed", "Zig server internals"))

            sources.fetchRelatedGraph(seeds, listOf("seed"), filters, watched = lists.getValue("seed").drop(1).mapTo(HashSet()) { it.id })

            assertThat(store.seedYields().getValue("seed").passed).isEqualTo(1)
            engine.shutdown()
        }

    @Test
    fun `a list that did not come is no verdict`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val sources = sources(engine)

            sources.fetchRelatedGraph(listOf(seed("seed", "Zig server internals")), listOf("seed"), filters)

            assertThat(store.seedYields()).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `what Home could show of a list leaves out Shorts, watched videos and uploads too old for Home`() {
        val videos =
            listOf(
                video("fresh", "Zig server internals"),
                video("old", "Zig server history", uploadDate = "3 years ago"),
                video("short", "Zig in a minute", isShort = true),
                video("watched", "Zig server tuning"),
            )

        val list = seedList(videos, watched = setOf("watched"), now = now)

        assertThat(list.fetched).isEqualTo(4)
        assertThat(list.showable.map { it.id }).containsExactly("fresh")
    }
}
