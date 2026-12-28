package io.github.aedev.flow.ui.screens.shorts

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** A reel whose streams were found but whose video could not be downloaded stood on its picture until the viewer swiped. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShortsReelReloadTest {
    private val online = MutableStateFlow(true)
    private val lost = MutableStateFlow(false)
    private val reloads = mutableListOf<Long>()
    private var connected = false

    private fun TestScope.watch() =
        backgroundScope.launch {
            reloadLostReel(lost, online) {
                reloads += currentTime
                lost.value = false
                if (!connected) launch { lost.value = true }
            }
        }

    @Test
    fun `a reel that lost the connection is loaded again until it plays`() =
        runTest {
            watch()
            lost.value = true
            advanceTimeBy(1_001L)
            connected = true
            advanceTimeBy(HOUR_MS)

            assertThat(reloads).containsExactly(1_000L, 3_000L).inOrder()
            assertThat(lost.value).isFalse()
        }

    @Test
    fun `a reel that plays is left alone when the network comes and goes`() =
        runTest {
            watch()
            repeat(3) {
                online.value = false
                advanceTimeBy(HOUR_MS)
                online.value = true
                advanceTimeBy(HOUR_MS)
            }

            assertThat(reloads).isEmpty()
        }

    @Test
    fun `the tries run out, and start over when the connection comes back`() =
        runTest {
            watch()
            lost.value = true
            advanceTimeBy(HOUR_MS)
            assertThat(reloads).containsExactly(1_000L, 3_000L, 7_000L, 15_000L).inOrder()
            reloads.clear()

            online.value = false
            advanceTimeBy(HOUR_MS)
            assertThat(reloads).isEmpty()

            connected = true
            online.value = true
            advanceTimeBy(HOUR_MS)

            assertThat(reloads).hasSize(1)
            assertThat(lost.value).isFalse()
        }

    @Test
    fun `a reel that plays its saved start and stops again does not load for ever`() =
        runTest {
            connected = true
            watch()
            repeat(20) {
                lost.value = true
                advanceTimeBy(60_000L)
            }

            assertThat(reloads).hasSize(4)
        }

    @Test
    fun `only a failed connection counts as lost, and the player is let go afterwards`() =
        runTest {
            val listener = slot<Player.Listener>()
            val player =
                mockk<Player>(relaxed = true) {
                    every { playerError } returns error(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
                    every { addListener(capture(listener)) } returns Unit
                }
            val seen = mutableListOf<Boolean>()
            val job = launch { player.connectionLost().toList(seen) }
            runCurrent()

            listener.captured.onPlayerErrorChanged(null)
            listener.captured.onPlayerErrorChanged(error(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
            listener.captured.onPlayerErrorChanged(error(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
            listener.captured.onPlayerErrorChanged(error(PlaybackException.ERROR_CODE_DECODING_FAILED))
            runCurrent()
            job.cancel()
            runCurrent()

            assertThat(seen).containsExactly(true, false, true, false, false).inOrder()
            verify { player.removeListener(listener.captured) }
        }

    private fun error(code: Int) = PlaybackException("test", null, code)

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}
