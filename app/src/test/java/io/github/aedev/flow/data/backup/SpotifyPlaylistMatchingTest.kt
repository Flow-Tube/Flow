package io.github.aedev.flow.data.backup

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.SpotifyPlaylistFile
import io.github.aedev.flow.data.local.SpotifyTrack
import io.github.aedev.flow.data.music.model.MusicTrack
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class SpotifyPlaylistMatchingTest {
    private fun song(
        title: String,
        artist: String = "Ora Vale",
    ) = SpotifyTrack(title, listOf(artist), album = null, durationSeconds = 200)

    private fun recording(title: String) =
        MusicTrack(videoId = "yt-$title", title = title, artist = "Ora Vale", thumbnailUrl = "", duration = 200)

    private class Saved(
        val name: String,
        val titles: List<String>,
        val index: Int,
    )

    private val saved = mutableListOf<Saved>()
    private val searches = mutableListOf<String>()

    private suspend fun match(
        files: List<SpotifyPlaylistFile>,
        maxSongs: Int = SPOTIFY_MAX_SONGS_PER_IMPORT,
        search: (SpotifyTrack) -> Result<MusicTrack?>,
    ) = matchSpotifyPlaylists(
        files = files,
        search = { song ->
            synchronized(searches) { searches += song.title }
            search(song)
        },
        save = { name, tracks, index -> saved += Saved(name, tracks.map { it.title }, index) },
        progress = { _, _ -> },
        maxSongs = maxSongs,
    )

    @Test
    fun `playlists keep their own order and Spotify's song order`() =
        runTest {
            val files =
                listOf(
                    SpotifyPlaylistFile("Road trip", listOf(song("C"), song("A"), song("B"))),
                    SpotifyPlaylistFile("Liked songs", listOf(song("D"))),
                )

            val outcome = match(files) { Result.success(recording(it.title)) }

            assertThat(saved.map { it.name }).containsExactly("Road trip", "Liked songs").inOrder()
            assertThat(saved.first().titles).containsExactly("C", "A", "B").inOrder()
            assertThat(saved.map { it.index }).containsExactly(0, 1).inOrder()
            assertThat(outcome.playlists).isEqualTo(2)
            assertThat(outcome.matched).isEqualTo(4)
            assertThat(outcome.total).isEqualTo(4)
            assertThat(outcome.misses).isEmpty()
        }

    @Test
    fun `a song in several playlists is searched once`() =
        runTest {
            val files =
                listOf(
                    SpotifyPlaylistFile("One", listOf(song("Yellow", "Coldplay"), song("Heroes"))),
                    SpotifyPlaylistFile("Two", listOf(song("yellow", "coldplay"))),
                )

            match(files) { Result.success(recording(it.title)) }

            assertThat(searches.count { it.equals("yellow", ignoreCase = true) }).isEqualTo(1)
            assertThat(saved.map { it.titles.size }).containsExactly(2, 1).inOrder()
        }

    @Test
    fun `songs not found are reported once with their first playlist`() =
        runTest {
            val files =
                listOf(
                    SpotifyPlaylistFile("One", listOf(song("Found"), song("Missing"))),
                    SpotifyPlaylistFile("Two", listOf(song("Missing"))),
                )

            val outcome = match(files) { Result.success(if (it.title == "Found") recording(it.title) else null) }

            assertThat(outcome.misses).containsExactly(ImportMiss("Missing", "Ora Vale", "One"))
            assertThat(outcome.matched).isEqualTo(1)
            assertThat(outcome.total).isEqualTo(3)
            assertThat(saved.map { it.name }).containsExactly("One")
        }

    @Test
    fun `searching stops after ten failures in a row and keeps what matched`() =
        runTest {
            val files = listOf(SpotifyPlaylistFile("Big", (1..40).map { song("Song $it") }))

            val outcome =
                match(files) { song ->
                    if (song.title == "Song 1") Result.success(recording(song.title)) else Result.failure(IOException("429"))
                }

            assertThat(outcome.stoppedEarly).isTrue()
            assertThat(searches.size).isLessThan(20)
            assertThat(saved.single().titles).containsExactly("Song 1")
            assertThat(outcome.matched).isEqualTo(1)
        }

    @Test
    fun `nothing matched saves nothing`() =
        runTest {
            val files = listOf(SpotifyPlaylistFile("Mix", listOf(song("A"), song("B"))))

            val outcome = match(files) { Result.success(null) }

            assertThat(saved).isEmpty()
            assertThat(outcome.playlists).isEqualTo(0)
            assertThat(outcome.misses.map { it.title }).containsExactly("A", "B").inOrder()
            assertThat(outcome.stoppedEarly).isFalse()
        }

    @Test
    fun `an import stops taking songs at its limit`() =
        runTest {
            val files =
                listOf(
                    SpotifyPlaylistFile("One", listOf(song("A"), song("B"))),
                    SpotifyPlaylistFile("Two", listOf(song("C"), song("D")), overLimit = 5),
                )

            val outcome = match(files, maxSongs = 3) { Result.success(recording(it.title)) }

            assertThat(saved.map { it.titles }).containsExactly(listOf("A", "B"), listOf("C")).inOrder()
            assertThat(outcome.total).isEqualTo(3)
            assertThat(outcome.overLimit).isEqualTo(6)
        }

    @Test
    fun `two songs found as the same recording are saved once`() =
        runTest {
            val files = listOf(SpotifyPlaylistFile("Mix", listOf(song("Song - Radio Edit"), song("Song"))))

            match(files) { Result.success(recording("Song")) }

            assertThat(saved.single().titles).containsExactly("Song")
        }
}
