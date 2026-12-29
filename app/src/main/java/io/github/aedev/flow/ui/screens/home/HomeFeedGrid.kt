package io.github.aedev.flow.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.renderer.CommunityPost
import io.github.aedev.flow.ui.components.FeedGridLayout
import io.github.aedev.flow.ui.components.home.ContinueWatchingShelf
import io.github.aedev.flow.ui.components.home.ContinueWatchingShelfDefaults
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.layout.navigation.LocalMediaNavigator
import io.github.aedev.flow.ui.components.shared.FlowFeedProgress
import io.github.aedev.flow.ui.components.shared.FlowLoadMoreFailed
import io.github.aedev.flow.ui.components.shared.MediaPostCard
import io.github.aedev.flow.ui.components.shared.MediaShortsShelf
import io.github.aedev.flow.ui.components.shared.PostsShelf
import io.github.aedev.flow.ui.components.shared.card.MediaVideoCard
import io.github.aedev.flow.ui.components.shared.dpadFocusGroup
import io.github.aedev.flow.ui.components.shared.feedStripCardWidth
import io.github.aedev.flow.ui.components.shared.rememberFeedGridPlan
import io.github.aedev.flow.ui.components.shared.rememberPostShareAction

private const val FEED_FOOTER_MIN_VIDEOS = 100
private val FeedTopPadding = 4.dp

@Composable
internal fun HomeFeedGrid(
    uiState: HomeUiState,
    feedLayout: FeedGridLayout,
    isListView: Boolean,
    gridState: LazyGridState,
    onVideoClick: (Video) -> Unit,
    onEnrichChannelMetadata: ((Video) -> Unit)?,
    onContinueWatchingClick: (VideoHistoryEntry) -> Unit,
    onContinueWatchingRemove: (String) -> Unit,
    onShortClick: (List<Video>, Video) -> Unit,
    onSeeAllHistory: () -> Unit,
    onOpenShortsFeed: () -> Unit,
    onShortsShown: (ids: List<String>) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryLoadMore: () -> Unit = {},
    footerMinVideos: Int = FEED_FOOTER_MIN_VIDEOS,
    showShorts: Boolean = true,
    topPadding: Dp = 0.dp,
    onPostComments: (CommunityPost) -> Unit = {},
) {
    val videos = uiState.videos
    val channelMemoryReason = stringResource(R.string.home_reason_channel_memory)
    val rows =
        remember(
            videos,
            feedLayout.columns,
            uiState.continueWatchingVideos.isNotEmpty(),
            showShorts && uiState.shorts.isNotEmpty(),
            uiState.posts.isNotEmpty(),
        ) {
            homeFeedRows(
                videos = videos,
                columns = feedLayout.columns,
                showContinueWatching = uiState.continueWatchingVideos.isNotEmpty(),
                showShorts = showShorts && uiState.shorts.isNotEmpty(),
                showPosts = uiState.posts.isNotEmpty(),
            )
        }
    val navigator = LocalMediaNavigator.current
    val sharePost = rememberPostShareAction()
    val plan =
        rememberFeedGridPlan(
            layout = feedLayout,
            listMode = isListView,
            itemCount = rows.size,
            spansOwnRow = { rows[it].spansRow },
            includeLastRun = !uiState.hasMorePages,
            itemsKey = rows,
        )
    val stripCardWidth = feedStripCardWidth(feedLayout.rowWidth, ContinueWatchingShelfDefaults.CardWidth)

    LazyVerticalGrid(
        columns = plan.cells,
        modifier =
            modifier
                .fillMaxSize()
                .dpadFocusGroup()
                .testTag("home_feed"),
        state = gridState,
        contentPadding = plan.contentPadding(top = FeedTopPadding + topPadding, bottom = flowBottomContentPadding()),
        verticalArrangement = Arrangement.spacedBy(plan.rowSpacing),
    ) {
        itemsIndexed(
            items = rows,
            key = { _, row -> row.key },
            contentType = { index, row ->
                when (row) {
                    is HomeFeedRow.VideoCard -> if (plan.isListCard(index)) HomeContentType.VideoRow else HomeContentType.VideoStacked
                    HomeFeedRow.ContinueWatching -> HomeContentType.ContinueWatching
                    HomeFeedRow.Shorts -> HomeContentType.Shorts
                    HomeFeedRow.Posts -> HomeContentType.Posts
                }
            },
            span = { index, row -> plan.span(index, row.spansRow, maxLineSpan) },
        ) { index, row ->
            when (row) {
                is HomeFeedRow.VideoCard -> {
                    if (onEnrichChannelMetadata != null) {
                        LaunchedEffect(row.video.id, row.video.channelId, row.video.channelThumbnailUrl) {
                            onEnrichChannelMetadata(row.video)
                        }
                    }
                    MediaVideoCard(
                        video = row.video,
                        spec = plan.videoCard(index),
                        onClick = { onVideoClick(row.video) },
                        reason = channelMemoryReason.takeIf { uiState.origins[row.video.id]?.kind == HomeCardOrigin.Kind.CHANNEL_MEMORY },
                        whyShown = uiState.origins[row.video.id]?.explanation(uiState.readsTitles),
                        modifier = Modifier.testTag("home_video_card"),
                    )
                }

                HomeFeedRow.ContinueWatching -> {
                    ContinueWatchingShelf(
                        entries = uiState.continueWatchingVideos,
                        onVideoClick = { videoId ->
                            uiState.continueWatchingVideos
                                .find { it.videoId == videoId }
                                ?.let(onContinueWatchingClick)
                        },
                        onRemove = onContinueWatchingRemove,
                        onSeeAllClick = onSeeAllHistory,
                        cardWidth = stripCardWidth,
                        modifier = Modifier.testTag("home_continue_watching_shelf"),
                    )
                }

                HomeFeedRow.Shorts -> {
                    MediaShortsShelf(
                        shorts = uiState.shorts,
                        onShortClick = onShortClick,
                        onSeeAllClick = onOpenShortsFeed,
                        onShortsShown = onShortsShown,
                        modifier = Modifier.testTag("home_shorts_shelf"),
                    )
                }

                HomeFeedRow.Posts -> {
                    PostsShelf(posts = uiState.posts) { post, compact ->
                        MediaPostCard(
                            post = post,
                            onAuthorClick = { post.authorChannelId?.let(navigator::openChannel) },
                            onCommentsClick = { onPostComments(post) },
                            onShareClick = { sharePost(post) },
                            onVideoClick = onVideoClick,
                            showDivider = !compact,
                            compact = compact,
                        )
                    }
                }
            }
        }

        if (uiState.isLoadingMore) {
            item(
                key = "loading_indicator",
                contentType = HomeContentType.LoadingMore,
                span = { GridItemSpan(maxLineSpan) },
            ) {
                FlowFeedProgress()
            }
        }

        if (uiState.loadMoreFailed && !uiState.isLoadingMore) {
            item(
                key = "load_more_failed",
                contentType = HomeContentType.LoadMoreFailed,
                span = { GridItemSpan(maxLineSpan) },
            ) {
                FlowLoadMoreFailed(onRetry = onRetryLoadMore)
            }
        }

        if (!uiState.hasMorePages && videos.size > footerMinVideos && !uiState.isLoadingMore) {
            item(
                key = "feed_footer",
                contentType = HomeContentType.EndFooter,
                span = { GridItemSpan(maxLineSpan) },
            ) {
                FlowFeedFooter(
                    videoCount = videos.size,
                    onRefresh = onRefresh,
                )
            }
        }
    }
}

// A row-layout card and a stacked one have different trees, so each gets its own reuse pool.
private enum class HomeContentType { VideoRow, VideoStacked, ContinueWatching, Shorts, Posts, LoadingMore, LoadMoreFailed, EndFooter }
