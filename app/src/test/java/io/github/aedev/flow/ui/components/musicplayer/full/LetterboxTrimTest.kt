package io.github.aedev.flow.ui.components.musicplayer.full

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LetterboxTrimTest {
    private fun frame(
        bars: Int,
        rows: Int = 96,
        picture: Int = 180,
    ) = IntArray(rows) { if (it < bars || it >= rows - bars) 8 else picture }

    @Test
    fun `even dark bands at the top and bottom are measured as bars, with the blended row`() {
        assertThat(LetterboxTrim.barFraction(frame(bars = 12))).isWithin(0.001f).of(13f / 96f)
    }

    @Test
    fun `uneven bands zoom past the thicker one, and a dim sliver counts as none`() {
        val uneven = IntArray(96) { if (it < 5 || it >= 92) 8 else 180 }
        assertThat(LetterboxTrim.barFraction(uneven)).isWithin(0.001f).of(6f / 96f)
        assertThat(LetterboxTrim.barFraction(IntArray(96) { if (it == 0 || it == 95) 24 else 180 })).isEqualTo(0f)
    }

    @Test
    fun `a dark edge without a bar at the other one is picture`() {
        val darkTopOnly = IntArray(96) { if (it < 8) 8 else 180 }
        assertThat(LetterboxTrim.barFraction(darkTopOnly)).isEqualTo(0f)
    }

    @Test
    fun `a dark scene at one edge over a thin bar keeps to the bar`() {
        val darkBottom = IntArray(96) { if (it < 4 || it >= 60) 8 else 180 }
        assertThat(LetterboxTrim.barFraction(darkBottom)).isWithin(0.001f).of(5f / 96f)
    }

    @Test
    fun `a logo reaching into a bar leaves the row dark, and a picture row with dark patches reads bright`() {
        assertThat(LetterboxTrim.rowLevel(IntArray(32) { if (it < 6) 255 else 4 })).isEqualTo(4)
        assertThat(LetterboxTrim.rowLevel(IntArray(32) { if (it < 10) 10 else 120 })).isEqualTo(120)
    }

    @Test
    fun `a frame is dark only when nothing in it is bright`() {
        val nearBlack = 0xFF101010.toInt()
        val blue = 0xFF80A0FF.toInt()

        assertThat(LetterboxTrim.isDark(IntArray(64) { nearBlack })).isTrue()
        assertThat(LetterboxTrim.isDark(IntArray(64) { if (it == 40) blue else nearBlack })).isFalse()
    }

    @Test
    fun `a dark scene says nothing about bars`() {
        assertThat(LetterboxTrim.barFraction(frame(bars = 6, picture = 40))).isNull()
    }

    @Test
    fun `a 16 to 9 frame with film bars zooms just enough to fill a wide box`() {
        val bar = (1f - (16f / 9f) / 2.39f) / 2f
        val zoom = LetterboxTrim.extraScale(1920f, 1080f, 1920f, 1080f, FrameBars(rows = bar))
        assertThat(zoom).isWithin(0.01f).of(2.39f / (16f / 9f))
    }

    @Test
    fun `no bars, or a box whose zoom already crops them, needs no more zoom`() {
        assertThat(LetterboxTrim.extraScale(1080f, 1920f, 1920f, 1080f, FrameBars.NONE)).isEqualTo(1f)
        assertThat(LetterboxTrim.extraScale(1080f, 400f, 1920f, 1080f, FrameBars(rows = 0.1f))).isEqualTo(1f)
    }

    @Test
    fun `the zoom never passes its cap`() {
        assertThat(LetterboxTrim.extraScale(1080f, 1920f, 1920f, 1080f, FrameBars(rows = 0.3f))).isEqualTo(LetterboxTrim.MAX_ZOOM)
    }

    @Test
    fun `a still keeps only its picture rows, each dark edge measured on its own`() {
        val uneven = IntArray(180) { if (it < 10 || it >= 173) 0 else 150 }
        assertThat(LetterboxTrim.pictureRows(uneven, height = 720)).isEqualTo(44 until 688)
    }

    @Test
    fun `a still with no bars, slivers, or a dark scene keeps every row`() {
        assertThat(LetterboxTrim.pictureRows(IntArray(180) { 150 }, height = 720)).isEqualTo(0 until 720)
        assertThat(LetterboxTrim.pictureRows(IntArray(180) { if (it < 2) 24 else 150 }, height = 720)).isEqualTo(0 until 720)
        assertThat(LetterboxTrim.pictureRows(IntArray(180) { 20 }, height = 720)).isEqualTo(0 until 720)
    }

    @Test
    fun `a dark edge wider than a bar is the picture's own`() {
        assertThat(LetterboxTrim.pictureRows(IntArray(180) { if (it < 60) 0 else 150 }, height = 720)).isEqualTo(0 until 720)
    }

    // The luma of the frames in #2439: bars of 7 to 10 of 720 rows, and of 95 and 125 of 1280 columns.
    @Test
    fun `black bars of one percent are found`() {
        val rows = IntArray(360) { if (it < 4 || it >= 355) 2 else 120 }
        assertThat(LetterboxTrim.barFraction(rows)).isWithin(0.001f).of(6f / 360f)
        assertThat(LetterboxTrim.pictureRows(rows, height = 720)).isEqualTo(10 until 708)
    }

    @Test
    fun `a dark scene at one edge over a one percent bar keeps to the bar`() {
        val rows = IntArray(360) { if (it < 54 || it >= 355) 2 else 120 }
        assertThat(LetterboxTrim.barFraction(rows)).isWithin(0.001f).of(6f / 360f)
    }

    @Test
    fun `side bars are found when black, and a dim stage is picture`() {
        val columns = IntArray(360) { if (it < 35 || it >= 333) 2 else 120 }
        assertThat(LetterboxTrim.sideFraction(columns)).isWithin(0.001f).of(36f / 360f)
        assertThat(LetterboxTrim.sideFraction(IntArray(360) { if (it < 35 || it >= 333) 24 else 120 })).isEqualTo(0f)
    }

    @Test
    fun `a picture darkening towards its edges has no bars`() {
        val vignette = IntArray(360) { minOf(it, 359 - it) }
        assertThat(LetterboxTrim.barFraction(vignette)).isEqualTo(0f)
        assertThat(LetterboxTrim.sideFraction(vignette)).isEqualTo(0f)
    }

    @Test
    fun `samples keep only the bars they agree on, and the picture's shape leaves the bars out`() {
        assertThat(FrameBars(0.1f, 0f).common(FrameBars(0.02f, 0.1f))).isEqualTo(FrameBars(0.02f, 0f))
        assertThat(FrameBars(columns = 0.125f).pictureAspect(16f / 9f)).isWithin(0.001f).of(4f / 3f)
        assertThat(FrameBars(columns = 0.1f).pictureAspect(0f)).isEqualTo(0f)
    }
}
