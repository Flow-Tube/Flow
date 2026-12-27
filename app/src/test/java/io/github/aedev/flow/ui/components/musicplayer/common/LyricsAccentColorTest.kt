package io.github.aedev.flow.ui.components.musicplayer.common

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import io.github.aedev.flow.data.local.LyricsColour
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsAccentColorTest {
    private val player = darkColorScheme(primary = Color.Red, onSurface = Color.White)
    private val controls = darkColorScheme(primary = Color.Blue)

    @Test
    fun `artwork keeps the player's accent, as before the setting`() {
        assertEquals(Color.Red, lyricsAccentColor(LyricsColour.ARTWORK, player, controls))
    }

    @Test
    fun `like the controls takes the control scheme's accent`() {
        assertEquals(Color.Blue, lyricsAccentColor(LyricsColour.CONTROLS, player, controls))
    }

    @Test
    fun `neutral takes the plain text colour`() {
        assertEquals(Color.White, lyricsAccentColor(LyricsColour.NEUTRAL, player, controls))
    }

    @Test
    fun `an unknown stored value falls back to artwork`() {
        assertEquals(LyricsColour.ARTWORK, LyricsColour.fromStored("PURPLE"))
        assertEquals(LyricsColour.ARTWORK, LyricsColour.fromStored(null))
    }
}
