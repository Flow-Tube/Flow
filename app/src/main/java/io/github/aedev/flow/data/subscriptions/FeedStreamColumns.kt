package io.github.aedev.flow.data.subscriptions

import io.github.aedev.flow.data.model.Video

/**
 * How a feed row's stream state fits the cache's two columns. The table has no column for a
 * scheduled stream, so one is stored as live + upcoming and keeps that pair after its start time
 * passes, until a player lookup says it is live or over. Reading it back as [Video.isScheduledLive]
 * with upcoming off, and writing that back as the same pair, lets a refresh carry it through, so the
 * feed can ask whether the stream went live (#2837). A row with a length is a recording: a stream on
 * air has none, so an old live mark next to one is stale and reads as not live.
 */
internal object FeedStreamColumns {
    data class Stream(
        val isLive: Boolean,
        val isUpcoming: Boolean,
        val isScheduledLive: Boolean,
    )

    fun read(
        isLive: Boolean,
        isUpcoming: Boolean,
        timestamp: Long,
        durationSeconds: Int,
        now: Long,
    ): Stream =
        Stream(
            isLive = isLive && !isUpcoming && durationSeconds <= 0,
            isUpcoming = isUpcoming && timestamp > now,
            isScheduledLive = isLive && isUpcoming,
        )

    /** The (isLive, isUpcoming) columns for [video]. */
    fun write(video: Video): Pair<Boolean, Boolean> {
        val scheduled = video.isScheduledLive && !video.isLive
        return (video.isLive || scheduled) to (video.isUpcoming || scheduled)
    }
}
