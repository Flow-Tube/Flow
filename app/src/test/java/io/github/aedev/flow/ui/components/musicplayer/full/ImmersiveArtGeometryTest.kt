package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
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

    @Test
    fun `a square loop lands on the whole still`() {
        val still = ImmersiveArtGeometry.wholeStillRect(1080, 1680, atStart = false)
        assertEquals(IntRect(0, 0, 1080, 1080), still)
        assertEquals(still, ImmersiveArtGeometry.wholeLoopRect(1080, 1680, 1f, atStart = false))
    }

    @Test
    fun `a 9 to 16 canvas shows whole, as tall as the art box, centred across`() {
        assertEquals(IntRect(67, 0, 1012, 1680), ImmersiveArtGeometry.wholeLoopRect(1080, 1680, 9f / 16f, atStart = false))
    }

    @Test
    fun `a loop of unknown shape takes the still's square`() {
        assertEquals(
            ImmersiveArtGeometry.wholeStillRect(1080, 1680, atStart = false),
            ImmersiveArtGeometry.wholeLoopRect(1080, 1680, 0f, atStart = false),
        )
    }

    @Test
    fun `in a landscape box the loop keeps to the start edge, centred down`() {
        assertEquals(IntRect(0, 0, 1080, 1080), ImmersiveArtGeometry.wholeStillRect(1488, 1080, atStart = true))
        assertEquals(IntRect(0, 121, 1488, 958), ImmersiveArtGeometry.wholeLoopRect(1488, 1080, 16f / 9f, atStart = true))
    }

    @Test
    fun `under Fill a tall canvas keeps its whole width and grows past the still's box`() {
        assertEquals(IntRect(0, 0, 1080, 1440), ImmersiveArtGeometry.fillStillRect(1080, 2400, fillScreen = false))
        assertEquals(IntRect(0, 0, 1080, 1920), ImmersiveArtGeometry.fillLoopRect(1080, 2400, 9f / 16f, fillScreen = false))
    }

    @Test
    fun `under Fill a loop taller than the window is the only one cropped`() {
        assertEquals(IntRect(0, 0, 1080, 1200), ImmersiveArtGeometry.fillLoopRect(1080, 1200, 9f / 16f, fillScreen = false))
    }

    @Test
    fun `Full artwork covers the screen with a 9 to 16 canvas, and stops a wider loop at its zoom cap`() {
        assertEquals(IntRect(0, 0, 1080, 2400), ImmersiveArtGeometry.fillLoopRect(1080, 2400, 9f / 16f, fillScreen = true))
        assertEquals(IntRect(0, 0, 1080, 1944), ImmersiveArtGeometry.fillLoopRect(1080, 2400, 3f / 4f, fillScreen = true))
        assertEquals(IntRect(0, 0, 1080, 1458), ImmersiveArtGeometry.fillLoopRect(1080, 2400, 1f, fillScreen = true))
    }

    @Test
    fun `Full artwork never shows a loop smaller than Fill does without it`() {
        assertEquals(
            ImmersiveArtGeometry.fillLoopRect(1080, 2400, 16f / 9f, fillScreen = false),
            ImmersiveArtGeometry.fillLoopRect(1080, 2400, 16f / 9f, fillScreen = true),
        )
    }

    @Test
    fun `under Fill a loop of unknown shape takes the still's box`() {
        assertEquals(
            ImmersiveArtGeometry.fillStillRect(1080, 2400, fillScreen = true),
            ImmersiveArtGeometry.fillLoopRect(1080, 2400, 0f, fillScreen = true),
        )
    }

    @Test
    fun `the landscape shade comes in past the whole cover, and where fill's art fades out`() {
        assertEquals(1080..1344, ImmersiveArtGeometry.landscapeShadeRamp(2400, 1080, ImmersiveArtworkLook.WHOLE_COVER))
        assertEquals(1264..1488, ImmersiveArtGeometry.landscapeShadeRamp(2400, 1080, ImmersiveArtworkLook.FILL))
    }

    @Test
    fun `a loop shorter than the fill box fills the box instead of leaving a band under it`() {
        assertEquals(IntRect(0, 0, 1080, 1440), ImmersiveArtGeometry.fillLoopRect(1080, 2400, 16f / 9f, fillScreen = false))
        assertEquals(IntRect(0, 0, 1080, 1440), ImmersiveArtGeometry.fillLoopRect(1080, 2400, 1f, fillScreen = false))
    }

    @Test
    fun `beside a landscape window's details the loop takes the still's box at the start side`() {
        assertEquals(IntRect(0, 0, 1488, 1080), ImmersiveArtGeometry.fillStillRect(2400, 1080, fillScreen = false, atStart = true))
        assertEquals(IntRect(0, 0, 1488, 1080), ImmersiveArtGeometry.fillLoopRect(2400, 1080, 16f / 9f, fillScreen = false, atStart = true))
    }

    @Test
    fun `landscape Fill's box is wide enough for a square cover, within the details' room`() {
        assertEquals(1488, ImmersiveArtGeometry.fillStartWidth(2400, 1080))
        assertEquals(1344, ImmersiveArtGeometry.fillStartWidth(1920, 1080))
        assertEquals(1792, ImmersiveArtGeometry.fillStartWidth(2560, 1600))
    }

    @Test
    fun `a cover leaves room beside it only in a window wider than the cover`() {
        assertEquals(false, ImmersiveArtGeometry.coverLeavesSides(1080, 2400))
        assertEquals(false, ImmersiveArtGeometry.coverLeavesSides(1080, 1543))
        assertEquals(true, ImmersiveArtGeometry.coverLeavesSides(2400, 1080))
        assertEquals(true, ImmersiveArtGeometry.coverLeavesSides(2560, 1600))
    }

    @Test
    fun `ambient centres the whole art in a band as tall as 1_6 widths`() {
        assertEquals(IntRect(0, 324, 1080, 1404), ImmersiveArtGeometry.ambientRect(1080, 2400, 1f))
        assertEquals(IntRect(0, 560, 1080, 1167), ImmersiveArtGeometry.ambientRect(1080, 2400, 16f / 9f))
        assertEquals(IntRect(54, 0, 1026, 1728), ImmersiveArtGeometry.ambientRect(1080, 2400, 9f / 16f))
        assertEquals(ImmersiveArtGeometry.ambientRect(1080, 2400, 1f), ImmersiveArtGeometry.ambientRect(1080, 2400, 0f))
    }

    @Test
    fun `in a short window ambient's band is the window`() {
        assertEquals(IntRect(140, 0, 940, 800), ImmersiveArtGeometry.ambientRect(1080, 800, 1f))
    }

    @Test
    fun `fade takes fill's landscape shade`() {
        assertEquals(
            ImmersiveArtGeometry.landscapeShadeRamp(2400, 1080, ImmersiveArtworkLook.FILL),
            ImmersiveArtGeometry.landscapeShadeRamp(2400, 1080, ImmersiveArtworkLook.FADE),
        )
    }
}
