/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FeedExclusions
import org.junit.Test

/** A followed channel's video on a blocked topic is shown, but not in a page's first places (#907). */
class HomeFirstPlacesTest {
    private fun video(
        id: String,
        title: String = "Video $id",
        channelId: String = "channel-$id",
    ) = Video(
        id = id,
        title = title,
        channelName = "Channel $id",
        channelId = channelId,
        thumbnailUrl = "",
        duration = 600,
        viewCount = 0L,
        uploadDate = "",
    )

    private fun page(size: Int) = List(size) { video("v$it") }

    private fun moved(
        size: Int,
        places: Int,
        vararg held: Int,
    ) = notInFirstPlaces(page(size), places) { it.id.removePrefix("v").toInt() in held }.map { it.id.removePrefix("v").toInt() }

    @Test
    fun `a held card at the top follows the first places`() {
        assertThat(moved(8, 4, 0)).containsExactly(1, 2, 3, 4, 0, 5, 6, 7).inOrder()
    }

    @Test
    fun `several held cards keep their order behind the first places`() {
        assertThat(moved(10, 4, 0, 2, 5)).containsExactly(1, 3, 4, 6, 0, 2, 5, 7, 8, 9).inOrder()
    }

    @Test
    fun `a held card already below the first places stays where it is`() {
        assertThat(moved(8, 4, 6)).containsExactly(0, 1, 2, 3, 4, 5, 6, 7).inOrder()
    }

    @Test
    fun `a page with nothing held is the same list`() {
        val page = page(12)

        assertThat(notInFirstPlaces(page) { false }).isSameInstanceAs(page)
    }

    @Test
    fun `a page too short to fill the first places ends with the held cards`() {
        assertThat(moved(5, 10, 0, 3)).containsExactly(1, 2, 4, 0, 3).inOrder()
    }

    @Test
    fun `nothing is dropped or repeated`() {
        assertThat(moved(40, FIRST_PLACES, 0, 3, 9, 10, 25)).containsExactlyElementsIn(0 until 40)
    }

    @Test
    fun `the first places are ten`() {
        assertThat(moved(15, FIRST_PLACES, 0).indexOf(0)).isEqualTo(10)
    }

    private val blocked = FeedExclusions(blockedText = { title, _ -> "tariff" in title })

    @Test
    fun `a blocked topic from a followed channel is shown despite it`() {
        val exclusions = blocked.sparing(setOf("followed"))
        val video = video("a", title = "The tariff story", channelId = "followed")

        assertThat(exclusions.hidesFromRecommendations(video)).isFalse()
        assertThat(exclusions.showsDespiteTopic(video)).isTrue()
    }

    @Test
    fun `a video on no blocked topic is not shown despite anything`() {
        val exclusions = blocked.sparing(setOf("followed"))

        assertThat(exclusions.showsDespiteTopic(video("a", title = "A walk in the hills", channelId = "followed"))).isFalse()
    }

    @Test
    fun `a blocked topic from another channel stays hidden and is not counted`() {
        val exclusions = blocked.sparing(setOf("followed"))
        val video = video("a", title = "The tariff story", channelId = "stranger")

        assertThat(exclusions.hidesFromRecommendations(video)).isTrue()
        assertThat(exclusions.showsDespiteTopic(video)).isFalse()
    }

    @Test
    fun `a channel the viewer watches a lot counts as followed`() {
        val exclusions =
            FeedExclusions(blockedText = {
                title,
                _,
                ->
                "tariff" in title
            }, takenTo = { it == "watched-a-lot" }).sparing(emptySet())

        assertThat(exclusions.showsDespiteTopic(video("a", title = "The tariff story", channelId = "watched-a-lot"))).isTrue()
    }

    @Test
    fun `without the sparing nothing is shown despite a topic`() {
        assertThat(blocked.showsDespiteTopic(video("a", title = "The tariff story", channelId = "followed"))).isFalse()
    }

    @Test
    fun `a video hidden for another reason is not counted`() {
        val exclusions =
            FeedExclusions(suppressedVideoIds = setOf("a"), blockedText = {
                title,
                _,
                ->
                "tariff" in title
            }).sparing(setOf("followed"))

        assertThat(exclusions.showsDespiteTopic(video("a", title = "The tariff story", channelId = "followed"))).isFalse()
    }
}
