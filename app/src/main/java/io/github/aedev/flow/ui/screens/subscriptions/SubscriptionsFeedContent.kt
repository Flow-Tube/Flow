package io.github.aedev.flow.ui.screens.subscriptions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.HomeFeedColumns
import io.github.aedev.flow.data.model.Channel
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.shorts.queue.ShortsQueueSource
import io.github.aedev.flow.ui.components.FEED_MAX_AUTO_COLUMNS
import io.github.aedev.flow.ui.components.FeedCardMinWidth
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.rememberFeedGridLayout
import io.github.aedev.flow.ui.components.shared.FeedGridPlan
import io.github.aedev.flow.ui.components.shared.FlowLoadMoreFailed
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.FlowNewItemsButton
import io.github.aedev.flow.ui.components.shared.FlowPullToRefreshBox
import io.github.aedev.flow.ui.components.shared.LocalDpadNavigation
import io.github.aedev.flow.ui.components.shared.MediaShortsShelf
import io.github.aedev.flow.ui.components.shared.card.MediaVideoCard
import io.github.aedev.flow.ui.components.shared.dpadFocusGroup
import io.github.aedev.flow.ui.components.shared.rememberFeedGridPlan
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private val ShelfSpacing = 8.dp
private val ErrorCardPadding = 4.dp
private val FeedTopPadding = 4.dp
private val OlderLoadingHeight = 72.dp

/** How close to the last row the list counts as at its end, for a group's older uploads. */
private const val END_REACH_ITEMS = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubscriptionsFeedContent(
    state: SubscriptionsUiState,
    videos: List<Video>,
    topChannels: List<Channel>,
    gridState: LazyGridState,
    columnPreference: HomeFeedColumns,
    onRefresh: () -> Unit,
    onVideoClick: (Video) -> Unit,
    onShortClick: (ShortsQueueSource) -> Unit,
    onChannelClick: (Channel) -> Unit,
    onViewAllClick: () -> Unit,
    onMusicSubscriptionsClick: () -> Unit,
    onGroupSelected: (String?) -> Unit,
    onManageGroups: () -> Unit,
    onRetryFailedChannels: () -> Unit,
    onDismissFailedChannels: () -> Unit,
    modifier: Modifier = Modifier,
    maxAutoColumns: Int = FEED_MAX_AUTO_COLUMNS,
    minCellWidth: Dp = FeedCardMinWidth,
    showShorts: Boolean = true,
    onPostsClick: (() -> Unit)? = null,
    pinnedCount: Int = 0,
    onTogglePin: ((Channel) -> Unit)? = null,
    topPadding: Dp = 0.dp,
    onShowNewVideos: (() -> Unit)? = null,
    olderVideos: LazyPagingItems<Video>? = null,
    onReachedEnd: (() -> Unit)? = null,
) {
    val pullRefreshState = rememberPullToRefreshState()
    val scope = rememberCoroutineScope()

    // A pull is ignored while the box shows a refresh, so one Flow started itself leaves it to the status line below:
    // a pull then still reads the account's subscriptions.
    val dpad = LocalDpadNavigation.current
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(state.isLoading) {
        if (!state.isLoading) {
            pulled = false
            pullRefreshState.animateToHidden()
        }
    }

    val reachedEnd by rememberUpdatedState(onReachedEnd)
    LaunchedEffect(gridState, onReachedEnd != null) {
        if (onReachedEnd == null) return@LaunchedEffect
        snapshotFlow {
            val layout = gridState.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: return@snapshotFlow false
            last >= layout.totalItemsCount - END_REACH_ITEMS
        }.distinctUntilChanged()
            .filter { it }
            .collect { reachedEnd?.invoke() }
    }

    FlowPullToRefreshBox(
        isRefreshing = state.isLoading && (pulled || dpad),
        onRefresh = {
            pulled = true
            onRefresh()
        },
        state = pullRefreshState,
        indicatorTopPadding = topPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val feedLayout = rememberFeedGridLayout(maxWidth, columnPreference, maxAutoColumns, minCellWidth)
            val listMode = !state.isFullWidthView
            val olderCount = olderVideos?.itemCount ?: 0
            val plan =
                rememberFeedGridPlan(
                    layout = feedLayout,
                    listMode = listMode,
                    itemCount = videos.size + olderCount,
                    spansOwnRow = { false },
                    includeLastRun = true,
                    itemsKey = videos,
                )
            LazyVerticalGrid(
                columns = plan.cells,
                state = gridState,
                modifier = Modifier.fillMaxSize().dpadFocusGroup(),
                contentPadding = plan.contentPadding(top = FeedTopPadding + topPadding, bottom = flowBottomContentPadding()),
                verticalArrangement = Arrangement.spacedBy(plan.rowSpacing),
            ) {
                item(key = "subscriptions_header", contentType = "subscriptions_header", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        SubscriptionsFeedHeader(
                            state = state,
                            topChannels = topChannels,
                            onChannelClick = onChannelClick,
                            onViewAllClick = onViewAllClick,
                            onMusicSubscriptionsClick = onMusicSubscriptionsClick,
                            onGroupSelected = onGroupSelected,
                            onManageGroups = onManageGroups,
                            onPostsClick = onPostsClick,
                            pinnedCount = pinnedCount,
                            onTogglePin = onTogglePin,
                        )

                        SubscriptionFeedErrorCard(
                            failedChannelNames = state.failedChannelNames,
                            failedChannelIds = state.failedChannelIds,
                            failedChannelReasons = state.failedChannelReasons,
                            onRetry = onRetryFailedChannels,
                            onDismiss = onDismissFailedChannels,
                            modifier =
                                Modifier.padding(
                                    horizontal = GroupRowHorizontalPadding,
                                    vertical = ErrorCardPadding,
                                ),
                        )

                        SubscriptionsRefreshStatus(
                            stage = state.refreshStage,
                            processedChannels = state.refreshProcessedChannels,
                            totalChannels = state.refreshTotalChannels,
                            lastRefreshText = state.lastRefreshText,
                            lastRefreshVideoCount = state.lastRefreshVideoCount,
                            showLastRefreshVideoCount = state.showLastRefreshVideoCount,
                            onRefresh = onRefresh,
                        )
                    }
                }

                if (showShorts && state.isShortsShelfEnabled && state.shorts.isNotEmpty()) {
                    item(key = "subscriptions_shorts", contentType = "subscriptions_shorts", span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            MediaShortsShelf(
                                shorts = state.shorts,
                                // The shelf shows one reel per channel; the queue behind it is
                                // every subscription reel in date order (#823).
                                onShortClick = { _, tapped ->
                                    onShortClick(ShortsQueueSource.Subscriptions(tapped.id))
                                },
                            )
                            Spacer(modifier = Modifier.height(ShelfSpacing))
                            HorizontalDivider()
                        }
                    }
                }

                itemsIndexed(
                    items = videos,
                    key = { _, video -> video.id },
                    contentType = { index, _ -> if (plan.isListCard(index)) "video_row" else "video_stacked" },
                    span = { index, _ -> plan.span(index, spansOwnRow = false, maxLineSpan = maxLineSpan) },
                ) { index, video ->
                    MediaVideoCard(
                        video = video,
                        spec = plan.videoCard(index),
                        onClick = { onVideoClick(video) },
                    )
                }

                if (olderVideos != null) {
                    subscriptionOlderVideos(
                        olderVideos = olderVideos,
                        firstIndex = videos.size,
                        plan = plan,
                        onVideoClick = onVideoClick,
                    )
                }
            }
            if (onShowNewVideos != null) {
                FlowNewItemsButton(
                    visible = state.hasHeldVideos,
                    label = stringResource(R.string.home_new_videos),
                    onClick = {
                        onShowNewVideos()
                        scope.launch { gridState.scrollToItem(0) }
                    },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = topPadding),
                )
            }
        }
    }
}

/** A group's uploads past the feed's window, after its rows, with the load state below them (#2748). */
private fun LazyGridScope.subscriptionOlderVideos(
    olderVideos: LazyPagingItems<Video>,
    firstIndex: Int,
    plan: FeedGridPlan,
    onVideoClick: (Video) -> Unit,
) {
    items(
        count = olderVideos.itemCount,
        key = olderVideos.itemKey { "older-${it.id}" },
        contentType = { index -> if (plan.isListCard(firstIndex + index)) "video_row" else "video_stacked" },
        span = { index -> plan.span(firstIndex + index, spansOwnRow = false, maxLineSpan = maxLineSpan) },
    ) { index ->
        olderVideos[index]?.let { video ->
            MediaVideoCard(
                video = video,
                spec = plan.videoCard(firstIndex + index),
                onClick = { onVideoClick(video) },
            )
        }
    }
    val loadState = olderVideos.loadState
    when {
        loadState.refresh is LoadState.Error || loadState.append is LoadState.Error -> {
            item(key = "older_failed", contentType = "older_failed", span = { GridItemSpan(maxLineSpan) }) {
                FlowLoadMoreFailed(onRetry = olderVideos::retry)
            }
        }

        loadState.refresh is LoadState.Loading || loadState.append is LoadState.Loading -> {
            item(key = "older_loading", contentType = "older_loading", span = { GridItemSpan(maxLineSpan) }) {
                FlowLoadingIndicator(modifier = Modifier.height(OlderLoadingHeight))
            }
        }
    }
}
