package io.github.aedev.flow.ui.components.videoplayer.info

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.utils.formatViewCount

private val ActionSpacing = 8.dp
private val ActionIconSize = 18.dp
private val ActionIconSpacing = 6.dp
private val ActionContentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

/**
 * The action buttons under a video.
 *
 * Each one is a real Material 3 button rather than a tinted `Surface`, so it carries the shape
 * morph on press and the checked shape on a state it owns. The like/dislike pair is one connected
 * group: the two belong to a single choice, and the group draws the seam the hand-rolled divider
 * used to stand in for. [actions] is the list this video shows, already in the user's order.
 */
@Composable
internal fun VideoActionRow(
    actions: List<WatchAction>,
    likeState: String,
    likeCount: Long? = null,
    dislikeCount: Long?,
    onLikeClick: () -> Unit,
    onDislikeClick: () -> Unit,
    onShareClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onSaveClick: () -> Unit,
    onBackgroundPlayClick: () -> Unit,
    onCopyLinkClick: () -> Unit = {},
    onCopyLinkAtTimeClick: () -> Unit = {},
    isSaved: Boolean = false,
    isDownloaded: Boolean = false,
    onNoteClick: (() -> Unit)? = null,
    hasNote: Boolean = false,
    onReportAiClick: (() -> Unit)? = null,
    isWatched: Boolean = false,
    onWatchedClick: (() -> Unit)? = null,
    iconOnly: Boolean = false,
    likeOnly: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
) {
    // Keyed items keep the first visible button anchored, so a reordered row would open scrolled past its new first button.
    val listState = remember(actions) { LazyListState() }
    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(ActionSpacing),
        contentPadding = contentPadding,
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(actions, key = { it.name }) { action ->
            when (action) {
                WatchAction.LIKE_DISLIKE -> {
                    SegmentedLikeDislikeButton(
                        likeState = likeState,
                        likeCount = likeCount,
                        dislikeCount = dislikeCount,
                        onLikeClick = onLikeClick,
                        onDislikeClick = onDislikeClick,
                        showDislike = !likeOnly,
                    )
                }

                WatchAction.SAVE -> {
                    ActionToggle(
                        iconOnly = iconOnly,
                        icon = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        label = if (isSaved) stringResource(R.string.saved) else stringResource(R.string.save),
                        checked = isSaved,
                        onCheckedChange = onSaveClick,
                    )
                }

                WatchAction.DOWNLOAD -> {
                    ActionToggle(
                        iconOnly = iconOnly,
                        icon = if (isDownloaded) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                        label = if (isDownloaded) stringResource(R.string.downloaded) else stringResource(R.string.download),
                        checked = isDownloaded,
                        onCheckedChange = onDownloadClick,
                    )
                }

                WatchAction.NOTE -> {
                    onNoteClick?.let {
                        ActionToggle(
                            iconOnly = iconOnly,
                            icon = if (hasNote) Icons.Filled.StickyNote2 else Icons.Outlined.StickyNote2,
                            label = stringResource(if (hasNote) R.string.note_title else R.string.note_add),
                            checked = hasNote,
                            onCheckedChange = it,
                        )
                    }
                }

                WatchAction.WATCHED -> {
                    onWatchedClick?.let {
                        ActionToggle(
                            iconOnly = iconOnly,
                            icon = if (isWatched) Icons.Filled.Visibility else Icons.Outlined.Visibility,
                            label = stringResource(if (isWatched) R.string.player_action_watched else R.string.player_action_mark_watched),
                            checked = isWatched,
                            onCheckedChange = it,
                        )
                    }
                }

                WatchAction.BACKGROUND -> {
                    ActionButton(
                        iconOnly = iconOnly,
                        icon = Icons.Outlined.Headphones,
                        label = stringResource(R.string.player_action_background),
                        onClick = onBackgroundPlayClick,
                    )
                }

                WatchAction.SHARE -> {
                    ActionButton(
                        iconOnly = iconOnly,
                        icon = Icons.Outlined.Share,
                        label = stringResource(R.string.share),
                        onClick = onShareClick,
                    )
                }

                WatchAction.COPY_LINK -> {
                    ActionButton(
                        iconOnly = iconOnly,
                        icon = Icons.Outlined.Link,
                        label = stringResource(R.string.player_action_copy_link),
                        haptic = HapticFeedbackType.ContextClick,
                        onClick = onCopyLinkClick,
                    )
                }

                WatchAction.COPY_AT_TIME -> {
                    ActionButton(
                        iconOnly = iconOnly,
                        icon = Icons.Outlined.Timer,
                        label = stringResource(R.string.player_action_copy_link_at_time),
                        haptic = HapticFeedbackType.ContextClick,
                        onClick = onCopyLinkAtTimeClick,
                    )
                }

                WatchAction.REPORT_AI -> {
                    onReportAiClick?.let {
                        ActionButton(
                            iconOnly = iconOnly,
                            icon = Icons.Outlined.Flag,
                            label = stringResource(R.string.player_action_report_ai),
                            onClick = it,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SegmentedLikeDislikeButton(
    likeState: String,
    likeCount: Long? = null,
    dislikeCount: Long?,
    onLikeClick: () -> Unit,
    onDislikeClick: () -> Unit,
    showDislike: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val isLiked = likeState == LIKED
    val isDisliked = likeState == DISLIKED
    val likeText =
        when {
            likeCount != null && likeCount > 0 -> formatViewCount(likeCount)
            isLiked -> stringResource(R.string.liked)
            else -> stringResource(R.string.like)
        }

    androidx.compose.foundation.layout.Row(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        ToggleButton(
            checked = isLiked,
            onCheckedChange = {
                haptics.performHapticFeedback(if (isLiked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                onLikeClick()
            },
            shapes = if (showDislike) ButtonGroupDefaults.connectedLeadingButtonShapes() else actionToggleShapes(),
            colors = actionToggleColors(),
            contentPadding = ActionContentPadding,
        ) {
            Icon(
                imageVector = if (isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                contentDescription = stringResource(R.string.like),
                modifier = Modifier.size(ActionIconSize),
            )
            Spacer(modifier = Modifier.width(ActionIconSpacing))
            Text(text = likeText, style = MaterialTheme.typography.labelLarge)
        }

        if (!showDislike) return@Row
        ToggleButton(
            checked = isDisliked,
            onCheckedChange = {
                haptics.performHapticFeedback(if (isDisliked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                onDislikeClick()
            },
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
            colors = actionToggleColors(),
            contentPadding = ActionContentPadding,
        ) {
            Icon(
                imageVector = if (isDisliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                contentDescription = stringResource(R.string.player_action_dislike),
                modifier = Modifier.size(ActionIconSize),
            )
            if (dislikeCount != null && dislikeCount > 0) {
                Spacer(modifier = Modifier.width(ActionIconSpacing))
                Text(text = formatViewCount(dislikeCount), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** An action that turns something on and stays on, like Saved or Downloaded. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActionToggle(
    iconOnly: Boolean,
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: () -> Unit,
) {
    if (iconOnly) return ActionIconToggle(icon, label, checked, onCheckedChange)
    val haptics = LocalHapticFeedback.current
    ToggleButton(
        checked = checked,
        onCheckedChange = {
            haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.Confirm)
            onCheckedChange()
        },
        shapes = actionToggleShapes(),
        colors = actionToggleColors(),
        contentPadding = ActionContentPadding,
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ActionIconSize))
        Spacer(modifier = Modifier.width(ActionIconSpacing))
        Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
}

/** An action that happens once and holds no state, resting on the same colour as an unchecked toggle. */
@Composable
private fun ActionButton(
    iconOnly: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    haptic: HapticFeedbackType = HapticFeedbackType.Confirm,
) {
    if (iconOnly) return ActionIconButton(icon, label, onClick, haptic)
    val haptics = LocalHapticFeedback.current
    androidx.compose.material3.FilledTonalButton(
        onClick = {
            haptics.performHapticFeedback(haptic)
            onClick()
        },
        shapes = ButtonDefaults.shapes(),
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        contentPadding = ActionContentPadding,
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ActionIconSize))
        Spacer(modifier = Modifier.width(ActionIconSpacing))
        Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * The tonal palette an action button carries, and the corner morph it runs on press and while
 * checked, taken from the theme rather than the expressive colour helpers so both flavours build.
 * Only a checked toggle is tinted; every action at rest, toggle or one-tap, shares one container.
 */
@Composable
private fun actionToggleColors() =
    ToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

@Composable
private fun actionToggleShapes() =
    ToggleButtonShapes(
        shape = CircleShape,
        pressedShape = MaterialTheme.shapes.medium,
        checkedShape = CircleShape,
    )

private const val LIKED = "LIKED"
private const val DISLIKED = "DISLIKED"
