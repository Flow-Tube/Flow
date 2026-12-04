package io.github.aedev.flow.ui.components.videoplayer.subtitle

import androidx.media3.common.text.Cue
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SubtitlePositionTest {
    @Test
    fun `fullscreen reaches the screen height in whole steps`() {
        assertThat(SubtitlePosition.fullscreenMax(411.4f)).isEqualTo(410f)
        assertThat(SubtitlePosition.fullscreenMax(915f)).isEqualTo(910f)
    }

    @Test
    fun `a short screen still offers the player range`() {
        assertThat(SubtitlePosition.fullscreenMax(240f)).isEqualTo(SubtitlePosition.PLAYER_MAX)
    }

    @Test
    fun `the last stop is Top and every other stop is a gap`() {
        val max = 410f

        assertThat(SubtitlePosition.sliderRange(max).endInclusive).isEqualTo(420f)
        assertThat(SubtitlePosition.sliderSteps(max)).isEqualTo(41)
        assertThat(SubtitlePosition.fromSlider(420f, max)).isEqualTo(SubtitlePosition.TOP)
        assertThat(SubtitlePosition.fromSlider(410f, max)).isEqualTo(410f)
        assertThat(SubtitlePosition.toSlider(SubtitlePosition.TOP, max)).isEqualTo(420f)
    }

    @Test
    fun `a gap past a smaller screen's range shows at its end`() {
        assertThat(SubtitlePosition.toSlider(800f, 410f)).isEqualTo(410f)
    }

    @Test
    fun `top captions stack from the first line down`() {
        val cues =
            listOf(
                Cue.Builder().setText("one\ntwo").build(),
                Cue.Builder().setText("three").build(),
            )

        val placed = topAnchored(cues)

        assertThat(placed.map { it.line }).containsExactly(0f, 2f).inOrder()
        assertThat(placed.map { it.lineType }).containsExactly(Cue.LINE_TYPE_NUMBER, Cue.LINE_TYPE_NUMBER)
        assertThat(placed.map { it.lineAnchor }).containsExactly(Cue.ANCHOR_TYPE_START, Cue.ANCHOR_TYPE_START)
    }
}
