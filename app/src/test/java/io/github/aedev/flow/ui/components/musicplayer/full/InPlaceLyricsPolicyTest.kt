package io.github.aedev.flow.ui.components.musicplayer.full

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InPlaceLyricsPolicyTest {
    @Test
    fun `with the switch on, the phone column shows lyrics in place on any background`() {
        MusicPlayerLayout.entries.forEach { layout ->
            assertEquals("$layout", layout == MusicPlayerLayout.COMPACT, lyricsShowInPlace(true, layout))
        }
    }

    @Test
    fun `with the switch off, the lyrics button always opens the sheet`() {
        MusicPlayerLayout.entries.forEach { layout ->
            assertFalse("$layout", lyricsShowInPlace(false, layout))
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
}
