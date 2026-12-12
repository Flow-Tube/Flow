package io.github.aedev.flow.ui.components.videoplayer.subtitle

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CaptionBoxSpanTest {
    @Test
    fun `edges Media3 draws as a separate copy take two passes`() {
        assertThat(CaptionBoxPass.perDraw(SubtitleEdgeType.OUTLINE)).isEqualTo(2)
        assertThat(CaptionBoxPass.perDraw(SubtitleEdgeType.RAISED)).isEqualTo(2)
        assertThat(CaptionBoxPass.perDraw(SubtitleEdgeType.DEPRESSED)).isEqualTo(2)
        assertThat(CaptionBoxPass.perDraw(SubtitleEdgeType.NONE)).isEqualTo(1)
        assertThat(CaptionBoxPass.perDraw(SubtitleEdgeType.DROP_SHADOW)).isEqualTo(1)
    }

    @Test
    fun `the box draws on the first pass of every draw and only there`() {
        val twoPasses = (0 until 6).map { CaptionBoxPass.drawsOn(it, passesPerDraw = 2) }
        val onePass = (0 until 3).map { CaptionBoxPass.drawsOn(it, passesPerDraw = 1) }

        assertThat(twoPasses).containsExactly(true, false, true, false, true, false).inOrder()
        assertThat(onePass).containsExactly(true, true, true).inOrder()
    }

    @Test
    fun `a plain box pads the sides like Media3's window`() {
        val box = CaptionBoxGeometry.of(left = 0, right = 300, top = 0, bottom = 80, textSizePx = 40f, borderWidthPx = 0f)

        assertThat(box.left).isEqualTo(-5f)
        assertThat(box.right).isEqualTo(305f)
        assertThat(box.top).isEqualTo(0f)
        assertThat(box.bottom).isEqualTo(80f)
    }

    @Test
    fun `a border and a round corner add room so the text keeps clear of them`() {
        val box =
            CaptionBoxGeometry.of(
                left = 0,
                right = 300,
                top = 0,
                bottom = 80,
                textSizePx = 40f,
                borderWidthPx = 4f,
                cornerRadiusPx = 20f,
            )

        assertThat(box.left).isEqualTo(-15f)
        assertThat(box.right).isEqualTo(315f)
        assertThat(box.top).isEqualTo(0f)
        assertThat(box.bottom).isEqualTo(80f)
        assertThat(box.strokeInset).isEqualTo(2f)
    }
}
