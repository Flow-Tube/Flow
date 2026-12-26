package io.github.aedev.flow.ui.components.shared.savedcomments

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.comments.SavedComment
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.data.comments.toComment
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.ui.components.shared.quickactions.sharedQuickActionsViewModel

/**
 * The comments kept on this device under one video, Short or post, and what a comment's thumb does with
 * them. [saved] is null until it has been read.
 */
@Immutable
class CommentSaves(
    val saved: List<SavedComment>?,
    val onToggle: (Comment) -> Unit,
) {
    private val ids = saved.orEmpty().mapTo(HashSet()) { it.id }

    fun isSaved(commentId: String): Boolean = commentId in ids
}

/** [target] is read when a comment is saved, so it can carry details that loaded after the comments. */
@Composable
fun rememberCommentSaves(
    targetId: String,
    target: () -> SavedCommentTarget,
): CommentSaves {
    val viewModel = sharedCommentSavesViewModel()
    val quickActions = sharedQuickActionsViewModel()
    val savedOnDevice = stringResource(R.string.comment_saved_on_device)
    val currentTarget by rememberUpdatedState(target)
    val flow = remember(viewModel, targetId) { viewModel.savedFor(targetId) }
    val saved by flow.collectAsStateWithLifecycle(initialValue = null)
    return remember(saved, viewModel, quickActions, savedOnDevice) {
        CommentSaves(saved) { comment ->
            viewModel.toggle(comment, currentTarget()) { quickActions.announce(savedOnDevice) }
        }
    }
}

/** Runs [onOpen] once when the Saved comments page has asked for the comments of [targetId], now on screen. */
@Composable
fun OpenOnSavedCommentsEffect(
    targetId: String?,
    onOpen: () -> Unit,
) {
    val viewModel = sharedCommentSavesViewModel()
    val requested by viewModel.openTarget.collectAsStateWithLifecycle()
    val currentOnOpen by rememberUpdatedState(onOpen)
    LaunchedEffect(requested, targetId) {
        if (requested == null || requested != targetId) return@LaunchedEffect
        viewModel.onOpenedOnSaved()
        currentOnOpen()
    }
}

/**
 * What the Saved chip lists while it is [selected]: the saved comments, as YouTube just sent them where
 * [loaded] has them, which brings their links and replies. One that is unsaved here stays in place until
 * the chip is left, so a mistaken tap can be taken back.
 */
@Composable
fun rememberSavedCommentRows(
    saves: CommentSaves?,
    selected: Boolean,
    loaded: List<Comment>,
): List<Comment> {
    val kept = remember(selected) { SavedCommentRows() }
    return remember(kept, saves, loaded) {
        if (selected) savedCommentRows(kept.with(saves?.saved.orEmpty()), loaded) else emptyList()
    }
}

/** The rows seen since the chip was opened, in the order they first appeared. */
internal class SavedCommentRows {
    private val rows = LinkedHashMap<String, SavedComment>()

    fun with(saved: List<SavedComment>): List<SavedComment> {
        saved.forEach { rows[it.id] = it }
        return rows.values.toList()
    }
}

internal fun savedCommentRows(
    saved: List<SavedComment>,
    loaded: List<Comment>,
): List<Comment> {
    if (saved.isEmpty()) return emptyList()
    val live = HashMap<String, Comment>()
    loaded.forEach { comment ->
        live[comment.id] = comment
        comment.replies.forEach { reply -> live.putIfAbsent(reply.id, reply) }
    }
    return saved.map { live[it.id] ?: it.toComment() }
}
