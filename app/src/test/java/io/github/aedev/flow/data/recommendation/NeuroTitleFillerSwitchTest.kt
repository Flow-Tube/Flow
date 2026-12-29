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
import kotlinx.coroutines.withTimeout
import org.junit.Test

/** After the rebuild a title teaches the things it names, in the words they were watched with (#907). */
class NeuroTitleFillerSwitchTest {
    private val titles =
        listOf(
            "I Built a Home Server From an Old Laptop",
            "Home Server Rack Tour",
            "Sourdough Bread for Beginners",
            "My Sourdough Bread Failed Again",
            "Kimi is Ready",
            "Kimi",
        )
    private val before =
        UserBrain(
            totalInteractions = 300,
            hasCompletedOnboarding = true,
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
            languageProfile = "en",
            keyLanguage = "en",
        )
    private var on = false
    private var saved: UserBrain? = null
    private val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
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
            NeuroCategoryStore(mockk(relaxed = true)),
            learningPaused = { false },
            titleSearching = { on },
            liveInterests = { true },
        )

    private fun entry(
        id: String,
        title: String,
        age: Int,
    ) = VideoHistoryEntry(
        videoId = id,
        position = 540_000L,
        duration = 600_000L,
        timestamp = System.currentTimeMillis() - age * HOUR,
        title = title,
        thumbnailUrl = "",
        channelName = "Channel",
        channelId = "ch",
        isMusic = false,
        isShort = false,
        isLocal = false,
    )

    private fun history() =
        NeuroTitleRebuild.rows(
            List(60) { entry("v$it", titles[it % titles.size], 61 - it) } + entry("once", "The Best Steak Sandwich in Texas", 1),
        )

    private fun card(title: String) =
        Video(
            id = title,
            title = title,
            channelName = "Other",
            channelId = "other",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 0L,
            uploadDate = "",
        )

    private suspend fun rebuilt(): FlowNeuroEngine {
        val engine = engine().apply { initialize() }
        on = true
        engine.syncTitleInterests { history() }
        return engine
    }

    @Test
    fun `the words around the things a title names are not learned`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val learned =
                engine
                    .getBrainSnapshot()
                    .globalVector.topics.keys

            assertThat(learned).containsAtLeast("home server", "sourdough bread", "kimi")
            assertThat(learned).containsNoneOf("built", "readi", "fail", "best")
            engine.shutdown()
        }

    @Test
    fun `a video watched after the rebuild teaches no filler either`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            engine.onVideoInteraction(card("I Built a Log Cabin in the Woods"), InteractionType.WATCHED, 0.9f)

            val learned =
                engine
                    .getBrainSnapshot()
                    .globalVector.topics.keys
            assertThat(learned).contains("log cabin")
            assertThat(learned).doesNotContain("built")
            assertThat(store.watchedById().getValue("I Built a Log Cabin in the Woods").words).contains("log cabin")
            engine.shutdown()
        }

    @Test
    fun `a phrase read from one watched title is learned and kept out of the searches`() =
        runBlocking<Unit> {
            val engine = rebuilt()
            val brain = engine.getBrainSnapshot()

            assertThat(brain.globalVector.topics).containsKey("steak sandwich")
            assertThat(engine.oneVideoPhrases(brain, IdfSnapshot(emptyMap(), 0))).contains("steak sandwich")
            assertThat(engine.oneVideoPhrases(brain, IdfSnapshot(emptyMap(), 0))).containsNoneOf("home server", "sourdough bread")
            engine.shutdown()
        }

    @Test
    fun `the searches are still made, and none is the one-video phrase`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val searches = withTimeout(30_000) { engine.generateDiscoveryQueries(resetDepth = true) + engine.generateDiscoveryQueries() }

            assertThat(searches).isNotEmpty()
            assertThat(searches.filter { "sandwich" in it.lowercase() }).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a word only watched inside a phrase stands for that phrase, a name watched alone for itself`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val bound = engine.boundWords()

            assertThat(bound).containsEntry("sandwich", "steak sandwich")
            assertThat(bound).doesNotContainKey("kimi")
            assertThat(bound.keys.none { ' ' in it }).isTrue()
            engine.shutdown()
        }

    @Test
    fun `a word counts less on a card far from the titles it was watched in`() =
        runBlocking<Unit> {
            val engine = rebuilt()
            val vector = ContentVector(topics = mapOf("sandwich" to 1.0))

            val near = engine.inContext(card("The Best Steak Sandwich in Texas"), vector, emptySet()).topics.getValue("sandwich")
            val far = engine.inContext(card("Quarterly Earnings Call Highlights"), vector, emptySet()).topics.getValue("sandwich")

            assertThat(near).isEqualTo(1.0)
            assertThat(far).isLessThan(near)
            assertThat(far).isAtLeast(NeuroTopicContexts.OUT_OF_CONTEXT)
            engine.shutdown()
        }

    @Test
    fun `a pick, a phrase and a word never watched count in full on any card`() =
        runBlocking<Unit> {
            val engine = rebuilt()
            val vector = ContentVector(topics = mapOf("sandwich" to 1.0, "steak sandwich" to 1.0, "telescope" to 1.0))

            val weighed = engine.inContext(card("Quarterly Earnings Call Highlights"), vector, setOf("sandwich"))

            assertThat(weighed.topics).isEqualTo(vector.topics)
            engine.shutdown()
        }

    @Test
    fun `before the rebuild nothing is bound and every word counts in full`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val vector = ContentVector(topics = mapOf("sandwich" to 1.0))

            assertThat(engine.boundWords()).isEmpty()
            assertThat(engine.inContext(card("Quarterly Earnings Call Highlights"), vector, emptySet())).isSameInstanceAs(vector)
            assertThat(engine.oneVideoPhrases(engine.getBrainSnapshot(), IdfSnapshot(emptyMap(), 0))).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `before the rebuild a watched video teaches every word as it always did`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            engine.onVideoInteraction(card("I Built a Log Cabin in the Woods"), InteractionType.WATCHED, 0.9f)

            val learned =
                engine
                    .getBrainSnapshot()
                    .globalVector.topics.keys
            assertThat(learned).containsAtLeast("built", "cabin")
            assertThat(learned).doesNotContain("log cabin")
            engine.shutdown()
        }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
