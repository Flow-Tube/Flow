package io.github.aedev.flow.ui.components.musicplayer.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsBlurTest {
    private fun steps(
        blur: Boolean = true,
        synced: Boolean = true,
        active: Boolean = false,
        background: Boolean = false,
        followsSong: Boolean = true,
        distance: Int = 2,
    ) = lyricsBlurSteps(blur, synced, active, background, followsSong, distance)

    @Test
    fun `lines away from the sung one blur more with distance, up to four steps`() {
        assertThat(steps(distance = 1)).isEqualTo(1)
        assertThat(steps(distance = 3)).isEqualTo(3)
        assertThat(steps(distance = 9)).isEqualTo(4)
    }

    @Test
    fun `browsing the lyrics shows every line sharp`() {
        assertThat(steps(followsSong = false, distance = 9)).isEqualTo(0)
    }

    @Test
    fun `the sung line, background vocals, unsynced lyrics and the switch off never blur`() {
        assertThat(steps(active = true)).isEqualTo(0)
        assertThat(steps(background = true)).isEqualTo(0)
        assertThat(steps(synced = false)).isEqualTo(0)
        assertThat(steps(blur = false)).isEqualTo(0)
    }
}
