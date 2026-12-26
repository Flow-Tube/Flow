package io.github.aedev.flow.widget.recent

import io.github.aedev.flow.data.local.VideoHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentlyPlayedPolicyTest {
    @Test
    fun unstartedFinishedAndUntimedVideosShowNoProgress() {
        assertNull(watchedFraction(positionMs = 0L, durationMs = 600_000L))
        assertNull(watchedFraction(positionMs = 590_000L, durationMs = 600_000L))
        assertNull(watchedFraction(positionMs = 30_000L, durationMs = 0L))
    }

    @Test
    fun progressIsTheWatchedShare() {
        assertEquals(0.25f, watchedFraction(positionMs = 150_000L, durationMs = 600_000L)!!, 0.0001f)
    }

    @Test
    fun minutesLeftRoundUpAndNeverReadZero() {
        assertEquals(10, minutesLeft(positionMs = 30_000L, durationMs = 600_000L))
        assertEquals(1, minutesLeft(positionMs = 1_000L, durationMs = 20_000L))
        assertNull(minutesLeft(positionMs = 0L, durationMs = 600_000L))
    }

    @Test
    fun theSignatureMovesOnlyOnAVisibleProgressStep() {
        assertEquals(RecentlyPlayedSource.progressStep(100_000L, 600_000L), RecentlyPlayedSource.progressStep(110_000L, 600_000L))
        assertEquals(20, RecentlyPlayedSource.progressStep(600_000L, 600_000L))
        assertEquals(0, RecentlyPlayedSource.progressStep(5_000L, 0L))
    }

    @Test
    fun widgetListsOnlyVideosYouCanContinue() {
        fun entry(
            id: String,
            positionMs: Long,
        ) = VideoHistoryEntry(id, positionMs, 600_000L, 0L, id, "")
        val recent =
            listOf(entry("unstarted", 5_000L), entry("half", 300_000L), entry("finished", 590_000L), entry("past90", 560_000L)) +
                (1..10).map { entry("v$it", 60_000L) }

        val shown = RecentlyPlayedSource.continuable(recent).map { it.videoId }

        assertEquals(listOf("half", "v1", "v2", "v3", "v4", "v5", "v6", "v7"), shown)
    }
}
