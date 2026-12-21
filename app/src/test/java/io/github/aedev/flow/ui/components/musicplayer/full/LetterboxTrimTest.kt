package io.github.aedev.flow.ui.components.musicplayer.full

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LetterboxTrimTest {
    private fun frame(
        bars: Int,
        rows: Int = 48,
        picture: Int = 180,
    ) = IntArray(rows) { if (it < bars || it >= rows - bars) 8 else picture }

    @Test
    fun `even dark bands at the top and bottom are measured as bars`() {
        assertThat(LetterboxTrim.barFraction(frame(bars = 6))).isWithin(0.001f).of(0.125f)
    }

    @Test
    fun `uneven bands count as the thinner one, and slivers count as none`() {
        val uneven = IntArray(48) { if (it < 2 || it >= 42) 8 else 180 }
        assertThat(LetterboxTrim.barFraction(uneven)).isWithin(0.001f).of(2f / 48f)
        assertThat(LetterboxTrim.barFraction(frame(bars = 1))).isEqualTo(0f)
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
        val zoom = LetterboxTrim.extraScale(1920f, 1080f, 1920f, 1080f, bar)
        assertThat(zoom).isWithin(0.01f).of(2.39f / (16f / 9f))
    }

    @Test
    fun `no bars, or a box whose zoom already crops them, needs no more zoom`() {
        assertThat(LetterboxTrim.extraScale(1080f, 1920f, 1920f, 1080f, 0f)).isEqualTo(1f)
        assertThat(LetterboxTrim.extraScale(1080f, 400f, 1920f, 1080f, 0.1f)).isEqualTo(1f)
    }

    @Test
    fun `the zoom never passes its cap`() {
        assertThat(LetterboxTrim.extraScale(1080f, 1920f, 1920f, 1080f, 0.3f)).isEqualTo(LetterboxTrim.MAX_ZOOM)
    }

    @Test
    fun `a still keeps only its picture rows, each dark edge measured on its own`() {
        val uneven = IntArray(180) { if (it < 10 || it >= 173) 0 else 150 }
        assertThat(LetterboxTrim.pictureRows(uneven, height = 720)).isEqualTo(44 until 688)
    }

    @Test
    fun `a still with no bars, slivers, or a dark scene keeps every row`() {
        assertThat(LetterboxTrim.pictureRows(IntArray(180) { 150 }, height = 720)).isEqualTo(0 until 720)
        assertThat(LetterboxTrim.pictureRows(IntArray(180) { if (it < 2) 0 else 150 }, height = 720)).isEqualTo(0 until 720)
        assertThat(LetterboxTrim.pictureRows(IntArray(180) { 20 }, height = 720)).isEqualTo(0 until 720)
    }

    @Test
    fun `a dark edge wider than a bar is the picture's own`() {
        assertThat(LetterboxTrim.pictureRows(IntArray(180) { if (it < 60) 0 else 150 }, height = 720)).isEqualTo(0 until 720)
    }
}
