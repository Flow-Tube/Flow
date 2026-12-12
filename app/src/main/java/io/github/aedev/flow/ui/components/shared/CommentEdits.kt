package io.github.aedev.flow.ui.components.shared

import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentMenuKind

/**
 * What the viewer changed on the comments since they were read: shown at once, since YouTube applies a pin, a heart or
 * a delete without sending the list again.
 */
data class CommentEdits(
    val removed: Set<String> = emptySet(),
    val hiddenAuthors: Set<String> = emptySet(),
    val pinned: String? = null,
    val unpinned: Set<String> = emptySet(),
    val hearted: Map<String, Boolean> = emptyMap(),
) {
    fun after(
        comment: Comment,
        kind: CommentMenuKind,
    ): CommentEdits =
        when (kind) {
            CommentMenuKind.PIN -> copy(pinned = comment.id, unpinned = unpinned - comment.id)
            CommentMenuKind.UNPIN -> copy(pinned = pinned.takeIf { it != comment.id }, unpinned = unpinned + comment.id)
            CommentMenuKind.DELETE -> copy(removed = removed + comment.id)
            CommentMenuKind.HIDE_AUTHOR -> copy(hiddenAuthors = hiddenAuthors + comment.authorChannelId.ifBlank { return this })
            CommentMenuKind.OTHER -> this
        }
}

/** [comments] as the viewer's edits leave them: a newly pinned comment moves to the top and the old pin drops. */
fun List<Comment>.withEdits(edits: CommentEdits): List<Comment> {
    if (edits == CommentEdits()) return this
    val shown = mapNotNull { it.edited(edits) }
    val pinned = edits.pinned ?: return shown
    val index = shown.indexOfFirst { it.id == pinned }
    if (index <= 0) return shown
    return listOf(shown[index]) + shown.filterIndexed { i, _ -> i != index }
}

private fun Comment.edited(edits: CommentEdits): Comment? {
    if (id in edits.removed || authorChannelId in edits.hiddenAuthors) return null
    val pinnedNow =
        when {
            id == edits.pinned -> true
            id in edits.unpinned || edits.pinned != null -> false
            else -> isPinned
        }
    val pinKinds = if (pinnedNow) setOf(CommentMenuKind.PIN) else setOf(CommentMenuKind.UNPIN)
    return copy(
        isPinned = pinnedNow,
        pinnedByText = pinnedByText.takeIf { pinnedNow },
        isHearted = edits.hearted[id] ?: isHearted,
        menuActions = if (pinnedNow == isPinned) menuActions else menuActions.filterNot { it.kind in pinKinds },
        replies = replies.mapNotNull { it.edited(edits) },
    )
}
