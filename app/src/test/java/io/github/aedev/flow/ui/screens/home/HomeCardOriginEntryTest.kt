/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.CachedHomeVideo
import io.github.aedev.flow.data.local.HomeFeedCacheRepository
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** What a card's "Why you see this" says beyond its lane (#2736): when it joined and what found it. */
class HomeCardOriginEntryTest {
    private fun video(id: String) = Video(id, "Title $id", "Channel", "ch-$id", "", 600, 1_000, uploadDate = "1 day ago")

    private val origins =
        mapOf(
            "search" to HomeCardOrigin.search("synth repair"),
            "related" to HomeCardOrigin.related("A watched video"),
            "subs" to HomeCardOrigin.subscription,
            "memory" to HomeCardOrigin.channelMemory,
            "neighbour" to HomeCardOrigin.neighbour("One and Two"),
        )

    @Test
    fun `every card of a page is marked with when it joined and keeps its reason`() {
        val later = origins.entered(HomeCardOrigin.Entry.LATER)

        assertThat(later.keys).containsExactlyElementsIn(origins.keys)
        assertThat(later.values.map { it.entry }.toSet()).containsExactly(HomeCardOrigin.Entry.LATER)
        assertThat(later.mapValues { it.value.copy(entry = null) }).isEqualTo(origins)
    }

    @Test
    fun `the saved feed keeps the search or seed of a card with a lane`() {
        val foundBy = origins.foundBy()

        assertThat(foundBy("search")).isEqualTo("synth repair")
        assertThat(foundBy("related")).isEqualTo("A watched video")
        assertThat(foundBy("subs")).isNull()
        assertThat(foundBy("memory")).isNull()
        assertThat(foundBy("neighbour")).isNull()
        assertThat(foundBy("unknown")).isNull()
    }

    @Test
    fun `a very long seed title is cut before it is saved`() {
        val foundBy = mapOf("long" to HomeCardOrigin.related("t".repeat(400))).foundBy()

        assertThat(foundBy("long")).hasLength(120)
    }

    @Test
    fun `a kept card comes back with its lane, what found it and that it was kept`() {
        val laneOf = origins.laneNames()
        val foundBy = origins.foundBy()
        val saved =
            origins.keys.map { id ->
                CachedHomeVideo(video(id), laneOf(id) ?: HomeFeedCacheRepository.SOURCE_LAST_FEED, foundBy(id))
            }

        val back = originsOfSaved(saved)

        assertThat(back.keys).containsExactly("search", "related", "subs")
        assertThat(back["search"]).isEqualTo(HomeCardOrigin.search("synth repair").copy(entry = HomeCardOrigin.Entry.KEPT))
        assertThat(back["related"]).isEqualTo(HomeCardOrigin.related("A watched video").copy(entry = HomeCardOrigin.Entry.KEPT))
        assertThat(back["subs"]).isEqualTo(HomeCardOrigin.subscription.copy(entry = HomeCardOrigin.Entry.KEPT))
    }

    @Test
    fun `a card saved before its search was kept comes back with the lane alone`() {
        val back = originsOfSaved(listOf(CachedHomeVideo(video("old"), HomeFeedCacheRepository.SOURCE_DISCOVERY)))

        assertThat(back["old"]).isEqualTo(HomeCardOrigin.search(null).copy(entry = HomeCardOrigin.Entry.KEPT))
    }

    @Test
    fun `a card with no lane kept gives no origin back`() {
        assertThat(originsOfSaved(listOf(CachedHomeVideo(video("old"), HomeFeedCacheRepository.SOURCE_LAST_FEED)))).isEmpty()
    }

    @Test
    fun `the explanation is the reason, then when the card joined, then the title switch`() {
        assertThat(explanationLines("From a search for synth repair", "Added after the first page", "Read watched titles is on"))
            .isEqualTo("From a search for synth repair\nAdded after the first page\nRead watched titles is on")
        assertThat(explanationLines("From a channel you follow", "On the first page", null))
            .isEqualTo("From a channel you follow\nOn the first page")
        assertThat(explanationLines("Related to a video you watched", null, null)).isEqualTo("Related to a video you watched")
    }

    @Test
    fun `when a card joined does not change its subject or its lane`() {
        val search = HomeCardOrigin.search("synth repair")
        val later = search.copy(entry = HomeCardOrigin.Entry.LATER)

        assertThat(subjectKeys(later, null)).isEqualTo(subjectKeys(search, null))
        assertThat(later.lane()).isEqualTo(search.lane())
    }
}
