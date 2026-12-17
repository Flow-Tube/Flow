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
import androidx.compose.material3.Icon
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

/** Fullscreen and the lyrics menu, joined, in the place the title row keeps for Like and Download. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsOnCoverButtons(
    state: LyricsOnCoverState,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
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
            checked = state.expanded,
            onCheckedChange = {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                state.expanded = it
            },
            shapes = connectedButtonShapes(index = 0, count = 2),
            colors = colors,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(ButtonWidth, ToggleButtonDefaults.MinHeight),
        ) {
            Icon(
                imageVector = if (state.expanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                contentDescription =
                    stringResource(if (state.expanded) R.string.lyrics_on_cover_collapse else R.string.lyrics_on_cover_expand),
                modifier = Modifier.size(ToggleButtonDefaults.IconSize),
            )
        }
        ToggleButton(
            checked = false,
            onCheckedChange = { state.menu.actionsOpen = true },
            shapes = connectedButtonShapes(index = 1, count = 2),
            colors = colors,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(ButtonWidth, ToggleButtonDefaults.MinHeight),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = stringResource(R.string.lyrics_on_cover_menu),
                modifier = Modifier.size(ToggleButtonDefaults.IconSize),
            )
        }
    }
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
