package io.github.aedev.flow.ui.screens.history

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.engagement.HiddenContentStore
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.local.dao.VideoDao
import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.shorts.ShortsContentFilter
import io.github.aedev.flow.data.shorts.queue.ShortsQueueHandoff
import io.mockk.coVerify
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
    fun `clearHistory delegates to viewHistory clearAllHistory`() =
        runTest {
            val viewModel =
                HistoryViewModel(
                    viewHistory,
                    youTubeRepository,
                    videoDao,
                    watchHistoryDao,
                    ShortsContentFilter(flowOf(true)),
                    ShortsQueueHandoff(),
                    HiddenContentStore(CoroutineScope(Dispatchers.Unconfined)),
                )
            viewModel.clearHistory()
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { viewHistory.clearAllHistory() }
        }

    @Test
    fun `removeFromHistory delegates to viewHistory clearVideoHistory`() =
        runTest {
            val viewModel =
                HistoryViewModel(
                    viewHistory,
                    youTubeRepository,
                    videoDao,
                    watchHistoryDao,
                    ShortsContentFilter(flowOf(true)),
                    ShortsQueueHandoff(),
                    HiddenContentStore(CoroutineScope(Dispatchers.Unconfined)),
                )
            viewModel.removeFromHistory("vid_123")
            testDispatcher.scheduler.advanceUntilIdle()

            coVerify(exactly = 1) { viewHistory.clearVideoHistory("vid_123") }
        }
}
