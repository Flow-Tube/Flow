package io.github.aedev.flow.data.music

import com.google.common.truth.Truth.assertThat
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
}
