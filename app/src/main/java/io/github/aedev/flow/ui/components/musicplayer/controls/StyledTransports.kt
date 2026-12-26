package io.github.aedev.flow.ui.components.musicplayer.controls

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.player.RepeatMode
import io.github.aedev.flow.ui.components.shared.LocalDpadNavigation

/**
 * The Classic button style's transport: plain shuffle, previous, next and repeat around a filled play
 * button that squares off while music plays.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ClassicTransport(
    isPlaying: Boolean,
    isBuffering: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onShuffleClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseToggle: () -> Unit,
    onNextClick: () -> Unit,
    onRepeatClick: () -> Unit,
    modifier: Modifier = Modifier,
    plainPlay: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val toggleColors =
        IconButtonDefaults.iconToggleButtonColors(contentColor = scheme.onSurfaceVariant, checkedContentColor = scheme.primary)
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TransportCell {
            IconToggleButton(
                checked = shuffleEnabled,
                onCheckedChange = { onShuffleClick() },
                shapes = IconButtonDefaults.toggleableShapes(),
                colors = toggleColors,
            ) {
                Icon(PlayerRowButton.SHUFFLE.icon(), contentDescription = stringResource(R.string.shuffle))
            }
        }
        TransportCell { SkipButton(Icons.Rounded.SkipPrevious, R.string.previous, ClassicSkipIconSize, onPreviousClick) }
        if (plainPlay) {
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onPlayPauseToggle()
                },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.iconButtonColors(contentColor = scheme.primary),
                modifier = Modifier.size(ClassicPlaySize).playPauseFocus(),
            ) {
                PlayPauseIcon(isPlaying, isBuffering, ClassicPlainPlayIconSize)
            }
        } else {
            FilledIconToggleButton(
                checked = isPlaying,
                onCheckedChange = {
                    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onPlayPauseToggle()
                },
                shapes =
                    IconButtonDefaults.toggleableShapes(
                        shape = IconButtonDefaults.largeRoundShape,
                        pressedShape = IconButtonDefaults.largePressedShape,
                        checkedShape = IconButtonDefaults.largeSquareShape,
                    ),
                colors =
                    IconButtonDefaults.filledIconToggleButtonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary,
                        checkedContainerColor = scheme.primary,
                        checkedContentColor = scheme.onPrimary,
                    ),
                modifier = Modifier.size(ClassicPlaySize).playPauseFocus(),
            ) {
                PlayPauseIcon(isPlaying, isBuffering, IconButtonDefaults.largeIconSize)
            }
        }
        TransportCell { SkipButton(Icons.Rounded.SkipNext, R.string.next, ClassicSkipIconSize, onNextClick) }
        TransportCell {
            IconToggleButton(
                checked = repeatMode != RepeatMode.OFF,
                onCheckedChange = { onRepeatClick() },
                shapes = IconButtonDefaults.toggleableShapes(),
                colors = toggleColors,
            ) {
                Icon(PlayerRowButton.REPEAT.icon(repeatMode), contentDescription = stringResource(R.string.repeat))
            }
        }
    }
}

/** The Vintage button style's transport: large plain previous, play and next with nothing behind them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VintageTransport(
    isPlaying: Boolean,
    isBuffering: Boolean,
    onPreviousClick: () -> Unit,
    onPlayPauseToggle: () -> Unit,
    onNextClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(VintageSpacing, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkipButton(Icons.Rounded.SkipPrevious, R.string.previous, VintageIconSize, onPreviousClick, Modifier.size(VintageButtonSize))
        IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                onPlayPauseToggle()
            },
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.size(VintageButtonSize).playPauseFocus(),
        ) {
            PlayPauseIcon(isPlaying, isBuffering, VintagePlayIconSize)
        }
        SkipButton(Icons.Rounded.SkipNext, R.string.next, VintageIconSize, onNextClick, Modifier.size(VintageButtonSize))
    }
}

@Composable
private fun RowScope.TransportCell(content: @Composable () -> Unit) {
    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SkipButton(
    icon: ImageVector,
    @StringRes label: Int,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(ClassicSkipSize),
) {
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = modifier,
    ) {
        Icon(icon, contentDescription = stringResource(label), modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun PlayPauseIcon(
    isPlaying: Boolean,
    isBuffering: Boolean,
    size: Dp,
) {
    if (isBuffering) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp), color = LocalContentColor.current, strokeWidth = 3.dp)
    } else {
        Icon(
            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
            modifier = Modifier.size(size),
        )
    }
}

/** On a remote the player opens with play/pause focused, as the Modern transport does. */
@Composable
private fun Modifier.playPauseFocus(): Modifier {
    val requester = remember { FocusRequester() }
    if (LocalDpadNavigation.current) LaunchedEffect(Unit) { requester.requestFocus() }
    return focusRequester(requester)
}

private val ClassicPlaySize = 72.dp
private val ClassicPlainPlayIconSize = 56.dp
private val ClassicSkipSize = 56.dp
private val ClassicSkipIconSize = 36.dp
private val VintageButtonSize = 80.dp
private val VintageIconSize = 52.dp
private val VintagePlayIconSize = 64.dp
private val VintageSpacing = 24.dp
