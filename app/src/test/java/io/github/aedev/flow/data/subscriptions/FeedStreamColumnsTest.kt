package io.github.aedev.flow.data.subscriptions

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

/** A scheduled stream keeps its mark through the cache and a refresh until a lookup answers (#2837). */
class FeedStreamColumnsTest {
    private val now = 1_800_000_000_000L

    private fun video(
        id: String = "v",
        timestamp: Long = now,
        isLive: Boolean = false,
        isUpcoming: Boolean = false,
        isScheduledLive: Boolean = false,
        uploadDate: String = "",
        duration: Int = 0,
    ) = Video(
        id = id,
        title = id,
        channelName = "c",
        channelId = "UCa",
        thumbnailUrl = "",
        duration = duration,
        viewCount = 0L,
        uploadDate = uploadDate,
        timestamp = timestamp,
        timestampIsExact = true,
        isLive = isLive,
        isUpcoming = isUpcoming,
        isScheduledLive = isScheduledLive,
    )

    @Test
    fun `a scheduled stream before its start reads as upcoming and writes back the same pair`() {
        val read = FeedStreamColumns.read(isLive = true, isUpcoming = true, timestamp = now + 60_000L, durationSeconds = 0, now = now)

        assertThat(read).isEqualTo(FeedStreamColumns.Stream(isLive = false, isUpcoming = true, isScheduledLive = true))
        val row = video(isUpcoming = read.isUpcoming, isScheduledLive = read.isScheduledLive)
        assertThat(FeedStreamColumns.write(row)).isEqualTo(true to true)
    }

    @Test
    fun `after its start it is no longer upcoming but stays a scheduled stream through a write`() {
        val read = FeedStreamColumns.read(isLive = true, isUpcoming = true, timestamp = now - 60_000L, durationSeconds = 0, now = now)

        assertThat(read).isEqualTo(FeedStreamColumns.Stream(isLive = false, isUpcoming = false, isScheduledLive = true))
        assertThat(FeedStreamColumns.write(video(isScheduledLive = true))).isEqualTo(true to true)
    }

    @Test
    fun `live, ended, premiere and plain rows keep their columns`() {
        assertThat(
            FeedStreamColumns.read(isLive = true, isUpcoming = false, timestamp = 0L, durationSeconds = 0, now = now).isLive,
        ).isTrue()
        assertThat(FeedStreamColumns.write(video(isLive = true))).isEqualTo(true to false)
        assertThat(FeedStreamColumns.write(video(isLive = true, isScheduledLive = true))).isEqualTo(true to false)
        assertThat(FeedStreamColumns.write(video(isUpcoming = true))).isEqualTo(false to true)
        assertThat(FeedStreamColumns.write(video())).isEqualTo(false to false)
    }

    @Test
    fun `a refresh's RSS copy does not wipe the cached scheduled mark, and a live answer replaces it`() {
        val fresh = video(timestamp = now - 3_600_000L)
        val cached = video(timestamp = now - 60_000L, isScheduledLive = true)

        assertThat(SubscriptionFeedMerger.mergeDuplicates(listOf(fresh, cached), now).isScheduledLive).isTrue()
        assertThat(SubscriptionFeedMerger.mergeDuplicates(listOf(fresh, cached.copy(isLive = true)), now).isScheduledLive).isFalse()
    }

    @Test
    fun `an old live mark on a row with a length is a finished stream, cached or merged`() {
        val ended = FeedStreamColumns.read(isLive = true, isUpcoming = false, timestamp = 0L, durationSeconds = 3_600, now = now)
        assertThat(ended.isLive).isFalse()

        val cached = video(isLive = true)
        val recording = video(duration = 3_600)
        assertThat(SubscriptionFeedMerger.mergeDuplicates(listOf(recording, cached), now).isLive).isFalse()
        assertThat(SubscriptionFeedMerger.mergeDuplicates(listOf(video(), cached), now).isLive).isTrue()
    }
}
