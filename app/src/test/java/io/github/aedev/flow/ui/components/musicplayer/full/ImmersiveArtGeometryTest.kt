package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.ui.unit.IntOffset
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveArtGeometryTest {
    @Test
    fun `fill keeps the 3 to 4 box of a tall phone`() {
        assertEquals(1440, ImmersiveArtGeometry.fillHeight(1080, 2400))
    }

    @Test
    fun `fill stops at 70 percent of a short window`() {
        assertEquals(1120, ImmersiveArtGeometry.fillHeight(1080, 1600))
    }

    @Test
    fun `whole cover is a full width square at the top of a tall phone`() {
        assertEquals(1080, ImmersiveArtGeometry.wholeCoverSide(1080, 2400, atStart = false))
        assertEquals(IntOffset(0, 0), ImmersiveArtGeometry.wholeCoverOffset(1080, 2400, atStart = false))
    }

    @Test
    fun `whole cover is never taller than the fill box allows, and is centred then`() {
        assertEquals(840, ImmersiveArtGeometry.wholeCoverSide(1080, 1200, atStart = false))
        assertEquals(IntOffset(120, 0), ImmersiveArtGeometry.wholeCoverOffset(1080, 1200, atStart = false))
    }

    @Test
    fun `whole cover takes the window height at the start of a landscape window`() {
        assertEquals(1080, ImmersiveArtGeometry.wholeCoverSide(2400, 1080, atStart = true))
        assertEquals(IntOffset(0, 0), ImmersiveArtGeometry.wholeCoverOffset(2400, 1080, atStart = true))
    }

    @Test
    fun `whole cover in a narrow landscape window keeps to the fill width and is centred down`() {
        assertEquals(992, ImmersiveArtGeometry.wholeCoverSide(1600, 1200, atStart = true))
        assertEquals(IntOffset(0, 104), ImmersiveArtGeometry.wholeCoverOffset(1600, 1200, atStart = true))
    }

    @Test
    fun `stored looks read back by name and anything else is fill`() {
        assertEquals(ImmersiveArtworkLook.WHOLE_COVER, ImmersiveArtworkLook.fromStored("WHOLE_COVER"))
        assertEquals(ImmersiveArtworkLook.FILL, ImmersiveArtworkLook.fromStored(null))
        assertEquals(ImmersiveArtworkLook.FILL, ImmersiveArtworkLook.fromStored("SQUARE"))
    }
}
