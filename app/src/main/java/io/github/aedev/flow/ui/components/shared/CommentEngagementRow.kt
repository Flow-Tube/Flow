package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.ui.components.shared.savedcomments.CommentSaves
import io.github.aedev.flow.ui.theme.extendedColors
import io.github.aedev.flow.utils.formatLikeCount

private val CreatorHeartAvatarSize = 18.dp
private val CreatorHeartBadgeSize = 10.dp
private val LikeButtonSize = 32.dp
private const val EXACT_COUNT_LIMIT = 1_000
private val HeartGap = 14.dp
private val SaveTogglePadding = 8.dp

/**
 * The like count, and the heart the creator left on this comment. With [saves] the thumb keeps the
 * comment on this device; the count stays YouTube's own, since YouTube is never told.
 *
 * A signed-in session that sent the comment's own tokens ([LocalCommentActions]) turns the thumb into a like
 * toggle and adds Reply; otherwise thumbs-down and reply stay out, as decoration with no action.
 *
 * [creatorAvatar] stands in when YouTube sent no avatar with this heart, which it does for replies.
 */
@Composable
internal fun CommentEngagementRow(
    comment: Comment,
    modifier: Modifier = Modifier,
    creatorAvatar: String? = null,
    saves: CommentSaves? = null,
) {
    val actions = LocalCommentActions.current
    val canLike = actions != null && comment.likeAction != null && comment.unlikeAction != null
    var liked by remember(comment.id, comment.isLiked) { mutableStateOf(comment.isLiked) }
    val canHeart = actions != null && comment.heartAction != null && comment.unheartAction != null
    var hearted by remember(comment.id, comment.isHearted) { mutableStateOf(comment.isHearted) }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (canLike) {
            IconToggleButton(
                checked = liked,
                onCheckedChange = { wanted ->
                    liked = wanted
                    actions.setLiked(comment, wanted) { done -> if (!done) liked = !wanted }
                },
                modifier = Modifier.size(LikeButtonSize),
            ) {
                Icon(
                    imageVector = if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                    contentDescription = stringResource(if (liked) R.string.unlike else R.string.like),
                    modifier = Modifier.size(16.dp),
                )
            }
            likeCountShown(comment, liked)?.let { count ->
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = count,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (saves == null) {
            CommentLikes(comment = comment, saved = false, iconDescription = stringResource(R.string.like))
        } else {
            CommentSaveToggle(comment = comment, saves = saves)
        }
        if (canHeart) {
            Spacer(modifier = Modifier.width(6.dp))
            IconToggleButton(
                checked = hearted,
                onCheckedChange = { wanted ->
                    hearted = wanted
                    actions.setHearted(comment, wanted)
                },
                modifier = Modifier.size(LikeButtonSize),
            ) {
                if (hearted) {
                    CreatorHeart(
                        avatarUrl = comment.creatorHeartThumbnail ?: creatorAvatar,
                        description = stringResource(R.string.auth_comment_unheart),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(R.string.auth_comment_heart),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        } else if (comment.isHearted) {
            Spacer(modifier = Modifier.width(if (canLike || saves == null) HeartGap else HeartGap - SaveTogglePadding))
            CreatorHeart(
                avatarUrl = comment.creatorHeartThumbnail ?: creatorAvatar,
                description = comment.heartedByText ?: stringResource(R.string.comment_hearted_by_creator),
            )
        }
        if (actions != null && comment.replyParams != null) {
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = { actions.reply(comment) }) {
                Text(text = stringResource(R.string.reply), style = MaterialTheme.typography.labelMedium)
            }
        }
        if (actions != null && comment.menuActions.isNotEmpty()) {
            CommentMenuButton(comment = comment, onRun = { actions.runMenu(comment, it) })
        }
    }
}

/**
 * The like count, moved by one while the viewer's own like differs from what YouTube sent. A shortened count
 * such as "1.2K" stays as it is: one like does not change it.
 */
private fun likeCountShown(
    comment: Comment,
    liked: Boolean,
): String? {
    val sent = comment.likeCountText.takeIf { it.isNotBlank() } ?: comment.likeCount.takeIf { it > 0 }?.let(::formatLikeCount)
    if (liked == comment.isLiked || comment.likeCount >= EXACT_COUNT_LIMIT) return sent
    return (comment.likeCount + if (liked) 1 else -1).takeIf { it > 0 }?.let(::formatLikeCount)
}

/** The thumb and its count as one switch, drawn where the plain pair sits: its padding reaches back over the start edge. */
@Composable
private fun CommentSaveToggle(
    comment: Comment,
    saves: CommentSaves,
) {
    val haptics = LocalHapticFeedback.current
    val saved = saves.isSaved(comment.id)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .offset(x = -SaveTogglePadding)
                .clip(CircleShape)
                .toggleable(value = saved, role = Role.Checkbox) { save ->
                    haptics.performHapticFeedback(if (save) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    saves.onToggle(comment)
                }.padding(horizontal = SaveTogglePadding, vertical = 6.dp),
    ) {
        CommentLikes(comment = comment, saved = saved, iconDescription = stringResource(R.string.save_comment))
    }
}

@Composable
private fun RowScope.CommentLikes(
    comment: Comment,
    saved: Boolean,
    iconDescription: String,
) {
    Icon(
        imageVector = if (saved) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
        contentDescription = iconDescription,
        tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
    )
    val likeText = comment.likeCountText.takeIf { it.isNotBlank() } ?: comment.likeCount.takeIf { it > 0 }?.let(::formatLikeCount)
    if (likeText != null) {
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = likeText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The creator's avatar with a heart on its corner, or the heart alone when no avatar is known. */
@Composable
private fun CreatorHeart(
    avatarUrl: String?,
    description: String,
) {
    if (avatarUrl.isNullOrBlank()) {
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = description,
            tint = MaterialTheme.extendedColors.creatorHeart,
            modifier = Modifier.size(14.dp),
        )
        return
    }
    Box(modifier = Modifier.semantics { contentDescription = description }) {
        ChannelAvatarImage(
            url = avatarUrl,
            contentDescription = null,
            modifier = Modifier.size(CreatorHeartAvatarSize).clip(CircleShape),
        )
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = null,
            tint = MaterialTheme.extendedColors.creatorHeart,
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(CreatorHeartBadgeSize),
        )
    }
}
