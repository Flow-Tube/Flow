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
    val shadeLook: ImmersiveShadeLook = ImmersiveShadeLook.FILL,
)

/**
 * How strong the shade is: behind the controls sits the art itself under Fill, its blurred copy under a whole cover,
 * and a mirror that is already dark under Reflection.
 */
internal enum class ImmersiveShadeLook {
    FILL,
    WHOLE_COVER,
    REFLECTION,
}

/**
 * Full artwork drops the blur, the shade and the fade. A whole cover keeps its blur and its light shade there, since
 * neither touches the cover and the space around it would otherwise be bare ground (#2439). A whole cover beside the
 * details in a landscape window ends before them, so it never fades. With Fill the art then covers a portrait screen; a
 * landscape window keeps it in its start-side box, which would otherwise crop a square cover to a strip, and draws as
 * it does without Full artwork: nothing covers the art there, and a bare half would be left beside it.
 */
internal fun immersiveLayers(
    art: ImmersiveArt,
    atStart: Boolean,
): ImmersiveLayers {
    // A landscape window has no room below the cover, so Reflection shows as Whole cover there. Full artwork keeps
    // the mirror, since without it the space below the cover is bare ground (#2439).
    val reflection = !atStart && art.look == ImmersiveArtworkLook.REFLECTION
    val fill = art.look == ImmersiveArtworkLook.FILL
    val wholeCover = !fill && !reflection
    val fillScreen = art.full && fill && !atStart
    val bare = art.full && !(fill && atStart)
    return ImmersiveLayers(
        // A full-screen Fill still stops at its zoom cap, with the blurred cover below it.
        blur = wholeCover || fillScreen || (!bare && !reflection),
        shade = wholeCover || !bare,
        fade = !bare && !reflection && !(atStart && !fill),
        fillScreen = fillScreen,
        reflection = reflection,
        shadeLook =
            when {
                reflection -> ImmersiveShadeLook.REFLECTION
                wholeCover -> ImmersiveShadeLook.WHOLE_COVER
                else -> ImmersiveShadeLook.FILL
            },
    )
}
