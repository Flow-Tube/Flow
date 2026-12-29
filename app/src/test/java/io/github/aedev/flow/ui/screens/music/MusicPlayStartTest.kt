package io.github.aedev.flow.ui.screens.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PrivacyGate
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.music.PlaylistRepository
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.podcast.MusicPodcasts
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MusicPlayStartTest {
    private val viewHistory: ViewHistory = mockk(relaxed = true)
    private val playlists: PlaylistRepository = mockk(relaxed = true)
    private val preferences: PlayerPreferences =
        mockk(relaxed = true) {
            every { musicResumeLongTracks } returns flowOf(false)
            every { musicPodcasts } returns flowOf(MusicPodcasts(episodes = mapOf("known" to "PLshow")))
        }
    private val track = MusicTrack(videoId = "song", title = "Salt Line", artist = "Harbour Lights", thumbnailUrl = "", duration = 200)

    private fun playStart(
        deepFlow: Boolean = false,
        historyPaused: Boolean = false,
    ) = MusicPlayStart(
        downloadManager = mockk(relaxed = true),
        viewHistory = viewHistory,
        playerPreferences = preferences,
        playlistRepository = playlists,
        privacyGate =
            PrivacyGate(
                deepFlowActive = { deepFlow },
                watchHistoryPaused = { historyPaused },
                scrobbleDuringDeepFlow = { false },
            ),
    )

    @Test
    fun `a play joins the recently played list and touches its history row`() =
        runTest {
            playStart().recordPlay(track)

            coVerify(exactly = 1) { playlists.addToHistory(track) }
            coVerify(exactly = 1) { viewHistory.touchMusicEntry("song", 200_000L, "Salt Line", "", "Harbour Lights", any(), any()) }
        }

    @Test
    fun `Deep Flow keeps the song out of the recently played list and leaves the history row to its own rule`() =
        runTest {
            playStart(deepFlow = true).recordPlay(track)

            coVerify(exactly = 0) { playlists.addToHistory(any()) }
            coVerify(exactly = 1) { viewHistory.touchMusicEntry("song", any(), any(), any(), any(), any(), any()) }
        }

    @Test
    fun `paused watch history keeps the song out of the recently played list`() =
        runTest {
            playStart(historyPaused = true).recordPlay(track)

            coVerify(exactly = 0) { playlists.addToHistory(any()) }
        }

    @Test
    fun `an episode resumes with the long track switch off, and a song does not`() =
        runTest {
            coEvery { viewHistory.getSavedPosition(any()) } returns 90_000L
            coEvery { viewHistory.getSavedDuration(any()) } returns 300_000L

            assertThat(playStart().resumePosition(track.copy(videoId = "e1", duration = 0, isPodcastEpisode = true))).isEqualTo(90_000L)
            assertThat(playStart().resumePosition(track.copy(videoId = "known"))).isEqualTo(90_000L)
            assertThat(playStart().resumePosition(track)).isEqualTo(0L)
        }

    @Test
    fun `device files never join the recently played list`() =
        runTest {
            playStart().recordPlay(track.copy(videoId = LocalMediaIds.of(7)))

            coVerify(exactly = 0) { playlists.addToHistory(any()) }
        }
}
