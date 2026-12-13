package io.github.aedev.flow.player.crossfade

import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeTraceTest {
    @Test
    fun `a line starts with the elapsed realtime so it lines up with a recording`() {
        assertEquals("t=1234 fade end", CrossfadeTrace.line(1234L, "fade end", ""))
        assertEquals("t=1234 fade start kind=skip", CrossfadeTrace.line(1234L, "fade start", "kind=skip"))
    }

    @Test
    fun `an underrun names the player and its buffer`() {
        assertEquals(
            "player=session buffer=35280B/200ms sinceFeed=312ms",
            CrossfadeTrace.underrun("session", 35_280, 200L, 312L),
        )
    }

    @Test
    fun `a track line names the player and the track's format`() {
        assertEquals(
            "player=tail rate=48000 channels=12 encoding=2 offload=false buffer=61440B",
            CrossfadeTrace.track("tail", AudioSink.AudioTrackConfig(2, 48_000, 12, false, false, 61_440)),
        )
    }

    @Test
    fun `levels use a dot whatever the locale`() {
        assertEquals("0.005", CrossfadeTrace.level(0.0049f))
        assertEquals("1.000", CrossfadeTrace.level(1f))
    }
}
