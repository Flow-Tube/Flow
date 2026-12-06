package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt

/** Which of Immersive Artwork's layers draw: its blurred copy, the shade, the fade mask, and whether Fill covers the screen. */
internal data class ImmersiveLayers(
    val blur: Boolean,
    val shade: Boolean,
    val fade: Boolean,
    val fillScreen: Boolean,
)

/**
 * Full artwork drops the blur, the shade and the fade. With Fill the art then covers a portrait screen; a
 * landscape window keeps it in its start-side box, which would otherwise crop a square cover to a strip.
 */
internal fun immersiveLayers(
    art: ImmersiveArt,
    atStart: Boolean,
): ImmersiveLayers =
    ImmersiveLayers(
        blur = !art.full,
        shade = !art.full,
        fade = !art.full,
        fillScreen = art.full && art.look == ImmersiveArtworkLook.FILL && !atStart,
    )
