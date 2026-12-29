package io.github.aedev.flow.ui.screens.music.collection

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.music.DailyMixStore
import io.github.aedev.flow.data.video.BackgroundDownloadQueuer
import io.github.aedev.flow.data.video.downloader.collection.DownloadedCollections
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.PlaylistSongEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Optional

@OptIn(ExperimentalCoroutinesApi::class)
class MusicCollectionLikedSearchTest {
    private val context = mockk<Context>(relaxed = true).also { every { it.getString(any()) } returns "text" }
    private val liked = MutableStateFlow(listOf(like("a"), like("c")))
    private val onAccount = MutableStateFlow(AccountListRead(listOf(video("a"), video("b")), total = 4, hasMore = true))
    private val account = mockk<AccountLibrary>(relaxed = true).also { every { it.read(AccountList.LIKED_MUSIC) } returns onAccount }
    private val likes = mockk<LikedVideosRepository>(relaxed = true).also { every { it.getLikedMusicFlow() } returns liked }
    private val viewModels = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkObject(YouTube)
        coEvery { YouTube.playlistSongList("LM") } returns Result.success(listOf("a", "b", "c", "d").map(::entry))
    }

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun like(id: String) =
        LikedVideoInfo(videoId = id, title = id, thumbnail = "", channelName = "Ada", likedAt = 1L, isMusic = true)

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "Ada",
            channelId = "UC1",
            thumbnailUrl = "t",
            duration = 200,
            viewCount = 0L,
            uploadDate = "",
        )

    private fun entry(id: String) = PlaylistSongEntry(videoId = id, title = id, artists = listOf("Ada"), album = null)

    private fun page(): MusicCollectionViewModel {
        val musicLibrary = mockk<io.github.aedev.flow.data.music.PlaylistRepository>(relaxed = true)
        every { musicLibrary.favorites } returns MutableStateFlow(emptyList())
        val downloads = mockk<BackgroundDownloadQueuer>(relaxed = true).also { every { it.batches } returns MutableStateFlow(emptyMap()) }
        val collections = mockk<DownloadedCollections>(relaxed = true).also { every { it.observe(any()) } returns flowOf(null) }
        return MusicCollectionViewModel(
            context,
            SavedStateHandle(mapOf(MUSIC_COLLECTION_ARG to PlaylistRepository.LIKED_MUSIC_ID)),
            mockk(relaxed = true),
            DailyMixStore(),
            mockk(relaxed = true),
            likes,
            musicLibrary,
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
            downloads,
            collections,
            mockk(relaxed = true),
            mockk(relaxed = true),
            Optional.of(account),
        ).also { viewModels.put("liked", it) }
    }

    private fun MusicCollectionViewModel.await(condition: (MusicCollectionUiState) -> Boolean): MusicCollectionUiState =
        runBlocking { withTimeout(5_000) { state.first(condition) } }

    private fun MusicCollectionViewModel.searched(): MusicCollectionUiState {
        await { it.details != null }
        loadSongList()
        return await { it.songList is SongList.Ready }
    }

    private fun MusicCollectionUiState.found() = wholePlaylist(details!!.tracks, (songList as SongList.Ready).tracks).map { it.videoId }

    @Test
    fun `a search covers every liked song from one request and reads no more pages`() {
        val state = page().searched()

        assertThat(state.found()).containsExactly("a", "b", "c", "d")
        assertThat(state.loadsPages(searching = true)).isFalse()
        coVerify(exactly = 1) { YouTube.playlistSongList("LM") }
    }

    @Test
    fun `an unliked song leaves the search`() {
        val page = page()
        page.searched()

        liked.value = listOf(like("a"))

        assertThat(page.await { it.addedAt.size == 1 }.found()).containsExactly("a", "b", "d")
    }

    @Test
    fun `reading the account's likes again keeps the songs whose page is gone`() {
        val page = page()
        page.searched()

        onAccount.value = AccountListRead(listOf(video("a")), total = 4, hasMore = true)

        assertThat(page.await { it.details?.tracks?.size == 2 }.found()).containsExactly("a", "b", "c", "d")
    }

    @Test
    fun `signing out forgets the account's songs`() {
        val page = page()
        page.searched()

        onAccount.value = AccountListRead()

        assertThat(page.await { it.details?.continuation == null }.songList).isEqualTo(SongList.NotAsked)
    }

    @Test
    fun `a refused list goes on page by page`() {
        coEvery { YouTube.playlistSongList("LM") } returns Result.failure(IllegalStateException())
        val page = page()
        page.await { it.details != null }

        page.loadSongList()

        assertThat(page.await { it.songList == SongList.Unavailable }.loadsPages(searching = true)).isTrue()
    }
}
