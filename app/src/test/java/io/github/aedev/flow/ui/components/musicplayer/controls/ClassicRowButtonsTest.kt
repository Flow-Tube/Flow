package io.github.aedev.flow.ui.components.musicplayer.controls

import io.github.aedev.flow.data.local.PlayerRowButton
import org.junit.Assert.assertEquals
import org.junit.Test

class ClassicRowButtonsTest {
    @Test
    fun `the Classic row leaves out shuffle and repeat and keeps the rest in order`() {
        val chosen =
            listOf(
                PlayerRowButton.LYRICS,
                PlayerRowButton.SHUFFLE,
                PlayerRowButton.REPEAT,
                PlayerRowButton.QUEUE,
                PlayerRowButton.SLEEP_TIMER,
            )
        assertEquals(
            listOf(PlayerRowButton.LYRICS, PlayerRowButton.QUEUE, PlayerRowButton.SLEEP_TIMER),
            classicRowButtons(chosen),
        )
    }

    @Test
    fun `a row of only shuffle and repeat is empty in Classic`() {
        assertEquals(emptyList<PlayerRowButton>(), classicRowButtons(listOf(PlayerRowButton.REPEAT, PlayerRowButton.SHUFFLE)))
    }
}
