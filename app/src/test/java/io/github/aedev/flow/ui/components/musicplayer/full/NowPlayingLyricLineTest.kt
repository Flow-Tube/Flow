package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.lyrics.LyricsEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingLyricLineTest {
    @Test
    fun `the line has room only in the phone column and only when switched on`() {
        MusicPlayerLayout.entries.forEach { layout ->
            val phoneColumn = layout == MusicPlayerLayout.COMPACT || layout == MusicPlayerLayout.PORTRAIT_LARGE
            assertEquals("$layout", phoneColumn, lyricLineHasRoom(true, layout))
            assertFalse("$layout", lyricLineHasRoom(false, layout))
        }
    }

    @Test
    fun `the line follows the song only while it can be seen`() {
        assertTrue(lyricLineActive(expanded = true, lyricsShown = false, queueCovers = false, videoShowing = false))
        assertFalse(lyricLineActive(expanded = false, lyricsShown = false, queueCovers = false, videoShowing = false))
        assertFalse(lyricLineActive(expanded = true, lyricsShown = true, queueCovers = false, videoShowing = false))
        assertFalse(lyricLineActive(expanded = true, lyricsShown = false, queueCovers = true, videoShowing = false))
        assertFalse(lyricLineActive(expanded = true, lyricsShown = false, queueCovers = false, videoShowing = true))
    }

    @Test
    fun `credits, background vocals and blank breaks are dropped and lines are sorted`() {
        val lines =
            lyricLineLines(
                listOf(
                    LyricsEntry(time = 9_000, text = "second line"),
                    LyricsEntry(time = 0, text = "Lyrics by Someone"),
                    LyricsEntry(time = 4_000, text = "first line"),
                    LyricsEntry(time = 5_000, text = "(echo)", isBackground = true),
                    LyricsEntry(time = 7_000, text = "   "),
                ),
                offsetMs = 250,
            )
        assertEquals(listOf("first line", "second line"), lines?.lines?.map { it.text })
        assertEquals(250L, lines?.offsetMs)
    }

    @Test
    fun `a song with nothing left to sing has no line`() {
        assertNull(lyricLineLines(emptyList(), 0))
        assertNull(lyricLineLines(listOf(LyricsEntry(time = 0, text = "Synced by Someone")), 0))
    }

    @Test
    fun `the line keeps the lock screen's room under the title`() {
        assertEquals(76f, PlayerLyricLineSpace.value)
    }
}
