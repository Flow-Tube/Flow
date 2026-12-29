package io.github.aedev.flow.ui.screens.shorts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.data.comments.SavedCommentTargetKind
import io.github.aedev.flow.data.model.ShortVideo
import io.github.aedev.flow.ui.components.shared.CommentSortFilter
import io.github.aedev.flow.ui.components.shared.FlowCommentsBottomSheet
import io.github.aedev.flow.ui.components.shared.applyVideoCommentFilters
import io.github.aedev.flow.ui.components.shared.oldestCommentsNote
import io.github.aedev.flow.ui.components.shared.savedcomments.rememberCommentSaves
import io.github.aedev.flow.ui.components.shared.savedcomments.rememberSavedCommentRows
import io.github.aedev.flow.ui.components.shared.timedCommentOrders
import io.github.aedev.flow.ui.components.shared.videoCommentSortFor

/** The comments of the Short on screen. Each opening starts on [openOn], since the sheet leaves composition when closed. */
@Composable
internal fun ShortsCommentsSheet(
    short: ShortVideo,
    viewModel: ShortsViewModel,
    onAuthorClick: (String) -> Unit,
    expandedHeight: Dp?,
    onSheetProgressChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    openOn: CommentSortFilter = CommentSortFilter.TOP,
) {
    val comments by viewModel.commentsState.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingComments.collectAsStateWithLifecycle()
    val sortOptions by viewModel.commentSortOptions.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isLoadingMoreComments.collectAsStateWithLifecycle()
    val hasMore by viewModel.hasMoreComments.collectAsStateWithLifecycle()
    val totalText by viewModel.commentTotalText.collectAsStateWithLifecycle()
    val isDisabled by viewModel.commentsDisabled.collectAsStateWithLifecycle()
    val oldestCapped by viewModel.oldestCommentsCapped.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf(openOn) }
    val saves = rememberCommentSaves(short.id) { short.toSavedCommentTarget() }
    val savedRows = rememberSavedCommentRows(saves, filter == CommentSortFilter.SAVED, comments)
    val visibleComments =
        remember(comments, filter, savedRows) {
            if (filter == CommentSortFilter.SAVED) savedRows else applyVideoCommentFilters(comments, filter)
        }

    FlowCommentsBottomSheet(
        videoId = short.id,
        comments = visibleComments,
        isLoading = isLoading,
        selectedFilter = filter,
        sortOptions = sortOptions,
        sortNote = oldestCommentsNote(filter, oldestCapped, comments.size),
        totalText = totalText,
        showTimed = true,
        onFilterChanged = { picked ->
            filter = picked
            val order = videoCommentSortFor(sortOptions, picked)
            when (picked) {
                CommentSortFilter.SAVED -> Unit
                CommentSortFilter.TIMED -> viewModel.selectTimedComments(short.id, timedCommentOrders(sortOptions))
                CommentSortFilter.OLDEST -> order?.let { viewModel.selectOldestComments(short.id, it) }
                CommentSortFilter.TOP, CommentSortFilter.NEWEST -> order?.let { viewModel.selectCommentSort(short.id, it) }
            }
        },
        isLoadingMore = isLoadingMore,
        hasMore = hasMore,
        onLoadMore = { viewModel.loadMoreComments(short.id) },
        onLoadReplies = { viewModel.loadCommentReplies(short.id, it) },
        onLoadMoreReplies = { viewModel.loadMoreCommentReplies(short.id, it) },
        onAuthorClick = onAuthorClick,
        expandedHeight = expandedHeight,
        onSheetProgressChange = onSheetProgressChange,
        dismissOnOutsideTap = true,
        onDismiss = onDismiss,
        isDisabled = isDisabled,
        saves = saves,
    )
}

private fun ShortVideo.toSavedCommentTarget(): SavedCommentTarget =
    SavedCommentTarget(
        id = id,
        kind = SavedCommentTargetKind.Short,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = (durationMs / 1000L).toInt(),
    )
