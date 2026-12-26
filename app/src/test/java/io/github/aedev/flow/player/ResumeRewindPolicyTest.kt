package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ResumeRewindPolicyTest {
    private fun target(
        positionMs: Long = 120_000L,
        pausedForMs: Long = 40_000L,
        rewindMs: Long = 10_000L,
        minPauseMs: Long = 30_000L,
        isLive: Boolean = false,
    ) = ResumeRewindPolicy.target(positionMs, pausedForMs, rewindMs, minPauseMs, isLive)

    @Test
    fun `a long enough pause rewinds by the set amount`() {
        assertThat(target()).isEqualTo(110_000L)
    }

    @Test
    fun `a short pause carries on where it stopped`() {
        assertThat(target(pausedForMs = 5_000L)).isNull()
    }

    @Test
    fun `off and live never rewind`() {
        assertThat(target(rewindMs = 0L)).isNull()
        assertThat(target(isLive = true)).isNull()
    }

    @Test
    fun `a minimum of zero rewinds after every pause`() {
        assertThat(target(pausedForMs = 0L, minPauseMs = 0L)).isEqualTo(110_000L)
    }

    @Test
    fun `the rewind stops at the start`() {
        assertThat(target(positionMs = 4_000L)).isEqualTo(0L)
    }
}
