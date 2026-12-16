package io.github.aedev.flow.ui.screens.subscriptions

import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.subscriptions.SubscriptionPlayerLookup

internal const val SUBSCRIPTION_ENRICHMENT_LOOKAHEAD = 4
internal const val MAX_VISIBLE_DURATION_CANDIDATES = 12
internal const val MAX_STREAM_WATCH_CANDIDATES = 6

internal fun visibleSubscriptionEnrichmentWindow(
    videos: List<Video>,
    visibleVideoIds: Set<String>,
    lookahead: Int = SUBSCRIPTION_ENRICHMENT_LOOKAHEAD,
    maxCandidates: Int = MAX_VISIBLE_DURATION_CANDIDATES,
): List<Video> {
    if (videos.isEmpty() || visibleVideoIds.isEmpty() || maxCandidates <= 0) return emptyList()

    val lastVisibleIndex = videos.indexOfLast { it.id in visibleVideoIds }
    if (lastVisibleIndex < 0) return emptyList()

    val visible = videos.filter { it.id in visibleVideoIds }
    val trailing =
        videos
            .drop(lastVisibleIndex + 1)
            .take(lookahead.coerceAtLeast(0))

    return (visible + trailing)
        .distinctBy { it.id }
        .take(maxCandidates)
}

/**
 * The rows a player lookup should look at: those without a length yet whose next lookup is due by
 * [nextLookupAtMillis], which [nextLookupDelayMillis] sets after each lookup.
 */
internal fun missingDurationCandidates(
    videos: List<Video>,
    nextLookupAtMillis: Map<String, Long>,
    nowMillis: Long,
): List<Video> =
    videos.filter { video ->
        video.id.isNotBlank() &&
            video.duration <= 0 &&
            !video.isUpcoming &&
            nowMillis >= (nextLookupAtMillis[video.id] ?: 0L)
    }

/**
 * The stream rows a lookup should check wherever they are in the list: scheduled streams whose start
 * passed ([started]), then rows already live, so a stream goes to the top, and leaves it, without
 * being scrolled to (#2837). Each waits for its own next lookup like any row.
 */
internal fun streamWatchCandidates(
    started: List<Video>,
    videos: List<Video>,
    nextLookupAtMillis: Map<String, Long>,
    nowMillis: Long,
    maxCandidates: Int = MAX_STREAM_WATCH_CANDIDATES,
): List<Video> =
    (started + videos.filter { it.isLive && !it.isUpcoming })
        .distinctBy { it.id }
        .filter { video -> video.id.isNotBlank() && nowMillis >= (nextLookupAtMillis[video.id] ?: 0L) }
        .take(maxCandidates)

/**
 * How long [video] waits for its next lookup after [lookup]. A lookup that timed out or failed is
 * tried again soon; a live stream, or a stream that ended and has no length yet, is looked at again
 * so it gets its length; a scheduled stream past its start time that is not on air yet is looked at again soon, since
 * it may start any minute; any other answer is final for a while.
 */
internal fun nextLookupDelayMillis(
    video: Video,
    lookup: SubscriptionPlayerLookup?,
    nowMillis: Long = System.currentTimeMillis(),
): Long {
    val enriched = lookup?.enriched
    return when {
        lookup == null -> FAILED_LOOKUP_RETRY_MS
        enriched?.isLive ?: video.isLive -> STREAM_RECHECK_MS
        enriched?.isScheduledLive == true && enriched.timestamp <= nowMillis -> LATE_START_RECHECK_MS
        lookup.isStream && (enriched?.duration ?: 0) <= 0 -> STREAM_RECHECK_MS
        else -> ANSWERED_LOOKUP_RETRY_MS
    }
}

internal const val FAILED_LOOKUP_RETRY_MS = 2 * 60 * 1_000L
internal const val STREAM_RECHECK_MS = 15 * 60 * 1_000L
internal const val LATE_START_RECHECK_MS = 3 * 60 * 1_000L
internal const val ANSWERED_LOOKUP_RETRY_MS = 30 * 60 * 1_000L
