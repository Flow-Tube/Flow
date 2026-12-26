package io.github.aedev.flow.ui.screens.history

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.engagement.HiddenContentStore
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.local.WatchedThreshold
import io.github.aedev.flow.data.local.dao.VideoDao
import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import io.github.aedev.flow.data.music.PlaylistRepository
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.shorts.ShortsContentFilter
import io.github.aedev.flow.data.shorts.queue.ShortsQueueHandoff
import io.github.aedev.flow.data.video.RecentVideoQueues
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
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
class HistoryViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val viewHistory: ViewHistory = mockk(relaxed = true)
    private val youTubeRepository: YouTubeRepository = mockk(relaxed = true)
    private val videoDao: VideoDao = mockk(relaxed = true)
    private val watchHistoryDao: WatchHistoryDao = mockk(relaxed = true)
    private val musicPlaylists: PlaylistRepository = mockk(relaxed = true)
    private val recentQueues: RecentVideoQueues = mockk(relaxed = true)

    private val playerPreferences: PlayerPreferences =
        mockk {
            every { hideWatchedVideosFromHome } returns flowOf(false)
            every { watchedThreshold } returns flowOf(WatchedThreshold.ALMOST_FINISHED)
        }

    private fun viewModel(route: Map<String, Any?> = emptyMap()) =
        HistoryViewModel(
            viewHistory,
            youTubeRepository,
            videoDao,
            watchHistoryDao,
            ShortsContentFilter(flowOf(true)),
            ShortsQueueHandoff(),
            musicPlaylists,
            recentQueues,
            HiddenContentStore(CoroutineScope(Dispatchers.Unconfined)),
            playerPreferences,
            SavedStateHandle(route),
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `clearHistory clears watch history and the music recently played list`() =
        runTest {
            val viewModel = viewModel()
            viewModel.clearHistory()
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { viewHistory.clearAllHistory() }
            coVerify(exactly = 1) { musicPlaylists.clearHistory() }
            coVerify(exactly = 1) { recentQueues.clear() }
        }

    @Test
    fun `removeFromHistory removes the entry and drops it from the music recently played list`() =
        runTest {
            val viewModel = viewModel()
            viewModel.removeFromHistory("vid_123")
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { viewHistory.clearVideoHistory("vid_123") }
            coVerify(exactly = 1) { musicPlaylists.removeFromHistory("vid_123") }
        }

    @Test
    fun `Home's See all opens on Unfinished and every other entry on All`() {
        assertThat(viewModel(mapOf(HISTORY_FILTER_ARG to "unfinished")).contentFilter.value).isEqualTo(HistoryContentFilter.Unfinished)
        assertThat(viewModel(mapOf(HISTORY_FILTER_ARG to null)).contentFilter.value).isEqualTo(HistoryContentFilter.All)
        assertThat(viewModel().contentFilter.value).isEqualTo(HistoryContentFilter.All)
        assertThat(viewModel(mapOf(HISTORY_FILTER_ARG to "Shorts")).contentFilter.value).isEqualTo(HistoryContentFilter.All)
    }

    @Test
    fun `the Unfinished route is the History pattern with its argument filled`() {
        assertThat(UNFINISHED_HISTORY_ROUTE).isEqualTo(HISTORY_ROUTE_PATTERN.replace("{$HISTORY_FILTER_ARG}", "unfinished"))
    }
}
