package io.github.aedev.flow.player.quality

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SabrStallWatcherTest {
    private var stalled = true
    private var downshifts = 0

    private fun TestScope.watcher() = SabrStallWatcher(backgroundScope) { testScheduler.currentTime }.apply { onReady() }

    private fun SabrStallWatcher.buffering() =
        onBuffering({ stalled }) {
            downshifts++
            true
        }

    @Test
    fun `a stall that lasts drops the quality once`() =
        runTest {
            val watcher = watcher()

            watcher.buffering()
            advanceTimeBy(3_600)

            assertThat(downshifts).isEqualTo(1)
        }

    @Test
    fun `a short stall changes nothing`() =
        runTest {
            val watcher = watcher()

            watcher.buffering()
            advanceTimeBy(2_000)
            stalled = false
            advanceTimeBy(5_000)

            assertThat(downshifts).isEqualTo(0)
        }

    @Test
    fun `a start waits out the server backoff and a slow first segment`() =
        runTest {
            val watcher = watcher()
            watcher.onStreamsLoaded()

            watcher.buffering()
            advanceTimeBy(19_000)

            assertThat(downshifts).isEqualTo(0)
        }

    @Test
    fun `a start the line cannot carry drops the quality`() =
        runTest {
            val watcher = watcher()
            watcher.onStreamsLoaded()

            watcher.buffering()
            advanceTimeBy(20_600)

            assertThat(downshifts).isEqualTo(1)
        }

    @Test
    fun `a stall right after a load waits out its grace`() =
        runTest {
            val watcher = watcher()
            watcher.onStreamsLoaded()
            watcher.onReady()

            watcher.buffering()
            advanceTimeBy(9_000)
            assertThat(downshifts).isEqualTo(0)
            advanceTimeBy(1_600)

            assertThat(downshifts).isEqualTo(1)
        }

    @Test
    fun `a stall right after a seek waits out its grace`() =
        runTest {
            val watcher = watcher()
            watcher.onSeek()
            watcher.buffering()
            assertThat(downshifts).isEqualTo(0)
            watcher.onReady()

            watcher.buffering()
            advanceTimeBy(5_000)
            assertThat(downshifts).isEqualTo(0)
            advanceTimeBy(1_600)

            assertThat(downshifts).isEqualTo(1)
        }

    @Test
    fun `a quality the viewer chose is never dropped`() =
        runTest {
            val watcher = watcher()
            watcher.pinned = true

            watcher.buffering()
            advanceTimeBy(30_000)

            assertThat(downshifts).isEqualTo(0)
        }

    @Test
    fun `a new video forgets the viewer's choice`() =
        runTest {
            val watcher = watcher()
            watcher.pinned = true
            watcher.onStreamsLoaded()
            watcher.onReady()

            watcher.buffering()
            advanceTimeBy(10_600)

            assertThat(downshifts).isEqualTo(1)
        }

    @Test
    fun `a second stall soon after a drop waits for the first to settle`() =
        runTest {
            val watcher = watcher()
            watcher.buffering()
            advanceTimeBy(3_600)
            runCurrent()
            watcher.onReady()

            watcher.buffering()
            advanceTimeBy(10_000)
            assertThat(downshifts).isEqualTo(1)
            advanceTimeBy(6_000)

            assertThat(downshifts).isEqualTo(2)
        }
}
