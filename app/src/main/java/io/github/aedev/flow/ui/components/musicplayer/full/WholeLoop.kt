package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect

/**
 * Where the loop shows at its own shape over the [still]: whole, keeping to the top or the [atStart] edge, under
 * [fill] at full width, covering the whole screen for [fillScreen], or centred and faded for [ambient].
 */
@Immutable
internal class WholeLoop(
    val atStart: Boolean,
    val fade: Boolean,
    val still: StillUnderLoop,
    val fill: Boolean = false,
    val fillScreen: Boolean = false,
    val ambient: Boolean = false,
) {
    /** Where a loop of [aspect] shows in a parent of [width] x [height]. */
    fun rect(
        width: Int,
        height: Int,
        aspect: Float,
    ): IntRect =
        when {
            ambient -> ImmersiveArtGeometry.ambientRect(width, height, aspect, atStart)
            fill -> ImmersiveArtGeometry.fillLoopRect(width, height, aspect, fillScreen, atStart)
            else -> ImmersiveArtGeometry.wholeArtRect(width, height, aspect, atStart)
        }
}

/** Set by the art layer that shows the loop whole; elsewhere the loop fills its box. Read where the loop is placed, so it follows a move. */
internal val LocalWholeLoop = compositionLocalOf<WholeLoop?> { null }

/**
 * Places a loop of [aspect], or the held copy of its frame, as [whole] asks, fading out at its own edges the way the
 * still does. Without [whole] it fills its box.
 */
internal fun Modifier.loopPlacement(
    whole: WholeLoop?,
    aspect: Float,
): Modifier {
    if (whole == null) return this
    val placed =
        layout { measurable, constraints ->
            val rect = whole.rect(constraints.maxWidth, constraints.maxHeight, aspect)
            val placeable = measurable.measure(Constraints.fixed(rect.width, rect.height))
            layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(rect.left, rect.top) }
        }
    return when {
        whole.ambient -> placed.ambientFade(whole.atStart)
        whole.fade -> placed.immersiveFade(whole.atStart, whole = !whole.fill)
        else -> placed
    }
}
