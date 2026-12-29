package io.github.aedev.flow.ui.screens.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recommendation.MusicSection
import io.github.aedev.flow.innertube.models.BrowseEndpoint
import io.github.aedev.flow.innertube.pages.HomePage
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MusicPodcastsChipTest {
    private fun chip(
        title: String,
        params: String,
    ) = HomePage.Chip(title, BrowseEndpoint("FEmusic_home", params), null)

    private fun episode(id: String) =
        MusicTrack(
            videoId = id,
            title = id,
            artist = "Show",
            thumbnailUrl = "",
            duration = 0,
            isVideoSong = true,
            isPodcastEpisode = true,
        )

    @Test
    fun `the chip leads the row when YouTube sent none`() {
        val chips = listOf(chip("Energize", "a"), chip("Relax", "b")).withPodcastsChip("Podcasts")

        assertThat(chips.map { it.title }).containsExactly("Podcasts", "Energize", "Relax").inOrder()
        assertThat(chips.first().endpoint).isEqualTo(BrowseEndpoint("FEmusic_home", PODCASTS_CHIP_PARAMS))
    }

    @Test
    fun `a chip YouTube sent is not doubled`() {
        val sameName = listOf(chip("Relax", "b"), chip("podcasts", "other"))
        val otherLanguage = listOf(chip("Pódcasts", PODCASTS_CHIP_PARAMS))

        assertThat(sameName.withPodcastsChip("Podcasts")).isEqualTo(sameName)
        assertThat(otherLanguage.withPodcastsChip("Podcasts")).isEqualTo(otherLanguage)
    }

    @Test
    fun `episode shelves read as rows and keep YouTube's order`() =
        runTest {
            val shelf = MusicSection(title = "Education", tracks = listOf(episode("a"), episode("b")))

            val ranked = listOf(shelf).rankSongShelves { it.reversed() }

            assertThat(shelf.isEpisodeShelf).isTrue()
            assertThat(shelf.isSongShelf).isFalse()
            assertThat(ranked).containsExactly(shelf)
        }
}
