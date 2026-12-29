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

/** After the rebuild a phrase is what titles wrote, and one title's wording waits for a second witness (#907). */
class NeuroTitleWitnessSwitchTest {
    private val titles =
        listOf(
            "Linux Tools Roundup",
            "The Best Linux Tools",
            "I Rewrote My Server in Zig",
            "Home Server Rack Tour",
            "Kimi",
            "Kimi is Ready",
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
            List(60) { entry("v$it", titles[it % titles.size], "Workbench", 61 - it) } +
                entry("steak", "The Best Steak Sandwich in Texas", "Workbench", 2) +
                entry("world", "The World's Best Sandwich", "Workbench", 1),
        )

    private suspend fun rebuilt(): FlowNeuroEngine {
        val engine = engine().apply { initialize() }
        on = true
        engine.syncTitleInterests { history() }
        return engine
    }

    private fun card(
        title: String,
        tags: List<String> = emptyList(),
    ) = Video(
        id = title,
        title = title,
        channelName = "Other",
        channelId = "other",
        thumbnailUrl = "",
        duration = 600,
        viewCount = 0L,
        uploadDate = "",
        tags = tags,
    )

    private fun none() = IdfSnapshot(emptyMap(), 0)

    @Test
    fun `words the rules joined from two places are not learned as a phrase`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val learned =
                engine
                    .getBrainSnapshot()
                    .globalVector.topics.keys

            assertThat(learned).containsNoneOf("world sandwich", "zig server")
            assertThat(learned).containsAtLeast("sandwich", "steak sandwich", "zig", "linux tool")
            assertThat(store.watchedById().getValue("world").words).containsExactly("world", "sandwich")
            engine.shutdown()
        }

    @Test
    fun `a name the rules left out is learned when two other watched titles hold it`() =
        runBlocking<Unit> {
            val engine = rebuilt()
            val before = engine.getBrainSnapshot().globalVector.topics

            engine.onVideoInteraction(card("Open Source Tools You Should Try"), InteractionType.WATCHED, 0.9f)

            val after = engine.getBrainSnapshot().globalVector.topics
            assertThat(after.getValue("tool")).isGreaterThan(before.getValue("tool"))
            assertThat(store.watchedById().getValue("Open Source Tools You Should Try").words).doesNotContain("tool")
            engine.shutdown()
        }

    @Test
    fun `a word outside the noun groups that no other title names is not learned`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            engine.onVideoInteraction(card("New Kimi Deck Unboxed"), InteractionType.WATCHED, 0.9f)

            val learned =
                engine
                    .getBrainSnapshot()
                    .globalVector.topics.keys
            assertThat(learned).contains("kimi deck")
            assertThat(learned).containsNoneOf("unbox", "rewrot")
            engine.shutdown()
        }

    @Test
    fun `a phrase one watched title wrote waits for a second witness`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            val waiting = engine.unwitnessedPhrases(none())

            assertThat(waiting).contains("steak sandwich")
            assertThat(waiting).containsNoneOf("linux tool", "sandwich", "world sandwich")
            assertThat(engine.oneVideoPhrases(engine.getBrainSnapshot(), none())).contains("steak sandwich")
            engine.shutdown()
        }

    @Test
    fun `another seen title is a second witness`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            assertThat(engine.unwitnessedPhrases(IdfSnapshot(mapOf("steak sandwich" to 1), 50))).contains("steak sandwich")
            assertThat(engine.unwitnessedPhrases(IdfSnapshot(mapOf("steak sandwich" to 2), 50))).doesNotContain("steak sandwich")
            engine.shutdown()
        }

    @Test
    fun `a creator's tag is a second witness`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            engine.onVideoInteraction(card("I Built a Log Cabin in the Woods", tags = listOf("Log Cabin")), InteractionType.WATCHED, 0.9f)
            engine.onVideoInteraction(card("A Quiet Lake House Weekend"), InteractionType.WATCHED, 0.9f)

            val waiting = engine.unwitnessedPhrases(none())
            assertThat(waiting).doesNotContain("log cabin")
            assertThat(waiting).contains("lake house")
            engine.shutdown()
        }

    @Test
    fun `a second watched video is a second witness`() =
        runBlocking<Unit> {
            val engine = rebuilt()

            engine.onVideoInteraction(card("Texas Steak Sandwich Tour"), InteractionType.WATCHED, 0.9f)

            assertThat(engine.unwitnessedPhrases(none())).doesNotContain("steak sandwich")
            engine.shutdown()
        }

    @Test
    fun `before the rebuild nothing waits and every word is learned as it always was`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            engine.onVideoInteraction(card("I Rewrote My Server in Zig"), InteractionType.WATCHED, 0.9f)

            assertThat(engine.unwitnessedPhrases(none())).isEmpty()
            assertThat(
                engine
                    .getBrainSnapshot()
                    .globalVector.topics.keys,
            ).containsAtLeast("rewrot", "server", "zig")
            engine.shutdown()
        }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
