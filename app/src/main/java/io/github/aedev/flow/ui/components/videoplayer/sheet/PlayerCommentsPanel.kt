package io.github.aedev.flow.ui.components.videoplayer.sheet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.innertube.pages.VideoCommentSort
import io.github.aedev.flow.ui.components.shared.CommentSortChips
import io.github.aedev.flow.ui.components.shared.CommentSortFilter
import io.github.aedev.flow.ui.components.shared.CommentThreadState
import io.github.aedev.flow.ui.components.shared.CommentsTimedFollow
import io.github.aedev.flow.ui.components.shared.CommentsTimedFollowRow
import io.github.aedev.flow.ui.components.shared.FlowCommentsList
import io.github.aedev.flow.ui.components.shared.FlowSheetHeader
import io.github.aedev.flow.ui.components.shared.rememberMediaArtworkTint
import io.github.aedev.flow.ui.components.shared.savedcomments.CommentSaves

internal val PlayerPanelHeaderPadding = PaddingValues(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)

/**
 * Comments rendered as an inline panel rather than a modal sheet, so the video stays visible.
 * Shared by the fullscreen side drawer and the tablet landscape split layout.
 */
@Composable
fun PlayerCommentsPanel(
    comments: List<Comment>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    selectedFilter: CommentSortFilter,
    onFilterChanged: (CommentSortFilter) -> Unit,
    onSeekMs: (Long) -> Unit,
    onLoadReplies: (Comment) -> Unit,
    onLoadMoreReplies: (Comment) -> Unit,
    onAuthorClick: (String) -> Unit,
    onLoadMore: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    totalText: String? = null,
    artworkUrl: String? = null,
    sortOptions: List<VideoCommentSort> = emptyList(),
    sortNote: String? = null,
    showTimed: Boolean = false,
    timedFollow: CommentsTimedFollow? = null,
    listState: LazyListState = rememberLazyListState(),
    threadState: CommentThreadState? = null,
    isDisabled: Boolean = false,
    saves: CommentSaves? = null,
) {
    val tint = rememberMediaArtworkTint(artworkUrl)

    Column(modifier.fillMaxSize()) {
        FlowSheetHeader(
            title = stringResource(R.string.comments),
            onClose = onClose,
            subtitle = totalText?.takeIf { it.isNotBlank() },
            contentPadding = PlayerPanelHeaderPadding,
            closeButtonSize = null,
            dividerAlpha = null,
            inSidePane = true,
        )
        CommentSortChips(
            selected = selectedFilter,
            onSelect = onFilterChanged,
            sortOptions = sortOptions,
            showTimed = showTimed,
            note = sortNote,
            saves = saves,
            modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
        )
        if (selectedFilter == CommentSortFilter.TIMED && timedFollow != null) {
            CommentsTimedFollowRow(timedFollow)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
        FlowCommentsList(
            comments = comments,
            isLoading = isLoading,
            listState = listState,
            selectedFilter = selectedFilter,
            onSeekMs = onSeekMs,
            onLoadReplies = onLoadReplies,
            onLoadMoreReplies = onLoadMoreReplies,
            onAuthorClick = onAuthorClick,
            onAvatarClick = {},
            isLoadingMore = isLoadingMore,
            onLoadMore = onLoadMore,
            hasMore = hasMore,
            tint = tint,
            timedFollow = timedFollow,
            threadState = threadState,
            isDisabled = isDisabled,
            saves = saves,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}
