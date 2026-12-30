package io.github.aedev.flow.ui.components.shorts

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShortsReplayTest {
    private fun shown(
        mode: String,
        ended: Boolean = true,
        sheetOpen: Boolean = false,
        inPip: Boolean = false,
    ) = showsShortsReplay(mode, ended, sheetOpen, inPip)

    @Test
    fun `a short played once offers a replay only at its end`() {
        assertThat(shown(SHORTS_PLAYBACK_ONCE)).isTrue()
        assertThat(shown(SHORTS_PLAYBACK_ONCE, ended = false)).isFalse()
    }

    @Test
    fun `a finished short switched to loop can still be started again`() {
        assertThat(shown(SHORTS_PLAYBACK_LOOP)).isTrue()
    }

    @Test
    fun `modes that move on by themselves never show it`() {
        assertThat(shown(SHORTS_PLAYBACK_AUTO_NEXT)).isFalse()
        assertThat(shown(SHORTS_PLAYBACK_AUTO_INTERVAL)).isFalse()
    }

    @Test
    fun `an open sheet and picture in picture hide it`() {
        assertThat(shown(SHORTS_PLAYBACK_ONCE, sheetOpen = true)).isFalse()
        assertThat(shown(SHORTS_PLAYBACK_ONCE, inPip = true)).isFalse()
    }
}
