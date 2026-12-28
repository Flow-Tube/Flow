package io.github.aedev.flow.ui.screens.music

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.YouTube.SearchFilter
import io.github.aedev.flow.innertube.models.AlbumItem
import io.github.aedev.flow.innertube.models.ArtistItem
import io.github.aedev.flow.innertube.models.PlaylistItem
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.YTItem
import io.github.aedev.flow.innertube.pages.MoodAndGenres
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.music.item.MusicCollectionRow
import io.github.aedev.flow.ui.components.music.search.SearchFilterChips
import io.github.aedev.flow.ui.components.music.search.musicSearchFilters
import io.github.aedev.flow.ui.components.music.section.MusicMoodsShelf
import io.github.aedev.flow.ui.components.music.sheet.LocalMusicMenus
import io.github.aedev.flow.ui.components.music.sheet.toCollectionActionItem
import io.github.aedev.flow.ui.components.search.SearchCorrectionRow
import io.github.aedev.flow.ui.components.search.rememberSearchHistoryRemoval
import io.github.aedev.flow.ui.components.search.searchHistoryItems
import io.github.aedev.flow.ui.components.search.shownHistory
import io.github.aedev.flow.ui.components.search.withoutShownHistory
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.FlowErrorState
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.FlowSuggestionRow
import kotlinx.coroutines.launch

private const val RECOMMENDED_SOURCE = "Recommended"

/**
 * What the music search shows under its bar: history, suggestions and moods while typing, then the
 * filters and results. [dismissSearchInput] hides the keyboard once a search starts or a result opens;
 * [onFillSuggestion] puts a suggestion in the field to type on from. Shared by the phone's music search and TV search.
 */
@Composable
internal fun MusicSearchBody(
    viewModel: MusicSearchViewModel,
    onTrackClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onMoodClick: (MoodAndGenres.Item) -> Unit,
    onMoodsSeeAll: () -> Unit,
    onStartRadio: (MusicTrack) -> Unit,
    onPlayWatchPlaylist: suspend (playlistId: String, params: String?, shuffle: Boolean) -> Boolean,
    dismissSearchInput: () -> Unit,
    onFillSuggestion: (String) -> Unit,
) {
    val query by viewModel.query.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val history by viewModel.matchingHistory.collectAsStateWithLifecycle()
    var showAllHistory by rememberSaveable { mutableStateOf(false) }
    val moods by viewModel.moods.collectAsStateWithLifecycle()
    val musicMenus = LocalMusicMenus.current
    val scope = rememberCoroutineScope()

    fun menuActionFor(item: YTItem): (() -> Unit)? =
        when (item) {
            is SongItem -> ({ musicMenus.openSong(convertSongToMusicTrack(item)) })
            is AlbumItem, is PlaylistItem -> ({ item.toCollectionActionItem()?.let(musicMenus::openCollection) })
            else -> null
        }

    fun isDownloaded(item: YTItem): Boolean = (item as? SongItem)?.let { uiState.downloadedTrackIds.contains(it.id) } ?: false

    // A song from search plays alone, as YouTube Music does: the service seeds its radio from it,
    // so Up Next fills with related songs instead of the other results for the same title.
    fun openItem(
        item: YTItem,
        source: String,
    ) {
        dismissSearchInput()
        when (item) {
            is SongItem -> {
                val track = convertSongToMusicTrack(item)
                onTrackClick(track, listOf(track), source)
            }

            is ArtistItem -> {
                if (item.isProfile) onChannelClick(item.id) else onArtistClick(item.id)
            }

            is AlbumItem -> {
                onAlbumClick(item.id)
            }

            is PlaylistItem -> {
                onPlaylistClick(item.id)
            }
        }
    }

    fun playArtistTracks(
        artist: ArtistItem,
        shuffle: Boolean,
        source: String,
    ) {
        viewModel.getArtistTracks(artist.id) { tracks ->
            val musicTracks = tracks.filterIsInstance<SongItem>().map(::convertSongToMusicTrack)
            if (musicTracks.isNotEmpty()) {
                val queue = if (shuffle) musicTracks.shuffled() else musicTracks
                dismissSearchInput()
                onTrackClick(queue.first(), queue, source)
            }
        }
    }

    fun playCollection(
        playlistId: String,
        params: String?,
        shuffle: Boolean,
    ) {
        dismissSearchInput()
        scope.launch { onPlayWatchPlaylist(playlistId, params, shuffle) }
    }

    fun runTopResultAction(
        item: YTItem,
        primary: Boolean,
        source: String,
        artistSource: String,
    ) {
        when (item) {
            is SongItem -> {
                if (primary) {
                    openItem(item, source)
                } else {
                    dismissSearchInput()
                    onStartRadio(convertSongToMusicTrack(item))
                }
            }

            is ArtistItem -> {
                playArtistTracks(item, shuffle = primary, artistSource)
            }

            is AlbumItem -> {
                playCollection(item.playlistId, params = null, shuffle = !primary)
            }

            is PlaylistItem -> {
                val endpoint = if (primary) item.playEndpoint else item.shuffleEndpoint
                val playlistId = endpoint?.playlistId
                if (playlistId != null) {
                    playCollection(playlistId, endpoint.params, shuffle = false)
                } else {
                    playCollection(item.id, params = null, shuffle = !primary)
                }
            }
        }
    }

    val removeHistoryItem = rememberSearchHistoryRemoval(viewModel::deleteHistoryItem, viewModel::restoreHistoryItem)
    val resultsState = rememberSaveableStateHolder()
    if (!uiState.showsResults) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = flowBottomContentPadding()),
        ) {
            searchHistoryItems(
                query = query,
                history = history,
                showAll = showAllHistory,
                onShowAll = { showAllHistory = true },
                onSelect = { item ->
                    viewModel.performSearch(item.query)
                    dismissSearchInput()
                },
                onDeleteHistoryItem = removeHistoryItem,
                onClearHistory = viewModel::clearHistory,
            )
            items(uiState.recommendedItems, key = { it.stableLazyKey("recommended") }) { item ->
                MusicCollectionRow(
                    item = item,
                    showPlayCount = true,
                    onClick = { openItem(item, RECOMMENDED_SOURCE) },
                    onMenuClick = menuActionFor(item),
                    onLongClick = menuActionFor(item),
                    isDownloaded = isDownloaded(item),
                )
            }
            items(uiState.suggestions.withoutShownHistory(history.shownHistory(showAllHistory)) { it }, key = { it }) { suggestion ->
                FlowSuggestionRow(
                    text = suggestion,
                    leadingIcon = Icons.Rounded.Search,
                    onClick = {
                        viewModel.performSearch(suggestion)
                        dismissSearchInput()
                    },
                    query = query,
                    trailingIcon = Icons.Rounded.NorthWest,
                    trailingContentDescription = stringResource(R.string.resize_fill),
                    onTrailingClick = { onFillSuggestion(suggestion) },
                )
            }
            if (query.isBlank()) {
                item(key = "moods") {
                    MusicMoodsShelf(
                        moods = moods,
                        onMoodClick = { mood ->
                            dismissSearchInput()
                            onMoodClick(mood)
                        },
                        onSeeAll = {
                            dismissSearchInput()
                            onMoodsSeeAll()
                        },
                    )
                }
            }
        }
    } else {
        val filterParams = uiState.searchSummary?.filterParams.orEmpty()
        SearchFilterChips(
            filters = remember(filterParams) { musicSearchFilters(filterParams) },
            activeFilter = uiState.activeFilter,
            onFilterClick = viewModel::applyFilter,
        )
        uiState.correction?.takeUnless { uiState.exactQuery }?.let { correction ->
            SearchCorrectionRow(
                correction = correction,
                onSearchExactly = viewModel::searchExactly,
                onSearchCorrected = { viewModel.performSearch(it) },
            )
        }

        val searchSource = stringResource(R.string.search_source_template).format(uiState.submittedQuery)
        val artistSourceTemplate = stringResource(R.string.artist_source_template)

        val summaries = uiState.searchSummary?.summaries
        val hasResults =
            if (uiState.activeFilter == null) {
                summaries?.any { it.items.isNotEmpty() } == true
            } else {
                uiState.filteredResults.isNotEmpty()
            }

        val error = uiState.error
        if (uiState.isLoading) {
            FlowLoadingIndicator()
        } else if (!hasResults && error != null) {
            FlowErrorState(
                error = error,
                onRetry = {
                    val filter = uiState.activeFilter
                    viewModel.applyFilter(filter)
                },
            )
        } else if (!hasResults) {
            FlowEmptyState(
                title = stringResource(R.string.music_search_no_results, uiState.submittedQuery),
                icon = Icons.Rounded.SearchOff,
            )
        } else {
            val actions =
                MusicSearchResultActions(
                    open = { openItem(it, searchSource) },
                    menuFor = ::menuActionFor,
                    isDownloaded = ::isDownloaded,
                    onTopResultAction = { item, primary ->
                        runTopResultAction(item, primary, searchSource, artistSourceTemplate.format(item.title))
                    },
                    onShowAll = viewModel::applyFilter,
                    onLoadMore = viewModel::loadMore,
                )
            val hasContinuation = uiState.continuation != null
            // Typing over the results hides them; back must find them at the row they were left on.
            resultsState.SaveableStateProvider("${uiState.submittedQuery}|${uiState.activeFilter?.value}") {
                when {
                    uiState.activeFilter == null && summaries != null -> {
                        MusicSearchSummaryList(summaries, hasContinuation, uiState.isMoreLoading, actions)
                    }

                    uiState.activeFilter == SearchFilter.FILTER_VIDEO -> {
                        MusicSearchVideoGrid(uiState.filteredResults, hasContinuation, uiState.isMoreLoading, actions)
                    }

                    else -> {
                        MusicSearchFilteredList(uiState.filteredResults, hasContinuation, uiState.isMoreLoading, actions)
                    }
                }
            }
        }
    }
}
