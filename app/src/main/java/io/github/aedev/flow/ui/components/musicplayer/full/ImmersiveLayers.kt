package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt

/**
 * Which of Immersive Artwork's layers draw: what sits behind the art, the shade, the fade mask, whether Fill covers the
 * screen, and whether the art is Reflection's cover over its mirror or Ambient's cover centred in the screen.
 */
internal data class ImmersiveLayers(
    val blur: Boolean,
    val shade: Boolean,
    val fade: Boolean,
    val fillScreen: Boolean,
    val reflection: Boolean = false,
    val ambient: Boolean = false,
    val shadeLook: ImmersiveShadeLook = ImmersiveShadeLook.FILL,
)

/**
 * How strong the shade is: behind the controls sits the art itself under Fade, the cover's surroundings under a
 * whole or centred cover, and a mirror that is already dark under Reflection.
 */
internal enum class ImmersiveShadeLook {
    FILL,
    WHOLE_COVER,
    REFLECTION,
}

/** Whether [look] crops the art into a box at the top of the screen or the start of a landscape window. */
internal fun ImmersiveArtworkLook.fills(): Boolean = this == ImmersiveArtworkLook.FILL || this == ImmersiveArtworkLook.FADE

/**
 * Fill covers a portrait screen and draws no shade or fade; every other look takes the Shade switch (#2439). A landscape
 * window has no room below or around the cover, so Fill and Fade keep the art in their start-side box, and Ambient and
 * Reflection show as Backdrop, whose cover ends before the details and so never fades.
 */
internal fun immersiveLayers(
    art: ImmersiveArt,
    atStart: Boolean,
): ImmersiveLayers {
    val reflection = !atStart && art.look == ImmersiveArtworkLook.REFLECTION
    val ambient = !atStart && art.look == ImmersiveArtworkLook.AMBIENT
    val fill = art.look.fills()
    val fillScreen = !atStart && art.look == ImmersiveArtworkLook.FILL
    val wholeCover = !fill && !reflection && !ambient
    return ImmersiveLayers(
        // A full-screen Fill still stops at its zoom cap, with the blurred cover below it.
        blur = !reflection,
        shade = if (art.look == ImmersiveArtworkLook.FILL) !fillScreen else art.shade,
        fade = (fill && !fillScreen) || (wholeCover && !atStart),
        fillScreen = fillScreen,
        reflection = reflection,
        ambient = ambient,
        shadeLook =
            when {
                reflection -> ImmersiveShadeLook.REFLECTION
                wholeCover || ambient -> ImmersiveShadeLook.WHOLE_COVER
                else -> ImmersiveShadeLook.FILL
            },
    )
}
