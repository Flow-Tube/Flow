package io.github.aedev.flow.ui.components.music.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistAboutTest {
    @Test
    fun `total views keeps only the digits`() {
        assertEquals(3_713_275_191L, totalViews("3,713,275,191 views"))
        assertEquals(1_234_567L, totalViews("1.234.567 visualizaciones"))
    }

    @Test
    fun `a view line with no number is no figure`() {
        assertNull(totalViews("views"))
        assertNull(totalViews("0 views"))
    }

    @Test
    fun `a bare or partial date stays a year`() {
        assertEquals("2003", readableDate("2003"))
        assertEquals("2003", readableDate("2003-07"))
    }
}
