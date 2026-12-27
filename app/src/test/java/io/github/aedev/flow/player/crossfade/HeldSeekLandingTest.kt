package io.github.aedev.flow.player.crossfade

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HeldSeekLandingTest {
    @Test
    fun `a held seek lands where it was aimed when nothing has played`() {
        val landing = HeldSeekLanding().apply { start(targetMs = 60_000L, nowMs = 1_000L) }

        assertThat(landing.at(nowMs = 1_000L, playing = true, speed = 1f)).isEqualTo(60_000L)
    }

    @Test
    fun `it moves on with the time the old position plays`() {
        val landing = HeldSeekLanding().apply { start(targetMs = 60_000L, nowMs = 1_000L) }

        assertThat(landing.at(nowMs = 1_400L, playing = true, speed = 1f)).isEqualTo(60_400L)
        assertThat(landing.at(nowMs = 2_382L, playing = true, speed = 1f)).isEqualTo(61_382L)
    }

    @Test
    fun `it moves at the playback speed`() {
        val landing = HeldSeekLanding().apply { start(targetMs = 10_000L, nowMs = 0L) }

        assertThat(landing.at(nowMs = 1_000L, playing = true, speed = 1.5f)).isEqualTo(11_500L)
    }

    @Test
    fun `it stands still while paused`() {
        val landing = HeldSeekLanding().apply { start(targetMs = 10_000L, nowMs = 0L) }

        assertThat(landing.at(nowMs = 500L, playing = true, speed = 1f)).isEqualTo(10_500L)
        assertThat(landing.at(nowMs = 900L, playing = false, speed = 1f)).isEqualTo(10_500L)
        assertThat(landing.at(nowMs = 1_000L, playing = true, speed = 1f)).isEqualTo(10_600L)
    }

    @Test
    fun `many small reads add up without rounding drift`() {
        val landing = HeldSeekLanding().apply { start(targetMs = 0L, nowMs = 0L) }
        var last = 0L
        for (now in 7L..1_500L step 7L) last = landing.at(nowMs = now, playing = true, speed = 1.25f)

        assertThat(last).isEqualTo((1_498L * 1.25).toLong())
    }

    @Test
    fun `a new seek while one is held starts again from the new target`() {
        val landing = HeldSeekLanding().apply { start(targetMs = 10_000L, nowMs = 0L) }
        landing.at(nowMs = 800L, playing = true, speed = 1f)
        landing.start(targetMs = 90_000L, nowMs = 800L)

        assertThat(landing.at(nowMs = 1_000L, playing = true, speed = 1f)).isEqualTo(90_200L)
    }
}
