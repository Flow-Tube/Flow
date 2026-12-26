package io.github.aedev.flow.player

import androidx.media3.session.CommandButton
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.player.VideoSessionControls.SeekIcons
import org.junit.Test

class VideoSessionSeekButtonsTest {
    @Test
    fun `the step is off with the switch off, else the double tap step or 10 seconds`() {
        assertThat(VideoSessionControls.seekStepSeconds(enabled = false, doubleTapSeconds = 15)).isNull()
        assertThat(VideoSessionControls.seekStepSeconds(enabled = true, doubleTapSeconds = 15)).isEqualTo(15)
        assertThat(VideoSessionControls.seekStepSeconds(enabled = true, doubleTapSeconds = 0)).isEqualTo(10)
    }

    @Test
    fun `numbered icons for 5, 10, 15 and 30, plain ones otherwise`() {
        val expected =
            mapOf(
                5 to SeekIcons(CommandButton.ICON_SKIP_BACK_5, CommandButton.ICON_SKIP_FORWARD_5),
                10 to SeekIcons(CommandButton.ICON_SKIP_BACK_10, CommandButton.ICON_SKIP_FORWARD_10),
                15 to SeekIcons(CommandButton.ICON_SKIP_BACK_15, CommandButton.ICON_SKIP_FORWARD_15),
                20 to SeekIcons(CommandButton.ICON_SKIP_BACK, CommandButton.ICON_SKIP_FORWARD),
                30 to SeekIcons(CommandButton.ICON_SKIP_BACK_30, CommandButton.ICON_SKIP_FORWARD_30),
            )
        for ((seconds, icons) in expected) assertThat(VideoSessionControls.seekIcons(seconds)).isEqualTo(icons)
    }

    @Test
    fun `a seek stays inside the video when its length is known`() {
        assertThat(VideoSessionControls.seekTarget(positionMs = 4_000, deltaMs = -10_000, durationMs = 60_000)).isEqualTo(0)
        assertThat(VideoSessionControls.seekTarget(positionMs = 55_000, deltaMs = 10_000, durationMs = 60_000)).isEqualTo(60_000)
        assertThat(VideoSessionControls.seekTarget(positionMs = 20_000, deltaMs = 10_000, durationMs = 60_000)).isEqualTo(30_000)
        assertThat(VideoSessionControls.seekTarget(positionMs = 55_000, deltaMs = 10_000, durationMs = -1)).isEqualTo(65_000)
    }
}
