package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Test

class FullArtworkStillTest {
    @Test
    fun `a square cover stops at the zoom cap instead of covering a tall screen`() {
        assertEquals(IntRect(0, 0, 1080, 1728), FullArtworkStill.rect(1080, 2400, 1f))
    }

    @Test
    fun `a wide cover shows whole, centred where a capped square would be`() {
        assertEquals(IntRect(0, 560, 1080, 1167), FullArtworkStill.rect(1080, 2400, 16f / 9f))
    }

    @Test
    fun `a tall cover is cropped no further than the cap, nor past the screen`() {
        assertEquals(IntRect(0, 0, 1080, 2304), FullArtworkStill.rect(1080, 2400, 3f / 4f))
        assertEquals(IntRect(0, 0, 1080, 2400), FullArtworkStill.rect(1080, 2400, 9f / 16f))
    }

    @Test
    fun `a short window is covered once the cap would pass its height`() {
        assertEquals(IntRect(0, 0, 1080, 1200), FullArtworkStill.rect(1080, 1200, 1f))
    }
}
