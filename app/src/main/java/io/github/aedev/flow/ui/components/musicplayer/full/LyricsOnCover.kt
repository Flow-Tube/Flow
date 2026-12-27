package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LyricsMenuState
import io.github.aedev.flow.ui.components.shared.connectedButtonShapes

/**
 * Lyrics shown on the cover: whether they are expanded over the folded-away controls, and their
 * menu. Held for the session only, so the player always reopens with its controls.
 */
@Stable
internal class LyricsOnCoverState {
    var expanded by mutableStateOf(false)
    val menu = LyricsMenuState()
}

@Composable
internal fun rememberLyricsOnCoverState(): LyricsOnCoverState = remember { LyricsOnCoverState() }

/**
 * Turning the lyrics off, or leaving the layout that shows them on the cover, brings the controls
 * back. While expanded and [visible], back restores the controls and the system bars stay hidden.
 */
@Composable
internal fun LyricsOnCoverEffects(
    state: LyricsOnCoverState,
    inPlace: Boolean,
    visible: Boolean,
) {
    LaunchedEffect(inPlace) {
        if (!inPlace) {
            state.expanded = false
            state.menu.closeAll()
        }
    }
    BackHandler(enabled = visible && state.expanded) { state.expanded = false }
    if (visible && state.expanded) HiddenSystemBarsEffect()
}

/**
 * Fullscreen and the lyrics menu, in the place the title row keeps for Like and Download, drawn in the player's
 * button [style]: Modern joins them, Classic shows two filled circles unless its play button is [plainPlay], and
 * Vintage and a plain Classic show bare icons (#2439).
 */
@Composable
internal fun LyricsOnCoverButtons(
    state: LyricsOnCoverState,
    modifier: Modifier = Modifier,
    style: MusicButtonStyle = MusicButtonStyle.MODERN,
    plainPlay: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val onExpandedChange: (Boolean) -> Unit = {
        haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        state.expanded = it
    }
    val onMenu = { state.menu.actionsOpen = true }
    when {
        style == MusicButtonStyle.MODERN -> ConnectedLyricsButtons(state.expanded, onExpandedChange, onMenu, modifier)
        style == MusicButtonStyle.CLASSIC && !plainPlay -> FilledLyricsButtons(state.expanded, onExpandedChange, onMenu, modifier)
        else -> PlainLyricsButtons(state.expanded, onExpandedChange, onMenu, modifier)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedLyricsButtons(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier,
) {
    val colors =
        ToggleButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        ToggleButton(
            checked = expanded,
            onCheckedChange = onExpandedChange,
            shapes = connectedButtonShapes(index = 0, count = 2),
            colors = colors,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(ButtonWidth, ToggleButtonDefaults.MinHeight),
        ) {
            ExpandIcon(expanded, Modifier.size(ToggleButtonDefaults.IconSize))
        }
        ToggleButton(
            checked = false,
            onCheckedChange = { onMenu() },
            shapes = connectedButtonShapes(index = 1, count = 2),
            colors = colors,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(ButtonWidth, ToggleButtonDefaults.MinHeight),
        ) {
            MenuIcon(Modifier.size(ToggleButtonDefaults.IconSize))
        }
    }
}

/** Classic's filled play button, repeated small: two separate circles in the accent colour. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FilledLyricsButtons(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(SeparateSpacing)) {
        FilledIconToggleButton(
            checked = expanded,
            onCheckedChange = onExpandedChange,
            shapes = IconButtonDefaults.toggleableShapes(),
            colors =
                IconButtonDefaults.filledIconToggleButtonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                    checkedContainerColor = scheme.primary,
                    checkedContentColor = scheme.onPrimary,
                ),
        ) {
            ExpandIcon(expanded)
        }
        FilledIconButton(
            onClick = onMenu,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary),
        ) {
            MenuIcon()
        }
    }
}

/** Vintage's and a plain Classic's bare icons, matching their transport. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlainLyricsButtons(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier = modifier) {
        IconToggleButton(
            checked = expanded,
            onCheckedChange = onExpandedChange,
            shapes = IconButtonDefaults.toggleableShapes(),
            colors = IconButtonDefaults.iconToggleButtonColors(contentColor = scheme.onSurface, checkedContentColor = scheme.primary),
        ) {
            ExpandIcon(expanded)
        }
        IconButton(
            onClick = onMenu,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.iconButtonColors(contentColor = scheme.onSurface),
        ) {
            MenuIcon()
        }
    }
}

@Composable
private fun ExpandIcon(
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = if (expanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
        contentDescription = stringResource(if (expanded) R.string.lyrics_on_cover_collapse else R.string.lyrics_on_cover_expand),
        modifier = modifier,
    )
}

@Composable
private fun MenuIcon(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Rounded.MoreHoriz,
        contentDescription = stringResource(R.string.lyrics_on_cover_menu),
        modifier = modifier,
    )
}

/** The transport and the action row, folded away while the lyrics on the cover are expanded. */
@Composable
internal fun ColumnScope.FoldedUnderLyrics(
    folded: Boolean,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = !folded,
        enter = expandVertically(motion.slowSpatialSpec()) + fadeIn(motion.slowEffectsSpec()),
        exit = shrinkVertically(motion.slowSpatialSpec()) + fadeOut(motion.slowEffectsSpec()),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = verticalArrangement, content = content)
    }
}

private val ButtonWidth = 52.dp
private val SeparateSpacing = 8.dp
