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

/** After the rebuild a channel's name is no interest: it is not searched, and what the channel makes is (#907). */
class NeuroChannelSearchSwitchTest {
    private val signed =
        listOf(
            "Rib Platter Challenge | Grillhouse",
            "Wing Platter Challenge | Grillhouse",
            "Brisket Platter Challenge | Grillhouse",
            "Grillhouse Kitchen Tour",
        )
    private val others =
        listOf(
            "Home Server Rack Tour",
            "I Built a Home Server From an Old Laptop",
            "Sourdough Bread for Beginners",
            "My Sourdough Bread Failed Again",
            "Kimi",
            "Kimi is Ready",
            "Kimi Deck Review",
            "New Kimi Deck Unboxed",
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
    private val name = NeuroTokenizer().tokenize("Grillhouse").joinToString(" ")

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
        channel: String,
        age: Int,
    ) = VideoHistoryEntry(
        videoId = id,
        position = 540_000L,
        duration = 600_000L,
        timestamp = System.currentTimeMillis() - age * HOUR,
        title = title,
        thumbnailUrl = "",
        channelName = channel,
        channelId = channel,
        isMusic = false,
        isShort = false,
        isLocal = false,
    )

    private fun history() =
        NeuroTitleRebuild.rows(
            List(24) { entry("g$it", signed[it % signed.size], "Grillhouse", 90 - it) } +
                List(60) { entry("v$it", others[it % others.size], "Workbench", 61 - it) },
        )

    private suspend fun rebuilt(): FlowNeuroEngine {
        val engine = engine().apply { initialize() }
        on = true
        engine.syncTitleInterests { history() }
        return engine
    }

    private fun card(
        title: String,
        channel: String,
    ) = Video(
        id = title,
        title = title,
        channelName = channel,
        channelId = channel,
        thumbnailUrl = "",
        duration = 600,
        viewCount = 0L,
        uploadDate = "",
    )

    @Test
    fun `the rebuild keeps who made each watched video`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            assertThat(store.watchedById().getValue("g0").by).isEqualTo(name)
            assertThat(store.watchedById().getValue("v0").by).isEqualTo("workbench")
            engine.shutdown()
        }

    @Test
    fun `a video watched after the rebuild keeps who made it`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            engine.onVideoInteraction(card("Pulled Pork Platter Challenge", "Grillhouse"), InteractionType.WATCHED, 0.9f)

            assertThat(store.watchedById().getValue("Pulled Pork Platter Challenge").by).isEqualTo(name)
            engine.shutdown()
        }

    @Test
    fun `the name a channel signs its titles with is read as its name, with what the channel makes`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val channels = engine.channelInterests()

            assertThat(channels.names).containsExactly(name, name)
            assertThat(channels.inPlaceOf(name)).containsExactly("platter challenge")
            assertThat(FlowNeuroEngine.boundWords()).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `the name is learned as before and is no interest of the searches`() =
        runBlocking<Unit> {
            val engine = rebuilt()
            val brain = engine.getBrainSnapshot()

            val read = engine.withChannelsAsMade(brain, engine.channelInterests())

            assertThat(brain.globalVector.topics).containsKey(name)
            assertThat(read.globalVector.topics).doesNotContainKey(name)
            assertThat(read.globalVector.topics.getValue("platter challenge")).isAtLeast(brain.globalVector.topics.getValue(name))
            assertThat(read.globalVector.topics - "platter challenge").isEqualTo(brain.globalVector.topics - name - "platter challenge")
            engine.shutdown()
        }

    @Test
    fun `no search holds the channel's name, and what it makes is searched`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val searches = withTimeout(60_000) { List(6) { engine.generateDiscoveryQueries(resetDepth = it == 0) } }

            assertThat(searches.flatten().filter { "grillhouse" in it.lowercase() }).isEmpty()
            assertThat(searches.flatten().map { it.lowercase() }).contains("platter challenge")
            searches.forEach { round -> assertThat(round.map { it.lowercase() }).containsNoDuplicates() }
            engine.shutdown()
        }

    @Test
    fun `a name watched alone and in a phrase is searched as the phrase`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val found = engine.searchContexts(engine.getBrainSnapshot())
            val searches =
                withTimeout(
                    60_000,
                ) { List(6) { engine.generateDiscoveryQueries(resetDepth = it == 0) } }.flatten().map { it.lowercase() }

            assertThat(found.said).containsEntry("kimi", "kimi deck")
            assertThat(searches).contains("kimi deck")
            assertThat(searches).doesNotContain("kimi")
            engine.shutdown()
        }

    @Test
    fun `before the rebuild no channel is read and the interests are searched as they were`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val brain = engine.getBrainSnapshot()

            assertThat(engine.channelInterests().names).isEmpty()
            assertThat(engine.withChannelsAsMade(brain, engine.channelInterests())).isSameInstanceAs(brain)
            assertThat(engine.searchContexts(brain).said).isEmpty()
            assertThat(engine.searchContexts(brain).unsaid).isEmpty()
            engine.shutdown()
        }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
