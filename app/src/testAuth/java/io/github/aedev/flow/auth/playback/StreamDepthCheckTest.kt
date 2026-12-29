package io.github.aedev.flow.auth.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StreamDepthCheckTest {
    @Test
    fun `a song is read past its first minute`() {
        val offset = StreamDepthCheck.depthOffset(lengthBytes = 8_000_000, durationMs = 240_000)

        assertThat(offset * 240_000 / 8_000_000).isAtLeast(75_000)
        assertThat(offset).isLessThan(8_000_000)
    }

    @Test
    fun `a short song is read at its end`() {
        assertThat(StreamDepthCheck.depthOffset(1_000_000, 30_000)).isEqualTo(1_000_000 - StreamDepthCheck.READ_BYTES)
        assertThat(StreamDepthCheck.depthOffset(1_000_000, 80_001)).isEqualTo(1_000_000 - StreamDepthCheck.READ_BYTES)
        assertThat(StreamDepthCheck.depthOffset(100, 30_000)).isEqualTo(0)
    }

    @Test
    fun `a passed check stands for its account for a day, across restarts`() {
        val check = StreamCheck.decode(StreamCheck("one", 1_000).encode())!!

        assertThat(check.standsFor("one", 2_000)).isTrue()
        assertThat(check.standsFor("two", 2_000)).isFalse()
        assertThat(check.standsFor("one", 1_000 + StreamCheck.STANDS_MS)).isFalse()
        assertThat(check.standsFor("one", 500)).isFalse()
        assertThat(StreamCheck.decode("broken")).isNull()
        assertThat(StreamCheck.decode(null)).isNull()
    }
}
