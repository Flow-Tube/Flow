package io.github.aedev.flow.ui.screens.music

import androidx.lifecycle.ViewModelStore
import io.github.aedev.flow.data.contentfilter.aislist.AiListMatcher
import io.github.aedev.flow.data.contentfilter.aislist.AiListRepository
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PrivacyGate
import io.github.aedev.flow.data.local.SearchHistoryRepository
import io.github.aedev.flow.data.local.SearchHistoryScope
import io.github.aedev.flow.data.local.SearchType
import io.github.aedev.flow.data.music.DownloadManager
import io.github.aedev.flow.data.newmusic.InnertubeMusicService
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.pages.SearchSummary
import io.github.aedev.flow.innertube.pages.SearchSummaryKind
import io.github.aedev.flow.innertube.pages.SearchSummaryPage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicSearchTypingTest {
    private val testDispatcher = StandardTestDispatcher()
    private val history: SearchHistoryRepository = mockk(relaxed = true)
    private var deepFlow = false

    /**
     * The summary request runs on the real network pool. A test that ends before it is made can
     * have it land while the next test has re-mocked YouTube but not stubbed it yet, failing that
     * test; each test waits for it instead.
     */
    private val summaryRequested = CompletableDeferred<Unit>()

    private suspend fun awaitSummaryRequest() = withContext(Dispatchers.Default) { withTimeout(5_000) { summaryRequested.await() } }

    /**
     * The ViewModel loads on the app's own pools, so its work can outlive the test. Clearing it
     * before unmocking cancels that work instead of letting it reach the real services and fail
     * in whichever runTest comes next.
     */
    private val viewModels = ViewModelStore()

    private fun viewModel() =
        MusicSearchViewModel(
            mockk<DownloadManager>(relaxed = true).also { every { it.downloadedTracks } returns flowOf(emptyList()) },
            history,
            PrivacyGate(
                deepFlowActive = { deepFlow },
                watchHistoryPaused = { false },
                scrobbleDuringDeepFlow = { false },
            ),
            mockk(relaxed = true),
            mockk<AiListRepository>().also { every { it.matcher } returns MutableStateFlow(AiListMatcher.NONE) },
            mockk<PlayerPreferences>().also { every { it.deepFlowActive } returns flowOf(false) },
        ).also { viewModels.put("music_search_${viewModels.keys().size}", it) }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { history.getSearchHistoryFlow(any()) } returns flowOf(emptyList())
        mockkObject(InnertubeMusicService, YouTube)
        coEvery { InnertubeMusicService.fetchMoodAndGenres() } returns emptyList()
        coEvery { YouTube.searchSummary(any()) } answers {
            summaryRequested.complete(Unit)
            Result.failure(IllegalStateException("offline"))
        }
    }

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
        unmockkAll()
    }

    private suspend fun MusicSearchViewModel.awaitState(matches: (MusicSearchUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(matches) } }

    private suspend fun searched(query: String): MusicSearchViewModel =
        viewModel().also {
            it.onQueryChange(query)
            it.performSearch(query)
            awaitSummaryRequest()
            it.awaitState { state -> state.isSearching && !state.isLoading }
        }

    @Test
    fun `typing the first search shows no results page`() =
        runTest(testDispatcher) {
            val viewModel = viewModel()
            viewModel.onQueryChange("rag")

            assertFalse(viewModel.awaitState { it.suggestions.isEmpty() }.showsResults)
        }

    @Test
    fun `a search shows its results and editing it brings the suggestions back`() =
        runTest(testDispatcher) {
            val viewModel = searched("raga")
            assertTrue(viewModel.awaitState { it.isSearching }.showsResults)

            viewModel.onQueryChange("raga ")
            assertTrue(viewModel.awaitState { it.isSearching }.showsResults)

            viewModel.onQueryChange("ragam")
            assertEquals("raga", viewModel.awaitState { it.isTyping }.submittedQuery)
        }

    @Test
    fun `back from typing returns to the results and their search`() =
        runTest(testDispatcher) {
            val viewModel = searched("raga")
            viewModel.onQueryChange("")
            viewModel.awaitState { it.isTyping }

            viewModel.returnToResults()

            assertTrue(viewModel.awaitState { !it.isTyping }.showsResults)
            assertEquals("raga", viewModel.query.value)
        }

    @Test
    fun `tapping the field opens typing only over finished results`() =
        runTest(testDispatcher) {
            val fresh = viewModel()
            fresh.startTyping()
            assertFalse(fresh.awaitState { !it.isSearching }.isTyping)

            val viewModel = searched("raga")
            viewModel.startTyping()
            assertFalse(viewModel.awaitState { it.isTyping }.showsResults)
        }

    @Test
    fun `a chip filters the search on screen, not the text typed since`() =
        runTest(testDispatcher) {
            val filtered = CompletableDeferred<String>()
            coEvery { YouTube.search(any(), any(), any()) } answers {
                filtered.complete(firstArg())
                Result.failure(IllegalStateException("offline"))
            }
            val viewModel = searched("raga")
            viewModel.onQueryChange("something else")

            viewModel.applyFilter(YouTube.SearchFilter.FILTER_SONG)

            assertEquals("raga", withContext(Dispatchers.Default) { withTimeout(5_000) { filtered.await() } })
        }

    @Test
    fun `a search that fails does not show the results of the one before`() =
        runTest(testDispatcher) {
            val songs =
                SearchSummary(title = "", items = listOf(SongItem("a", "A", emptyList(), thumbnail = "")), kind = SearchSummaryKind.SONGS)
            coEvery { YouTube.searchSummary(any()) } answers {
                summaryRequested.complete(Unit)
                if (firstArg<String>() == "raga") {
                    Result.success(SearchSummaryPage(listOf(songs)))
                } else {
                    Result.failure(IllegalStateException("offline"))
                }
            }
            val viewModel = searched("raga")
            assertEquals(
                1,
                viewModel
                    .awaitState { it.searchSummary != null }
                    .searchSummary
                    ?.summaries
                    ?.size,
            )

            viewModel.performSearch("sitar")

            assertNull(viewModel.awaitState { it.error != null }.searchSummary)
        }
}
