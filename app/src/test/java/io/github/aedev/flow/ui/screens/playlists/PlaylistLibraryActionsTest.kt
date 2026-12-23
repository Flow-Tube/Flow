package io.github.aedev.flow.ui.screens.playlists

import android.util.Log
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class PlaylistLibraryActionsTest {
    private val repository = mockk<PlaylistRepository>(relaxed = true)
    private val state = MutableStateFlow(PlaylistDetailUiState(playlistName = "Mix", videos = listOf(video("a"))))
    private val messages = mutableListOf<PlaylistUiMessage>()
    private val whole = listOf(video("a"), video("b"))
    private val actions =
        PlaylistLibraryActions(
            playlistId = "PL1",
            repository = repository,
            uiState = state,
            loadedState = {
                state.value = state.value.copy(videos = whole)
                state.value
            },
            send = { messages += it },
        )

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>(), any()) } returns 0
    }

    @After
    fun tearDown() = unmockkAll()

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

    @Test
    fun `saving waits for the whole playlist`() =
        runTest {
            actions.save()

            coVerify { repository.saveExternalPlaylist("PL1", "Mix", any(), any(), isMusic = false, videos = whole) }
            assertThat(state.value.isSaved).isTrue()
            assertThat(messages.single().stringRes).isEqualTo(R.string.ui_playlist_saved_to_library)
        }

    @Test
    fun `a save that fails says so and leaves the playlist unsaved`() =
        runTest {
            coEvery { repository.saveExternalPlaylist(any(), any(), any(), any(), any(), any()) } throws IllegalArgumentException()

            actions.save()

            assertThat(state.value.isSaved).isFalse()
            assertThat(messages.single().stringRes).isEqualTo(R.string.toast_failed_to_save_playlist)
        }

    @Test
    fun `merging copies the whole playlist and counts only new videos`() =
        runTest {
            coEvery { repository.addVideosToPlaylist("target", whole) } returns 1

            actions.mergeInto("target")

            assertThat(messages.single().pluralRes).isEqualTo(R.plurals.merge_playlist_videos_success)
            assertThat(messages.single().count).isEqualTo(1)
        }

    @Test
    fun `merging into a playlist that has everything says so`() =
        runTest {
            coEvery { repository.addVideosToPlaylist("target", whole) } returns 0

            actions.mergeInto("target")

            assertThat(messages.single().stringRes).isEqualTo(R.string.merge_playlist_nothing_new)
        }
}
