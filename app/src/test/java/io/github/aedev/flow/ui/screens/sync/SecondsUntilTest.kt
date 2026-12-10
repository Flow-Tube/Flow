package io.github.aedev.flow.ui.screens.sync

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SecondsUntilTest {
    @Test
    fun `whole seconds left are counted from the wall clock`() {
        assertThat(secondsUntil(expiresAtEpochSeconds = 1_000L, nowMs = 940_000L)).isEqualTo(60L)
        assertThat(secondsUntil(expiresAtEpochSeconds = 1_000L, nowMs = 940_999L)).isEqualTo(60L)
        assertThat(secondsUntil(expiresAtEpochSeconds = 1_000L, nowMs = 999_000L)).isEqualTo(1L)
    }

    @Test
    fun `an expired code reads zero, never a negative count`() {
        assertThat(secondsUntil(expiresAtEpochSeconds = 1_000L, nowMs = 1_000_000L)).isEqualTo(0L)
        assertThat(secondsUntil(expiresAtEpochSeconds = 1_000L, nowMs = 9_000_000L)).isEqualTo(0L)
    }
}
