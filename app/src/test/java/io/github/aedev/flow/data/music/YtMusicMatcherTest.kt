package io.github.aedev.flow.data.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.match.SongMatching
import io.github.aedev.flow.innertube.models.Album
import io.github.aedev.flow.innertube.models.Artist
import io.github.aedev.flow.innertube.models.SongItem
import org.junit.Test

class YtMusicMatcherTest {
    private fun song(
        id: String,
        title: String,
        artist: String,
    ) = SongItem(id = id, title = title, artists = listOf(Artist(artist, null)), thumbnail = "")

    @Test
    fun `the song whose title matches wins over an earlier one by the same artist`() {
        val songs = listOf(song("1", "Sports car", "Tate McRae"), song("2", "greedy", "Tate McRae"))

        assertThat(pickSong(songs, "Tate McRae", "Greedy", requireTitle = true)?.id).isEqualTo("2")
    }

    @Test
    fun `bracketed suffixes, case and accents are ignored`() {
        val songs = listOf(song("1", "Halo (Remastered)", "Beyoncé"))

        assertThat(pickSong(songs, "BEYONCE", "halo", requireTitle = true)?.id).isEqualTo("1")
    }

    @Test
    fun `another artist's song is never picked`() {
        val songs = listOf(song("1", "greedy", "Someone Else"))

        assertThat(pickSong(songs, "Tate McRae", "greedy", requireTitle = false)).isNull()
    }

    @Test
    fun `without a title match only the lenient mode falls back to the artist`() {
        val songs = listOf(song("1", "exes", "Tate McRae"))

        assertThat(pickSong(songs, "Tate McRae", "greedy", requireTitle = true)).isNull()
        assertThat(pickSong(songs, "Tate McRae", "greedy", requireTitle = false)?.id).isEqualTo("1")
    }

    private fun recording(
        id: String,
        title: String,
        seconds: Int?,
        vararg artists: String,
        album: String? = null,
    ) = SongItem(
        id = id,
        title = title,
        artists = artists.map { Artist(it, null) },
        album = album?.let { Album(it, "MPRE$id") },
        duration = seconds,
        thumbnail = "",
    )

    private fun request(
        title: String,
        seconds: Int,
        vararg artists: String,
    ) = SongMatching.Song(title, artists.joinToString(", "), seconds)

    @Test
    fun `a Spotify remaster title matches the plain YouTube Music song`() {
        val items = listOf(recording("1", "Bohemian Rhapsody", 355, "Queen"))

        val picked = pickRecording(items, request("Bohemian Rhapsody - Remastered 2011", 354, "Queen"), album = null, videos = false)

        assertThat(picked?.id).isEqualTo("1")
    }

    @Test
    fun `a soundtrack title with dashes of its own still matches`() {
        val items = listOf(recording("1", "Sunflower (Spider-Man: Into the Spider-Verse)", 158, "Post Malone", "Swae Lee"))

        val wanted = request("Sunflower - From \"Spider-Man: Into the Spider-Verse\"", 158, "Post Malone", "Swae Lee")

        assertThat(pickRecording(items, wanted, album = null, videos = false)?.id).isEqualTo("1")
    }

    @Test
    fun `the live cut is never taken for the studio song`() {
        val items = listOf(recording("1", "Yellow (Live)", 269, "Coldplay"), recording("2", "Yellow", 267, "Coldplay"))

        assertThat(pickRecording(items, request("Yellow", 266, "Coldplay"), album = null, videos = false)?.id).isEqualTo("2")
        assertThat(pickRecording(items.take(1), request("Yellow", 266, "Coldplay"), album = null, videos = false)).isNull()
    }

    @Test
    fun `a song eight seconds off is another cut`() {
        val items = listOf(recording("1", "Midnight City", 251, "M83"))

        assertThat(pickRecording(items, request("Midnight City", 243, "M83"), album = null, videos = false)).isNull()
        assertThat(pickRecording(items, request("Midnight City", 249, "M83"), album = null, videos = false)?.id).isEqualTo("1")
    }

    @Test
    fun `the second credited artist is enough`() {
        val items = listOf(recording("1", "Under Pressure", 248, "David Bowie", "Queen"))

        assertThat(pickRecording(items, request("Under Pressure", 248, "Queen", "David Bowie"), album = null, videos = false)?.id)
            .isEqualTo("1")
    }

    @Test
    fun `another artist's song of the same name is not taken`() {
        val items = listOf(recording("1", "Hello", 295, "Adele"))

        assertThat(pickRecording(items, request("Hello", 295, "Lionel Richie"), album = null, videos = false)).isNull()
    }

    @Test
    fun `the same album wins between two equal results`() {
        val items =
            listOf(
                recording("1", "Heroes", 371, "David Bowie", album = "Best of Bowie"),
                recording("2", "Heroes", 371, "David Bowie", album = "Heroes"),
            )

        assertThat(pickRecording(items, request("Heroes", 371, "David Bowie"), album = "Heroes", videos = false)?.id).isEqualTo("2")
    }

    @Test
    fun `a video needs the exact title and a known length`() {
        val wanted = request("Paper Boats", 212, "Ora Vale")
        val exact = recording("1", "Paper Boats", 213, "Ora Vale")

        assertThat(pickRecording(listOf(exact), wanted, album = null, videos = true)?.id).isEqualTo("1")
        assertThat(pickRecording(listOf(exact.copy(duration = null)), wanted, album = null, videos = true)).isNull()
        assertThat(pickRecording(listOf(exact.copy(title = "Paper Boats Lyric Session")), wanted, album = null, videos = true)).isNull()
    }
}
