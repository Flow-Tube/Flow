/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FeedExclusions
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** A fresh upload of a length the viewer all but never watches takes no fresh slot on Home (#907). */
class HomeFreshLengthTest {
    private val now = 1_000_000_000L
    private val hour = 60L * 60L * 1000L

    private fun fresh(
        id: String,
        seconds: Int,
        channelId: String = "c-$id",
        ageHours: Int = 1,
        isLive: Boolean = false,
    ) = Video(
        id = id,
        title = "title-$id",
        channelName = channelId,
        channelId = channelId,
        thumbnailUrl = "",
        duration = seconds,
        viewCount = 100,
        uploadDate = "$ageHours hours ago",
        timestamp = now - ageHours * hour,
        isLive = isLive,
    )

    private suspend fun lanes(
        subs: List<Video>,
        rss: List<Video> = emptyList(),
        rare: ((Video) -> Boolean)? = { it.duration in 1..239 },
    ) = if (rare == null) {
        buildHomeFeedLanes(
            rawSubs = subs,
            rawDiscovery = emptyList(),
            rawMemory = emptyList(),
            rawRelated = emptyList(),
            rssFeed = rss,
            watched = emptySet(),
            exclusions = FeedExclusions.NONE,
            isRecentlyShown = { false },
            taste = FeedTasteProfile(DURATION_COMFORT_DEFAULT_SEC, emptySet()),
            now = now,
            freshSlotTarget = 3,
            subAvatarMap = emptyMap(),
            rank = { it },
        )
    } else {
        buildHomeFeedLanes(
            rawSubs = subs,
            rawDiscovery = emptyList(),
            rawMemory = emptyList(),
            rawRelated = emptyList(),
            rssFeed = rss,
            watched = emptySet(),
            exclusions = FeedExclusions.NONE,
            isRecentlyShown = { false },
            taste = FeedTasteProfile(DURATION_COMFORT_DEFAULT_SEC, emptySet()),
            now = now,
            freshSlotTarget = 3,
            subAvatarMap = emptyMap(),
            rank = { it },
            rareLength = rare,
        )
    }

    private fun HomeFeedLanes.freshIds() = (pinnedFresh + overflowFresh + shownFresh).map { it.id }

    @Test
    fun `a fresh upload of a rare length takes no fresh slot`() =
        runTest {
            val result = lanes(listOf(fresh("clip", 150), fresh("talk", 1200)))

            assertThat(result.freshIds()).containsExactly("talk")
        }

    @Test
    fun `it is still ranked with the other subscription uploads`() =
        runTest {
            val result = lanes(listOf(fresh("clip", 150), fresh("talk", 1200)))

            assertThat(result.bestSubs.map { it.id }).contains("clip")
        }

    @Test
    fun `the next fresh upload takes the slot it leaves`() =
        runTest {
            val uploads = listOf(fresh("clip", 150, ageHours = 1)) + (2..5).map { fresh("talk$it", 1200, ageHours = it) }

            val result = lanes(uploads)

            assertThat(result.freshIds()).containsExactly("talk2", "talk3", "talk4").inOrder()
        }

    @Test
    fun `a channel's other fresh upload takes its slot`() =
        runTest {
            val result =
                lanes(listOf(fresh("clip", 150, channelId = "one", ageHours = 1), fresh("talk", 1200, channelId = "one", ageHours = 2)))

            assertThat(result.freshIds()).containsExactly("talk")
        }

    @Test
    fun `a fresh upload from the subscription store is held to the same rule`() =
        runTest {
            val result = lanes(subs = emptyList(), rss = listOf(fresh("clip", 150), fresh("talk", 1200)))

            assertThat(result.freshIds()).containsExactly("talk")
        }

    @Test
    fun `a fresh live stream keeps its slot`() =
        runTest {
            val result = lanes(listOf(fresh("live", 0, isLive = true)))

            assertThat(result.freshIds()).containsExactly("live")
        }

    @Test
    fun `with no length rule every fresh upload takes a slot as before`() =
        runTest {
            val result = lanes(listOf(fresh("clip", 150, ageHours = 1), fresh("talk", 1200, ageHours = 2)), rare = null)

            assertThat(result.freshIds()).containsExactly("clip", "talk").inOrder()
        }
}
