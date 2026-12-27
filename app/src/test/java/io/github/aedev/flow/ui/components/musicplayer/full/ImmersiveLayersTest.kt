package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveLayersTest {
    private val fade = ImmersiveLayers(blur = true, shade = true, fade = true, fillScreen = false)
    private val backdrop = fade.copy(shadeLook = ImmersiveShadeLook.WHOLE_COVER)

    @Test
    fun `fade and backdrop keep the blur, shade and fade, but a landscape backdrop never fades`() {
        assertEquals(fade, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FADE), atStart = false))
        assertEquals(backdrop, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = false))
        assertEquals(fade, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FADE), atStart = true))
        assertEquals(backdrop.copy(fade = false), immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = true))
    }

    @Test
    fun `fill covers a portrait screen with nothing behind it, no shade or fade, and draws as fade in landscape`() {
        assertEquals(
            ImmersiveLayers(blur = false, shade = false, fade = false, fillScreen = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL), atStart = false),
        )
        assertEquals(fade, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL, shade = false), atStart = true))
    }

    @Test
    fun `the shade switch turns off only the shade, for every look but fill`() {
        assertEquals(fade.copy(shade = false), immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FADE, shade = false), atStart = false))
        assertEquals(
            backdrop.copy(shade = false),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER, shade = false), atStart = false),
        )
        assertEquals(
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL), atStart = false),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL, shade = false), atStart = false),
        )
    }

    @Test
    fun `ambient centres the cover over what is behind it, and shows as backdrop in landscape`() {
        assertEquals(
            ImmersiveLayers(
                blur = true,
                shade = true,
                fade = false,
                fillScreen = false,
                ambient = true,
                shadeLook = ImmersiveShadeLook.WHOLE_COVER,
            ),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.AMBIENT), atStart = false),
        )
        assertEquals(
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.AMBIENT), atStart = true),
        )
    }

    @Test
    fun `reflection draws its mirror in place of the full-screen blur, under an unfaded cover`() {
        val reflection =
            ImmersiveLayers(
                blur = false,
                shade = true,
                fade = false,
                fillScreen = false,
                reflection = true,
                shadeLook = ImmersiveShadeLook.REFLECTION,
            )
        assertEquals(reflection, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.REFLECTION), atStart = false))
        assertEquals(
            reflection.copy(shade = false),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.REFLECTION, shade = false), atStart = false),
        )
    }

    @Test
    fun `reflection shows as backdrop in landscape`() {
        assertEquals(
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.REFLECTION), atStart = true),
        )
    }
}
