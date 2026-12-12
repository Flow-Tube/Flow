package io.github.aedev.flow.auth.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.Playlist
import io.github.aedev.flow.ui.components.PlaylistCard
import io.github.aedev.flow.ui.components.PlaylistCardLayout
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.library.LibraryNavigationRow
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.FlowErrorState
import io.github.aedev.flow.ui.components.shared.FlowFeedProgress
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.FlowMaxContentWidth
import io.github.aedev.flow.ui.screens.library.LibrarySectionHeader
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

private val ListPadding = 16.dp
private const val LOAD_MORE_WITHIN = 4

/** The account's YouTube library: Liked videos and Watch later, then every playlist it made or saved. */
@Composable
fun YouTubeLibraryPage(
    onOpenPlaylist: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: YouTubeLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = { FlowTopBar(title = stringResource(R.string.auth_library_title), onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        when (val current = state) {
            LibraryState.Loading -> {
                FlowLoadingIndicator(Modifier.padding(padding))
            }

            is LibraryState.Failed -> {
                FlowErrorState(
                    error = stringResource(current.messageRes),
                    onRetry = viewModel::reload,
                    modifier = Modifier.padding(padding),
                )
            }

            is LibraryState.Loaded -> {
                LibraryList(
                    state = current,
                    onOpenPlaylist = onOpenPlaylist,
                    onLoadMore = viewModel::loadMore,
                    modifier = Modifier.padding(padding),
                )
            }
        }
    }
}

@Composable
private fun LibraryList(
    state: LibraryState.Loaded,
    onOpenPlaylist: (String) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(listState, state.continuation) {
        if (state.continuation == null) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - LOAD_MORE_WITHIN
        }.distinctUntilChanged()
            .filter { it }
            .collect { onLoadMore() }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = ListPadding, bottom = flowBottomContentPadding(ListPadding)),
    ) {
        item(key = "account-lists", contentType = "account-lists") {
            Column(modifier = Modifier.widthIn(max = FlowMaxContentWidth).padding(horizontal = ListPadding)) {
                LibraryNavigationRow(
                    icon = Icons.Outlined.ThumbUp,
                    title = stringResource(R.string.liked_videos_playlist),
                    subtitle = null,
                    onClick = { onOpenPlaylist(YouTubeLibrary.LIKED_ID) },
                )
                LibraryNavigationRow(
                    icon = Icons.Outlined.WatchLater,
                    title = stringResource(R.string.library_watch_later_label),
                    subtitle = null,
                    onClick = { onOpenPlaylist(YouTubeLibrary.WATCH_LATER_ID) },
                )
                LibrarySectionHeader(stringResource(R.string.auth_library_playlists))
            }
        }
        if (state.playlists.isEmpty() && state.continuation == null) {
            item(key = "empty", contentType = "empty") {
                FlowEmptyState(
                    title = stringResource(R.string.auth_library_empty),
                    icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                    modifier = Modifier.padding(vertical = ListPadding),
                )
            }
        }
        items(state.playlists, key = Playlist::id, contentType = { "playlist" }) { playlist ->
            PlaylistCard(
                playlist = playlist,
                onClick = { onOpenPlaylist(playlist.id) },
                layout = PlaylistCardLayout.LIST,
            )
        }
        if (state.loadingMore) {
            item(key = "more", contentType = "more") { FlowFeedProgress() }
        }
    }
}
