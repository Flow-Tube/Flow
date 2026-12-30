package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt

/**
 * Which of Immersive Artwork's layers draw: what sits behind the art, the shade, the fade mask, whether Fill covers the
 * screen, whether the art is [cropped] into a box, and whether the art is Reflection's cover over its mirror or Ambient's cover centred in the screen.
 */
internal data class ImmersiveLayers(
    val blur: Boolean,
    val shade: Boolean,
    val fade: Boolean,
    val fillScreen: Boolean,
    val cropped: Boolean = false,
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
 * Fill covers a portrait screen and draws no shade or fade; every other look takes the Shade switch (#2439). Beside a
 * landscape window's details Fill keeps its cropped box, Fade melts the whole art towards the details, Backdrop ends it
 * on a clean edge, Ambient centres it in its half and Reflection mirrors it sideways.
 */
internal fun immersiveLayers(
    art: ImmersiveArt,
    atStart: Boolean,
): ImmersiveLayers {
    val reflection = art.look == ImmersiveArtworkLook.REFLECTION
    val ambient = art.look == ImmersiveArtworkLook.AMBIENT
    val fill = art.look.fills()
    val cropped = art.look == ImmersiveArtworkLook.FILL || (art.look == ImmersiveArtworkLook.FADE && !atStart)
    val fillScreen = !atStart && art.look == ImmersiveArtworkLook.FILL
    val wholeCover = !fill && !reflection && !ambient
    return ImmersiveLayers(
        // Nothing shows through a Fill that covers the screen.
        blur = !reflection && !fillScreen,
        shade = if (art.look == ImmersiveArtworkLook.FILL) !fillScreen else art.shade,
        fade = (fill && !fillScreen) || (wholeCover && !atStart),
        fillScreen = fillScreen,
        cropped = cropped,
        reflection = reflection,
        ambient = ambient,
        shadeLook =
            when {
                reflection -> ImmersiveShadeLook.REFLECTION
                wholeCover || ambient -> ImmersiveShadeLook.WHOLE_COVER
                atStart && !cropped -> ImmersiveShadeLook.WHOLE_COVER
                else -> ImmersiveShadeLook.FILL
            },
    )
}
