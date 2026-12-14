package io.github.aedev.flow.ui.components.musicplayer.controls

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.player.RepeatMode
import org.junit.Test

class PlayerRowStateTest {
    private fun state(
        liked: Boolean = false,
        downloaded: Boolean = false,
        animatedArtwork: Boolean = false,
    ) = PlayerRowState(
        lyricsActive = false,
        shuffleEnabled = false,
        repeatMode = RepeatMode.OFF,
        queueActive = false,
        sleepTimerActive = false,
        liked = liked,
        downloaded = downloaded,
        animatedArtwork = animatedArtwork,
    )

    @Test
    fun `like and download in the row light up for a liked or downloaded song`() {
        assertThat(state().isChecked(PlayerRowButton.LIKE)).isFalse()
        assertThat(state().isChecked(PlayerRowButton.DOWNLOAD)).isFalse()
        assertThat(state(liked = true).isChecked(PlayerRowButton.LIKE)).isTrue()
        assertThat(state(downloaded = true).isChecked(PlayerRowButton.DOWNLOAD)).isTrue()
    }

    @Test
    fun `like and download in the row change their icon with the song's state`() {
        assertThat(state(liked = true).iconFor(PlayerRowButton.LIKE)).isNotEqualTo(state().iconFor(PlayerRowButton.LIKE))
        assertThat(state(downloaded = true).iconFor(PlayerRowButton.DOWNLOAD)).isNotEqualTo(state().iconFor(PlayerRowButton.DOWNLOAD))
    }

    @Test
    fun `the animated artwork button lights up while the setting is on`() {
        assertThat(state().isChecked(PlayerRowButton.ANIMATED_ARTWORK)).isFalse()
        assertThat(state(animatedArtwork = true).isChecked(PlayerRowButton.ANIMATED_ARTWORK)).isTrue()
    }
}
