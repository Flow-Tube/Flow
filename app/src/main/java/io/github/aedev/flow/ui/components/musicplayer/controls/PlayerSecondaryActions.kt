package io.github.aedev.flow.ui.components.musicplayer.controls

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.player.RepeatMode
import io.github.aedev.flow.ui.components.musicplayer.common.readableAccentOn

internal val PlayerSegmentFullRadius = 21.dp
private val SegmentEdgeRadius = 8.dp

/** The first, inner and last segments of a player button group: round at the group's ends only. */
internal val PlayerSegmentLeadingShape =
    RoundedCornerShape(
        topStart = PlayerSegmentFullRadius,
        bottomStart = PlayerSegmentFullRadius,
        topEnd = SegmentEdgeRadius,
        bottomEnd = SegmentEdgeRadius,
    )
internal val PlayerSegmentInnerShape = RoundedCornerShape(SegmentEdgeRadius)
internal val PlayerSegmentTrailingShape =
    RoundedCornerShape(
        topStart = SegmentEdgeRadius,
        bottomStart = SegmentEdgeRadius,
        topEnd = PlayerSegmentFullRadius,
        bottomEnd = PlayerSegmentFullRadius,
    )

/** What the action row's buttons show as checked. */
@Immutable
internal class PlayerRowState(
    val lyricsActive: Boolean,
    val shuffleEnabled: Boolean,
    val repeatMode: RepeatMode,
    val queueActive: Boolean,
    val sleepTimerActive: Boolean,
)

/** The user's [buttons] as one connected group, in their order; nothing at all when every one is off. */
@Composable
internal fun PlayerSecondaryActions(
    buttons: List<PlayerRowButton>,
    state: PlayerRowState,
    onClick: (PlayerRowButton) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(42.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        buttons.forEachIndexed { index, button ->
            val scheme = MaterialTheme.colorScheme
            val (container, content) =
                when (button) {
                    PlayerRowButton.LYRICS, PlayerRowButton.SLEEP_TIMER -> scheme.tertiaryContainer to scheme.onTertiaryContainer
                    PlayerRowButton.REPEAT -> scheme.secondaryContainer to scheme.onSecondaryContainer
                    else -> scheme.primaryContainer to scheme.onPrimaryContainer
                }
            PlayerToggleButton(
                checked = state.isChecked(button),
                checkedContainerColor = container,
                checkedContentColor = content,
                icon = button.icon(state.repeatMode, state.sleepTimerActive),
                contentDescription = stringResource(button.labelRes()),
                uncheckedShape = segmentPosition(index, buttons.size).shape(),
                onClick = { onClick(button) },
            )
        }
    }
}

internal fun PlayerRowState.isChecked(button: PlayerRowButton): Boolean =
    when (button) {
        PlayerRowButton.LYRICS -> lyricsActive
        PlayerRowButton.SHUFFLE -> shuffleEnabled
        PlayerRowButton.REPEAT -> repeatMode != RepeatMode.OFF
        PlayerRowButton.QUEUE -> queueActive
        PlayerRowButton.SLEEP_TIMER -> sleepTimerActive
        PlayerRowButton.ADD_TO_PLAYLIST, PlayerRowButton.AUDIO_EFFECTS, PlayerRowButton.CAST -> false
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RowScope.PlayerToggleButton(
    checked: Boolean,
    checkedContainerColor: Color,
    checkedContentColor: Color,
    icon: ImageVector,
    contentDescription: String?,
    uncheckedShape: Shape,
    onClick: () -> Unit,
) {
    ToggleButton(
        checked = checked,
        onCheckedChange = { onClick() },
        modifier =
            Modifier
                .weight(1f)
                .fillMaxHeight(),
        colors =
            ToggleButtonDefaults.colors(
                containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                checkedContainerColor = checkedContainerColor,
                checkedContentColor = checkedContentColor,
            ),
        shapes =
            ToggleButtonShapes(
                shape = uncheckedShape,
                pressedShape = RoundedCornerShape(12.dp),
                checkedShape = RoundedCornerShape(PlayerSegmentFullRadius),
            ),
        contentPadding = PaddingValues(0.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun PlayerMainActionButtons(
    isLiked: Boolean,
    isDownloaded: Boolean,
    onLikeClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onAddToPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hapticFeedback = LocalHapticFeedback.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SplitCapsuleButton(
            active = isDownloaded,
            shape =
                RoundedCornerShape(
                    topStart = 50.dp,
                    topEnd = 6.dp,
                    bottomStart = 50.dp,
                    bottomEnd = 6.dp,
                ),
            icon = if (isDownloaded) Icons.Rounded.OfflinePin else Icons.Outlined.Download,
            contentDescription = stringResource(R.string.download),
            onClick = onDownloadClick,
        )
        SplitCapsuleButton(
            active = isLiked,
            shape =
                RoundedCornerShape(
                    topStart = 6.dp,
                    topEnd = 50.dp,
                    bottomStart = 6.dp,
                    bottomEnd = 50.dp,
                ),
            icon = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = stringResource(R.string.like),
            onClick = onLikeClick,
            onLongClick = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onAddToPlaylist()
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SplitCapsuleButton(
    active: Boolean,
    shape: RoundedCornerShape,
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue =
            if (active) {
                scheme.primary
            } else {
                scheme.onPrimary.copy(alpha = 0.7f)
            },
        animationSpec = tween(durationMillis = 250),
        label = "capsuleContainer",
    )
    val contentColor by animateColorAsState(
        targetValue =
            if (active) {
                scheme.onPrimary
            } else {
                // Contrast-check against what the eye sees: the translucent pill over the surface.
                readableAccentOn(
                    container = lerp(scheme.surface, scheme.onPrimary, 0.7f),
                    accent = scheme.primary,
                )
            },
        animationSpec = tween(durationMillis = 250),
        label = "capsuleContent",
    )
    Box(
        modifier =
            Modifier
                .size(width = 50.dp, height = 42.dp)
                .clip(shape)
                .background(containerColor)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
    }
}
