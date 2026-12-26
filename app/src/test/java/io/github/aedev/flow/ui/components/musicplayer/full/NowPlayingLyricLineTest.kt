package io.github.aedev.flow.ui.components.musicplayer.full

import io.github.aedev.flow.data.lyrics.LyricsEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingLyricLineTest {
    @Test
    fun `the line has room everywhere but beside the lyrics pane, and only when switched on`() {
        MusicPlayerLayout.entries.forEach { layout ->
            assertEquals("$layout", layout != MusicPlayerLayout.WIDE, lyricLineHasRoom(true, layout))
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
    fun `credits, background vocals and short blank breaks are dropped and lines are sorted`() {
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
    fun `a long blank break stays as a marker, so lyrics timed by line clear in it`() {
        val lines =
            lyricLineLines(
                listOf(
                    LyricsEntry(time = 0, text = "first line"),
                    LyricsEntry(time = 4_000, text = ""),
                    LyricsEntry(time = 20_000, text = "second line"),
                    LyricsEntry(time = 24_000, text = ""),
                ),
                offsetMs = 0,
            )
        assertEquals(listOf("first line", "", "second line", ""), lines?.lines?.map { it.text })
    }

    @Test
    fun `a song with nothing left to sing has no line`() {
        assertNull(lyricLineLines(emptyList(), 0))
        assertNull(lyricLineLines(listOf(LyricsEntry(time = 0, text = "Synced by Someone")), 0))
    }

    @Test
    fun `the line keeps room for two rows and its gap above the title`() {
        assertEquals(60f, PlayerLyricLineSpace.value)
    }
}
