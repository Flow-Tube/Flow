package io.github.aedev.flow.ui.screens.shorts

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** A reel whose stream YouTube refused stood on its last picture with nothing said (#3130). */
@OptIn(ExperimentalCoroutinesApi::class)
class ShortsReelRecoveryTest {
    private val stopped = MutableStateFlow(false)
    private val failure = ShortsReelFailure().apply { start(SHORT) }
    private var reloads = 0
    private var served = false

    private fun TestScope.watch() =
        backgroundScope.launch {
            recoverStoppedReel(stopped, failure) {
                reloads++
                stopped.value = !served
            }
        }

    @Test
    fun `a stopped reel is loaded again without a word when that works`() =
        runTest {
            served = true
            watch()
            stopped.value = true
            runCurrent()

            assertThat(reloads).isEqualTo(1)
            assertThat(stopped.value).isFalse()
            assertThat(failure.failedShortId).isNull()
        }

    @Test
    fun `a reel that is always refused is tried twice, then the viewer is told`() =
        runTest {
            watch()
            stopped.value = true
            runCurrent()

            assertThat(reloads).isEqualTo(2)
            assertThat(failure.failedShortId).isEqualTo(SHORT)
        }

    @Test
    fun `retry hides the notice and starts over`() =
        runTest {
            watch()
            stopped.value = true
            runCurrent()

            served = true
            failure.retry()
            runCurrent()

            assertThat(reloads).isEqualTo(3)
            assertThat(failure.failedShortId).isNull()
        }

    @Test
    fun `coming back to the app does not start another round`() =
        runTest {
            val first = watch()
            stopped.value = true
            runCurrent()
            first.cancel()
            watch()
            runCurrent()

            assertThat(reloads).isEqualTo(2)
            assertThat(failure.failedShortId).isEqualTo(SHORT)
        }

    @Test
    fun `the next reel starts with its own tries and no notice`() =
        runTest {
            val first = watch()
            stopped.value = true
            runCurrent()
            failure.retry()
            first.cancel()

            failure.start("next")

            assertThat(failure.failedShortId).isNull()
            assertThat(failure.takeTry()).isTrue()
            assertThat(failure.takeTry()).isTrue()
            assertThat(failure.takeTry()).isFalse()
        }

    @Test
    fun `a refused stream stops the reel for good, a lost connection does not`() =
        runTest {
            assertThat(playerWith(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS).stoppedForGood().first()).isTrue()
            assertThat(playerWith(PlaybackException.ERROR_CODE_DECODING_FAILED).stoppedForGood().first()).isTrue()
            assertThat(playerWith(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED).stoppedForGood().first()).isFalse()
            assertThat(playerWith(null).stoppedForGood().first()).isFalse()
        }

    private fun playerWith(code: Int?) =
        mockk<Player>(relaxed = true) { every { playerError } returns code?.let { PlaybackException("test", null, it) } }

    private companion object {
        const val SHORT = "short"
    }
}
