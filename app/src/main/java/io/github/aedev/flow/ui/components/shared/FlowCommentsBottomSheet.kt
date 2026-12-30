package io.github.aedev.flow.ui.components.shared

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentMenuKind
import io.github.aedev.flow.innertube.pages.VideoCommentSort
import io.github.aedev.flow.ui.components.shared.FlowBottomSheet
import io.github.aedev.flow.ui.components.shared.defaultSheetExpandedHeight
import io.github.aedev.flow.ui.components.shared.rememberFlowBottomSheetState
import io.github.aedev.flow.ui.components.shared.savedcomments.CommentSaves
import kotlinx.coroutines.launch

@Composable
fun FlowCommentsBottomSheet(
    comments: List<Comment>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onLoadReplies: (Comment) -> Unit,
    onLoadMoreReplies: (Comment) -> Unit,
    onSeekMs: (Long) -> Unit = {},
    onFilterChanged: (CommentSortFilter) -> Unit = {},
    selectedFilter: CommentSortFilter = CommentSortFilter.TOP,
    sortOptions: List<VideoCommentSort> = emptyList(),
    sortNote: String? = null,
    totalText: String? = null,
    artworkUrl: String? = null,
    showTimed: Boolean = false,
    timedFollow: CommentsTimedFollow? = null,
    isLoadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    hasMore: Boolean = false,
    onAuthorClick: (String) -> Unit = {},
    onAvatarClick: (String) -> Unit = {},
    expandedHeight: Dp? = null,
    collapsedHeight: Dp = 0.dp,
    onSheetProgressChange: (Float) -> Unit = {},
    dismissOnOutsideTap: Boolean = false,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    threadState: CommentThreadState? = null,
    isDisabled: Boolean = false,
    saves: CommentSaves? = null,
    videoId: String? = null,
    positionMs: (() -> Long)? = null,
    onWriting: (Boolean) -> Unit = {},
    accountViewModel: CommentAccountViewModel = hiltViewModel(),
) {
    val sheetState = rememberFlowBottomSheetState()
    val tint = rememberMediaArtworkTint(artworkUrl)
    val account = accountViewModel.account
    val canComment = account?.canComment?.collectAsStateWithLifecycle()?.value == true
    var replyTo by remember(videoId) { mutableStateOf<Comment?>(null) }
    var editing by remember(videoId) { mutableStateOf<Comment?>(null) }
    val actions =
        remember(accountViewModel, canComment) {
            CommentActions(
                setLiked = accountViewModel::setLiked,
                reply = {
                    editing = null
                    replyTo = it
                },
                setHearted = accountViewModel::setHearted,
                runMenu = { comment, action ->
                    if (action.kind == CommentMenuKind.EDIT) {
                        replyTo = null
                        editing = comment
                    } else {
                        accountViewModel.runMenu(comment, action)
                    }
                },
            ).takeIf { canComment }
        }
    val edits by accountViewModel.edits.collectAsStateWithLifecycle()
    val threads = threadState ?: rememberCommentThreadState(selectedFilter)
    val latestComments by rememberUpdatedState(comments)
    val latestOnWriting by rememberUpdatedState(onWriting)
    val latestOnLoadReplies by rememberUpdatedState(onLoadReplies)
    val scope = rememberCoroutineScope()
    val listed = selectedFilter != CommentSortFilter.SAVED && selectedFilter != CommentSortFilter.TIMED
    val shownComments =
        remember(comments, edits, videoId, listed) {
            val posted = if (listed) edits.posted.filter { it.videoId == videoId } else emptyList()
            comments.withPosted(posted).withEdits(edits)
        }
    val search =
        rememberCommentSearch(
            key = videoId,
            filter = selectedFilter,
            source = SearchedComments(shownComments, hasMore, isLoadingMore, onLoadMore),
        )
    val found = remember(search, search.terms, shownComments) { search.filter(shownComments) }
    LaunchedEffect(search, search.terms) {
        if (!search.isSearching) return@LaunchedEffect
        listState.scrollToItem(0)
        search.foundInReplies(shownComments).forEach { if (!threads.isRepliesOpen(it.id)) threads.toggleReplies(it.id) }
    }
    val composerEvents =
        remember(accountViewModel, threads, listState, scope) {
            CommentComposerEvents(
                onDone = {
                    replyTo = null
                    editing = null
                },
                onPosted = { posted ->
                    accountViewModel.addPosted(posted)
                    val parentId = posted.replyToId
                    if (parentId == null) {
                        scope.launch { listState.animateScrollToItem(0) }
                    } else {
                        val parent = latestComments.firstOrNull { it.id == parentId }
                        if (parent != null && parent.replies.isEmpty() && parent.continuationToken != null) latestOnLoadReplies(parent)
                        if (!threads.isRepliesOpen(parentId)) threads.toggleReplies(parentId)
                    }
                },
                onEdited = accountViewModel::setText,
                onWriting = { latestOnWriting(it) },
            )
        }
    val context = LocalContext.current
    LaunchedEffect(accountViewModel) {
        accountViewModel.refused.collect {
            Toast.makeText(context, R.string.auth_comment_action_failed, Toast.LENGTH_SHORT).show()
        }
    }

    FlowBottomSheet(
        onDismiss = onDismiss,
        modifier = modifier,
        state = sheetState,
        expandedHeight = expandedHeight ?: defaultSheetExpandedHeight(),
        collapsedHeight = collapsedHeight,
        dismissOnOutsideTap = dismissOnOutsideTap,
        shape = RectangleShape,
        containerColor = MaterialTheme.colorScheme.surface,
        onProgressChange = onSheetProgressChange,
        header = { dragModifier ->
            CommentsSheetHeader(
                selectedFilter = selectedFilter,
                sortOptions = sortOptions,
                sortNote = sortNote,
                totalText = totalText?.adjustedTotal(comments, shownComments),
                showTimed = showTimed,
                timedFollow = timedFollow,
                onFilterChanged = onFilterChanged,
                onClose = { sheetState.dismiss() },
                dragModifier = dragModifier,
                saves = saves,
                search = search.takeIf { it.isOpen || (!isLoading && shownComments.isNotEmpty()) },
                foundCount = found.size,
                loadedCount = shownComments.size,
            )
        },
    ) {
        CompositionLocalProvider(LocalCommentActions provides actions, LocalCommentSearchTerms provides search.terms) {
            FlowCommentsList(
                comments = found,
                isLoading = isLoading,
                listState = listState,
                selectedFilter = selectedFilter,
                onSeekMs = onSeekMs,
                onLoadReplies = onLoadReplies,
                onLoadMoreReplies = onLoadMoreReplies,
                onAuthorClick = onAuthorClick,
                onAvatarClick = onAvatarClick,
                isLoadingMore = isLoadingMore,
                onLoadMore = onLoadMore,
                hasMore = hasMore,
                tint = tint,
                timedFollow = timedFollow,
                threadState = threads,
                isDisabled = isDisabled,
                saves = saves,
                search = search.takeIf { it.isSearching },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
            )
        }
        if (canComment && account != null && videoId != null && !isDisabled) {
            account.Composer(
                target = CommentComposerTarget(videoId, replyTo, editing, positionMs),
                events = composerEvents,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
