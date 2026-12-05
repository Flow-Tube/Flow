package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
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

    @Test
    fun `the cover shows through to a dark Immersive player with the art across the top`() {
        assertTrue(coverSharesBackground(MusicPlayerBackgroundStyle.IMMERSIVE, artworkAtStart = false, lightPlayer = false))
    }

    @Test
    fun `the cover draws its own art over other backgrounds, a side-art layout or a light player`() {
        assertFalse(coverSharesBackground(MusicPlayerBackgroundStyle.BLUR_GRADIENT, artworkAtStart = false, lightPlayer = false))
        assertFalse(coverSharesBackground(MusicPlayerBackgroundStyle.IMMERSIVE, artworkAtStart = true, lightPlayer = false))
        assertFalse(coverSharesBackground(MusicPlayerBackgroundStyle.IMMERSIVE, artworkAtStart = false, lightPlayer = true))
    }
}
