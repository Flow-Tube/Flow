package io.github.aedev.flow.ui.components.videoplayer.surface

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoFrameSourceTest {
    @Test
    fun `the file names the video and the moment, as on Flow Desktop`() {
        assertThat(frameFileName("My video", 3_723_900L)).isEqualTo("My video 1h02m03s.png")
        assertThat(frameFileName("My video", 125_000L)).isEqualTo("My video 2m05s.png")
        assertThat(frameFileName("My video", 7_000L)).isEqualTo("My video 7s.png")
    }

    @Test
    fun `the file name keeps every script and drops characters file systems refuse`() {
        assertThat(frameFileName("Мои: видео/1", 0L)).isEqualTo("Мои_ видео_1 0s.png")
        assertThat(frameFileName(null, -5L)).isEqualTo("Flow 0s.png")
        assertThat(frameFileName("  ", 0L)).isEqualTo("Flow 0s.png")
    }

    @Test
    fun `a frame is saved at the video's own size`() {
        assertThat(savedFrameSize(1920, 1080, 1f)).isEqualTo(1920 to 1080)
        assertThat(savedFrameSize(1080, 1920, 1f)).isEqualTo(1080 to 1920)
    }

    @Test
    fun `non-square pixels widen the frame and an 8K frame is held to 4096`() {
        assertThat(savedFrameSize(1440, 1080, 4f / 3f)).isEqualTo(1920 to 1080)
        assertThat(savedFrameSize(7680, 4320, 1f)).isEqualTo(4096 to 2304)
    }

    @Test
    fun `no size before the first frame`() {
        assertThat(savedFrameSize(0, 0, 1f)).isNull()
    }
}
