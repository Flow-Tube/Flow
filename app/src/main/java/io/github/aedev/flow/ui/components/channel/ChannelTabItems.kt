package io.github.aedev.flow.ui.components.channel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.HomeFeedColumns
import io.github.aedev.flow.data.local.WatchState
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.channel.ChannelTabKind
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.ui.components.FeedGridLayout
import io.github.aedev.flow.ui.components.PlaylistCard
import io.github.aedev.flow.ui.components.PlaylistCardLayout
import io.github.aedev.flow.ui.components.rememberFeedGridLayout
import io.github.aedev.flow.ui.components.shared.FeedGridPlan
import io.github.aedev.flow.ui.components.shared.FeedGridTopPadding
import io.github.aedev.flow.ui.components.shared.FeedPagingFooter
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.MediaShortCard
import io.github.aedev.flow.ui.components.shared.RetryWhenBackOnline
import io.github.aedev.flow.ui.components.shared.ShortCardDefaults
import io.github.aedev.flow.ui.components.shared.card.MediaVideoCard
import io.github.aedev.flow.ui.components.shared.rememberFeedGridPlan
import io.github.aedev.flow.ui.utils.peekOrNull
import io.github.aedev.flow.utils.filterBySearch

/**
 * Every channel tab's list, whatever it holds.
 *
 * Laid out by the same [rememberFeedGridPlan] as every other feed, so a tablet lays a channel out
 * like the rest of the app. Playlists, shows and podcasts are rows on a phone and in list mode, and
 * shelf cards in a wide grid; a thumbnail-left row shrunk into a grid cell is two words and a stamp.
 */
@Composable
internal fun ChannelTabItems(
    pagingItems: LazyPagingItems<FeedItem>?,
    kind: ChannelTabKind,
    isGridView: Boolean,
    columnPreference: HomeFeedColumns,
    hasFilterBar: Boolean,
    watchState: WatchState,
    onShowAll: () -> Unit,
    listState: LazyGridState,
    contentPadding: PaddingValues,
    topInset: Dp,
    onVideoClick: (Video) -> Unit,
    onShortClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    filterQuery: String = "",
) {
    pagingItems?.let { RetryWhenBackOnline(it) }
    if (pagingItems == null || pagingItems.loadState.refresh is LoadState.Loading) {
        FlowLoadingIndicator(modifier = Modifier.padding(top = topInset))
        return
    }

    if (pagingItems.itemCount == 0) {
        // A filtered first load can keep nothing yet still have pages to read.
        if (watchState != WatchState.ANY && pagingItems.loadState.append is LoadState.Loading) {
            FlowLoadingIndicator(modifier = Modifier.padding(top = topInset))
            return
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(top = topInset),
            contentAlignment = Alignment.Center,
        ) {
            if (watchState == WatchState.ANY) {
                FlowEmptyState(title = stringResource(kind.emptyLabel()))
            } else {
                ChannelWatchFilterEmptyState(watchState = watchState, onShowAll = onShowAll)
            }
        }
        return
    }

    // Filtering reads the snapshot because indexing pagingItems would load more pages.
    val filtered =
        remember(pagingItems.itemSnapshotList, filterQuery, kind) {
            if (kind == ChannelTabKind.Playlists && filterQuery.isNotBlank()) {
                pagingItems.itemSnapshotList.items.loadedPlaylistsMatching(filterQuery)
            } else {
                null
            }
        }

    if (filtered != null && filtered.isEmpty()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(top = topInset),
            contentAlignment = Alignment.Center,
        ) { FlowEmptyState(title = stringResource(R.string.channel_search_no_results, filterQuery)) }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val feedLayout = rememberFeedGridLayout(maxWidth, columnPreference)
        val isShorts = kind == ChannelTabKind.Shorts
        val itemCount = filtered?.size ?: pagingItems.itemCount
        val peekAt: (Int) -> FeedItem? = if (filtered != null) filtered::get else pagingItems::peekOrNull
        val itemAt: (Int) -> FeedItem? = if (filtered != null) filtered::get else { index -> pagingItems[index] }
        val plan =
            rememberFeedGridPlan(
                layout = feedLayout,
                listMode = !isGridView,
                itemCount = itemCount,
                spansOwnRow = { peekAt(it).spansRow() },
                includeLastRun = filtered != null || pagingItems.loadState.append.endOfPaginationReached,
                itemsKey = filtered ?: pagingItems.itemSnapshotList,
            )
        val sidePadding = if (isShorts) ShortCardDefaults.gridPadding(feedLayout) else plan.horizontalPadding
        val topGap = if (feedLayout.isCompact || !hasFilterBar) FeedGridTopPadding else 0.dp
        val padding =
            remember(contentPadding, sidePadding, topGap) {
                PaddingValues(
                    start = sidePadding,
                    end = sidePadding,
                    top = contentPadding.calculateTopPadding() + topGap,
                    bottom = contentPadding.calculateBottomPadding(),
                )
            }
        val append = pagingItems.loadState.append

        LazyVerticalGrid(
            columns = if (isShorts) GridCells.Adaptive(ShortCardDefaults.gridMinWidth()) else plan.cells,
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(if (isShorts) ShortCardDefaults.Spacing else 0.dp),
            verticalArrangement = Arrangement.spacedBy(if (isShorts) ShortCardDefaults.Spacing else plan.rowSpacing),
        ) {
            items(
                count = itemCount,
                key = { index -> peekAt(index)?.itemKey() ?: "placeholder:$index" },
                contentType = { index -> peekAt(index)?.contentType() ?: "placeholder" },
                span = { index ->
                    if (isShorts) {
                        GridItemSpan(1)
                    } else {
                        plan.span(index, peekAt(index).spansRow(), maxLineSpan)
                    }
                },
            ) { index ->
                FeedTabCell(
                    item = itemAt(index),
                    index = index,
                    plan = plan,
                    feedLayout = feedLayout,
                    onVideoClick = onVideoClick,
                    onShortClick = onShortClick,
                    onPlaylistClick = onPlaylistClick,
                    onChannelClick = onChannelClick,
                )
            }
            if (filtered == null && (append is LoadState.Loading || append is LoadState.Error)) {
                fullSpanItem(key = "append_footer") {
                    FeedPagingFooter(appendState = append, itemCount = pagingItems.itemCount, onRetry = pagingItems::retry)
                }
            }
            fullSpanItem(key = "bottom_gap") { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun FeedTabCell(
    item: FeedItem?,
    index: Int,
    plan: FeedGridPlan,
    feedLayout: FeedGridLayout,
    onVideoClick: (Video) -> Unit,
    onShortClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
) {
    when (item) {
        is FeedItem.VideoItem -> {
            MediaVideoCard(
                video = item.video,
                spec = plan.videoCard(index),
                showChannel = false,
                onClick = { onVideoClick(item.video) },
            )
        }

        is FeedItem.ShortItem -> {
            MediaShortCard(
                video = item.video,
                onClick = { onShortClick(item.video.id) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        is FeedItem.PlaylistItem -> {
            val asRow = plan.isListCard(index) || feedLayout.isCompact
            PlaylistCard(
                playlist = item.playlist,
                onClick = { onPlaylistClick(item.playlist.id) },
                layout = if (asRow) PlaylistCardLayout.LIST else PlaylistCardLayout.SHELF,
                modifier = if (asRow) Modifier else Modifier.padding(horizontal = plan.cardInset),
            )
        }

        is FeedItem.RelatedChannelItem -> {
            ChannelRow(channel = item.channel, onClick = { onChannelClick(item.channel.id) })
        }

        is FeedItem.PostItem, null -> {
            Unit
        }
    }
}

internal fun List<FeedItem>.loadedPlaylistsMatching(query: String): List<FeedItem.PlaylistItem> =
    filterIsInstance<FeedItem.PlaylistItem>().filterBySearch(query) { it.playlist.name }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChannelWatchFilterEmptyState(
    watchState: WatchState,
    onShowAll: () -> Unit,
) {
    val allWatched = watchState == WatchState.UNWATCHED
    FlowEmptyState(
        title = stringResource(if (allWatched) R.string.channel_all_watched_title else R.string.channel_none_watched_title),
        subtitle = stringResource(if (allWatched) R.string.channel_all_watched_body else R.string.channel_none_watched_body),
        action = {
            FilledTonalButton(onClick = onShowAll, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.channel_watch_filter_show_all))
            }
        },
    )
}

private fun LazyGridScope.fullSpanItem(
    key: String,
    content: @Composable () -> Unit,
) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

private fun FeedItem?.spansRow(): Boolean =
    when (this) {
        is FeedItem.RelatedChannelItem, is FeedItem.PostItem -> true
        is FeedItem.VideoItem, is FeedItem.ShortItem, is FeedItem.PlaylistItem, null -> false
    }

private fun FeedItem.contentType(): String =
    when (this) {
        is FeedItem.VideoItem -> "video"
        is FeedItem.ShortItem -> "short"
        is FeedItem.PlaylistItem -> "playlist"
        is FeedItem.RelatedChannelItem -> "channel"
        is FeedItem.PostItem -> "post"
    }

private fun FeedItem.itemKey(): String =
    when (this) {
        is FeedItem.VideoItem -> "v_${video.id}"
        is FeedItem.ShortItem -> "s_${video.id}"
        is FeedItem.PlaylistItem -> "p_${playlist.id}"
        is FeedItem.RelatedChannelItem -> "c_${channel.id}"
        is FeedItem.PostItem -> "b_${post.id}"
    }

private fun ChannelTabKind.emptyLabel(): Int =
    when (this) {
        ChannelTabKind.Shorts -> R.string.error_no_shorts_found
        ChannelTabKind.Live -> R.string.error_no_live_videos_found
        ChannelTabKind.Playlists, ChannelTabKind.Podcasts, ChannelTabKind.Courses -> R.string.error_no_playlists_found
        else -> R.string.error_no_videos_found
    }
