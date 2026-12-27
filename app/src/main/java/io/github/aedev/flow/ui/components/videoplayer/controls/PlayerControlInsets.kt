package io.github.aedev.flow.ui.components.videoplayer.controls

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Side inset of the bottom controls for each layout, never inside a camera cutout on that side. */
internal fun playerBottomControlsSidePadding(
    isFullscreen: Boolean,
    isPortraitFullscreen: Boolean,
    cutoutSide: Dp,
): Dp =
    when {
        isFullscreen && isPortraitFullscreen -> maxOf(16.dp, cutoutSide)
        isFullscreen -> maxOf(56.dp, cutoutSide)
        else -> maxOf(12.dp, cutoutSide)
    }

/**
 * Gap under the fullscreen seek bar, never inside a camera cutout at the bottom. The player in the
 * page sits at the top of the screen, so it keeps none. The action row under the seek bar sits
 * 12 dp off the bottom edge in every orientation, as YouTube's quick actions do (#2842).
 */
internal fun playerSeekbarBottomPadding(
    isFullscreen: Boolean,
    isPortraitFullscreen: Boolean,
    cutoutBottom: Dp,
    hasActionRow: Boolean = false,
): Dp =
    when {
        isFullscreen && (isPortraitFullscreen || hasActionRow) -> maxOf(12.dp, cutoutBottom)
        isFullscreen -> maxOf(30.dp, cutoutBottom)
        else -> 0.dp
    }
