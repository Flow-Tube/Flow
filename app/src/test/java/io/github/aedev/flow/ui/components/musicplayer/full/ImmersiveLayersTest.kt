package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveLayersTest {
    @Test
    fun `without full artwork every look keeps today's blur, shade and fade, but a landscape whole cover never fades`() {
        val today = ImmersiveLayers(blur = true, shade = true, fade = true, fillScreen = false)
        val wholeCover = today.copy(shadeLook = ImmersiveShadeLook.WHOLE_COVER)
        assertEquals(today, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL), atStart = false))
        assertEquals(wholeCover, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = false))
        assertEquals(today, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL), atStart = true))
        assertEquals(wholeCover.copy(fade = false), immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = true))
    }

    @Test
    fun `full artwork with fill covers a portrait screen with only the blurred cover under its capped still`() {
        assertEquals(
            ImmersiveLayers(blur = true, shade = false, fade = false, fillScreen = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL, full = true), atStart = false),
        )
    }

    @Test
    fun `full artwork keeps what is behind a whole cover and its light shade`() {
        val behind =
            ImmersiveLayers(
                blur = true,
                shade = true,
                fade = false,
                fillScreen = false,
                shadeLook = ImmersiveShadeLook.WHOLE_COVER,
            )
        listOf(false, true).forEach { atStart ->
            assertEquals(behind, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER, full = true), atStart))
        }
    }

    @Test
    fun `full artwork with fill leaves no bare half beside the art in landscape`() {
        assertEquals(
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL), atStart = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL, full = true), atStart = true),
        )
    }

    @Test
    fun `reflection draws its mirror in place of the full-screen blur, under an unfaded cover`() {
        assertEquals(
            ImmersiveLayers(
                blur = false,
                shade = true,
                fade = false,
                fillScreen = false,
                reflection = true,
                shadeLook = ImmersiveShadeLook.REFLECTION,
            ),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.REFLECTION), atStart = false),
        )
    }

    @Test
    fun `reflection shows as whole cover in landscape`() {
        assertEquals(
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER), atStart = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.REFLECTION), atStart = true),
        )
    }

    @Test
    fun `full artwork keeps the reflection's mirror, without the shade`() {
        assertEquals(
            ImmersiveLayers(
                blur = false,
                shade = false,
                fade = false,
                fillScreen = false,
                reflection = true,
                shadeLook = ImmersiveShadeLook.REFLECTION,
            ),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.REFLECTION, full = true), atStart = false),
        )
    }
}
