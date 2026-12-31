package io.github.aedev.flow.ui.screens.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.shorts.queue.ShortsQueueSource
import io.github.aedev.flow.ui.components.layout.LocalFlowBottomInsets
import io.github.aedev.flow.ui.components.layout.floatAboveBottomChrome
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBarMenuItem
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBarOverflow
import io.github.aedev.flow.ui.components.library.HistoryFilterRow
import io.github.aedev.flow.ui.components.library.HistoryList
import io.github.aedev.flow.ui.components.shared.AccountRefreshBox
import io.github.aedev.flow.ui.components.shared.DpadAccountRefreshAction
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.FlowErrorState
import io.github.aedev.flow.ui.components.shared.FlowSearchField
import kotlinx.coroutines.launch

private val SearchFieldPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

private val HistoryAccountLists = setOf(AccountList.HISTORY, AccountList.MUSIC_HISTORY)

@Composable
fun HistoryScreen(
    onVideoClick: (MusicTrack) -> Unit,
    onBackClick: () -> Unit,
    onShortsQueue: (ShortsQueueSource) -> Unit = {},
    onMusicClick: (MusicTrack, List<MusicTrack>) -> Unit = { track, _ -> onVideoClick(track) },
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val history = viewModel.history.collectAsLazyPagingItems()
    val hasHistory by viewModel.hasHistory.collectAsStateWithLifecycle()
    val hasShorts by viewModel.hasShorts.collectAsStateWithLifecycle()
    val availableYears by viewModel.availableYears.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val contentFilter by viewModel.contentFilter.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val yearFilter by viewModel.yearFilter.collectAsStateWithLifecycle()

    var showClearDialog by remember { mutableStateOf(false) }
    var showClearShortsDialog by remember { mutableStateOf(false) }
    val accountHistoryPaused by viewModel.accountHistoryPaused.collectAsStateWithLifecycle()
    var askedAccountAction by remember { mutableStateOf<AccountHistoryAction?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val removedLabel = stringResource(R.string.removed_from_history)
    val undoLabel = stringResource(R.string.action_undo)
    val onRemove: (VideoHistoryEntry) -> Unit = { entry ->
        viewModel.removeFromHistory(entry.videoId, entry.isMusic)
        scope.launch {
            val result =
                snackbarHostState.showSnackbar(
                    message = removedLabel,
                    actionLabel = undoLabel,
                )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.restoreHistoryEntry(entry)
            }
        }
    }

    val resources = LocalResources.current
    val changeAccountHistory: (AccountHistoryAction) -> Unit = { action ->
        askedAccountAction = null
        viewModel.changeAccountHistory(action) { done ->
            val message = resources.getString(if (done) action.done else R.string.auth_playlist_change_refused)
            scope.launch { snackbarHostState.showSnackbar(message) }
        }
    }
    val accountItems =
        accountHistoryMenuItems(accountHistoryPaused) { action ->
            if (action == AccountHistoryAction.RESUME) changeAccountHistory(action) else askedAccountAction = action
        }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            FlowTopBar(
                title = stringResource(R.string.library_history_label),
                onBack = onBackClick,
                actions = {
                    DpadAccountRefreshAction(HistoryAccountLists)
                    FlowTopBarOverflow(
                        items =
                            buildList {
                                if (uiState.shortsEnabled) {
                                    add(
                                        FlowTopBarMenuItem(
                                            label = stringResource(R.string.history_delete_shorts),
                                            enabled = hasShorts,
                                            onClick = { showClearShortsDialog = true },
                                        ),
                                    )
                                }
                                add(
                                    FlowTopBarMenuItem(
                                        label = stringResource(R.string.clear_all),
                                        enabled = hasHistory,
                                        onClick = { showClearDialog = true },
                                    ),
                                )
                                addAll(accountItems)
                            },
                    )
                },
            )
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState, Modifier.floatAboveBottomChrome(LocalFlowBottomInsets.current))
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(paddingValues),
        ) {
            FlowSearchField(
                query = searchQuery,
                onQueryChange = viewModel::setSearchQuery,
                placeholder = stringResource(R.string.search_watch_history),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(SearchFieldPadding),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                    )
                },
            )

            HistoryFilterRow(
                shortsEnabled = uiState.shortsEnabled,
                selectedFilter = contentFilter,
                onFilterSelected = viewModel::setContentFilter,
                selectedSort = sortOrder,
                onSortSelected = viewModel::setSortOrder,
                selectedYear = yearFilter,
                availableYears = availableYears,
                onYearSelected = viewModel::setYearFilter,
            )

            val refresh = history.loadState.refresh
            when {
                history.itemCount > 0 -> {
                    AccountRefreshBox(HistoryAccountLists) {
                        HistoryList(
                            pages = history,
                            selectedFilter = contentFilter,
                            onVideoClick = onVideoClick,
                            onShortClick = { row, tapped -> onShortsQueue(viewModel.shortsRowSource(row, tapped)) },
                            onMusicClick = onMusicClick,
                            onRemove = onRemove,
                            query = "$searchQuery|$contentFilter|$sortOrder|$yearFilter",
                        )
                    }
                }

                refresh is LoadState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                refresh is LoadState.Error -> {
                    FlowErrorState(
                        error = stringResource(R.string.error_occurred),
                        onRetry = history::retry,
                    )
                }

                else -> {
                    val nothingUnfinished =
                        hasHistory && contentFilter == HistoryContentFilter.Unfinished && searchQuery.isBlank() && yearFilter == null
                    FlowEmptyState(
                        modifier = Modifier.fillMaxSize(),
                        title =
                            when {
                                nothingUnfinished -> stringResource(R.string.history_unfinished_empty)
                                hasHistory -> stringResource(R.string.history_no_results)
                                else -> stringResource(R.string.empty_watch_history)
                            },
                        subtitle =
                            when {
                                nothingUnfinished -> stringResource(R.string.history_unfinished_empty_body)
                                hasHistory -> stringResource(R.string.history_no_results_body)
                                else -> stringResource(R.string.empty_watch_history_body)
                            },
                        icon = Icons.Outlined.History,
                    )
                }
            }
        }
    }

    askedAccountAction?.let { action ->
        AccountHistoryDialog(action, onConfirm = { changeAccountHistory(action) }, onDismiss = { askedAccountAction = null })
    }

    if (showClearDialog) {
        FlowAlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.clear_watch_history_alert_title)) },
            text = { Text(stringResource(R.string.clear_watch_history_alert_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory()
                        showClearDialog = false
                    },
                ) {
                    Text(stringResource(R.string.clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showClearShortsDialog) {
        FlowAlertDialog(
            onDismissRequest = { showClearShortsDialog = false },
            title = { Text(stringResource(R.string.history_delete_shorts_title)) },
            text = { Text(stringResource(R.string.history_delete_shorts_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearShortsHistory()
                        showClearShortsDialog = false
                    },
                ) {
                    Text(stringResource(R.string.clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearShortsDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
