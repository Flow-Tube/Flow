package io.github.aedev.flow.ui.screens.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.innertube.YouTube.SearchFilter
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.YTItem
import io.github.aedev.flow.innertube.pages.SearchSummary
import io.github.aedev.flow.innertube.pages.SearchSummaryKind
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.music.card.TopResultCard
import io.github.aedev.flow.ui.components.music.header.MusicSectionAction
import io.github.aedev.flow.ui.components.music.header.MusicSectionHeader
import io.github.aedev.flow.ui.components.music.item.MusicCollectionRow
import io.github.aedev.flow.ui.components.music.item.MusicVideoCard
import io.github.aedev.flow.ui.components.music.search.searchSummaryTitle
import io.github.aedev.flow.ui.components.music.section.MusicShelf
import io.github.aedev.flow.ui.components.shared.FlowFeedProgress
import io.github.aedev.flow.ui.theme.Dimensions

private val VideoGridMinCellWidth = 160.dp

/** What a search result row or card can do; the body owns navigation and playback. */
internal class MusicSearchResultActions(
    val open: (YTItem) -> Unit,
    val menuFor: (YTItem) -> (() -> Unit)?,
    val isDownloaded: (YTItem) -> Boolean,
    val onTopResultAction: (item: YTItem, primary: Boolean) -> Unit,
    val onShowAll: (SearchFilter) -> Unit,
    val onLoadMore: () -> Unit,
)

/** The All tab: the top result, then each group YouTube sent, with videos as a 16:9 shelf. */
@Composable
internal fun MusicSearchSummaryList(
    summaries: List<SearchSummary>,
    hasContinuation: Boolean,
    isMoreLoading: Boolean,
    actions: MusicSearchResultActions,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = flowBottomContentPadding()),
    ) {
        summaries.forEachIndexed { index, summary ->
            if (summary.kind == SearchSummaryKind.VIDEOS) {
                item(key = "summary_videos_$index") {
                    SearchVideoShelf(summary, actions)
                }
                return@forEachIndexed
            }

            item(key = "summary_header_$index") {
                MusicSectionHeader(
                    title = searchSummaryTitle(summary),
                    action = summary.kind.filter()?.let { filter -> MusicSectionAction.SeeAll { actions.onShowAll(filter) } },
                )
            }

            val isTopResult = summary.kind == SearchSummaryKind.TOP_RESULT
            if (isTopResult) {
                val topItem = summary.items.first()
                item(key = "top_result") {
                    TopResultCard(
                        item = topItem,
                        onClick = { actions.open(topItem) },
                        onPrimaryActionClick = { actions.onTopResultAction(topItem, true) },
                        onSecondaryActionClick = { actions.onTopResultAction(topItem, false) },
                        onLongClick = actions.menuFor(topItem),
                        onMenuClick = actions.menuFor(topItem),
                    )
                }
            }

            items(
                items = if (isTopResult) summary.items.drop(1) else summary.items,
                key = { it.stableLazyKey("summary_${summary.kind}_${summary.title}") },
            ) { item ->
                SearchResultRow(item, actions)
            }
        }
        continuationItem(hasContinuation, isMoreLoading, actions.onLoadMore)
    }
}

/** A filter tab other than Videos: one row per result, paging on as the end comes into view. */
@Composable
internal fun MusicSearchFilteredList(
    results: List<YTItem>,
    hasContinuation: Boolean,
    isMoreLoading: Boolean,
    actions: MusicSearchResultActions,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = flowBottomContentPadding()),
    ) {
        items(results, key = { it.stableLazyKey("filtered") }) { item ->
            SearchResultRow(item, actions)
        }
        continuationItem(hasContinuation, isMoreLoading, actions.onLoadMore)
    }
}

/** The Videos tab: 16:9 video cards in a grid, two across on a phone. */
@Composable
internal fun MusicSearchVideoGrid(
    results: List<YTItem>,
    hasContinuation: Boolean,
    isMoreLoading: Boolean,
    actions: MusicSearchResultActions,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(VideoGridMinCellWidth),
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = Dimensions.ContentPaddingHorizontal,
                end = Dimensions.ContentPaddingHorizontal,
                top = Dimensions.ContentPaddingVertical,
                bottom = flowBottomContentPadding(),
            ),
        horizontalArrangement = Arrangement.spacedBy(Dimensions.ItemSpacing),
        verticalArrangement = Arrangement.spacedBy(Dimensions.SectionSpacing),
    ) {
        items(results, key = { it.stableLazyKey("filtered") }) { item ->
            if (item is SongItem) {
                SearchVideoCard(item, actions, fillMaxWidth = true)
            } else {
                MusicCollectionRow(
                    item = item,
                    onClick = { actions.open(item) },
                    onMenuClick = actions.menuFor(item),
                    onLongClick = actions.menuFor(item),
                )
            }
        }
        if (hasContinuation) {
            item(key = "continuation", span = { GridItemSpan(maxLineSpan) }) {
                LaunchedEffect(Unit) { actions.onLoadMore() }
                if (isMoreLoading) {
                    FlowFeedProgress()
                }
            }
        }
    }
}

@Composable
private fun SearchVideoShelf(
    summary: SearchSummary,
    actions: MusicSearchResultActions,
) {
    val videos = remember(summary.items) { summary.items.filterIsInstance<SongItem>() }
    MusicShelf(
        title = searchSummaryTitle(summary),
        items = videos,
        key = { it.stableLazyKey("summary_videos") },
        action = MusicSectionAction.SeeAll { actions.onShowAll(SearchFilter.FILTER_VIDEO) },
    ) { video ->
        SearchVideoCard(video, actions, fillMaxWidth = false)
    }
}

@Composable
private fun SearchVideoCard(
    video: SongItem,
    actions: MusicSearchResultActions,
    fillMaxWidth: Boolean,
) {
    val artists = video.artists.joinToString { it.name }
    MusicVideoCard(
        title = video.title,
        subtitle =
            video.viewCountText?.let { stringResource(R.string.subtitle_with_detail_template, artists, it) } ?: artists,
        thumbnailUrl = video.thumbnail,
        mediaId = video.id,
        durationSeconds = video.duration,
        fillMaxWidth = fillMaxWidth,
        isDownloaded = actions.isDownloaded(video),
        onClick = { actions.open(video) },
        onLongClick = actions.menuFor(video),
    )
}

@Composable
private fun SearchResultRow(
    item: YTItem,
    actions: MusicSearchResultActions,
) {
    MusicCollectionRow(
        showPlayCount = true,
        item = item,
        onClick = { actions.open(item) },
        onMenuClick = actions.menuFor(item),
        onLongClick = actions.menuFor(item),
        isDownloaded = actions.isDownloaded(item),
    )
}

private fun LazyListScope.continuationItem(
    hasContinuation: Boolean,
    isMoreLoading: Boolean,
    onLoadMore: () -> Unit,
) {
    if (!hasContinuation) return
    item(key = "continuation") {
        LaunchedEffect(Unit) { onLoadMore() }
        if (isMoreLoading) {
            FlowFeedProgress()
        }
    }
}

/** The chip that lists more of a group. Playlists come from two chips, so their group has no single one. */
private fun SearchSummaryKind.filter(): SearchFilter? =
    when (this) {
        SearchSummaryKind.SONGS -> SearchFilter.FILTER_SONG
        SearchSummaryKind.VIDEOS -> SearchFilter.FILTER_VIDEO
        SearchSummaryKind.EPISODES -> SearchFilter.FILTER_EPISODE
        SearchSummaryKind.PODCASTS -> SearchFilter.FILTER_PODCAST
        SearchSummaryKind.ALBUMS -> SearchFilter.FILTER_ALBUM
        SearchSummaryKind.ARTISTS -> SearchFilter.FILTER_ARTIST
        SearchSummaryKind.PROFILES -> SearchFilter.FILTER_PROFILE
        SearchSummaryKind.PLAYLISTS, SearchSummaryKind.TOP_RESULT, SearchSummaryKind.SHELF -> null
    }
