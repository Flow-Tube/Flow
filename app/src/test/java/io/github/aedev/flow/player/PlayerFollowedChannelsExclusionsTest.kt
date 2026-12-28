/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FeedExclusions
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Around the player a blocked topic spares the channels the viewer follows, as on Home (#907). */
class PlayerFollowedChannelsExclusionsTest {
    private fun video(
        channelId: String,
        title: String = "Kettle news of the week",
    ) = Video(
        id = "video-$channelId",
        title = title,
        channelName = "Channel $channelId",
        channelId = channelId,
        thumbnailUrl = "",
        duration = 600,
        viewCount = 0L,
        uploadDate = "",
    )

    private fun blockingNews(
        blockedChannels: Set<String> = emptySet(),
        suppressedVideos: Set<String> = emptySet(),
    ) = FeedExclusions(
        suppressedVideoIds = suppressedVideos,
        blockedChannelIds = blockedChannels,
        blockedText = { title, _ -> "news" in title },
        takenTo = { it == "watched-a-lot" },
    )

    private fun source(
        subscribed: Set<String> = setOf("subscribed"),
        exclusions: FeedExclusions = blockingNews(),
    ) = followedChannelsExclusions(exclusions = { exclusions }, subscribed = { subscribed })

    @Test
    fun `autoplay keeps a blocked topic from a subscribed channel`() =
        runTest {
            val kept = PlayerRelatedVideosPolicy.sanitizeHidden("playing", listOf(video("subscribed"), video("stranger")), source())

            assertThat(kept.map { it.channelId }).containsExactly("subscribed")
        }

    @Test
    fun `autoplay keeps a blocked topic from a channel watched a lot`() =
        runTest {
            val kept = PlayerRelatedVideosPolicy.sanitizeHidden("playing", listOf(video("watched-a-lot"), video("stranger")), source())

            assertThat(kept.map { it.channelId }).containsExactly("watched-a-lot")
        }

    @Test
    fun `the related list on screen keeps it too`() =
        runTest {
            val kept =
                PlayerRelatedVideosPolicy.sanitize(
                    videoId = "playing",
                    candidates = listOf(video("subscribed"), video("watched-a-lot"), video("stranger")),
                    exclusions = source().current(),
                )

            assertThat(kept.map { it.channelId }).containsExactly("subscribed", "watched-a-lot")
        }

    @Test
    fun `with no subscriptions only a channel watched a lot is spared`() =
        runTest {
            val kept =
                PlayerRelatedVideosPolicy.sanitizeHidden(
                    "playing",
                    listOf(video("subscribed"), video("watched-a-lot")),
                    source(subscribed = emptySet()),
                )

            assertThat(kept.map { it.channelId }).containsExactly("watched-a-lot")
        }

    @Test
    fun `a blocked channel stays out though the viewer subscribes to it`() =
        runTest {
            val kept =
                PlayerRelatedVideosPolicy.sanitizeHidden(
                    "playing",
                    listOf(video("subscribed"), video("other", title = "Kettle review")),
                    source(exclusions = blockingNews(blockedChannels = setOf("subscribed"))),
                )

            assertThat(kept.map { it.channelId }).containsExactly("other")
        }

    @Test
    fun `a video marked not interested stays out though its channel is subscribed`() =
        runTest {
            val kept =
                PlayerRelatedVideosPolicy.sanitizeHidden(
                    "playing",
                    listOf(video("subscribed"), video("other", title = "Kettle review")),
                    source(exclusions = blockingNews(suppressedVideos = setOf("video-subscribed"))),
                )

            assertThat(kept.map { it.channelId }).containsExactly("other")
        }

    @Test
    fun `the subscriptions are read each time the source is asked`() =
        runTest {
            var subscribed = emptySet<String>()
            val source = followedChannelsExclusions(exclusions = { blockingNews() }, subscribed = { subscribed })

            val before = PlayerRelatedVideosPolicy.sanitizeHidden("playing", listOf(video("subscribed")), source)
            subscribed = setOf("subscribed")
            val after = PlayerRelatedVideosPolicy.sanitizeHidden("playing", listOf(video("subscribed")), source)

            assertThat(before).isEmpty()
            assertThat(after.map { it.channelId }).containsExactly("subscribed")
        }
}
