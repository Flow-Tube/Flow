package io.github.aedev.flow.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BarShownUnderVideoMiniTest {
    private fun shown(
        inPip: Boolean = false,
        barOnScreen: Boolean = true,
        usesRail: Boolean = false,
        barScrolledIntoView: Boolean = true,
        musicPlayerCovering: Boolean = false,
    ) = barShownUnderVideoMini(inPip, barOnScreen, usesRail, barScrolledIntoView, musicPlayerCovering)

    @Test
    fun `a tab page keeps the mini player above the bar whatever the video player is doing`() {
        assertThat(shown()).isTrue()
    }

    @Test
    fun `pages without the bar rest the mini player on the system inset`() {
        assertThat(shown(barOnScreen = false)).isFalse()
        assertThat(shown(usesRail = true)).isFalse()
        assertThat(shown(inPip = true)).isFalse()
    }

    @Test
    fun `a bar scrolled away or covered by the music player leaves no room for it`() {
        assertThat(shown(barScrolledIntoView = false)).isFalse()
        assertThat(shown(musicPlayerCovering = true)).isFalse()
    }
}
