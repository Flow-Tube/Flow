/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.WatchedThreshold
import io.github.aedev.flow.data.local.dao.WatchProgress
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** A started video belongs to the Continue watching shelf, not to the Home lanes as well (#2563). */
class HomeStartedVideosTest {
    private val history =
        listOf(
            entry("barely", position = 10_000, timestamp = 1),
            entry("early", position = 30_000, timestamp = 2),
            entry("half", position = 300_000, timestamp = 3),
            entry("late", position = 530_000, timestamp = 4),
            entry("finished", position = 590_000, timestamp = 5),
            entry("short", position = 300_000, timestamp = 6, isShort = true),
        )

    private fun entry(
        id: String,
        position: Long,
        timestamp: Long,
        isShort: Boolean = false,
    ) = WatchProgress(videoId = id, position = position, duration = 600_000, timestamp = timestamp, isShort = isShort)

    private fun filter(
        entries: List<WatchProgress> = history,
        shelf: Boolean = true,
        hideWatched: Boolean = false,
    ) = filterHomeHistory(
        history = entries,
        hideWatchedVideos = hideWatched,
        watchedThreshold = WatchedThreshold.ALMOST_FINISHED,
        continueWatchingEnabled = shelf,
        hideWatchedShorts = false,
    )

    @Test
    fun `with the shelf on, started videos leave the Home lanes`() {
        val result = filter()

        assertThat(result.startedVideoIds).containsExactly("early", "half", "late")
        assertThat(result.hiddenFromFeedIds).containsExactly("early", "half", "late")
    }

    @Test
    fun `with the shelf off, nothing changes`() {
        val result = filter(shelf = false)

        assertThat(result.startedVideoIds).isEmpty()
        assertThat(result.hiddenFromFeedIds).isEmpty()
    }

    @Test
    fun `a video opened for a moment, a finished one and a Short stay in the lanes`() {
        val hidden = filter().hiddenFromFeedIds

        assertThat(hidden).containsNoneOf("barely", "finished", "short")
    }

    @Test
    fun `every card the shelf shows is out of the lanes`() {
        val result = filter()

        assertThat(result.continueWatchingIds).isNotEmpty()
        assertThat(result.hiddenFromFeedIds).containsAtLeastElementsIn(result.continueWatchingIds)
    }

    @Test
    fun `started videos beyond the twenty the shelf lists leave the lanes too`() {
        val many = (1..30).map { entry("v$it", position = 300_000, timestamp = it.toLong()) }

        val result = filter(many)

        assertThat(result.continueWatchingIds).hasSize(20)
        assertThat(result.startedVideoIds).hasSize(30)
    }

    @Test
    fun `hide watched and the shelf together leave out both kinds`() {
        val result = filter(hideWatched = true)

        assertThat(result.watchedVideoIds).containsExactly("finished")
        assertThat(result.startedVideoIds).containsExactly("early", "half", "late")
        assertThat(result.hiddenFromFeedIds).containsExactly("early", "half", "late", "finished")
    }

    @Test
    fun `the shelf lists the same videos in the same order as before`() {
        assertThat(filter().continueWatchingIds).containsExactly("late", "half", "early").inOrder()
        assertThat(filter(hideWatched = true).continueWatchingIds).containsExactly("late", "half", "early").inOrder()
    }

    @Test
    fun `the lanes drop a started card and keep the rest in order`() {
        val cards =
            listOf("fresh", "half", "barely", "late", "other").map {
                Video(it, "Title $it", "Channel", "ch", "", 600, 1_000, uploadDate = "1 day ago")
            }

        val kept = cards.filterWatched(filter().hiddenFromFeedIds)

        assertThat(kept.map { it.id }).containsExactly("fresh", "barely", "other").inOrder()
    }
}
