package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountWatchLater
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WatchLaterCleanupTest {
    private fun video(id: String) =
        Video(id = id, title = id, channelName = "", channelId = "", thumbnailUrl = "", duration = 600, viewCount = 0, uploadDate = "")

    private fun entry(
        id: String,
        positionMs: Long,
        durationMs: Long = 600_000L,
    ) = VideoHistoryEntry(videoId = id, position = positionMs, duration = durationMs, timestamp = 0L, title = id, thumbnailUrl = "")

    @Test
    fun `only videos past the watched threshold are picked`() {
        val watchLater = listOf(video("finished"), video("halfway"), video("never"), video("almost"))
        val history = listOf(entry("finished", 600_000L), entry("halfway", 300_000L), entry("almost", 590_000L))

        assertThat(watchedIds(watchLater, history, WatchedThreshold.ALMOST_FINISHED)).containsExactly("finished", "almost").inOrder()
        assertThat(watchedIds(watchLater, history, WatchedThreshold.PERCENT_99)).containsExactly("finished")
    }

    @Test
    fun `history of videos not in Watch later is ignored`() {
        assertThat(watchedIds(listOf(video("a")), listOf(entry("b", 600_000L)), WatchedThreshold.PERCENT_90)).isEmpty()
    }

    @Test
    fun `imported history is swept only when counted as watched`() {
        val watchLater = listOf(video("imported"))
        val history = listOf(entry("imported", 0L, durationMs = 0L))

        assertThat(watchedIds(watchLater, history, WatchedThreshold.ALMOST_FINISHED)).isEmpty()
        assertThat(watchedIds(watchLater, history, WatchedThreshold.ALMOST_FINISHED, countImported = true)).containsExactly("imported")
    }

    @Test
    fun `a sweep reads the history of its own videos only`() =
        runTest {
            val playlists = mockk<PlaylistRepository>()
            val preferences = mockk<PlayerPreferences>()
            val history = mockk<ViewHistory>()
            every { preferences.removeWatchedFromWatchLater } returns flowOf(true)
            every { preferences.watchedThreshold } returns flowOf(WatchedThreshold.ALMOST_FINISHED)
            every { preferences.countImportedAsWatched } returns flowOf(false)
            coEvery { history.getEntries(listOf("a", "song")) } returns
                listOf(entry("a", 600_000L), entry("song", 600_000L).copy(isMusic = true))
            coEvery { playlists.takeVideosFromPlaylist(PlaylistRepository.WATCH_LATER_ID, listOf("a")) } returns emptyList()

            WatchLaterCleanup(playlists, preferences, history, mockk(relaxed = true)).sweep(listOf(video("a"), video("song")))

            coVerify { playlists.takeVideosFromPlaylist(PlaylistRepository.WATCH_LATER_ID, listOf("a")) }
            verify(exactly = 0) { history.getVideoHistoryFlow() }
        }

    @Test
    fun `what a sweep takes out leaves the account's Watch later too`() =
        runTest {
            val playlists = mockk<PlaylistRepository>()
            val preferences = mockk<PlayerPreferences>()
            val history = mockk<ViewHistory>()
            val account = mockk<AccountWatchLater>(relaxed = true)
            every { preferences.removeWatchedFromWatchLater } returns flowOf(true)
            every { preferences.watchedThreshold } returns flowOf(WatchedThreshold.ALMOST_FINISHED)
            every { preferences.countImportedAsWatched } returns flowOf(false)
            coEvery { history.getEntries(listOf("a", "b")) } returns listOf(entry("a", 600_000L), entry("b", 600_000L))
            coEvery { playlists.takeVideosFromPlaylist(PlaylistRepository.WATCH_LATER_ID, listOf("a", "b")) } returns
                listOf(PlaylistVideoCrossRef(PlaylistRepository.WATCH_LATER_ID, "a", position = 0L))

            WatchLaterCleanup(playlists, preferences, history, account).sweep(listOf(video("a"), video("b")))

            verify { account.set(listOf("a"), saved = false) }
        }
}
