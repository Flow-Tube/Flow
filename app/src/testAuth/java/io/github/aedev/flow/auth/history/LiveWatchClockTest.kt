package io.github.aedev.flow.auth.history

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LiveWatchClockTest {
    private val clock = LiveWatchClock()

    @Test
    fun `a stream counts the time between regular calls, starting over with another stream`() {
        assertThat(clock.played("a", 3_000L)).isEqualTo(0L)
        assertThat(clock.played("a", 10_000L)).isEqualTo(7_000L)
        assertThat(clock.played("a", 20_000L)).isEqualTo(17_000L)
        assertThat(clock.played("b", 23_000L)).isEqualTo(0L)
    }

    @Test
    fun `a pause is not watching`() {
        clock.played("a", 3_000L)

        assertThat(clock.played("a", 603_000L)).isEqualTo(0L)
    }
}
