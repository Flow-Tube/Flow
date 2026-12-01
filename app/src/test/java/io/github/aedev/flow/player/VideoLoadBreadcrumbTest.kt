package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoLoadBreadcrumbTest {
    @Test
    fun `the start names the height and the buffer`() {
        assertThat(VideoLoadBreadcrumb.start("abc", audioOnly = false, height = 1080, buffer = "min=8000ms target=4MB"))
            .isEqualTo("load abc audioOnly=false height=1080p buffer min=8000ms target=4MB")
        assertThat(VideoLoadBreadcrumb.start("abc", audioOnly = true, height = 0, buffer = "unknown")).contains("height=auto")
    }

    @Test
    fun `the source says how the video was played`() {
        fun source(
            loaded: Boolean = true,
            sabr: Boolean = false,
            local: Boolean = false,
            hls: Boolean = false,
            dash: Boolean = false,
            ladder: Boolean = false,
        ) = VideoLoadBreadcrumb.source("abc", loaded, sabr, local, hls, dash, ladder)

        assertThat(source(sabr = true, dash = true)).isEqualTo("source abc sabr")
        assertThat(source(local = true, sabr = true)).isEqualTo("source abc local")
        assertThat(source(dash = true)).isEqualTo("source abc dash")
        assertThat(source(ladder = true)).isEqualTo("source abc ladder")
        assertThat(source()).isEqualTo("source abc progressive")
        assertThat(source(loaded = false, sabr = true)).isEqualTo("source abc failed")
    }
}
