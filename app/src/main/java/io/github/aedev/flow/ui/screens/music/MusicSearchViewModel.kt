package io.github.aedev.flow.ui.screens.music

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.contentfilter.aislist.AiListRepository
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PrivacyGate
import io.github.aedev.flow.data.local.SearchHistoryItem
import io.github.aedev.flow.data.local.SearchHistoryRepository
import io.github.aedev.flow.data.local.SearchHistoryScope
import io.github.aedev.flow.data.local.SearchType
import io.github.aedev.flow.data.model.distinctByNonBlankKey
import io.github.aedev.flow.data.music.DownloadManager
import io.github.aedev.flow.data.newmusic.InnertubeMusicService
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.YouTube.SearchFilter
import io.github.aedev.flow.innertube.models.SearchSuggestions
import io.github.aedev.flow.innertube.models.YTItem
import io.github.aedev.flow.innertube.pages.ArtistSectionKind
import io.github.aedev.flow.innertube.pages.MoodAndGenres
import io.github.aedev.flow.innertube.pages.SearchSummaryPage
import io.github.aedev.flow.innertube.pages.search.SearchCorrection
import io.github.aedev.flow.ui.components.search.SUGGESTION_TIMEOUT_MS
import io.github.aedev.flow.ui.components.search.collectLatestSuggestions
import io.github.aedev.flow.ui.components.search.recentOrMatching
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@OptIn(FlowPreview::class)
@HiltViewModel
class MusicSearchViewModel
    @Inject
    constructor(
        private val downloadManager: DownloadManager,
        private val searchHistory: SearchHistoryRepository,
        private val privacyGate: PrivacyGate,
        @ApplicationContext private val context: Context,
        private val aiList: AiListRepository,
        private val preferences: PlayerPreferences,
    ) : ViewModel() {
        /** Deep Flow asks the keyboard not to learn what is typed here. */
        val deepFlowActive: StateFlow<Boolean> =
            preferences.deepFlowActive.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

        private val _query = MutableStateFlow("")
        val query: StateFlow<String> = _query.asStateFlow()

        suspend fun opensKeyboard(): Boolean = preferences.searchAutoKeyboard.first()

        val matchingHistory: StateFlow<List<SearchHistoryItem>> =
            combine(searchHistory.getSearchHistoryFlow(SearchHistoryScope.MUSIC), _query) { history, typed ->
                history.recentOrMatching(typed)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        private val _moods = MutableStateFlow<List<MoodAndGenres>>(emptyList())
        val moods: StateFlow<List<MoodAndGenres>> = _moods.asStateFlow()

        private val _uiState = MutableStateFlow(MusicSearchUiState())

        // One result request at a time: an answer for an older query or chip must not land over a newer one.
        private var resultsJob: Job? = null
        val uiState: StateFlow<MusicSearchUiState> =
            combine(_uiState, aiList.matcher) { state, ai -> state.withoutAiMusic(ai) }
                .flowOn(PerformanceDispatcher.parsing)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), _uiState.value)

        init {
            // A blank query still passes through so it cancels the request out for the text before it.
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                _query.collectLatestSuggestions { q ->
                    if (q.isNotBlank() && searchHistory.isSearchSuggestionsEnabled()) fetchSuggestions(q)
                }
            }

            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                _moods.value = InnertubeMusicService.fetchMoodAndGenres()
            }

            viewModelScope.launch {
                downloadManager.downloadedTracks.collect { tracks ->
                    _uiState.update { state ->
                        state.copy(downloadedTrackIds = tracks.map { it.track.videoId }.toSet())
                    }
                }
            }
        }

        fun onQueryChange(newQuery: String) {
            _query.value = newQuery
            _uiState.update { state ->
                val edited = state.isSearching && newQuery.trim() != state.submittedQuery.trim()
                state.copy(
                    isTyping = state.isTyping || edited,
                    suggestions = if (newQuery.isBlank()) emptyList() else state.suggestions,
                    recommendedItems = if (newQuery.isBlank()) emptyList() else state.recommendedItems,
                )
            }
        }

        /** Tapping the field reopens the suggestions over a finished search. */
        fun startTyping() {
            _uiState.update { it.copy(isTyping = it.isSearching) }
        }

        /** Back from typing: the results on screen return, with the search they belong to in the field. */
        fun returnToResults() {
            _query.value = _uiState.value.submittedQuery
            _uiState.update { it.copy(isTyping = false) }
        }

        // Runs inside collectLatest: a newer query cancels it, and a cancelled request never writes.
        private suspend fun fetchSuggestions(q: String) {
            val result = withTimeoutOrNull(SUGGESTION_TIMEOUT_MS) { YouTube.searchSuggestions(q) }
            currentCoroutineContext().ensureActive()
            result
                ?.onSuccess { suggestions ->
                    _uiState.update {
                        it.copy(
                            suggestions =
                                suggestions.queries.distinctByNonBlankKey { query ->
                                    query.trim().lowercase()
                                },
                            recommendedItems = suggestions.recommendedItems.distinctByStableIdentity(),
                        )
                    }
                }?.onFailure { throwable ->
                    android.util.Log.w("MusicSearchViewModel", "Suggestions failed: ${throwable.message}")
                }
        }

        /**
         *  PERFORMANCE OPTIMIZED: Perform search with timeout protection
         */
        fun performSearch(
            q: String = _query.value,
            type: SearchType = SearchType.TEXT,
            exact: Boolean = false,
        ) {
            if (q.isBlank()) return

            _query.value = q
            viewModelScope.launch {
                if (privacyGate.allowsSearchHistory()) {
                    searchHistory.saveSearchQuery(q.trim(), type, SearchHistoryScope.MUSIC)
                }
            }
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isSearching = true,
                    submittedQuery = q,
                    isTyping = false,
                    activeFilter = null,
                    error = null,
                    isMoreLoading = false,
                    exactQuery = exact,
                    correction = null,
                )
            }
            resultsJob?.cancel()
            resultsJob = viewModelScope.launch(PerformanceDispatcher.networkIO) { loadSummary(q, exact) }
        }

        fun searchExactly(q: String) = performSearch(q, exact = true)

        private suspend fun loadSummary(
            q: String,
            exact: Boolean,
        ) {
            val result =
                withTimeoutOrNull(15_000L) {
                    YouTube.searchSummary(q, exact)
                }

            result
                ?.onSuccess { summaryPage ->
                    _uiState.update { state ->
                        state.copy(
                            searchSummary = summaryPage.distinctItemsForLazyKeys(),
                            isLoading = false,
                            isSearching = true,
                            continuation = summaryPage.continuation,
                            correction = summaryPage.correction,
                        )
                    }
                }?.onFailure { throwable ->
                    android.util.Log.w("MusicSearchViewModel", "Search failed", throwable)
                    showFailure(R.string.search_failed)
                } ?: showFailure(R.string.error_search_timed_out)
        }

        /**
         *  PERFORMANCE OPTIMIZED: Apply filter with timeout protection
         */
        fun applyFilter(filter: SearchFilter?) {
            val q = _uiState.value.submittedQuery
            if (q.isBlank()) return

            val exact = _uiState.value.exactQuery
            if (filter == null) {
                performSearch(q, exact = exact)
                return
            }
            _uiState.update { state ->
                state.copy(
                    isLoading = true,
                    isSearching = true,
                    activeFilter = filter,
                    error = null,
                    isMoreLoading = false,
                    correction = null,
                )
            }
            resultsJob?.cancel()
            resultsJob = viewModelScope.launch(PerformanceDispatcher.networkIO) { loadFiltered(q, filter, exact) }
        }

        private suspend fun loadFiltered(
            q: String,
            filter: SearchFilter,
            exact: Boolean,
        ) {
            val result =
                withTimeoutOrNull(12_000L) {
                    YouTube.search(q, filter, exact)
                }

            result
                ?.onSuccess { searchResult ->
                    _uiState.update { state ->
                        state.copy(
                            filteredResults = searchResult.items.distinctByStableIdentity(),
                            isLoading = false,
                            continuation = searchResult.continuation,
                            correction = searchResult.correction,
                        )
                    }
                }?.onFailure { throwable ->
                    android.util.Log.w("MusicSearchViewModel", "Filtered search failed", throwable)
                    showFailure(R.string.search_failed)
                } ?: showFailure(R.string.error_filter_search_timed_out)
        }

        // What is still loaded answers an earlier search or chip, so it must not stand in for this one.
        private fun showFailure(
            @StringRes message: Int,
        ) {
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    error = context.getString(message),
                    searchSummary = state.searchSummary.takeIf { state.activeFilter != null },
                    filteredResults = emptyList(),
                    continuation = null,
                )
            }
        }

        fun deleteHistoryItem(item: SearchHistoryItem) {
            viewModelScope.launch { searchHistory.deleteSearchItem(item.id, SearchHistoryScope.MUSIC) }
        }

        // Kept newest first by time, so the search returns to the place it was removed from.
        fun restoreHistoryItem(item: SearchHistoryItem) {
            viewModelScope.launch { searchHistory.importSearches(listOf(item), SearchHistoryScope.MUSIC) }
        }

        fun clearHistory() {
            viewModelScope.launch { searchHistory.clearSearchHistory(SearchHistoryScope.MUSIC) }
        }

        /**
         *  PERFORMANCE OPTIMIZED: Get artist tracks with timeout
         */
        fun getArtistTracks(
            artistId: String,
            callback: (List<YTItem>) -> Unit,
        ) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val result =
                    withTimeoutOrNull(10_000L) {
                        YouTube.artist(artistId)
                    }

                result?.onSuccess { artistPage ->
                    val songsSection = artistPage.sections.find { it.kind == ArtistSectionKind.TOP_SONGS }
                    val items = songsSection?.items ?: artistPage.sections.firstOrNull()?.items ?: emptyList()
                    withContext(Dispatchers.Main) {
                        callback(items.distinctByStableIdentity())
                    }
                }
            }
        }

        fun loadMore() {
            val token = _uiState.value.continuation ?: return
            if (_uiState.value.isMoreLoading || _uiState.value.isLoading) return

            resultsJob =
                viewModelScope.launch(PerformanceDispatcher.networkIO) {
                    _uiState.update { it.copy(isMoreLoading = true) }
                    val result = YouTube.searchContinuation(token)

                    result
                        .onSuccess { searchResult ->
                            _uiState.update { state ->
                                if (state.activeFilter == null) {
                                    val newSummary =
                                        io.github.aedev.flow.innertube.pages.SearchSummary(
                                            title = context.getString(R.string.fallback_more_results),
                                            items = searchResult.items.distinctByStableIdentity(),
                                        )
                                    state.copy(
                                        searchSummary =
                                            state.searchSummary
                                                ?.copy(
                                                    summaries = state.searchSummary.summaries + newSummary,
                                                )?.distinctItemsForLazyKeys(),
                                        continuation = searchResult.continuation,
                                        isMoreLoading = false,
                                    )
                                } else {
                                    state.copy(
                                        filteredResults =
                                            (
                                                state.filteredResults + searchResult.items
                                            ).distinctByStableIdentity(),
                                        continuation = searchResult.continuation,
                                        isMoreLoading = false,
                                    )
                                }
                            }
                        }.onFailure {
                            _uiState.update { it.copy(isMoreLoading = false) }
                        }
                }
        }
    }

data class MusicSearchUiState(
    val suggestions: List<String> = emptyList(),
    val recommendedItems: List<YTItem> = emptyList(),
    val searchSummary: SearchSummaryPage? = null,
    val filteredResults: List<YTItem> = emptyList(),
    val activeFilter: SearchFilter? = null,
    val exactQuery: Boolean = false,
    val correction: SearchCorrection? = null,
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    /** The search the results belong to; the field can already hold the next one. */
    val submittedQuery: String = "",
    /** The field owns the screen over finished results, which stay loaded for the way back. */
    val isTyping: Boolean = false,
    val error: String? = null,
    val continuation: String? = null,
    val isMoreLoading: Boolean = false,
    val downloadedTrackIds: Set<String> = emptySet(),
) {
    val showsResults: Boolean
        get() = isSearching && !isTyping
}
