package io.github.aedev.flow.ui.components.shared

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.playlist.PlaylistListOrder
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SaveVideoViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val repository: PlaylistRepository =
        mockk(relaxed = true) {
            every { getUserCreatedVideoPlaylistsFlow() } returns flowOf(emptyList())
            every { getWatchLaterVideosFlow() } returns flowOf(emptyList())
        }
    private val preferences: PlayerPreferences =
        mockk(relaxed = true) {
            every { playlistListOrder } returns flowOf(PlaylistListOrder.NEWEST)
        }
    private val queue = listOf(video("a"), video("b"))

    @Before
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a list picked twice gets the videos once`() =
        runTest(testDispatcher) {
            val viewModel = SaveVideoViewModel(repository, preferences)

            viewModel.addAll(queue, "road")
            viewModel.addAll(queue, "road")
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { repository.addVideosToPlaylist("road", queue) }
            assertThat(viewModel.filledIds.value).containsExactly("road")
        }

    @Test
    fun `Watch Later is filled through its own order`() =
        runTest(testDispatcher) {
            val viewModel = SaveVideoViewModel(repository, preferences)

            viewModel.addAll(queue, PlaylistRepository.WATCH_LATER_ID)
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { repository.addVideosToWatchLater(queue, any()) }
            coVerify(exactly = 0) { repository.addVideosToPlaylist(any(), any()) }
        }

    @Test
    fun `a failed save can be tried again`() =
        runTest(testDispatcher) {
            coEvery { repository.addVideosToPlaylist("road", queue) } throws IllegalStateException("disk full")
            val viewModel = SaveVideoViewModel(repository, preferences)

            viewModel.addAll(queue, "road")
            testDispatcher.scheduler.advanceUntilIdle()

            assertThat(viewModel.filledIds.value).isEmpty()
        }

    @Test
    fun `a new playlist is created before the videos go in`() =
        runTest(testDispatcher) {
            val viewModel = SaveVideoViewModel(repository, preferences)

            viewModel.createAndAddAll(queue, "Trip", "")
            testDispatcher.scheduler.advanceUntilIdle()

            coVerifyOrder {
                repository.createPlaylist(any(), "Trip", "", true)
                repository.addVideosToPlaylist(any(), queue)
            }
            assertThat(viewModel.filledIds.value).hasSize(1)
        }

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "Channel",
            channelId = "UC",
            thumbnailUrl = "",
            duration = 60,
            viewCount = 0,
            uploadDate = "",
        )
}
