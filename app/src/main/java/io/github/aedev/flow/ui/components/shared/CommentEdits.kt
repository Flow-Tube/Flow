package io.github.aedev.flow.ui.components.shared

import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentMenuKind
import io.github.aedev.flow.data.model.RichText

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
    val rewritten: Map<String, CommentText> = emptyMap(),
    val posted: List<PostedComment> = emptyList(),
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
            CommentMenuKind.EDIT, CommentMenuKind.OTHER -> this
        }
}

data class CommentText(
    val text: String,
    val richText: RichText?,
)

/** A comment the viewer wrote on [videoId], or a reply to [replyToId]. */
data class PostedComment(
    val videoId: String,
    val replyToId: String?,
    val comment: Comment,
)

/**
 * These comments with what the viewer [posted] and YouTube's list does not hold yet: a comment first, under the pinned
 * one, and a reply last in its thread. A thread whose replies are not loaded only counts the reply, so opening it still
 * loads them all.
 */
fun List<Comment>.withPosted(posted: List<PostedComment>): List<Comment> {
    if (posted.isEmpty()) return this
    val listed = mapTo(HashSet()) { it.id }
    val comments = posted.filter { it.replyToId == null && it.comment.id !in listed }.map { it.comment }.asReversed()
    val pinned = takeWhile { it.isPinned }
    return (pinned + comments + drop(pinned.size)).map { it.withReplies(posted) }
}

private fun Comment.withReplies(posted: List<PostedComment>): Comment {
    val known = replies.mapTo(HashSet()) { it.id }
    val added = posted.filter { it.replyToId == id && it.comment.id !in known }.map { it.comment }
    if (added.isEmpty()) return this
    val unloaded = replies.isEmpty() && continuationToken != null
    return copy(replies = if (unloaded) replies else replies + added, replyCount = maxOf(replyCount, replies.size) + added.size)
}

/** This total, moved by what the viewer added or removed; one YouTube shortened, such as "1.2K", stays as it is. */
fun String.adjustedTotal(
    read: List<Comment>,
    shown: List<Comment>,
): String {
    val total = toIntOrNull() ?: return this
    return (total + shown.withRepliesCount() - read.withRepliesCount()).coerceAtLeast(0).toString()
}

private fun List<Comment>.withRepliesCount(): Int = sumOf { 1 + maxOf(it.replyCount, it.replies.size) }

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
    val keptReplies = replies.mapNotNull { it.edited(edits) }
    return copy(
        isPinned = pinnedNow,
        pinnedByText = pinnedByText.takeIf { pinnedNow },
        isHearted = edits.hearted[id] ?: isHearted,
        text = edits.rewritten[id]?.text ?: text,
        richText = if (id in edits.rewritten) edits.rewritten.getValue(id).richText else richText,
        menuActions =
            menuActions
                .filterNot { pinnedNow != isPinned && it.kind in pinKinds }
                .map { action -> edits.rewritten[id]?.let { new -> action.copy(edit = action.edit?.copy(text = new.text)) } ?: action },
        replies = keptReplies,
        replyCount = maxOf(replyCount, replies.size) - (replies.size - keptReplies.size),
    )
}
