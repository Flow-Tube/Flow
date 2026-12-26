package io.github.aedev.flow.ui.components.videoplayer.controls

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.theme.PlayerScrimAffordance
import io.github.aedev.flow.ui.theme.PlayerScrimContent

private val ActionRowHeight = 48.dp
private val ActionRowIconSize = 24.dp

/**
 * The fullscreen action pill under the seek bar: icon-only buttons placed flush, wrapped to their
 * content. Like and dislike show their state by a filled icon, never by a count.
 */
@Composable
internal fun PlayerActionRow(
    likeState: String?,
    isSaved: Boolean,
    showComments: Boolean,
    showLiveChat: Boolean,
    actions: PlayerControlActions,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val isLiked = likeState == LIKED
    val isDisliked = likeState == DISLIKED
    Surface(
        color = PlayerScrimAffordance,
        contentColor = PlayerScrimContent,
        shape = CircleShape,
        modifier = modifier.height(ActionRowHeight),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ActionRowToggle(
                checked = isLiked,
                onCheckedChange = { checked ->
                    haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    actions.onLikeClick()
                },
                icon = if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                contentDescription = stringResource(R.string.like),
            )
            ActionRowToggle(
                checked = isDisliked,
                onCheckedChange = { checked ->
                    haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    actions.onDislikeClick()
                },
                icon = if (isDisliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                contentDescription = stringResource(R.string.player_action_dislike),
            )
            if (showComments) {
                ActionRowButton(
                    onClick = actions.onCommentsClick,
                    icon = Icons.Outlined.ChatBubbleOutline,
                    contentDescription = stringResource(R.string.comments),
                )
            }
            if (showLiveChat) {
                ActionRowButton(
                    onClick = actions.onLiveChatClick,
                    icon = Icons.Outlined.Forum,
                    contentDescription = stringResource(R.string.live_chat),
                )
            }
            ActionRowButton(
                onClick = actions.onSaveClick,
                icon = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                contentDescription = stringResource(if (isSaved) R.string.saved else R.string.save),
            )
            ActionRowButton(
                onClick = actions.onShareClick,
                icon = Icons.Outlined.Share,
                contentDescription = stringResource(R.string.share),
            )
        }
    }
}

@Composable
private fun ActionRowToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector,
    contentDescription: String,
) {
    IconToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors =
            IconButtonDefaults.iconToggleButtonColors(
                contentColor = PlayerScrimContent,
                checkedContentColor = PlayerScrimContent,
            ),
        shape = CircleShape,
        modifier = Modifier.size(ActionRowHeight),
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, modifier = Modifier.size(ActionRowIconSize))
    }
}

@Composable
private fun ActionRowButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
) {
    val haptics = LocalHapticFeedback.current
    IconButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            onClick()
        },
        colors = IconButtonDefaults.iconButtonColors(contentColor = PlayerScrimContent),
        shape = CircleShape,
        modifier = Modifier.size(ActionRowHeight),
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, modifier = Modifier.size(ActionRowIconSize))
    }
}

private const val LIKED = "LIKED"
private const val DISLIKED = "DISLIKED"
