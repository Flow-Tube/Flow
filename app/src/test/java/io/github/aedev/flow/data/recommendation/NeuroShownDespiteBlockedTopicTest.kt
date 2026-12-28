/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** The engine names the followed channels' videos that a blocked topic would hide, so Home keeps them out of the first places (#907). */
class NeuroShownDespiteBlockedTopicTest {
    private fun engine(blockedTopics: Set<String> = setOf("news")): FlowNeuroEngine {
        val brain =
            UserBrain(
                globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5)),
                totalInteractions = 300,
                hasCompletedOnboarding = true,
                schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
                languageProfile = "en",
                keyLanguage = "en",
                blockedTopics = blockedTopics,
                channelScores = mapOf("watched-a-lot" to 0.7, "opened-once" to 0.525),
            )
        val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
        return FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            NeuroContentStore(mockk(relaxed = true), persisted = false),
            NeuroCategoryStore(mockk(relaxed = true)),
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { false },
        )
    }

    private fun video(
        channelId: String,
        title: String,
    ) = Video(
        id = "video-$channelId",
        title = title,
        channelName = "Channel $channelId",
        channelId = channelId,
        thumbnailUrl = "",
        duration = 900,
        viewCount = 0L,
        uploadDate = "2 days ago",
    )

    private val page =
        listOf(
            video("subscribed", "Zig server news roundup"),
            video("watched-a-lot", "Server news for Zig builders"),
            video("other-subscribed", "Zig server internals explained"),
            video("stranger", "Zig allocators in practice"),
        )

    @Test
    fun `followed channels' videos on a blocked topic are named, the others are not`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            val named = engine.shownDespiteBlockedTopics(page, setOf("subscribed", "other-subscribed"))

            assertThat(named).containsExactly("video-subscribed", "video-watched-a-lot")
            engine.shutdown()
        }

    @Test
    fun `with nothing blocked nothing is named`() =
        runBlocking<Unit> {
            val engine = engine(blockedTopics = emptySet()).apply { initialize() }

            assertThat(engine.shownDespiteBlockedTopics(page, setOf("subscribed", "other-subscribed"))).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `an empty page names nothing`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            assertThat(engine.shownDespiteBlockedTopics(emptyList(), setOf("subscribed"))).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `Home moves the named videos out of the first places and keeps them on the page`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val named = engine.shownDespiteBlockedTopics(page, setOf("subscribed", "other-subscribed"))

            val order =
                io.github.aedev.flow.ui.screens.home
                    .notInFirstPlaces(page, places = 2) { it.id in named }

            assertThat(order.map { it.channelId }).containsExactly("other-subscribed", "stranger", "subscribed", "watched-a-lot").inOrder()
            engine.shutdown()
        }
}
