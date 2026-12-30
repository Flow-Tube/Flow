package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.CommentProfileTap
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.model.Comment

/** How a commenter's name opens their channel, read once by the list the comments are in. */
@Composable
internal fun rememberCommentProfileTap(): CommentProfileTap {
    val context = LocalContext.current
    val setting = remember(context) { PlayerPreferences(context).commentProfileTap }
    return setting.collectAsStateWithLifecycle(initialValue = CommentProfileTap.TAP).value
}

/** "@handle ✓ · 3h ago", with the video creator's handle in a filled pill the way YouTube marks it. */
@Composable
internal fun CommentAuthorRow(
    comment: Comment,
    onAuthorClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    profileTap: CommentProfileTap = CommentProfileTap.TAP,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        val openChannel = Modifier.opensProfile(profileTap) { onAuthorClick(commentAuthorChannelRef(comment)) }
        if (comment.isCreator) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = CircleShape,
                modifier = Modifier.weight(1f, fill = false),
            ) {
                CommentAuthorHandle(
                    comment = comment,
                    modifier = openChannel.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        } else {
            CommentAuthorHandle(
                comment = comment,
                modifier = Modifier.weight(1f, fill = false).then(openChannel),
            )
        }
        Text(
            text = stringResource(R.string.metadata_separator),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = localizedCommentPublishedTime(comment.publishedTime),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** A remote and a screen reader have no double tap of their own, so their single action opens the channel too. */
@Composable
private fun Modifier.opensProfile(
    tap: CommentProfileTap,
    open: () -> Unit,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return when {
        tap == CommentProfileTap.OFF -> {
            this
        }

        tap == CommentProfileTap.TAP || LocalDpadNavigation.current -> {
            clickable(interactionSource = interactionSource, indication = ripple(), onClick = open)
        }

        else -> {
            semantics {
                onClick {
                    open()
                    true
                }
            }.combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onDoubleClick = open,
                onClick = {},
            )
        }
    }
}

@Composable
private fun CommentAuthorHandle(
    comment: Comment,
    modifier: Modifier = Modifier,
) {
    val color = if (comment.isCreator) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = formatAuthorName(comment.author),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (comment.isVerified || comment.isArtist) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.Verified,
                contentDescription = stringResource(R.string.verified),
                tint = color,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}
