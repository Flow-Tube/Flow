/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.CachedHomeVideo
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** Cards no lane counts keep their reason across a restart and on a page fetched ahead (#2736). */
class HomeKeptReasonsTest {
    private fun video(id: String) = Video(id, "Title $id", "Channel", "ch-$id", "", 600, 1_000, uploadDate = "1 day ago")

    private val origins =
        mapOf(
            "search" to HomeCardOrigin.search("synth repair"),
            "subs" to HomeCardOrigin.subscription,
            "memory" to HomeCardOrigin.channelMemory,
            "neighbour" to HomeCardOrigin.neighbour("One and Two"),
        )

    private fun saved(): List<CachedHomeVideo> {
        val sourceOf = origins.savedSources()
        val foundBy = origins.foundBy()
        return origins.keys.map { CachedHomeVideo(video(it), sourceOf(it).orEmpty(), foundBy(it)) }
    }

    @Test
    fun `a card with a lane is saved under that lane`() {
        val sourceOf = origins.savedSources()
        val laneOf = origins.laneNames()

        assertThat(sourceOf("search")).isEqualTo(laneOf("search"))
        assertThat(sourceOf("subs")).isEqualTo(laneOf("subs"))
    }

    @Test
    fun `a card with no reason is saved with no source`() {
        assertThat(origins.savedSources()("unknown")).isNull()
    }

    @Test
    fun `a channel you used to watch keeps its reason across a restart`() {
        val back = originsOfSaved(saved())

        assertThat(back["memory"]).isEqualTo(HomeCardOrigin.channelMemory.copy(entry = HomeCardOrigin.Entry.KEPT))
    }

    @Test
    fun `a neighbour channel keeps its reason across a restart without the channels that pointed to it`() {
        val back = originsOfSaved(saved())

        assertThat(back["neighbour"]).isEqualTo(HomeCardOrigin.neighbour(null).copy(entry = HomeCardOrigin.Entry.KEPT))
    }

    @Test
    fun `every saved card with a reason gets one back`() {
        assertThat(originsOfSaved(saved()).keys).containsExactlyElementsIn(origins.keys)
    }

    @Test
    fun `a lane-less source never counts as a lane`() {
        val sources = saved().associate { it.video.id to it.source }

        assertThat(originsOfLanes(sources).keys).containsExactly("search", "subs")
    }

    @Test
    fun `a load-more card is named by the list that put it on the page`() {
        val lane = { id: String -> loadMoreLane(id, setOf("r"), setOf("s"), setOf("b"), setOf("m")) }

        assertThat(lane("r")).isEqualTo(FeedSource.RELATED)
        assertThat(lane("s")).isEqualTo(FeedSource.DISCOVERY)
        assertThat(lane("b")).isEqualTo(FeedSource.SUBS)
        assertThat(lane("m")).isEqualTo(FeedSource.CHANNEL_MEMORY)
        assertThat(lane("other")).isNull()
    }

    @Test
    fun `a remembered channel on a page fetched ahead carries its reason with the page`() {
        val page = listOf(video("m"), video("s"))
        val pageOrigins =
            pageOrigins(
                page,
                { loadMoreLane(it, emptySet(), setOf("s"), emptySet(), setOf("m")) },
                emptyMap(),
                mapOf("s" to "synth repair"),
                emptySet(),
            )

        assertThat(pageOrigins["m"]).isEqualTo(HomeCardOrigin.channelMemory)
        assertThat(pageOrigins["s"]).isEqualTo(HomeCardOrigin.search("synth repair"))
    }
}
