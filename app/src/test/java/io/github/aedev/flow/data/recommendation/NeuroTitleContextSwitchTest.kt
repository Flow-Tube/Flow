/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** After the rebuild the engine knows which titles each interest was watched in and groups them by that (#907). */
class NeuroTitleContextSwitchTest {
    private val titles =
        listOf(
            "Elite Gen Episode 4 Review",
            "Elite Gen Finale Explained",
            "Sourdough Bread for Beginners",
            "My Sourdough Bread Failed Again",
            "Home Server Rack Tour",
            "Building a Home Server from an Old Laptop",
        )
    private val before =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("elit" to 0.9)),
            totalInteractions = 300,
            hasCompletedOnboarding = true,
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
            languageProfile = "en",
            keyLanguage = "en",
        )
    private var on = false
    private var saved: UserBrain? = null
    private val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
    private val categories = NeuroCategoryStore(mockk(relaxed = true))
    private val storage: NeuroStorage =
        mockk(relaxed = true) {
            coEvery { load() } answers { saved ?: before }
            coEvery { save(any()) } answers { saved = firstArg() }
            coEvery { keepCopyBeforeTitles(any()) } returns true
        }

    private fun engine() =
        FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            categories,
            learningPaused = { false },
            titleSearching = { on },
            liveInterests = { true },
        )

    private fun history() =
        NeuroTitleRebuild.rows(
            List(60) {
                VideoHistoryEntry(
                    videoId = "v$it",
                    position = 540_000L,
                    duration = 600_000L,
                    timestamp = System.currentTimeMillis() - (60 - it) * HOUR,
                    title = titles[it % titles.size],
                    thumbnailUrl = "",
                    channelName = "Channel ${it % 3}",
                    channelId = "ch-${it % 3}",
                    isMusic = false,
                    isShort = false,
                    isLocal = false,
                )
            },
        )

    private suspend fun rebuilt(): FlowNeuroEngine {
        val engine = engine().apply { initialize() }
        on = true
        engine.syncTitleInterests { history() }
        return engine
    }

    @Test
    fun `before the rebuild the engine knows no watched titles`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            assertThat(engine.watchedVideos()).isEmpty()
            assertThat(engine.subjectKeys()).isEmpty()
            assertThat(engine.pickOver(listOf("elit"), engine.getBrainSnapshot())).isNull()
            engine.shutdown()
        }

    @Test
    fun `the rebuild keeps each watched title's words with its row`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            assertThat(store.watchedById()).hasSize(60)
            assertThat(store.watchedById().values.all { it.words.isNotEmpty() }).isTrue()
            engine.shutdown()
        }

    @Test
    fun `an interest counts the watched videos whose title held it`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            assertThat(engine.watchedVideos()).containsAtLeast("sourdough bread", 20, "home server", 20, "elit gen", 20)
            assertThat(engine.subjectKeys()).containsAtLeast("sourdough bread", "home server", "elit gen")
            engine.shutdown()
        }

    @Test
    fun `interests watched in different titles are not put in one group`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val clusters = engine.interestClusters(engine.getBrainSnapshot())
            val bread = clusters.single { "sourdough bread" in it.topics }

            assertThat(bread.topics).containsNoneOf("home server", "elit gen")
            assertThat(clusters.flatMap { it.topics }).containsNoDuplicates()
            engine.shutdown()
        }

    @Test
    fun `a video watched after the rebuild is stored with its tags`() =
        runBlocking<Unit> {
            val engine = rebuilt()
            val video =
                Video(
                    id = "new",
                    title = "Sourdough Bread in a Dutch Oven",
                    channelName = "Channel 0",
                    channelId = "ch-0",
                    thumbnailUrl = "",
                    duration = 600,
                    viewCount = 0L,
                    uploadDate = "",
                    tags = listOf("baking", " bread "),
                )

            engine.onVideoInteraction(video, InteractionType.WATCHED, 0.9f)

            val row = store.watchedById().getValue("new")
            assertThat(row.tags).containsExactly("baking", "bread").inOrder()
            assertThat(row.keys).contains("sourdough bread")
            assertThat(row.words).isNotEmpty()
            engine.shutdown()
        }

    @Test
    fun `a replayed row counts for the category its channel posts in, and is not counted as a new video of it`() =
        runBlocking<Unit> {
            val gaming = NeuroCategories.idOf("Gaming")!!
            repeat(3) { categories.record("ch-0", gaming) }
            val known = categories.categoryOf("ch-0")!!.confidence

            val engine = rebuilt()

            assertThat(engine.getBrainSnapshot().categoryAffinity.keys).containsExactly(gaming)
            assertThat(categories.categoryOf("ch-0")!!.confidence).isEqualTo(known)
            assertThat(categories.categoryOf("ch-1")).isNull()
            engine.shutdown()
        }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
