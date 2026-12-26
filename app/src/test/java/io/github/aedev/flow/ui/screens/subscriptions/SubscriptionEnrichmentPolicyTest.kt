package io.github.aedev.flow.ui.screens.subscriptions

import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.subscriptions.SubscriptionPlayerLookup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionEnrichmentPolicyTest {
    @Test
    fun windowContainsVisibleVideosAndBoundedLookahead() {
        val videos = (0 until 20).map(::video)

        val result =
            visibleSubscriptionEnrichmentWindow(
                videos = videos,
                visibleVideoIds = setOf("video-3", "video-4"),
                lookahead = 4,
                maxCandidates = 12,
            )

        assertEquals(
            listOf("video-3", "video-4", "video-5", "video-6", "video-7", "video-8"),
            result.map { it.id },
        )
    }

    @Test
    fun windowNeverExceedsCandidateLimit() {
        val videos = (0 until 30).map(::video)

        val result =
            visibleSubscriptionEnrichmentWindow(
                videos = videos,
                visibleVideoIds = videos.mapTo(HashSet()) { it.id },
            )

        assertEquals(MAX_VISIBLE_DURATION_CANDIDATES, result.size)
    }

    @Test
    fun windowIsEmptyWhenNoFeedVideoIsVisible() {
        val result =
            visibleSubscriptionEnrichmentWindow(
                videos = (0 until 10).map(::video),
                visibleVideoIds = setOf("header"),
            )

        assertTrue(result.isEmpty())
    }

    @Test
    fun durationCandidatesExcludeKnownAndIneligibleVideos() {
        val now = 100_000L
        val videos =
            listOf(
                video(0),
                video(1).copy(duration = 120),
                video(2).copy(isLive = true),
                video(3).copy(isUpcoming = true),
                video(4),
            )

        val result =
            missingDurationCandidates(
                videos = videos,
                nextLookupAtMillis = mapOf("video-0" to 100_500L),
                nowMillis = now,
            )

        assertEquals(listOf("video-2", "video-4"), result.map { it.id })
    }

    @Test
    fun aRowIsLookedAtAgainOnceItsNextLookupIsDue() {
        val due = mapOf("video-0" to 11_000L)

        assertEquals(emptyList<String>(), missingDurationCandidates(listOf(video(0)), due, nowMillis = 10_999L).map { it.id })
        assertEquals(listOf("video-0"), missingDurationCandidates(listOf(video(0)), due, nowMillis = 11_000L).map { it.id })
    }

    @Test
    fun aTimedOutLookupIsRetriedSoon() {
        assertEquals(FAILED_LOOKUP_RETRY_MS, nextLookupDelayMillis(video(0), lookup = null))
    }

    @Test
    fun aRowWithItsLengthWaitsTheLongInterval() {
        val answered = SubscriptionPlayerLookup("video-0", enriched = video(0).copy(duration = 300), refusedToViewer = false)
        val nothingNew = SubscriptionPlayerLookup("video-0", enriched = null, refusedToViewer = false)

        assertEquals(ANSWERED_LOOKUP_RETRY_MS, nextLookupDelayMillis(video(0), answered))
        assertEquals(ANSWERED_LOOKUP_RETRY_MS, nextLookupDelayMillis(video(0), nothingNew))
    }

    @Test
    fun liveAndEndedStreamsWithoutALengthAreLookedAtAgainSooner() {
        val live = SubscriptionPlayerLookup("video-0", enriched = video(0).copy(isLive = true), refusedToViewer = false)
        val ended = SubscriptionPlayerLookup("video-0", enriched = video(0), refusedToViewer = false, isStream = true)
        val stillLive = SubscriptionPlayerLookup("video-0", enriched = null, refusedToViewer = false)

        assertEquals(STREAM_RECHECK_MS, nextLookupDelayMillis(video(0), live))
        assertEquals(STREAM_RECHECK_MS, nextLookupDelayMillis(video(0), ended))
        assertEquals(STREAM_RECHECK_MS, nextLookupDelayMillis(video(0).copy(isLive = true), stillLive))
    }

    @Test
    fun aScheduledStreamPastItsStartThatIsNotOnAirIsLookedAtAgainWithinMinutes() {
        val now = 1_800_000_000_000L
        val late = video(0).copy(isUpcoming = true, isScheduledLive = true, timestamp = now - 60_000L)
        val ahead = video(0).copy(isUpcoming = true, isScheduledLive = true, timestamp = now + 3_600_000L)

        assertEquals(LATE_START_RECHECK_MS, nextLookupDelayMillis(video(0), lookup(late, isStream = true), now))
        assertEquals(STREAM_RECHECK_MS, nextLookupDelayMillis(video(0), lookup(ahead, isStream = true), now))
    }

    @Test
    fun streamWatchPicksStartedStreamsFirstThenLiveRowsOffScreenAndHonoursEachRowsNextLookup() {
        val now = 1_800_000_000_000L
        val started = listOf(video(1), video(2))
        val feed =
            listOf(
                video(3),
                video(4).copy(isLive = true),
                video(2),
                video(5).copy(isLive = true),
                video(6).copy(isLive = true, isUpcoming = true),
            )

        val picked = streamWatchCandidates(started, feed, nextLookupAtMillis = mapOf("video-5" to now + 1L), nowMillis = now)

        assertEquals(listOf("video-1", "video-2", "video-4"), picked.map { it.id })
    }

    @Test
    fun streamWatchStopsAtItsCap() {
        val started = (0 until 10).map(::video)

        assertEquals(MAX_STREAM_WATCH_CANDIDATES, streamWatchCandidates(started, emptyList(), emptyMap(), nowMillis = 0L).size)
    }

    private fun lookup(
        enriched: Video,
        isStream: Boolean = false,
    ) = SubscriptionPlayerLookup(enriched.id, enriched = enriched, refusedToViewer = false, isStream = isStream)

    private fun video(index: Int) =
        Video(
            id = "video-$index",
            title = "Video $index",
            channelName = "Channel",
            channelId = "channel",
            thumbnailUrl = "",
            duration = 0,
            viewCount = 0,
            uploadDate = "",
        )
}
