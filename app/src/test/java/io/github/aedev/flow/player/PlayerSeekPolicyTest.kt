package io.github.aedev.flow.player

import androidx.media3.common.C
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayerSeekPolicyTest {
    @Test
    fun `seek at duration is an end boundary seek`() {
        assertThat(isEndBoundarySeek(requestedPositionMs = 120_000L, durationMs = 120_000L)).isTrue()
    }

    @Test
    fun `seek before duration is not an end boundary seek`() {
        assertThat(isEndBoundarySeek(requestedPositionMs = 119_999L, durationMs = 120_000L)).isFalse()
    }

    @Test
    fun `unknown duration is not an end boundary seek`() {
        assertThat(isEndBoundarySeek(requestedPositionMs = 120_000L, durationMs = C.TIME_UNSET)).isFalse()
    }

    @Test
    fun `a known duration caps the seek`() {
        assertThat(seekTarget(1_071_741L, durationMs = 1_071_703L, isLive = false, lengthSeconds = 1_071L)).isEqualTo(1_071_703L)
    }

    @Test
    fun `a skip to the end before the duration is known stops short of the length`() {
        assertThat(seekTarget(1_071_741L, durationMs = C.TIME_UNSET, isLive = false, lengthSeconds = 1_071L)).isEqualTo(1_070_000L)
    }

    @Test
    fun `a length rounded up still stops before the real end`() {
        assertThat(seekTarget(1_071_741L, durationMs = C.TIME_UNSET, isLive = false, lengthSeconds = 1_072L)).isLessThan(1_071_703L)
    }

    @Test
    fun `a seek inside the video is kept while the duration is unknown`() {
        assertThat(seekTarget(968_456L, durationMs = C.TIME_UNSET, isLive = false, lengthSeconds = 1_071L)).isEqualTo(968_456L)
    }

    @Test
    fun `a live seek ignores the length`() {
        assertThat(seekTarget(5_000_000L, durationMs = C.TIME_UNSET, isLive = true, lengthSeconds = 1_071L)).isEqualTo(5_000_000L)
    }

    @Test
    fun `no length and no duration only stops negative seeks`() {
        assertThat(seekTarget(9_999_999L, durationMs = C.TIME_UNSET, isLive = false, lengthSeconds = -1L)).isEqualTo(9_999_999L)
        assertThat(seekTarget(-5L, durationMs = C.TIME_UNSET, isLive = false, lengthSeconds = -1L)).isEqualTo(0L)
    }

    @Test
    fun `a video shorter than the guard lands at the start`() {
        assertThat(seekTarget(5_000L, durationMs = 0L, isLive = false, lengthSeconds = 1L)).isEqualTo(0L)
    }
}
