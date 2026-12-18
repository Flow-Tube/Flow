package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt

/**
 * Which of Immersive Artwork's layers draw: its blurred copy, the shade, the fade mask, whether Fill covers the
 * screen, and whether the blurred copy is a [reflection] under the whole cover instead.
 */
internal data class ImmersiveLayers(
    val blur: Boolean,
    val shade: Boolean,
    val fade: Boolean,
    val fillScreen: Boolean,
    val reflection: Boolean = false,
)

/**
 * Full artwork drops the blur, the shade and the fade. A whole cover beside the details in a landscape window
 * ends before them, so it never fades (#2439). With Fill the art then covers a portrait screen; a
 * landscape window keeps it in its start-side box, which would otherwise crop a square cover to a strip.
 */
internal fun immersiveLayers(
    art: ImmersiveArt,
    atStart: Boolean,
): ImmersiveLayers {
    // A landscape window has no room below the cover, so Reflection shows as Whole cover there. Full artwork keeps
    // the mirror, since without it the space below the cover is bare ground (#2439).
    val reflection = !atStart && art.look == ImmersiveArtworkLook.REFLECTION
    val fillScreen = art.full && art.look == ImmersiveArtworkLook.FILL && !atStart
    return ImmersiveLayers(
        // A full-screen Fill still stops at its zoom cap, with the blurred cover below it.
        blur = (!art.full && !reflection) || fillScreen,
        shade = !art.full,
        fade = !art.full && !reflection && !(atStart && art.look != ImmersiveArtworkLook.FILL),
        fillScreen = fillScreen,
        reflection = reflection,
    )
}
