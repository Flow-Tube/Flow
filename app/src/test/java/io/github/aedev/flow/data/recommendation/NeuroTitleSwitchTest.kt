/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** The whole switch on a real engine: on rebuilds the interests from the history, off brings the earlier ones back (#907). */
class NeuroTitleSwitchTest {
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
            globalVector = ContentVector(topics = mapOf("elit" to 0.9, "factory" to 0.6)),
            totalInteractions = 300,
            preferredTopics = setOf("Baking"),
            blockedTopics = setOf("spoilers"),
            hasCompletedOnboarding = true,
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
            languageProfile = "en",
            keyLanguage = "en",
        )

    private var on = false
    private var kept: UserBrain? = null
    private var historyReads = 0
    private var paused = false
    private var saved: UserBrain? = null
    private val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
    private val storage: NeuroStorage =
        mockk(relaxed = true) {
            coEvery { load() } answers { saved ?: before }
            coEvery { save(any()) } answers { saved = firstArg() }
            coEvery { keepCopyBeforeTitles(any()) } answers {
                kept = firstArg()
                true
            }
            coEvery { copyBeforeTitles() } answers { kept }
        }

    private fun engine() =
        FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            learningPaused = { paused },
            titleSearching = { on },
            liveInterests = { false },
        )

    private fun history(
        count: Int = 60,
        firstDay: Int = 1,
    ) = NeuroTitleRebuild.rows(
        List(count) {
            VideoHistoryEntry(
                videoId = "v${firstDay + it}",
                position = 540_000L,
                duration = 600_000L,
                timestamp = System.currentTimeMillis() - (count - it) * HOUR + firstDay,
                title = titles[it % titles.size],
                thumbnailUrl = "",
                channelName = "Channel ${it % 3}",
                channelId = "ch-${it % 3}",
            )
        },
    )

    private suspend fun FlowNeuroEngine.sync(rows: List<WatchedRow> = history()) =
        syncTitleInterests {
            historyReads++
            rows
        }

    @Test
    fun `with the switch off the interests are left exactly as they are`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val start = engine.getBrainSnapshot()

            engine.sync()

            assertThat(historyReads).isEqualTo(0)
            assertThat(engine.getBrainSnapshot()).isEqualTo(start)
            assertThat(kept).isNull()
            engine.shutdown()
        }

    @Test
    fun `switching on makes the watched subjects the interests and drops the words nobody watched`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            on = true

            engine.sync()

            val brain = engine.getBrainSnapshot()
            assertThat(brain.globalVector.topics.keys).containsAtLeast("elit gen", "sourdough bread", "home server")
            assertThat(brain.globalVector.topics.keys).doesNotContain("factory")
            assertThat(store.watchedReadAt).isGreaterThan(0L)
            assertThat(store.watched()).hasSize(60)
            engine.shutdown()
        }

    @Test
    fun `what the viewer picked and blocked survives the rebuild and the old brain is kept`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            on = true

            engine.sync()

            val brain = engine.getBrainSnapshot()
            assertThat(brain.preferredTopics).containsExactly("Baking")
            assertThat(brain.blockedTopics).containsExactly("spoilers")
            assertThat(brain.hasCompletedOnboarding).isTrue()
            assertThat(kept!!.globalVector.topics).isEqualTo(before.globalVector.topics)
            assertThat(saved!!.globalVector.topics.keys).contains("elit gen")
            engine.shutdown()
        }

    @Test
    fun `after the rebuild a show is searched by its name and never by one word of it`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            on = true
            engine.sync()

            val searches = engine.generateDiscoveryQueries(resetDepth = true) + engine.generateDiscoveryQueries()

            assertThat(searches).contains("Elite Gen")
            assertThat(searches.map { it.lowercase() }).containsNoneOf("elite", "elit", "gen", "bread", "server")
            assertThat(searches).contains("Baking")
            engine.shutdown()
        }

    @Test
    fun `before the rebuild the same brain searches the bare word`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            val searches = engine.generateDiscoveryQueries(resetDepth = true) + engine.generateDiscoveryQueries()

            assertThat(searches.map { it.lowercase() }).contains("elit")
            engine.shutdown()
        }

    @Test
    fun `the subjects are still followed after the app starts again`() =
        runBlocking<Unit> {
            on = true
            engine().apply {
                initialize()
                sync()
                shutdown()
            }

            val restarted = engine().apply { initialize() }
            val searches = restarted.generateDiscoveryQueries(resetDepth = true) + restarted.generateDiscoveryQueries()

            assertThat(historyReads).isEqualTo(1)
            assertThat(searches).contains("Elite Gen")
            assertThat(searches.map { it.lowercase() }).containsNoneOf("elite", "elit")
            restarted.shutdown()
        }

    @Test
    fun `a video watched after the rebuild joins the subjects`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            on = true
            engine.sync()
            val trip =
                history(2, firstDay = 900).map {
                    WatchedRow(it.video.copy(title = "Kayak Fishing Trip in Norway"), it.positionMs, it.durationMs)
                }

            trip.forEach { engine.onVideoInteraction(it.video, InteractionType.WATCHED, 0.9f) }
            val searches = engine.generateDiscoveryQueries(resetDepth = true) + engine.generateDiscoveryQueries()

            assertThat(store.watched()).hasSize(62)
            assertThat(searches.map { it.lowercase() }).contains("kayak fishing trip")
            engine.shutdown()
        }

    @Test
    fun `switching off brings the earlier interests back`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            on = true
            engine.sync()
            on = false

            engine.sync()

            val brain = engine.getBrainSnapshot()
            assertThat(brain.globalVector.topics).isEqualTo(before.globalVector.topics)
            assertThat(brain.totalInteractions).isEqualTo(before.totalInteractions)
            assertThat(brain.preferredTopics).containsExactly("Baking")
            assertThat(store.watchedReadAt).isEqualTo(0L)
            assertThat(store.watched()).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `what was watched while it was on is learned by the interests that come back`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            on = true
            engine.sync()
            val readAt = store.watchedReadAt
            val since =
                history(3, firstDay = 900).mapIndexed { index, row ->
                    WatchedRow(
                        row.video.copy(title = "Kayak Fishing Trip in Norway", timestamp = readAt + 1 + index),
                        row.positionMs,
                        row.durationMs,
                    )
                }
            on = false

            engine.sync(history() + since)

            val brain = engine.getBrainSnapshot()
            assertThat(brain.globalVector.topics.keys).containsAtLeast("elit", "factory")
            assertThat(
                brain.globalVector.topics.keys
                    .any { "kayak" in it },
            ).isTrue()
            assertThat(brain.globalVector.topics.keys).doesNotContain("elit gen")
            assertThat(brain.totalInteractions).isGreaterThan(before.totalInteractions)
            engine.shutdown()
        }

    @Test
    fun `switching on, off and on again ends rebuilt`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            on = true
            engine.sync()
            on = false
            engine.sync()
            on = true

            engine.sync()

            assertThat(
                engine
                    .getBrainSnapshot()
                    .globalVector.topics.keys,
            ).contains("elit gen")
            assertThat(kept!!.globalVector.topics).isEqualTo(before.globalVector.topics)
            assertThat(historyReads).isEqualTo(3)
            engine.shutdown()
        }

    @Test
    fun `a thin history changes nothing`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val start = engine.getBrainSnapshot()
            on = true

            engine.sync(history(NeuroTitleRebuild.MIN_WATCHED - 1))

            assertThat(engine.getBrainSnapshot()).isEqualTo(start)
            assertThat(kept).isNull()
            assertThat(store.watchedReadAt).isEqualTo(0L)
            engine.shutdown()
        }

    @Test
    fun `while learning is paused nothing is rebuilt`() =
        runBlocking<Unit> {
            paused = true
            val engine = engine().apply { initialize() }
            on = true

            engine.sync()

            assertThat(historyReads).isEqualTo(0)
            assertThat(store.watchedReadAt).isEqualTo(0L)
            engine.shutdown()
        }

    @Test
    fun `resetting the engine forgets the subjects`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            on = true
            engine.sync()

            engine.resetBrain()

            assertThat(store.watchedReadAt).isEqualTo(0L)
            assertThat(store.watched()).isEmpty()
            engine.shutdown()
        }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
