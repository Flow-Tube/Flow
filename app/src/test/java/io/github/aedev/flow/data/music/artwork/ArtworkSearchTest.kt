package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ArtworkSearchTest {
    private val song = MusicTrack(videoId = "song", title = "Salt Line", artist = "Harbour Lights", thumbnailUrl = "", duration = 200)
    private val words = ArtworkWords("Salt Line", "Harbour Lights", "Low Water")
    private val terms = mutableListOf<String>()
    private var catalog = emptyList<CatalogSong>()
    private var canvasFound = true
    private val search =
        ArtworkSearch(
            searchCatalog = { term ->
                terms += term
                catalog
            },
            searchVideos = { emptyList() },
            hasLoop = { _, _ -> canvasFound },
        )

    @Test
    fun `releases are listed once each with their year`() =
        runTest {
            val single = CatalogSong("Salt Line", "Harbour Lights", 1, "Salt Line - Single", releaseDate = "2019-03-01T08:00:00Z")
            val album = CatalogSong("Salt Line", "Harbour Lights", 2, "Low Water", releaseDate = "2021-06-11T07:00:00Z")
            catalog = listOf(single, album, album.copy(trackName = "Salt Line (Live)"), CatalogSong("Salt Line", "Harbour Lights"))

            val found = search.search(ArtworkSource.APPLE_MUSIC, song, words)

            assertThat(terms).containsExactly("Salt Line Harbour Lights Low Water")
            assertThat(found.map { it.title to it.year }).containsExactly("Salt Line - Single" to "2019", "Low Water" to "2021").inOrder()
            assertThat(found.last().choice).isEqualTo(ArtworkChoice(ArtworkSource.APPLE_MUSIC, ArtworkPick("Low Water", id = "2")))
        }

    @Test
    fun `a Canvas is listed only when there is one, and keeps the words that found it`() =
        runTest {
            val found = search.search(ArtworkSource.SPOTIFY_CANVAS, song, words)
            assertThat(found.single().choice.pick).isEqualTo(ArtworkPick("Salt Line", words = words))

            canvasFound = false
            assertThat(search.search(ArtworkSource.SPOTIFY_CANVAS, song, words)).isEmpty()
        }
}
