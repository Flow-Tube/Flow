package io.github.aedev.flow.ui.screens.settings.integrations

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AiHiddenPartsTest {
    @Test
    fun `with both switches on a zero count is left out while the other is not`() {
        assertThat(aiHiddenParts(channels = 17, artists = 7, channelsOn = true, musicOn = true)).isEqualTo(AiHiddenParts.BOTH)
        assertThat(aiHiddenParts(channels = 0, artists = 7, channelsOn = true, musicOn = true)).isEqualTo(AiHiddenParts.ARTISTS)
        assertThat(aiHiddenParts(channels = 17, artists = 0, channelsOn = true, musicOn = true)).isEqualTo(AiHiddenParts.CHANNELS)
    }

    @Test
    fun `a single switch names its own count even when it is zero`() {
        assertThat(aiHiddenParts(channels = 0, artists = 7, channelsOn = true, musicOn = false)).isEqualTo(AiHiddenParts.CHANNELS)
        assertThat(aiHiddenParts(channels = 17, artists = 0, channelsOn = false, musicOn = true)).isEqualTo(AiHiddenParts.ARTISTS)
    }
}
