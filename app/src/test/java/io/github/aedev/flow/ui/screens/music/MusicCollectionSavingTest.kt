package io.github.aedev.flow.ui.screens.music

import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.PlaylistDetails
import io.github.aedev.flow.data.music.podcast.MusicPodcastLibrary
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MusicCollectionSavingTest {
    private val playlists = mockk<PlaylistRepository>(relaxed = true)
    private val podcasts = mockk<MusicPodcastLibrary>(relaxed = true)

    private fun details(isEpisode: Boolean) =
        PlaylistDetails(
            id = "PL1",
            title = "Show",
            thumbnailUrl = "show-cover",
            author = "",
            trackCount = 1,
            tracks =
                listOf(
                    MusicTrack(
                        videoId = "a",
                        title = "a",
                        artist = "Show",
                        thumbnailUrl = "episode-picture",
                        duration = 60,
                        isPodcastEpisode = isEpisode,
                    ),
                ),
        )

    private fun stored(customCover: String?) =
        PlaylistEntity(
            id = "PL1",
            name = "Show",
            description = "",
            thumbnailUrl = "episode-picture",
            isPrivate = false,
            createdAt = 1L,
            customCover = customCover,
        )

    @Test
    fun `a saved show is a podcast and wears its own artwork`() =
        runTest {
            coEvery { playlists.getPlaylistEntity("PL1") } returns stored(customCover = null)

            playlists.saveMusicCollection(details(isEpisode = true), podcasts)

            coVerify { podcasts.keepShow("PL1") }
            coVerify { playlists.setCustomCover("PL1", "show-cover") }
        }

    @Test
    fun `a show keeps the cover it already has`() =
        runTest {
            coEvery { playlists.getPlaylistEntity("PL1") } returns stored(customCover = "chosen")

            playlists.keepShow(details(isEpisode = true), podcasts)

            coVerify(exactly = 0) { playlists.setCustomCover(any(), any()) }
        }

    @Test
    fun `an album is no podcast and keeps its first song's picture`() =
        runTest {
            playlists.saveMusicCollection(details(isEpisode = false), podcasts)

            coVerify(exactly = 0) { podcasts.keepShow(any()) }
            coVerify(exactly = 0) { playlists.setCustomCover(any(), any()) }
        }
}
