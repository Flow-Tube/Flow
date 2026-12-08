package io.github.aedev.flow.data.subscriptions

import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.YouTubeLocale
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.player.stream.PlayabilityVerdict
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import io.github.aedev.flow.utils.premiereDateText
import kotlinx.coroutines.withTimeoutOrNull

/** What one player lookup told the feed about a row. */
internal data class SubscriptionPlayerLookup(
    val videoId: String,
    /** The row with what RSS cannot carry; null when the answer told nothing new. */
    val enriched: Video?,
    /** YouTube refuses the video to this viewer for their country or a membership (#1443). */
    val refusedToViewer: Boolean,
    /** A live stream, on air, ended or still to start. */
    val isStream: Boolean = false,
)

/**
 * The duration, live state and scheduled start RSS cannot carry, read from the player endpoint,
 * and whether that endpoint refuses the video to this viewer. RSS lists uploads the viewer's
 * country cannot play, which YouTube's own Videos tab hides. Null when the lookup times out.
 *
 * Asked in English so [PlayabilityVerdict] can read the refusal; `/player` titles are never
 * translated, so the cards keep their original titles.
 */
internal suspend fun fetchSubscriptionPlayerMetadata(
    video: Video,
    timeoutMs: Long,
): SubscriptionPlayerLookup? =
    withTimeoutOrNull(timeoutMs) {
        val response =
            YouTube.player(video.id, client = YouTubeClient.ANDROID, localeOverride = YouTubeLocale.EXTRACTION).getOrNull()
                ?: return@withTimeoutOrNull null
        SubscriptionPlayerLookup(
            videoId = video.id,
            enriched = enrichedRow(video, response),
            refusedToViewer = PlayabilityVerdict.refusesViewer(response.playabilityStatus, response.videoDetails != null),
            isStream = response.videoDetails?.isLiveContent == true,
        )
    }

private fun enrichedRow(
    video: Video,
    response: PlayerResponse,
): Video? {
    val details = response.videoDetails ?: return null
    // The feed only knows the day the stream was announced; the player endpoint knows
    // the day it starts, and until then "live content" is a scheduled stream, not a live one.
    val scheduledStartMs =
        response.playabilityStatus.liveStreamability
            ?.liveStreamabilityRenderer
            ?.offlineSlate
            ?.liveStreamOfflineSlateRenderer
            ?.scheduledStartTime
            ?.toLongOrNull()
            ?.times(1000L)
            ?.takeIf { it > System.currentTimeMillis() }
    // An ended stream can also answer LIVE_STREAM_OFFLINE; only a stream still to start says isUpcoming.
    val isUpcoming = scheduledStartMs != null || details.isUpcoming == true
    // isLiveContent stays true once a stream has ended; only isLive says it is on air now.
    val isLive = !isUpcoming && details.isLive == true
    val streamed = !isUpcoming && !isLive && details.isLiveContent == true
    val duration = details.lengthSeconds.toIntOrNull()?.takeIf { it > 0 } ?: 0
    if (!isUpcoming && !isLive && !streamed && duration <= 0 && !video.isLive) return null

    val bestThumbnail =
        details.thumbnail
            ?.thumbnails
            ?.maxByOrNull { (it.width ?: 0) * (it.height ?: 0) }
            ?.url
            ?.let { ThumbnailUrlResolver.normalizeVideoThumbnail(video.id, it) }
            ?: ThumbnailUrlResolver.normalizeVideoThumbnail(video.id, video.thumbnailUrl)

    return video.copy(
        title = details.title?.takeIf { it.isNotBlank() } ?: video.title,
        channelName = details.author?.takeIf { it.isNotBlank() } ?: video.channelName,
        channelId = details.channelId.takeIf { it.isNotBlank() } ?: video.channelId,
        thumbnailUrl = bestThumbnail,
        duration = if (isLive || isUpcoming) 0 else duration,
        viewCount = maxOf(video.viewCount, details.viewCount?.toLongOrNull() ?: 0L),
        isLive = isLive,
        isUpcoming = isUpcoming,
        isScheduledLive = isUpcoming && details.isLiveContent == true,
        timestamp = scheduledStartMs ?: video.timestamp,
        uploadDate = scheduledStartMs?.let(::premiereDateText) ?: StreamedUploadDate.markedIf(streamed, video.uploadDate),
    )
}

/**
 * Folds the background check's lookup of this row's video into it. That lookup started from a bare
 * id, so a stream with no start time comes back with no time at all; the row keeps its RSS date then.
 */
internal fun Video.withCheckLookup(found: Video): Video =
    withPlayerMetadata(if (found.isUpcoming && found.timestamp <= 0L) found.copy(timestamp = timestamp) else found)

/** Folds a player lookup into the feed row it was made for, keeping what the lookup left blank. */
internal fun Video.withPlayerMetadata(enriched: Video): Video =
    copy(
        title = enriched.title.takeIf { it.isNotBlank() } ?: title,
        channelName = enriched.channelName.takeIf { it.isNotBlank() } ?: channelName,
        channelId = enriched.channelId.takeIf { it.isNotBlank() } ?: channelId,
        thumbnailUrl = enriched.thumbnailUrl.takeIf { it.isNotBlank() } ?: thumbnailUrl,
        duration = enriched.duration.takeIf { it > 0 } ?: duration,
        viewCount = maxOf(viewCount, enriched.viewCount),
        isLive = enriched.isLive,
        isUpcoming = enriched.isUpcoming,
        isScheduledLive = enriched.isScheduledLive,
        timestamp = if (enriched.isUpcoming) enriched.timestamp else timestamp,
        uploadDate =
            when {
                enriched.isUpcoming -> enriched.uploadDate
                StreamedUploadDate.isMarked(enriched.uploadDate) -> StreamedUploadDate.marked(uploadDate)
                else -> uploadDate
            },
    )
