package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveLayersTest {
    @Test
    fun `without full artwork every look keeps today's blur, shade and fade`() {
        val today = ImmersiveLayers(blur = true, shade = true, fade = true, fillScreen = false)
        ImmersiveArtworkLook.entries.forEach { look ->
            assertEquals(today, immersiveLayers(ImmersiveArt(look), atStart = false))
            assertEquals(today, immersiveLayers(ImmersiveArt(look), atStart = true))
        }
    }

    @Test
    fun `full artwork with fill covers a portrait screen with nothing over it`() {
        assertEquals(
            ImmersiveLayers(blur = false, shade = false, fade = false, fillScreen = true),
            immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL, full = true), atStart = false),
        )
    }

    @Test
    fun `full artwork keeps the whole cover's square and the landscape box`() {
        val clean = ImmersiveLayers(blur = false, shade = false, fade = false, fillScreen = false)
        assertEquals(clean, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.WHOLE_COVER, full = true), atStart = false))
        assertEquals(clean, immersiveLayers(ImmersiveArt(ImmersiveArtworkLook.FILL, full = true), atStart = true))
    }
}
