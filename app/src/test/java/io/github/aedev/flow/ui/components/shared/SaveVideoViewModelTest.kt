package io.github.aedev.flow.ui.components.shared

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountPlaylistChoice
import io.github.aedev.flow.data.account.AccountWatchLater
import io.github.aedev.flow.data.account.FakeAccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.playlist.PlaylistListOrder
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
import java.util.Optional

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
    private val watchLater: AccountWatchLater = mockk(relaxed = true)
    private val queue = listOf(video("a"), video("b"))

    @Before
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a list picked twice gets the videos once`() =
        runTest(testDispatcher) {
            val viewModel = SaveVideoViewModel(repository, preferences, accountWatchLater = watchLater)

            viewModel.addAll(queue, "road")
            viewModel.addAll(queue, "road")
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { repository.addVideosToPlaylist("road", queue) }
            assertThat(viewModel.filledIds.value).containsExactly("road")
        }

    @Test
    fun `Watch Later is filled through its own order`() =
        runTest(testDispatcher) {
            val viewModel = SaveVideoViewModel(repository, preferences, accountWatchLater = watchLater)

            viewModel.addAll(queue, PlaylistRepository.WATCH_LATER_ID)
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { repository.addVideosToWatchLater(queue, any()) }
            coVerify(exactly = 0) { repository.addVideosToPlaylist(any(), any()) }
        }

    @Test
    fun `a failed save can be tried again`() =
        runTest(testDispatcher) {
            coEvery { repository.addVideosToPlaylist("road", queue) } throws IllegalStateException("disk full")
            val viewModel = SaveVideoViewModel(repository, preferences, accountWatchLater = watchLater)

            viewModel.addAll(queue, "road")
            testDispatcher.scheduler.advanceUntilIdle()

            assertThat(viewModel.filledIds.value).isEmpty()
        }

    @Test
    fun `a new playlist is created before the videos go in`() =
        runTest(testDispatcher) {
            val viewModel = SaveVideoViewModel(repository, preferences, accountWatchLater = watchLater)

            viewModel.createAndAddAll(queue, "Trip", "")
            testDispatcher.scheduler.advanceUntilIdle()

            coVerifyOrder {
                repository.createPlaylist(any(), "Trip", "", true)
                repository.addVideosToPlaylist(any(), queue)
            }
            assertThat(viewModel.filledIds.value).hasSize(1)
        }

    private val account =
        FakeAccountPlaylists(
            listOf("WL", "PLroad").map { AccountPlaylistChoice(it, it, PlaylistPrivacy.PRIVATE, containsVideo = false) },
        )

    private fun signedIn() =
        SaveVideoViewModel(repository, preferences, Optional.of(account), accountWatchLater = watchLater).also {
            it.startSavingSeveral(queue)
            testDispatcher.scheduler.advanceUntilIdle()
        }

    @Test
    fun `an account's playlist gets the videos on YouTube and not in Flow`() =
        runTest(testDispatcher) {
            signedIn().addAll(queue, "PLroad")
            testDispatcher.scheduler.advanceUntilIdle()

            assertThat(account.added).containsExactly("PLroad" to listOf("a", "b"))
            coVerify(exactly = 0) { repository.addVideosToPlaylist(any(), any()) }
        }

    @Test
    fun `Watch Later is filled in Flow and on the account`() =
        runTest(testDispatcher) {
            signedIn().addAll(queue, PlaylistRepository.WATCH_LATER_ID)
            testDispatcher.scheduler.advanceUntilIdle()

            assertThat(account.added).containsExactly("WL" to listOf("a", "b"))
            coVerify(exactly = 1) { repository.addVideosToWatchLater(queue, any()) }
        }

    @Test
    fun `Watch Later goes to the account even before its lists have loaded`() =
        runTest(testDispatcher) {
            val viewModel = SaveVideoViewModel(repository, preferences, accountWatchLater = watchLater)
            viewModel.loadMembership("a")
            testDispatcher.scheduler.advanceUntilIdle()

            viewModel.toggle(queue.first(), PlaylistRepository.WATCH_LATER_ID)

            verify { watchLater.set(listOf("a"), saved = true) }
        }

    @Test
    fun `a new playlist is made on the account, or in Flow when YouTube refuses`() =
        runTest(testDispatcher) {
            val viewModel = signedIn()

            viewModel.createAndAddAll(queue, "Trip", "")
            testDispatcher.scheduler.advanceUntilIdle()
            assertThat(account.added).containsExactly("Trip" to listOf("a", "b"))
            coVerify(exactly = 0) { repository.createPlaylist(any(), any(), any(), any()) }

            account.accepts = false
            viewModel.createAndAddAll(queue, "Trip", "")
            testDispatcher.scheduler.advanceUntilIdle()
            coVerify(exactly = 1) { repository.addVideosToPlaylist(any(), queue) }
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
