package io.github.aedev.flow.ui.screens.playlists

import android.util.Log
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import io.github.aedev.flow.data.local.entity.StoredPlaylist
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionUndo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class PlaylistMergerTest {
    private val library = mockk<PlaylistRepository>(relaxed = true)
    private val remote = mockk<YouTubePlaylistRepository>(relaxed = true)
    private val merger = PlaylistMerger(library, remote)

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>(), any()) } returns 0
        stored("one", "a", "b")
        stored("two", "b", "c")
        coEvery { library.isExternalPlaylistSaved(any()) } returns false
    }

    @After
    fun tearDown() = unmockkAll()

    private fun stored(
        id: String,
        vararg videoIds: String,
    ) = every { library.getPlaylistVideosFlow(id) } returns flowOf(videoIds.map(::video))

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "",
            channelId = "",
            thumbnailUrl = "",
            duration = 0,
            viewCount = 0L,
            uploadDate = "",
        )

    private fun request(
        vararg ids: String,
        deleteOriginals: Boolean = false,
    ) = PlaylistMergeRequest(ids.toList(), "Mix", "", isMusic = false, deleteOriginals = deleteOriginals)

    private fun imported(vararg ids: String) =
        coVerify(exactly = 1) { library.importPlaylist("Mix", "", match { it.map(Video::id) == ids.toList() }, false, any()) }

    @Test
    fun `playlists merge in the order they were picked and a repeat keeps its first place`() =
        runTest {
            val message = merger.merge(request("two", "one"))

            imported("b", "c", "a")
            assertThat(message.pluralRes).isEqualTo(R.plurals.merge_playlist_videos_success)
            assertThat(message.count).isEqualTo(3)
            assertThat(message.undo).isNull()
            coVerify(exactly = 0) { library.takePlaylists(any()) }
        }

    @Test
    fun `deleted originals can be put back`() =
        runTest {
            val taken = listOf(StoredPlaylist(mockk<PlaylistEntity>(), emptyList()))
            coEvery { library.takePlaylists(listOf("one", "two")) } returns taken

            val message = merger.merge(request("one", "two", deleteOriginals = true))

            assertThat(message.pluralRes).isEqualTo(R.plurals.playlists_merged_videos_originals_deleted)
            assertThat(message.undo).isEqualTo(QuickActionUndo.PlaylistDeletion(taken))
        }

    @Test
    fun `a merge that fails deletes nothing`() =
        runTest {
            coEvery { library.importPlaylist(any(), any(), any(), any(), any()) } throws IllegalStateException("db")

            val message = merger.merge(request("one", "two", deleteOriginals = true))

            assertThat(message.stringRes).isEqualTo(R.string.toast_failed_to_merge_playlist)
            coVerify(exactly = 0) { library.takePlaylists(any()) }
        }

    @Test
    fun `a saved playlist stored without videos is loaded first, and nothing is merged when that fails`() =
        runTest {
            stored("saved")
            coEvery { library.isExternalPlaylistSaved("saved") } returns true
            coEvery { remote.complete("saved") } returns null

            val failed = merger.merge(request("one", "saved", deleteOriginals = true))

            assertThat(failed.stringRes).isEqualTo(R.string.playlists_merge_source_failed)
            coVerify(exactly = 0) { library.importPlaylist(any(), any(), any(), any(), any()) }
            coVerify(exactly = 0) { library.takePlaylists(any()) }

            coEvery { remote.complete("saved") } returns mockk { every { videos } returns listOf(video("z")) }
            merger.merge(request("one", "saved"))
            imported("a", "b", "z")
        }
}
