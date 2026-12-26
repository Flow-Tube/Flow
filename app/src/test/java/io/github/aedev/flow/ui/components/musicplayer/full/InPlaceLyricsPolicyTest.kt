package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.local.LyricsBackdrop
import io.github.aedev.flow.ui.components.musicplayer.common.InPlaceLyricsSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InPlaceLyricsPolicyTest {
    @Test
    fun `with lyrics on the cover, a phone upright or sideways shows them in the cover's place`() {
        MusicPlayerLayout.entries.forEach { layout ->
            val phone = layout == MusicPlayerLayout.COMPACT || layout == MusicPlayerLayout.SPLIT
            assertEquals("$layout", phone, inPlaceLyricsAvailable(InPlaceLyricsSettings(onCover = true), layout))
        }
    }

    @Test
    fun `with the switch off, the lyrics button always opens the sheet`() {
        MusicPlayerLayout.entries.forEach { layout ->
            assertFalse("$layout", inPlaceLyricsAvailable(InPlaceLyricsSettings(), layout))
        }
    }

    @Test
    fun `lyrics in place run only while visible`() {
        assertTrue(inPlaceLyricsActive(expanded = true, inPlace = true, sheetOpen = false, queueCovers = false))
        assertFalse(inPlaceLyricsActive(expanded = false, inPlace = true, sheetOpen = false, queueCovers = false))
        assertFalse(inPlaceLyricsActive(expanded = true, inPlace = false, sheetOpen = false, queueCovers = false))
        assertFalse(inPlaceLyricsActive(expanded = true, inPlace = true, sheetOpen = true, queueCovers = false))
        assertFalse(inPlaceLyricsActive(expanded = true, inPlace = true, sheetOpen = false, queueCovers = true))
    }

    @Test
    fun `hiding the art fades it out fully, dimming leaves it showing`() {
        assertEquals(1f, inPlaceLyricsDim(LyricsBackdrop.HIDE_ART), 0f)
        assertEquals(0.6f, inPlaceLyricsDim(LyricsBackdrop.DIM_ART), 0f)
    }

    @Test
    fun `the loop keeps playing under lyrics only where it still shows`() {
        assertTrue(loopShowsUnderLyrics(immersive = true, backdrop = LyricsBackdrop.DIM_ART))
        assertFalse(loopShowsUnderLyrics(immersive = true, backdrop = LyricsBackdrop.HIDE_ART))
        assertFalse(loopShowsUnderLyrics(immersive = false, backdrop = LyricsBackdrop.DIM_ART))
    }
}
