package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveLayersTest {
    private val fade = ImmersiveLayers(blur = true, shade = true, fade = true, fillScreen = false)
    private val backdrop = fade.copy(shadeLook = ImmersiveShadeLook.WHOLE_COVER)

    @Test
    fun `fade and backdrop keep the blur and shade, and in landscape only fade melts its art`() {
        assertEquals(fade.copy(cropped = true), immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FADE), atStart = false))
        assertEquals(backdrop, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = false))
        assertEquals(backdrop, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FADE), atStart = true))
        assertEquals(backdrop.copy(fade = false), immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = true))
    }

    @Test
    fun `fill covers a portrait screen with nothing behind it, no shade or fade, and keeps its cropped box in landscape`() {
        assertEquals(
            ImmersiveLayers(blur = false, shade = false, fade = false, fillScreen = true, cropped = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL), atStart = false),
        )
        assertEquals(fade.copy(cropped = true), immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL, shade = false), atStart = true))
    }

    @Test
    fun `the shade switch turns off only the shade, for every look but fill`() {
        assertEquals(
            fade.copy(shade = false, cropped = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FADE, shade = false), atStart = false),
        )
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
    fun `ambient centres the cover over what is behind it, in landscape too`() {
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
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.AMBIENT), atStart = false),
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
    fun `reflection mirrors its cover in landscape too`() {
        assertEquals(
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.REFLECTION), atStart = false),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.REFLECTION), atStart = true),
        )
    }
}
