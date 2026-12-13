package io.github.aedev.flow.player.crossfade

import androidx.media3.common.C
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SeekCrossfadePolicyTest {
    private val on = SeekCrossfadePolicy.Settings(enabled = true, fadeMs = 500L)
    private val moment =
        SeekCrossfadePolicy.Moment(
            playing = true,
            crossfaderFree = true,
            live = false,
            positionMs = 60_000L,
            targetMs = 120_000L,
            durationMs = 240_000L,
            speed = 1f,
            songFadeMs = 0L,
            leadMs = 500L,
        )

    @Test
    fun `a seek while playing fades once the option is on`() {
        assertThat(SeekCrossfadePolicy.fades(on, moment)).isTrue()
        assertThat(SeekCrossfadePolicy.fades(SeekCrossfadePolicy.Settings(), moment)).isFalse()
    }

    @Test
    fun `the option is off by default at half a second`() {
        assertThat(SeekCrossfadePolicy.Settings().enabled).isFalse()
        assertThat(SeekCrossfadePolicy.Settings().fadeMs).isEqualTo(500L)
        assertThat(SeekCrossfadePolicy.DURATIONS_MS).contains(SeekCrossfadePolicy.DEFAULT_MS)
    }

    @Test
    fun `a paused song, a live stream or a crossfade already under way seek plainly`() {
        assertThat(SeekCrossfadePolicy.fades(on, moment.copy(playing = false))).isFalse()
        assertThat(SeekCrossfadePolicy.fades(on, moment.copy(live = true))).isFalse()
        assertThat(SeekCrossfadePolicy.fades(on, moment.copy(crossfaderFree = false))).isFalse()
    }

    @Test
    fun `a seek into the song's last moments leaves the end to the song crossfade`() {
        assertThat(SeekCrossfadePolicy.fades(on, moment.copy(targetMs = 239_000L))).isFalse()
        assertThat(SeekCrossfadePolicy.fades(on, moment.copy(targetMs = 237_000L))).isTrue()
        val songFades = moment.copy(songFadeMs = 6_000L)
        assertThat(SeekCrossfadePolicy.fades(on, songFades.copy(targetMs = 232_000L))).isFalse()
        assertThat(SeekCrossfadePolicy.fades(on, songFades.copy(targetMs = 228_000L))).isTrue()
    }

    @Test
    fun `the old position needs room to play on`() {
        assertThat(SeekCrossfadePolicy.fades(on, moment.copy(positionMs = 239_000L, targetMs = 10_000L))).isFalse()
        assertThat(SeekCrossfadePolicy.fades(on, moment.copy(positionMs = 238_000L, targetMs = 10_000L))).isTrue()
    }

    @Test
    fun `a song of unknown length still fades`() {
        assertThat(SeekCrossfadePolicy.fades(on, moment.copy(durationMs = C.TIME_UNSET))).isTrue()
    }

    @Test
    fun `a faster song needs more room at the end`() {
        val fast = moment.copy(targetMs = 238_200L)
        assertThat(SeekCrossfadePolicy.fades(on, fast)).isTrue()
        assertThat(SeekCrossfadePolicy.fades(on, fast.copy(speed = 2f))).isFalse()
    }

    @Test
    fun `a seek takes over from a muted end tail but not from a fade that sounds`() {
        val free = CrossfadeStage.entries.filter(SeekCrossfadePolicy::crossfaderFree)
        assertThat(free)
            .containsExactly(CrossfadeStage.IDLE, CrossfadeStage.PREPARED, CrossfadeStage.WAITING_FOR_TAIL, CrossfadeStage.ALIGNING)
    }
}
