package io.github.aedev.flow.ui.components.channel

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Channel
import io.github.aedev.flow.data.model.Playlist
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import org.junit.Test

class ChannelPlaylistFilterTest {
    private fun playlist(
        id: String,
        name: String,
    ) = FeedItem.PlaylistItem(
        Playlist(
            id = id,
            name = name,
            thumbnailUrl = "",
            videoCount = 10,
        ),
    )

    private fun video(
        id: String,
        title: String,
    ) = Video(
        id = id,
        title = title,
        channelName = "Channel",
        channelId = "UC1",
        thumbnailUrl = "",
        duration = 60,
        viewCount = 100L,
        uploadDate = "",
    )

    @Test
    fun `multi-word query matches all words across playlist title`() {
        val items =
            listOf(
                playlist("PL1", "Minecraft The Series"),
                playlist("PL2", "Minecraft Building"),
                playlist("PL3", "The Series Finale"),
            )

        val result = items.loadedPlaylistsMatching("minecraft series")

        assertThat(result.map { it.playlist.id }).containsExactly("PL1")
    }

    @Test
    fun `query is case and accent insensitive`() {
        val items =
            listOf(
                playlist("PL1", "Resolución"),
                playlist("PL2", "Other"),
            )

        val result = items.loadedPlaylistsMatching("resolucion")

        assertThat(result.map { it.playlist.id }).containsExactly("PL1")
    }

    @Test
    fun `videos shorts and channel items are dropped`() {
        val items =
            listOf(
                FeedItem.VideoItem(video("v1", "Minecraft Video")),
                FeedItem.ShortItem(video("s1", "Minecraft Short").copy(isShort = true)),
                FeedItem.RelatedChannelItem(Channel(id = "c1", name = "Minecraft Channel", thumbnailUrl = "", subscriberCount = 0L)),
                playlist("PL1", "Minecraft The Series"),
            )

        val result = items.loadedPlaylistsMatching("minecraft")

        assertThat(result.map { it.playlist.id }).containsExactly("PL1")
    }

    @Test
    fun `blank query keeps every playlist`() {
        val items =
            listOf(
                playlist("PL1", "First"),
                FeedItem.VideoItem(video("v1", "Ignored Video")),
                playlist("PL2", "Second"),
            )

        val result = items.loadedPlaylistsMatching("   ")

        assertThat(result.map { it.playlist.id }).containsExactly("PL1", "PL2").inOrder()
    }

    @Test
    fun `order of matching playlists is preserved`() {
        val items =
            listOf(
                playlist("PL3", "Zebra Mix"),
                playlist("PL1", "Alpha Mix"),
                playlist("PL2", "Other"),
                playlist("PL4", "Beta Mix"),
            )

        val result = items.loadedPlaylistsMatching("mix")

        assertThat(result.map { it.playlist.id }).containsExactly("PL3", "PL1", "PL4").inOrder()
    }
}
