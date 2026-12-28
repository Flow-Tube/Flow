package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.models.BrowseEndpoint
import io.github.aedev.flow.innertube.models.NavigationEndpoint
import io.github.aedev.flow.innertube.models.Run
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicCountTextTest {
    private fun plain(text: String) = listOf(Run(text, null))

    private fun linked(text: String) = listOf(Run(text, NavigationEndpoint(browseEndpoint = BrowseEndpoint(browseId = "UC1"))))

    @Test
    fun `a song's plays are read past its artist, album and length`() {
        assertEquals("3.7B plays", listOf(linked("The Weeknd"), linked("1989"), plain("3:22"), plain("3.7B plays")).countText())
    }

    @Test
    fun `a video's views are read before its length`() {
        assertEquals("21M views", listOf(plain("Video"), linked("Loi"), plain("21M views"), plain("2:27")).countText())
    }

    @Test
    fun `a count is found in any language`() {
        assertEquals("33万回再生", listOf(linked("宇多田ヒカル"), plain("33万回再生")).countText())
        assertEquals("2,4 M de visualizaciones", listOf(plain("Vídeo"), linked("Shakira"), plain("2,4 M de visualizaciones")).countText())
    }

    @Test
    fun `an artist, an album or a length is never a count`() {
        assertNull(listOf(plain("blink-182")).countText())
        assertNull(listOf(plain("Song"), linked("Sum 41"), linked("1989"), plain("3:22")).countText())
        assertNull(emptyList<List<Run>>().countText())
    }
}
