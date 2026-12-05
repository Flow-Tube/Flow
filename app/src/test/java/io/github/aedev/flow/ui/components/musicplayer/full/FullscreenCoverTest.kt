package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.MusicCoverTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FullscreenCoverTest {
    @Test
    fun `the controls hide four seconds after the last touch while music plays`() {
        assertEquals(4_000L, coverControlsHideDelay(controlsShown = true, isPlaying = true, touching = false))
    }

    @Test
    fun `the controls stay while paused, while touched and once hidden`() {
        assertNull(coverControlsHideDelay(controlsShown = true, isPlaying = false, touching = false))
        assertNull(coverControlsHideDelay(controlsShown = true, isPlaying = true, touching = true))
        assertNull(coverControlsHideDelay(controlsShown = false, isPlaying = true, touching = false))
    }

    @Test
    fun `a cover tap opens the full-screen cover only when chosen and no video shows`() {
        assertTrue(coverTapOpensFullscreen(MusicCoverTap.FULLSCREEN, videoShowing = false))
        assertFalse(coverTapOpensFullscreen(MusicCoverTap.FULLSCREEN, videoShowing = true))
        assertFalse(coverTapOpensFullscreen(MusicCoverTap.NOTHING, videoShowing = false))
    }

    @Test
    fun `the full-screen cover closes on collapse, a video or picture-in-picture`() {
        assertTrue(fullscreenCoverStays(expanded = true, videoShowing = false, inPip = false))
        assertFalse(fullscreenCoverStays(expanded = false, videoShowing = false, inPip = false))
        assertFalse(fullscreenCoverStays(expanded = true, videoShowing = true, inPip = false))
        assertFalse(fullscreenCoverStays(expanded = true, videoShowing = false, inPip = true))
    }
}
