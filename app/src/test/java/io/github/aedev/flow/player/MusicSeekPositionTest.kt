package io.github.aedev.flow.player

import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.After
import org.junit.Before
import org.junit.Test

class MusicSeekPositionTest {
    private val listener = slot<Player.Listener>()

    @Before
    fun listen() {
        val player = mockk<Player>(relaxed = true)
        every { player.addListener(capture(listener)) } returns Unit
        EnhancedMusicPlayerManager::class.java
            .getDeclaredMethod("setupPlayerListener", Player::class.java)
            .apply { isAccessible = true }
            .invoke(EnhancedMusicPlayerManager, player)
    }

    @After
    fun reset() = moved(to = 0L, Player.DISCONTINUITY_REASON_SEEK)

    @Test
    fun `a seek made outside the seek bar shows while nothing plays`() {
        moved(to = 129_428L, Player.DISCONTINUITY_REASON_SEEK)
        assertThat(EnhancedMusicPlayerManager.currentPosition.value).isEqualTo(129_428L)

        moved(to = 0L, Player.DISCONTINUITY_REASON_SEEK)

        assertThat(EnhancedMusicPlayerManager.currentPosition.value).isEqualTo(0L)
        assertThat(EnhancedMusicPlayerManager.playerState.value.position).isEqualTo(0L)
        assertThat(EnhancedMusicPlayerManager.getCurrentPosition()).isEqualTo(0L)
    }

    @Test
    fun `a jump that is not a seek leaves the shown position to the player loop`() {
        moved(to = 5_000L, Player.DISCONTINUITY_REASON_SEEK)
        moved(to = 90_000L, Player.DISCONTINUITY_REASON_INTERNAL)

        assertThat(EnhancedMusicPlayerManager.currentPosition.value).isEqualTo(5_000L)
    }

    private fun moved(
        to: Long,
        reason: Int,
    ) = listener.captured.onPositionDiscontinuity(at(0L), at(to), reason)

    private fun at(positionMs: Long) = Player.PositionInfo(null, 0, null, null, 0, positionMs, positionMs, -1, -1)
}
