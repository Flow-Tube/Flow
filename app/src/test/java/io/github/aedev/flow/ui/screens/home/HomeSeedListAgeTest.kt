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

/** A related list that is on the viewer's subject but old is nothing for Home and still something for an interest chip (#907). */
class HomeSeedListAgeTest {
    private val now = System.currentTimeMillis()
    private val lists = HashMap<String, List<Video>>()
    private val repository: YouTubeRepository =
        mockk {
            coEvery { getRelatedCandidates(any(), any()) } answers
                { lists[firstArg<String>()].orEmpty() }
        }
    private val cache: HomeFeedCacheRepository = mockk(relaxed = true) { coEvery { loadRelated(any(), any(), any()) } returns emptyList() }
    private val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
    private val brain =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5)),
            totalInteractions = 300,
            hasCompletedOnboarding = true,
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
            languageProfile = "en",
            keyLanguage = "en",
        )
    private val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }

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
        timestamp = if ("year" in uploadDate) now - 4 * YEAR_MS else now,
        isShort = isShort,
    )

    private fun seed(
        id: String,
        title: String,
    ) = GraphSeedInput(
        id = id,
        title = title,
        channelId = "",
        source = GraphSeedSource.WATCH_HISTORY,
        engagementWeight = 1.0,
        timestamp = now,
        durationSec = 600,
        percentWatched = 100.0,
    )

    private val filters: suspend () -> HomeFeedCacheFilters = { HomeFeedCacheFilters() }

    private companion object {
        const val YEAR_MS = 365L * 24 * 60 * 60 * 1000
    }

    @Test
    fun `uploads too old for Home stay in what a list holds of any age, Shorts and watched videos do not`() {
        val videos =
            listOf(
                video("fresh", "Zig server internals"),
                video("old", "Zig server history", uploadDate = "3 years ago"),
                video("short", "Zig in a minute", isShort = true),
                video("watched", "Zig server tuning"),
            )

        val list = seedList(videos, watched = setOf("watched"), now = now)

        assertThat(list.showable.map { it.id }).containsExactly("fresh")
        assertThat(list.ofAnyAge.map { it.id }).containsExactly("fresh", "old")
    }

    @Test
    fun `a seed whose list is on the subject and years old is spent for Home and kept for the chips`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            lists["old"] = List(12) { video("old-$it", "Zig server internals part $it", uploadDate = "4 years ago") }
            lists["dead"] = List(12) { video("dead-$it", "Banana bread baking afternoon $it", uploadDate = "4 years ago") }
            lists["good"] = List(12) { video("good-$it", "Zig server internals part $it") }
            val seeds =
                listOf(seed("old", "Zig server history"), seed("dead", "Qworp flumbit handbook"), seed("good", "Zig server internals"))

            HomeFeedSources(repository, cache, mockk(), mockk(), mockk(), engine).fetchRelatedGraph(seeds, seeds.map { it.id }, filters)

            assertThat(store.seedYields().getValue("old").ofAnyAge).isEqualTo(12)
            assertThat(engine.spentSeeds()).containsExactly("old", "dead")
            assertThat(engine.seedsSpentAtAnyAge()).containsExactly("dead")
            engine.shutdown()
        }
}
