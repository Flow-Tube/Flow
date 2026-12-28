/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** A blocked topic is a word: on Home it does not hide the channels the viewer follows (#907). */
class FeedExclusionsSparingTest {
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

    private fun exclusions(
        blockedChannels: Set<String> = emptySet(),
        suppressedChannels: Set<String> = emptySet(),
    ) = FeedExclusions(
        blockedChannelIds = blockedChannels,
        suppressedChannelIds = suppressedChannels,
        blockedText = { title, _ -> "news" in title.lowercase() },
        takenTo = { it == "watched-a-lot" },
    )

    @Test
    fun `a blocked word hides every channel until Home spares the followed ones`() {
        val plain = exclusions()

        assertThat(plain.hidesFromRecommendations(video("subscribed"))).isTrue()
        assertThat(plain.hidesFromRecommendations(video("watched-a-lot"))).isTrue()
        assertThat(plain.hidesFromRecommendations(video("stranger"))).isTrue()
    }

    @Test
    fun `a subscribed channel's video with a blocked word shows`() {
        val home = exclusions().sparing(setOf("subscribed"))

        assertThat(home.hidesFromRecommendations(video("subscribed"))).isFalse()
    }

    @Test
    fun `a channel the viewer has taken to shows too`() {
        val home = exclusions().sparing(emptySet())

        assertThat(home.hidesFromRecommendations(video("watched-a-lot"))).isFalse()
    }

    @Test
    fun `a channel the viewer does not follow stays hidden`() {
        val home = exclusions().sparing(setOf("subscribed"))

        assertThat(home.hidesFromRecommendations(video("stranger"))).isTrue()
    }

    @Test
    fun `a video without the word is untouched either way`() {
        val home = exclusions().sparing(setOf("subscribed"))

        assertThat(home.hidesFromRecommendations(video("stranger", "Kettle repair at home"))).isFalse()
    }

    @Test
    fun `a blocked channel stays hidden though the viewer follows it`() {
        val home = exclusions(blockedChannels = setOf("subscribed")).sparing(setOf("subscribed"))

        assertThat(home.hidesFromRecommendations(video("subscribed"))).isTrue()
    }

    @Test
    fun `a channel put away by a not interested mark stays hidden`() {
        val home = exclusions(suppressedChannels = setOf("subscribed")).sparing(setOf("subscribed"))

        assertThat(home.hidesFromRecommendations(video("subscribed"))).isTrue()
    }

    @Test
    fun `hiding more channels keeps the followed ones spared`() {
        val home = exclusions().sparing(setOf("subscribed")).hidingChannels(setOf("other"))

        assertThat(home.hidesFromRecommendations(video("subscribed"))).isFalse()
        assertThat(home.hidesFromRecommendations(video("watched-a-lot"))).isFalse()
        assertThat(home.hidesFromRecommendations(video("other", "Kettle repair at home"))).isTrue()
    }

    @Test
    fun `a video with no channel is not spared`() {
        val home = exclusions().sparing(setOf(""))

        assertThat(home.hidesFromRecommendations(video(""))).isTrue()
    }

    @Test
    fun `a card judged by its text alone is still hidden`() {
        val home = exclusions().sparing(setOf("subscribed"))

        assertThat(home.hidesText("Kettle news mix", "Channel subscribed")).isTrue()
    }
}
