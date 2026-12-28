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

/** A blocked topic does not take a followed channel's video out of the ranking or off a related list (#907). */
class NeuroBlockedTopicFollowedChannelTest {
    private fun engine(blockedChannels: Set<String> = emptySet()): FlowNeuroEngine {
        val brain =
            UserBrain(
                globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5)),
                totalInteractions = 300,
                hasCompletedOnboarding = true,
                schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
                languageProfile = "en",
                keyLanguage = "en",
                blockedTopics = setOf("news"),
                blockedChannels = blockedChannels,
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

    private val newsTitles =
        mapOf(
            "subscribed" to "Zig server news roundup",
            "watched-a-lot" to "Server news for Zig builders",
            "opened-once" to "Zig news and server notes",
            "stranger" to "Weekly Zig server news",
        )

    private fun video(
        channelId: String,
        title: String = newsTitles.getValue(channelId),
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

    private val candidates = listOf(video("subscribed"), video("watched-a-lot"), video("opened-once"), video("stranger"))

    @Test
    fun `the ranking keeps a blocked word's video from a subscribed channel and from one watched a lot`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            val ranked = engine.rank(candidates, setOf("subscribed"))

            assertThat(ranked.map { it.channelId }).containsExactly("subscribed", "watched-a-lot")
            engine.shutdown()
        }

    @Test
    fun `without a followed channel the blocked word hides them all`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            val ranked = engine.rank(listOf(video("subscribed"), video("opened-once"), video("stranger")), emptySet())

            assertThat(ranked).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a video without the word ranks whoever posted it`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            val ranked = engine.rank(listOf(video("stranger", "Zig server internals")), emptySet())

            assertThat(ranked.map { it.channelId }).containsExactly("stranger")
            engine.shutdown()
        }

    @Test
    fun `a blocked channel stays out of the ranking though the viewer subscribes to it`() =
        runBlocking<Unit> {
            val engine = engine(blockedChannels = setOf("subscribed")).apply { initialize() }

            val ranked = engine.rank(candidates, setOf("subscribed"))

            assertThat(ranked.map { it.channelId }).containsExactly("watched-a-lot")
            engine.shutdown()
        }

    @Test
    fun `a related list counts the followed channels' videos past the floor`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            val passed = engine.pastRelatedFloor(candidates, setOf("subscribed"))

            assertThat(passed.orEmpty().map { it.channelId }).containsExactly("subscribed", "watched-a-lot")
            engine.shutdown()
        }

    @Test
    fun `the engine's own exclusions change only once the followed channels are spared`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            val plain = engine.feedExclusions()
            val home = plain.sparing(setOf("subscribed"))

            assertThat(candidates.filter(plain::hidesFromRecommendations)).hasSize(4)
            assertThat(
                candidates.filterNot(home::hidesFromRecommendations).map { it.channelId },
            ).containsExactly("subscribed", "watched-a-lot")
            engine.shutdown()
        }
}
