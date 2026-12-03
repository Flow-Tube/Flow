package io.github.aedev.flow.player.preload

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PreloadPolicyTest {
    private val wanted = ExoPlayer.PreloadConfiguration(3_000_000L)

    private fun preloadUs(
        repeatMode: Int,
        items: Int,
    ) = PreloadPolicy.configuration(repeatMode, items, wanted).targetPreloadDurationUs

    @Test
    fun `preloads when another item follows`() {
        assertThat(preloadUs(Player.REPEAT_MODE_OFF, 2)).isEqualTo(3_000_000L)
        assertThat(preloadUs(Player.REPEAT_MODE_ALL, 2)).isEqualTo(3_000_000L)
    }

    @Test
    fun `never under repeat one, where the next item is the current one`() {
        assertThat(preloadUs(Player.REPEAT_MODE_ONE, 1)).isEqualTo(C.TIME_UNSET)
        assertThat(preloadUs(Player.REPEAT_MODE_ONE, 5)).isEqualTo(C.TIME_UNSET)
    }

    @Test
    fun `never with a single item, even under repeat all`() {
        assertThat(preloadUs(Player.REPEAT_MODE_ALL, 1)).isEqualTo(C.TIME_UNSET)
        assertThat(preloadUs(Player.REPEAT_MODE_OFF, 1)).isEqualTo(C.TIME_UNSET)
        assertThat(preloadUs(Player.REPEAT_MODE_OFF, 0)).isEqualTo(C.TIME_UNSET)
    }
}
