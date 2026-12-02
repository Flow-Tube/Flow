package io.github.aedev.flow.player.crossfade

import androidx.media3.common.C
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PauseFadePolicyTest {
    private val on = PauseFadePolicy.Settings(enabled = true, fadeMs = 400L)

    @Test
    fun `the fade out is equal power and the fade in quadratic`() {
        assertThat(PauseFadePolicy.outGain(0f)).isEqualTo(1f)
        assertThat(PauseFadePolicy.outGain(0.5f)).isWithin(1e-4f).of(0.7071f)
        assertThat(PauseFadePolicy.outGain(1f)).isWithin(1e-6f).of(0f)
        assertThat(PauseFadePolicy.inGain(0f)).isEqualTo(0f)
        assertThat(PauseFadePolicy.inGain(0.5f)).isEqualTo(0.25f)
        assertThat(PauseFadePolicy.inGain(1f)).isEqualTo(1f)
    }

    @Test
    fun `gains stay between silence and full volume outside the clock`() {
        assertThat(PauseFadePolicy.outGain(1.5f)).isWithin(1e-6f).of(0f)
        assertThat(PauseFadePolicy.inGain(-1f)).isEqualTo(0f)
        assertThat(PauseFadePolicy.progress(800L, 400L)).isEqualTo(1f)
        assertThat(PauseFadePolicy.progress(-10L, 400L)).isEqualTo(0f)
    }

    @Test
    fun `a reversed fade carries on from the level it reached`() {
        for (gain in listOf(0f, 0.2f, 0.5f, 0.9f, 1f)) {
            assertThat(PauseFadePolicy.inGain(PauseFadePolicy.inProgressFrom(gain))).isWithin(1e-4f).of(gain)
            assertThat(PauseFadePolicy.outGain(PauseFadePolicy.outProgressFrom(gain))).isWithin(1e-4f).of(gain)
        }
    }

    @Test
    fun `a pause fades for the chosen length mid song`() {
        assertThat(PauseFadePolicy.fadeOutMs(on, playing = true, remainingMs = 120_000L)).isEqualTo(400L)
        assertThat(PauseFadePolicy.fadeOutMs(on, playing = true, remainingMs = null)).isEqualTo(400L)
    }

    @Test
    fun `a pause near the end fades shorter so the song doesn't end first`() {
        assertThat(PauseFadePolicy.fadeOutMs(on, playing = true, remainingMs = 450L)).isEqualTo(300L)
        assertThat(PauseFadePolicy.fadeOutMs(on, playing = true, remainingMs = 180L)).isEqualTo(0L)
    }

    @Test
    fun `switched off or not playing, a pause is immediate`() {
        assertThat(PauseFadePolicy.fadeOutMs(on.copy(enabled = false), playing = true, remainingMs = 120_000L)).isEqualTo(0L)
        assertThat(PauseFadePolicy.fadeOutMs(on, playing = false, remainingMs = 120_000L)).isEqualTo(0L)
        assertThat(PauseFadePolicy.fadesIn(on.copy(enabled = false), positionMs = 60_000L, remainingMs = 120_000L)).isFalse()
    }

    @Test
    fun `a resume mid song fades in`() {
        assertThat(PauseFadePolicy.fadesIn(on, positionMs = 60_000L, remainingMs = 120_000L)).isTrue()
        assertThat(PauseFadePolicy.fadesIn(on, positionMs = 60_000L, remainingMs = null)).isTrue()
    }

    @Test
    fun `a new song or a restart plays at full volume`() {
        assertThat(PauseFadePolicy.fadesIn(on, positionMs = 0L, remainingMs = 200_000L)).isFalse()
        assertThat(PauseFadePolicy.fadesIn(on, positionMs = 900L, remainingMs = 200_000L)).isFalse()
    }

    @Test
    fun `no fade in where a crossfade would take the song while it rises`() {
        val crossfading = on.copy(crossfadeMs = 6_000L)
        assertThat(PauseFadePolicy.fadesIn(crossfading, positionMs = 60_000L, remainingMs = 9_000L)).isFalse()
        assertThat(PauseFadePolicy.fadesIn(crossfading, positionMs = 60_000L, remainingMs = 10_000L)).isTrue()
        assertThat(PauseFadePolicy.fadesIn(on, positionMs = 60_000L, remainingMs = 500L)).isFalse()
    }

    @Test
    fun `remaining time follows the speed and is unknown without a length`() {
        assertThat(PauseFadePolicy.remainingMs(positionMs = 10_000L, durationMs = 30_000L, speed = 2f)).isEqualTo(10_000L)
        assertThat(PauseFadePolicy.remainingMs(positionMs = 10_000L, durationMs = C.TIME_UNSET, speed = 1f)).isNull()
    }

    @Test
    fun `every offered length is the default or above the shortest fade`() {
        assertThat(PauseFadePolicy.DURATIONS_MS).contains(PauseFadePolicy.DEFAULT_MS)
        assertThat(PauseFadePolicy.DURATIONS_MS).isInOrder()
    }
}
