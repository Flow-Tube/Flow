package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullscreenCoverTest {
    @Test
    fun `the full-screen cover closes on collapse, a video or picture-in-picture`() {
        assertTrue(fullscreenCoverStays(expanded = true, videoShowing = false, inPip = false))
        assertFalse(fullscreenCoverStays(expanded = false, videoShowing = false, inPip = false))
        assertFalse(fullscreenCoverStays(expanded = true, videoShowing = true, inPip = false))
        assertFalse(fullscreenCoverStays(expanded = true, videoShowing = false, inPip = true))
    }

    private fun shares(
        look: ImmersiveArtworkLook = ImmersiveArtworkLook.FADE,
        style: MusicPlayerBackgroundStyle = MusicPlayerBackgroundStyle.IMMERSIVE,
        atStart: Boolean = false,
        light: Boolean = false,
    ) = coverSharesBackground(style, look, artworkAtStart = atStart, lightPlayer = light)

    @Test
    fun `the cover shows through to a dark Immersive player in every look, landscape Fill aside`() {
        ImmersiveArtworkLook.entries.forEach { look ->
            assertTrue(shares(look))
            assertEquals(look != ImmersiveArtworkLook.FILL, shares(look, atStart = true))
        }
    }

    @Test
    fun `the cover draws its own art over other backgrounds or a light player`() {
        assertFalse(shares(style = MusicPlayerBackgroundStyle.BLUR_GRADIENT))
        assertFalse(shares(light = true))
        assertFalse(shares(atStart = true, light = true))
    }

    @Test
    fun `the held frame lands where each look places the loop`() {
        val still = StillUnderLoop()
        val aspect = 9f / 16f
        assertEquals(
            ImmersiveArtGeometry.ambientRect(1080, 2400, aspect),
            WholeLoop(atStart = false, fade = false, still = still, ambient = true).rect(1080, 2400, aspect),
        )
        assertEquals(
            ImmersiveArtGeometry.fillLoopRect(2400, 1080, aspect, fillScreen = false, atStart = true),
            WholeLoop(atStart = true, fade = true, still = still, fill = true).rect(2400, 1080, aspect),
        )
        assertEquals(
            ImmersiveArtGeometry.wholeLoopRect(1080, 1680, aspect, atStart = false),
            WholeLoop(atStart = false, fade = true, still = still).rect(1080, 1680, aspect),
        )
    }
}
