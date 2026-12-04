package io.github.aedev.flow.data.music.similarity

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import org.junit.Test

class SimilarRadioSongsTest {
    private fun track(
        artist: String,
        title: String,
    ) = MusicTrack(videoId = "$artist-$title", title = title, artist = artist, thumbnailUrl = "", duration = 100)

    @Test
    fun `candidates leave out queued songs, hidden artists and repeats, best first`() {
        val similar =
            listOf(
                "Queued" to "Song",
                "Hidden" to "Any",
                "A" to "One",
                "a" to "ONE",
                "B" to "Two",
                "C" to "Three",
                "D" to "Four",
            )

        val candidates = radioCandidates(similar, known = listOf(track("queued", "song")), hiddenArtists = setOf("hidden"), limit = 3)

        assertThat(candidates).containsExactly("A" to "One", "B" to "Two", "C" to "Three").inOrder()
    }
}
