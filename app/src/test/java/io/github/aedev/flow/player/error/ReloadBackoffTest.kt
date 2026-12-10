package io.github.aedev.flow.player.error

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

/**
 * A video whose stream keeps failing used to be reloaded once a second without end, which with no
 * connection means all night under the player's wake lock. The reload still never gives up, so playback
 * comes back by itself, but it now spaces its tries out and takes the returning connection as its cue.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReloadBackoffTest {
    private fun backoff() = ReloadBackoff(firstDelayMs = 1_000L, maxDelayMs = 30_000L, quietMs = 60_000L)

    /** Asks for a reload the moment the previous one failed, [failsAfterMs] after it ran. */
    private fun ReloadBackoff.delaysOfAnOutage(
        count: Int,
        failsAfterMs: Long = 500L,
        videoId: String? = "video",
    ): List<Long> {
        var now = 0L
        return List(count) {
            val delay = nextDelayMs(now, videoId)
            now += delay + failsAfterMs
            delay
        }
    }

    @Test
    fun `the first reload waits what a reload always waited`() {
        val backoff = backoff()

        val delay = backoff.nextDelayMs(nowMs = 5_000L, playingVideoId = "video")

        assertThat(delay).isEqualTo(1_000L)
        assertThat(backoff.isFirst(delay)).isTrue()
    }

    @Test
    fun `reloads that keep failing wait twice as long each time, up to the limit`() {
        assertThat(
            backoff().delaysOfAnOutage(8),
        ).containsExactly(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L, 30_000L).inOrder()
    }

    @Test
    fun `an outage of an hour costs about two reloads a minute, not sixty`() {
        val backoff = backoff()
        var now = 0L
        var reloads = 0
        while (now < 3_600_000L) {
            now += backoff.nextDelayMs(now, "video") + 500L
            reloads++
        }

        assertThat(reloads).isAtMost(125)
    }

    @Test
    fun `it never gives up`() {
        assertThat(backoff().delaysOfAnOutage(10_000).last()).isEqualTo(30_000L)
    }

    @Test
    fun `only the first wait counts as the plain one`() {
        val backoff = backoff()

        val delays = backoff.delaysOfAnOutage(4)

        assertThat(delays.map(backoff::isFirst)).containsExactly(true, false, false, false).inOrder()
    }

    @Test
    fun `playback that stayed up for a while starts over at the first wait`() {
        val backoff = backoff()
        backoff.nextDelayMs(nowMs = 0L, playingVideoId = "video")
        val second = backoff.nextDelayMs(nowMs = 1_500L, playingVideoId = "video")
        assertThat(second).isEqualTo(2_000L)

        // Due at 3 500, then it played for a minute before failing again.
        val later = backoff.nextDelayMs(nowMs = 3_500L + 60_000L, playingVideoId = "video")

        assertThat(later).isEqualTo(1_000L)
    }

    @Test
    fun `a failure just short of that still counts as the same outage`() {
        val backoff = backoff()
        backoff.nextDelayMs(nowMs = 0L, playingVideoId = "video")
        backoff.nextDelayMs(nowMs = 1_500L, playingVideoId = "video")

        val next = backoff.nextDelayMs(nowMs = 3_500L + 59_999L, playingVideoId = "video")

        assertThat(next).isEqualTo(4_000L)
    }

    @Test
    fun `a stream that needs a long time to fail does not reset the wait`() {
        // Each failed try takes 40 s to time out, still inside the quiet minute.
        assertThat(backoff().delaysOfAnOutage(6, failsAfterMs = 40_000L).last()).isEqualTo(30_000L)
    }

    @Test
    fun `another video starts at the first wait`() {
        val backoff = backoff()
        backoff.delaysOfAnOutage(5, videoId = "first")

        assertThat(backoff.nextDelayMs(nowMs = 100_000L, playingVideoId = "second")).isEqualTo(1_000L)
        assertThat(backoff.nextDelayMs(nowMs = 101_500L, playingVideoId = "second")).isEqualTo(2_000L)
    }

    @Test
    fun `no video id is handled like any other`() {
        assertThat(backoff().delaysOfAnOutage(3, videoId = null)).containsExactly(1_000L, 2_000L, 4_000L).inOrder()
    }

    @Test
    fun `a reload asked for before the last one was due keeps counting up`() {
        val backoff = backoff()
        backoff.nextDelayMs(nowMs = 0L, playingVideoId = "video")

        assertThat(backoff.nextDelayMs(nowMs = 200L, playingVideoId = "video")).isEqualTo(2_000L)
    }

    @Test
    fun `a clock that restarts is not taken for a quiet minute`() {
        val backoff = backoff()
        backoff.nextDelayMs(nowMs = 500_000L, playingVideoId = "video")

        assertThat(backoff.nextDelayMs(nowMs = 0L, playingVideoId = "video")).isEqualTo(2_000L)
    }

    @Test
    fun `the default limits are a second, half a minute and a minute`() {
        val backoff = ReloadBackoff()

        assertThat(backoff.delaysOfAnOutage(7).last()).isEqualTo(30_000L)
        assertThat(ReloadBackoff().nextDelayMs(0L, "video")).isEqualTo(1_000L)
    }

    @Test
    fun `with the connection up the whole wait passes`() =
        runTest {
            val online = MutableStateFlow(true)

            awaitReloadTurn(16_000L, online)

            assertThat(currentTime).isEqualTo(16_000L)
        }

    @Test
    fun `a connection that comes back ends the wait at once`() =
        runTest {
            val online = MutableStateFlow(false)
            var doneAt = -1L
            val waiting =
                launch {
                    awaitReloadTurn(30_000L, online)
                    doneAt = currentTime
                }
            advanceTimeBy(4_000L)
            assertThat(waiting.isActive).isTrue()

            online.value = true
            runCurrent()

            assertThat(doneAt).isEqualTo(4_000L)
        }

    @Test
    fun `a connection that drops and returns during the wait ends it`() =
        runTest {
            val online = MutableStateFlow(true)
            var doneAt = -1L
            launch {
                awaitReloadTurn(30_000L, online)
                doneAt = currentTime
            }
            advanceTimeBy(2_000L)
            online.value = false
            advanceTimeBy(3_000L)
            assertThat(doneAt).isEqualTo(-1L)

            online.value = true
            runCurrent()

            assertThat(doneAt).isEqualTo(5_000L)
        }

    @Test
    fun `a connection that only goes away does not end the wait early`() =
        runTest {
            val online = MutableStateFlow(true)
            launch {
                advanceTimeBy(1_000L)
                online.value = false
            }

            awaitReloadTurn(8_000L, online)

            assertThat(currentTime).isEqualTo(8_000L)
        }

    @Test
    fun `with no connection for the whole wait the reload is still tried when it ends`() =
        runTest {
            awaitReloadTurn(30_000L, MutableStateFlow(false))

            assertThat(currentTime).isEqualTo(30_000L)
        }

    @Test
    fun `a connection that cannot be watched means the whole wait`() =
        runTest {
            awaitReloadTurn(4_000L, flow { throw IOException("no callback") })
            assertThat(currentTime).isEqualTo(4_000L)

            awaitReloadTurn(4_000L, emptyFlow())
            assertThat(currentTime).isEqualTo(8_000L)
        }

    @Test
    fun `a watch that fails after its first answer still means the whole wait`() =
        runTest {
            val failing =
                flow {
                    emit(false)
                    throw SecurityException("revoked")
                }

            awaitReloadTurn(4_000L, failing)

            assertThat(currentTime).isEqualTo(4_000L)
        }

    @Test
    fun `a cancelled wait is cancelled, not finished`() =
        runTest {
            var finished = false
            val waiting =
                launch {
                    awaitReloadTurn(30_000L, MutableStateFlow(true))
                    finished = true
                }
            advanceTimeBy(1_000L)

            waiting.cancel()
            runCurrent()

            assertThat(finished).isFalse()
            assertThat(waiting.isCancelled).isTrue()
        }
}
