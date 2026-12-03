package io.github.aedev.flow.player.analytics

import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.Clock
import androidx.media3.exoplayer.analytics.AnalyticsCollector
import androidx.media3.exoplayer.analytics.DefaultAnalyticsCollector
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class DedupingAnalyticsCollectorTest {
    private val uid = Any()
    private val repeated = MediaPeriodId(uid, 3)
    private val other = MediaPeriodId(uid, 4)
    private val looper = mockk<Looper>(relaxed = true) { every { thread } returns Thread.currentThread() }

    @Before
    fun mockLooper() {
        mockkStatic(Looper::class)
        every { Looper.myLooper() } returns looper
        every { Looper.getMainLooper() } returns looper
    }

    @After
    fun unmockLooper() = unmockkStatic(Looper::class)

    @Test
    fun `a period queued twice reaches Media3 once`() {
        val delegate = mockk<AnalyticsCollector>(relaxed = true)

        DedupingAnalyticsCollector.create(delegate).updateMediaPeriodQueueInfo(listOf(repeated, repeated, other), repeated)

        verify { delegate.updateMediaPeriodQueueInfo(listOf(repeated, other), repeated) }
    }

    @Test
    fun `callbacks with default bodies in Player Listener still reach Media3`() {
        val delegate = mockk<AnalyticsCollector>(relaxed = true)
        val collector = DedupingAnalyticsCollector.create(delegate)

        collector.onIsPlayingChanged(true)
        collector.onTimelineChanged(mockk(), Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        collector.onPlaybackStateChanged(Player.STATE_READY)
        collector.onDroppedFrames(3, 40L)
        collector.release()

        verify {
            delegate.onIsPlayingChanged(true)
            delegate.onTimelineChanged(any(), Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            delegate.onPlaybackStateChanged(Player.STATE_READY)
            delegate.onDroppedFrames(3, 40L)
            delegate.release()
        }
    }

    @Test
    fun `it equals only itself, so a listener set can remove it`() {
        val collector = DedupingAnalyticsCollector.create(mockk(relaxed = true))

        assertThat(collector).isEqualTo(collector)
        assertThat(collector).isNotEqualTo(DedupingAnalyticsCollector.create(mockk(relaxed = true)))
        assertThat(collector.hashCode()).isEqualTo(System.identityHashCode(collector))
    }

    @Test
    fun `an exception from Media3 is rethrown as itself`() {
        val delegate = mockk<AnalyticsCollector>(relaxed = true) { every { notifySeekStarted() } throws IllegalStateException("x") }

        assertThrows(IllegalStateException::class.java) { DedupingAnalyticsCollector.create(delegate).notifySeekStarted() }
    }

    @Test
    fun `Media3's own collector still throws on a repeated period, so the guard is still needed`() {
        val media3 = attached(DefaultAnalyticsCollector(Clock.DEFAULT))

        assertThrows(IllegalArgumentException::class.java) {
            media3.updateMediaPeriodQueueInfo(listOf(repeated, repeated), repeated)
        }
    }

    @Test
    fun `the guarded collector takes the same queue without throwing`() {
        val guarded = attached(DedupingAnalyticsCollector.create())

        guarded.updateMediaPeriodQueueInfo(listOf(repeated, repeated, other), repeated)
    }

    private fun attached(collector: AnalyticsCollector): AnalyticsCollector {
        val timeline = mockk<Timeline>(relaxed = true) { every { getIndexOfPeriod(any()) } returns 0 }
        val player = mockk<Player>(relaxed = true) { every { currentTimeline } returns timeline }
        collector.setPlayer(player, looper)
        return collector
    }
}
