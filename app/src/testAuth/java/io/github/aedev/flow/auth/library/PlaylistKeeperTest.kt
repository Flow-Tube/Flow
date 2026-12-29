package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.RemotePlaylistPage
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class PlaylistKeeperTest {
    private val library = mockk<YouTubeLibrary>()
    private val playlists = mockk<PlaylistRepository>(relaxed = true)
    private val pages = mockk<YouTubePlaylistRepository>(relaxed = true)
    private val kept = mockk<KeptPlaylists>(relaxed = true)
    private val keeper = PlaylistKeeper(library, playlists, pages, mockk(relaxed = true), kept)

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "",
            channelId = "",
            thumbnailUrl = "",
            duration = 1,
            viewCount = 0,
            uploadDate = "",
            timestamp = 0L,
        )

    private fun page(vararg ids: String) =
        RemotePlaylistPage(
            title = "t",
            ownerName = null,
            ownerId = null,
            description = "about",
            thumbnailUrl = "",
            videos = ids.map(::video),
            continuation = null,
        )

    private fun listed(
        id: String,
        own: Boolean,
    ) = AccountLibraryPlaylist(PlaylistInfo(id, "name $id", "", 0, "", false, 0L), isOwn = own)

    private suspend fun keep(vararg videos: AccountLibraryPlaylist): Boolean {
        coEvery { library.everyPlaylist("me") } returns AccountPlaylistSplit(videos = videos.toList())
        return keeper.keepAll("me") { _, _ -> }
    }

    @Before
    fun setUp() {
        coEvery { playlists.isExternalPlaylistSaved(any()) } returns false
        coEvery { playlists.getPlaylistEntity(any()) } returns null
        coEvery { pages.complete("WL") } returns page("w")
        coEvery { pages.firstPageResult("YS") } returns Result.success(page("s"))
        coEvery { pages.completeFrom("YS", any()) } returns page("s")
    }

    @Test
    fun `an own playlist becomes Flow's own, and is remembered once it holds its videos`() =
        runTest {
            coEvery { pages.complete("PL1") } returns page("a", "b")

            assertThat(keep(listed("PL1", own = true))).isTrue()

            coVerifyOrder {
                playlists.createPlaylist("PL1", "name PL1", "about", isPrivate = true, isMusic = false)
                playlists.addVideosToPlaylist("PL1", match { videos -> videos.map { it.id } == listOf("a", "b") })
                kept.remember("me", "PL1")
            }
        }

    @Test
    fun `an own empty playlist is kept too`() =
        runTest {
            coEvery { pages.complete("PL1") } returns page()

            assertThat(keep(listed("PL1", own = true))).isTrue()

            coVerify { playlists.createPlaylist("PL1", any(), any(), any(), any()) }
        }

    @Test
    fun `someone else's playlist is saved as theirs, and one already saved is not read again`() =
        runTest {
            coEvery { pages.complete("PL1") } returns page("a")
            coEvery { playlists.isExternalPlaylistSaved("PL2") } returns true

            assertThat(keep(listed("PL1", own = false), listed("PL2", own = false))).isTrue()

            coVerify(exactly = 1) { playlists.saveExternalPlaylist("PL1", any(), any(), any(), false, any()) }
            coVerify(exactly = 0) { pages.complete("PL2") }
            coVerify(exactly = 0) { kept.remember(any(), any()) }
        }

    @Test
    fun `a playlist that cannot be read whole fails the run, and the rest are still saved`() =
        runTest {
            coEvery { pages.complete("PL1") } returns null
            coEvery { pages.complete("PL2") } returns page("b")

            assertThat(keep(listed("PL1", own = true), listed("PL2", own = true))).isFalse()

            coVerify(exactly = 0) { playlists.createPlaylist("PL1", any(), any(), any(), any()) }
            coVerify { kept.remember("me", "PL2") }
        }

    @Test
    fun `Watch later and Saved Shorts join Flow's own lists`() =
        runTest {
            assertThat(keep()).isTrue()

            coVerify { playlists.importIntoFixedList(PlaylistRepository.WATCH_LATER_ID, match { it.single().id == "w" }) }
            coVerify { playlists.importIntoFixedList(PlaylistRepository.SAVED_SHORTS_ID, match { it.single().isShort }) }
        }

    @Test
    fun `an account without Saved Shorts is complete, a failed read is not`() =
        runTest {
            coEvery { pages.firstPageResult("YS") } returns Result.failure(NoSuchElementException())
            assertThat(keep()).isTrue()

            coEvery { pages.firstPageResult("YS") } returns Result.failure(IllegalStateException())
            assertThat(keep()).isFalse()
        }

    @Test
    fun `nothing is saved when the account's lists cannot be read`() =
        runTest {
            coEvery { library.everyPlaylist("me") } returns null

            assertThat(keeper.keepAll("me") { _, _ -> }).isFalse()

            coVerify(exactly = 0) { playlists.importIntoFixedList(any(), any()) }
        }
}
