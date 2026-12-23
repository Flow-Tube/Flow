package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.dao.PlaylistDao
import io.github.aedev.flow.data.local.dao.VideoDao
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** A saved playlist and its songs are one change, so none stays in the library empty (#2972). */
class SavePlaylistTest {
    private val playlist = slot<PlaylistEntity>()
    private val entries = slot<List<PlaylistVideoCrossRef>>()
    private val playlistDao =
        mockk<PlaylistDao>(relaxed = true) {
            coEvery { insertPlaylistWithVideos(capture(playlist), capture(entries)) } returns Unit
        }
    private val repository = PlaylistRepository(playlistDao, mockk<VideoDao>(relaxed = true), mockk(relaxed = true))

    private fun video(
        id: String,
        thumbnail: String = "thumb-$id",
    ) = Video(
        id = id,
        title = id,
        channelName = "artist",
        channelId = "channel",
        thumbnailUrl = thumbnail,
        duration = 0,
        viewCount = 0L,
        uploadDate = "",
    )

    private suspend fun save(videos: List<Video>) =
        repository.saveExternalPlaylist("PL1", "Album", "", thumbnailUrl = "cover", isMusic = true, videos = videos)

    @Test
    fun `the playlist is written with its songs in order`() =
        runTest {
            save(listOf(video("a"), video("b"), video("a"), video("c")))

            assertThat(entries.captured.map { it.videoId }).containsExactly("a", "b", "c").inOrder()
            assertThat(entries.captured.map { it.position }).containsExactly(0L, 1L, 2L).inOrder()
            assertThat(playlist.captured.isUserCreated).isFalse()
            assertThat(playlist.captured.isMusic).isTrue()
            assertThat(playlist.captured.thumbnailUrl).isEqualTo("thumb-a")
        }

    @Test
    fun `the playlist's own picture stands in for a first song without one`() =
        runTest {
            save(listOf(video("a", thumbnail = "")))

            assertThat(playlist.captured.thumbnailUrl).isEqualTo("cover")
        }

    @Test
    fun `a playlist with no songs is not saved`() =
        runTest {
            assertThat(runCatching { save(emptyList()) }.isFailure).isTrue()

            coVerify(exactly = 0) { playlistDao.insertPlaylistWithVideos(any(), any()) }
        }
}
