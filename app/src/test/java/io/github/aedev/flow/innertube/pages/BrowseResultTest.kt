package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.PlaylistItem
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.pages.InnerTubeJson.ARTIST
import io.github.aedev.flow.innertube.pages.InnerTubeJson.ATV
import io.github.aedev.flow.innertube.pages.InnerTubeJson.PLAYLIST
import io.github.aedev.flow.innertube.pages.InnerTubeJson.browseEndpoint
import io.github.aedev.flow.innertube.pages.InnerTubeJson.carousel
import io.github.aedev.flow.innertube.pages.InnerTubeJson.run
import io.github.aedev.flow.innertube.pages.InnerTubeJson.songRow
import io.github.aedev.flow.innertube.pages.InnerTubeJson.twoRow
import io.github.aedev.flow.innertube.pages.InnerTubeJson.videoTwoRow
import org.junit.Test

class BrowseResultTest {
    private val artist = run("Akon", browseEndpoint("UCakon", ARTIST))

    private fun shelves(vararg sections: String): List<BrowseResult.Item> =
        InnerTubeJson
            .browse(sections.toList())
            .contents
            ?.sectionListRenderer
            ?.contents
            .orEmpty()
            .mapNotNull(BrowseResult.Item::from)

    @Test
    fun `a genre's songs and music videos are kept next to its playlists`() {
        val shelves =
            shelves(
                carousel("Songs", listOf(songRow("s1", "Lonely", ATV, listOf(artist)))),
                carousel("Music videos", listOf(videoTwoRow("v1", "Smack That", "Akon"))),
                carousel("Playlists", listOf(twoRow("VLPL1", PLAYLIST, "R&B", listOf(run("Playlist")), playlistId = "PL1"))),
            )

        assertThat(shelves.map { it.title }).containsExactly("Songs", "Music videos", "Playlists").inOrder()
        assertThat((shelves[0].items.single() as SongItem).isVideoSong).isFalse()
        assertThat((shelves[1].items.single() as SongItem).isVideoSong).isTrue()
        assertThat(shelves[2].items.single()).isInstanceOf(PlaylistItem::class.java)
    }

    @Test
    fun `a shelf keeps the page behind its more button`() {
        val shelf =
            shelves(
                carousel(
                    "Yoga",
                    listOf(twoRow("VLPL1", PLAYLIST, "Yoga", listOf(run("Playlist")), playlistId = "PL1")),
                    moreBrowseId = "FEmusic_moods_and_genres_category",
                    moreParams = "ggM",
                ),
            ).single()

        assertThat(shelf.moreEndpoint?.browseId).isEqualTo("FEmusic_moods_and_genres_category")
        assertThat(shelf.moreEndpoint?.params).isEqualTo("ggM")
    }
}
