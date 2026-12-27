package io.github.aedev.flow.service

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ResumeCardTest {
    @Test
    fun `a video never leaves a card that would start a song`() {
        assertThat(keeps(videoLoaded = true)).isFalse()
        assertThat(keeps(videoLoaded = true, musicLoaded = true)).isFalse()
        assertThat(keeps(cardAllowed = false)).isFalse()
    }

    @Test
    fun `a playing song keeps its card unless the setting is off`() {
        assertThat(keeps(musicLoaded = true, musicPlaying = true, cardAllowed = false)).isTrue()
        assertThat(keeps(videoLoaded = true, musicLoaded = true, musicPlaying = true)).isTrue()
        assertThat(keeps(musicLoaded = true, musicPlaying = true, settingOn = false)).isFalse()
    }

    @Test
    fun `the card left after closing music can still be played`() {
        assertThat(keeps(cardAllowed = true)).isTrue()
    }

    private fun keeps(
        videoLoaded: Boolean = false,
        musicPlaying: Boolean = false,
        musicLoaded: Boolean = false,
        settingOn: Boolean = true,
        cardAllowed: Boolean = true,
    ) = keepsResumeCard(videoLoaded, musicPlaying, musicLoaded, settingOn, cardAllowed)
}
