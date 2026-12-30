package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ReflectionPlaceTest {
    private val side = 4
    private val cover = IntArray(side * side) { it }

    @Test
    fun `turning the mirrored edge to the bottom and back changes nothing`() {
        ReflectionEdge.entries.forEach { edge ->
            assertArrayEquals(cover, edge.fromBottom(edge.toBottom(cover, side), side, side))
        }
    }

    @Test
    fun `the bottom row of the turned cover is the edge being mirrored`() {
        val right = ReflectionEdge.RIGHT.toBottom(cover, side)
        val left = ReflectionEdge.LEFT.toBottom(cover, side)
        assertArrayEquals(intArrayOf(3, 7, 11, 15), right.copyOfRange(12, 16))
        assertArrayEquals(intArrayOf(0, 4, 8, 12), left.copyOfRange(12, 16))
    }

    @Test
    fun `the mirror runs from the cover's edge to the end of the window`() {
        val portrait = ReflectionPlace.of(1080, 2400, atStart = false, rtl = false)
        val landscape = ReflectionPlace.of(2400, 1080, atStart = true, rtl = false)
        val rtl = ReflectionPlace.of(2400, 1080, atStart = true, rtl = true)
        assertEquals(IntRect(0, 1040, 1080, 2400), portrait.mirrorRect(1360, 40))
        assertEquals(IntRect(1040, 0, 2400, 1080), landscape.mirrorRect(1360, 40))
        assertEquals(IntRect(0, 0, 1360, 1080), rtl.mirrorRect(1360, 40))
    }
}
