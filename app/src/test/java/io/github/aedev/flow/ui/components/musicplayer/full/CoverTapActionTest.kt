package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.MusicCoverTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverTapActionTest {
    private fun action(
        tap: MusicCoverTap,
        videoShowing: Boolean = false,
        immersive: Boolean = false,
        immersiveByTap: Boolean = false,
    ) = coverTapAction(tap, videoShowing, immersive, immersiveByTap)

    @Test
    fun `immersive switches another background to Immersive`() {
        assertEquals(CoverTapAction.IMMERSIVE_ON, action(MusicCoverTap.IMMERSIVE))
    }

    @Test
    fun `a player switched by a tap goes back on the next tap`() {
        assertEquals(CoverTapAction.IMMERSIVE_OFF, action(MusicCoverTap.IMMERSIVE, immersive = true, immersiveByTap = true))
        assertEquals(CoverTapAction.IMMERSIVE_OFF, action(MusicCoverTap.NOTHING, immersive = true, immersiveByTap = true))
    }

    @Test
    fun `immersive by choice has nothing to switch to`() {
        assertNull(action(MusicCoverTap.IMMERSIVE, immersive = true))
    }

    @Test
    fun `full screen opens the full-screen cover on any background`() {
        assertEquals(CoverTapAction.FULLSCREEN, action(MusicCoverTap.FULLSCREEN))
        assertEquals(CoverTapAction.FULLSCREEN, action(MusicCoverTap.FULLSCREEN, immersive = true))
    }

    @Test
    fun `nothing does nothing`() {
        assertNull(action(MusicCoverTap.NOTHING))
    }

    @Test
    fun `a music video takes no tap`() {
        assertNull(action(MusicCoverTap.IMMERSIVE, videoShowing = true))
        assertNull(action(MusicCoverTap.FULLSCREEN, videoShowing = true))
        assertNull(action(MusicCoverTap.IMMERSIVE, videoShowing = true, immersive = true, immersiveByTap = true))
    }
}
