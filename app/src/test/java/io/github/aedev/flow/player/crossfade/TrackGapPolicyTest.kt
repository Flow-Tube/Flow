package io.github.aedev.flow.player.crossfade

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TrackGapPolicyTest {
    private val on = TrackGapPolicy.Settings(gapMs = 3_000L)
    private val nextSong =
        TrackGapPolicy.Moment(hasNext = true, repeatsOne = false, pausesAtEndOfSong = false, nextIsSameAlbum = false)

    @Test
    fun `a gap goes before the next song`() {
        assertThat(TrackGapPolicy.pausesBeforeNext(on, nextSong)).isTrue()
    }

    @Test
    fun `off by default and at zero`() {
        assertThat(TrackGapPolicy.pausesBeforeNext(TrackGapPolicy.Settings(), nextSong)).isFalse()
        assertThat(TrackGapPolicy.DURATIONS_MS.first()).isEqualTo(0L)
    }

    @Test
    fun `no gap while crossfading`() {
        assertThat(TrackGapPolicy.pausesBeforeNext(on.copy(crossfading = true), nextSong)).isFalse()
    }

    @Test
    fun `no gap after the last song or into a repeat of the same song`() {
        assertThat(TrackGapPolicy.pausesBeforeNext(on, nextSong.copy(hasNext = false))).isFalse()
        assertThat(TrackGapPolicy.pausesBeforeNext(on, nextSong.copy(repeatsOne = true))).isFalse()
    }

    @Test
    fun `the sleep timer's end of song wins over the gap`() {
        assertThat(TrackGapPolicy.pausesBeforeNext(on, nextSong.copy(pausesAtEndOfSong = true))).isFalse()
    }

    @Test
    fun `songs of one album play straight on only while albums are kept gapless`() {
        val sameAlbum = nextSong.copy(nextIsSameAlbum = true)
        assertThat(TrackGapPolicy.pausesBeforeNext(on, sameAlbum)).isFalse()
        assertThat(TrackGapPolicy.pausesBeforeNext(on.copy(keepAlbumsGapless = false), sameAlbum)).isTrue()
    }
}
