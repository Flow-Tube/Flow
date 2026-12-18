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
            val expected = if (phone) InPlaceLyricsPlacement.COVER else InPlaceLyricsPlacement.NONE
            assertEquals("$layout", expected, inPlaceLyricsPlacement(InPlaceLyricsSettings(onCover = true), layout))
        }
    }

    @Test
    fun `with both switches off, the lyrics button always opens the sheet`() {
        MusicPlayerLayout.entries.forEach { layout ->
            assertEquals("$layout", InPlaceLyricsPlacement.NONE, inPlaceLyricsPlacement(InPlaceLyricsSettings(), layout))
        }
    }

    @Test
    fun `beside the cover applies only to a phone held sideways, and wins over the cover there`() {
        val beside = InPlaceLyricsSettings(besideInLandscape = true)
        val both = InPlaceLyricsSettings(onCover = true, besideInLandscape = true)
        assertEquals(InPlaceLyricsPlacement.BESIDE, inPlaceLyricsPlacement(beside, MusicPlayerLayout.SPLIT))
        assertEquals(InPlaceLyricsPlacement.BESIDE, inPlaceLyricsPlacement(both, MusicPlayerLayout.SPLIT))
        assertEquals(InPlaceLyricsPlacement.NONE, inPlaceLyricsPlacement(beside, MusicPlayerLayout.COMPACT))
        assertEquals(InPlaceLyricsPlacement.COVER, inPlaceLyricsPlacement(both, MusicPlayerLayout.COMPACT))
        assertEquals(InPlaceLyricsPlacement.NONE, inPlaceLyricsPlacement(both, MusicPlayerLayout.WIDE))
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
