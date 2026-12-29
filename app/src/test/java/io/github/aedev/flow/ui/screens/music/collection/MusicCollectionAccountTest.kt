package io.github.aedev.flow.ui.screens.music.collection

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.PlaylistDetails
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MusicCollectionAccountTest {
    private val account = mockk<AccountPlaylists>()
    private val loaded = listOf(track("a"), track("b"))
    private val whole = listOf(track("a"), track("b"), track("c"))
    private val state =
        MutableStateFlow(
            MusicCollectionUiState(
                details = PlaylistDetails("PL1", "Mine", "", author = "", trackCount = 3, tracks = loaded, continuation = "next"),
                isAccountOwn = true,
                songList = SongList.Ready(whole),
            ),
        )

    private fun track(id: String) = MusicTrack(videoId = id, title = id, artist = "Ada", thumbnailUrl = "", duration = 0)

    private fun found(): List<String> =
        wholePlaylist(
            state.value.details!!.tracks,
            (state.value.songList as SongList.Ready).tracks,
        ).map { it.videoId }

    private fun TestScope.page() = MusicCollectionAccount(account, "VLPL1", this, state) {}

    @Test
    fun `a removed song leaves the search, whether its page was loaded or not`() =
        runTest {
            coEvery { account.remove(any(), any()) } returns true

            page().remove(setOf("a", "c"))
            runCurrent()

            assertThat(found()).containsExactly("b")
            coVerify { account.remove("PL1", setOf("a", "c")) }
        }

    @Test
    fun `a removal YouTube refuses brings the songs back`() =
        runTest {
            coEvery { account.remove(any(), any()) } returns false

            page().remove(setOf("a", "c"))
            runCurrent()

            assertThat(found()).containsExactly("a", "b", "c").inOrder()
        }
}
