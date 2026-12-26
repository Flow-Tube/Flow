package io.github.aedev.flow.player.renderer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SpeedHoldTest {
    @Test
    fun `without a hold the rate follows the playing speed`() {
        val hold = SpeedHold()

        assertThat(hold.rateSpeed(1.5f)).isEqualTo(1.5f)
    }

    @Test
    fun `a hold keeps the rate at the speed it started from`() {
        val hold = SpeedHold()
        hold.begin(1f)

        assertThat(hold.rateSpeed(2f)).isEqualTo(1f)
        assertThat(hold.rateSpeed(3f)).isEqualTo(1f)
    }

    @Test
    fun `a hold from a custom speed keeps that speed`() {
        val hold = SpeedHold()
        hold.begin(1.25f)

        assertThat(hold.rateSpeed(2.5f)).isEqualTo(1.25f)
    }

    @Test
    fun `after the hold the rate follows the playing speed again`() {
        val hold = SpeedHold()
        hold.begin(1f)
        hold.end()

        assertThat(hold.rateSpeed(2f)).isEqualTo(2f)
    }
}
