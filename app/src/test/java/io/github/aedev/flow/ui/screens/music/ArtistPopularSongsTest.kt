package io.github.aedev.flow.ui.screens.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.ArtistDetails
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.models.Artist
import io.github.aedev.flow.innertube.models.SongItem
import org.junit.Test

class ArtistPopularSongsTest {
    private fun known(id: String) =
        MusicTrack(videoId = id, title = id, artist = "The Weeknd", thumbnailUrl = "", duration = 0, album = "After Hours")

    private fun popular(
        id: String,
        artist: String = "The Weeknd",
    ) = SongItem(id = id, title = id, artists = listOf(Artist(artist, null)), thumbnail = "cover", viewCountText = "1.7B plays")

    private val artist =
        ArtistDetails(
            name = "The Weeknd",
            channelId = "UC1",
            thumbnailUrl = "",
            subscriberCount = 0,
            topTracks = listOf(known("a"), known("b")),
        )

    @Test
    fun `the longer list keeps the page's own rows and adds the rest`() {
        val songs = artist.withPopularSongs(listOf(popular("b"), popular("c"), popular("d", "The Weeknd & JENNIE"))).topTracks

        assertThat(songs.map { it.videoId }).containsExactly("b", "c", "d", "a").inOrder()
        assertThat(songs[0].album).isEqualTo("After Hours")
        assertThat(songs[1].views).isEqualTo(1_700_000_000)
        assertThat(songs[1].artists.single().id).isEqualTo("UC1")
        assertThat(songs[2].artist).isEqualTo("The Weeknd & JENNIE")
        assertThat(songs[2].artists.single().id).isNull()
    }

    @Test
    fun `another artist's list or none changes nothing`() {
        assertThat(artist.withPopularSongs(emptyList())).isSameInstanceAs(artist)
        assertThat(artist.withPopularSongs(listOf(popular("x")))).isSameInstanceAs(artist)
    }
}
