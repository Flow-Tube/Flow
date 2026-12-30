package io.github.aedev.flow.notification

import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.subscriptions.SubscriptionPlayerLookup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val LOOKUP_BATCH = 4
private const val LOOKUP_RETRY_DELAY_MS = 2_000L

/** What a new upload is, as far as a notification says: RSS lists streams and premieres like uploads. */
sealed interface NewVideoKind {
    data object Upload : NewVideoKind

    data object Live : NewVideoKind

    /** A stream that is set up but has no start time yet: it starts whenever the channel goes live. */
    data object UpcomingStream : NewVideoKind

    data class ScheduledStream(
        val startMs: Long,
    ) : NewVideoKind

    data class Premiere(
        val startMs: Long,
    ) : NewVideoKind

    /** When it starts, for one that is still to start and says when. */
    val startsAtMs: Long?
        get() =
            when (this) {
                is ScheduledStream -> startMs
                is Premiere -> startMs
                Upload, Live, UpcomingStream -> null
            }

    companion object {
        /** From a player lookup's row; no row, or an upcoming premiere with no start time, stays an upload. */
        fun of(lookedUp: Video?): NewVideoKind {
            if (lookedUp == null) return Upload
            if (lookedUp.isUpcoming) {
                val start =
                    lookedUp.timestamp.takeIf { it > 0 }
                        ?: return if (lookedUp.isScheduledLive) UpcomingStream else Upload
                return if (lookedUp.isScheduledLive) ScheduledStream(start) else Premiere(start)
            }
            return if (lookedUp.isLive) Live else Upload
        }
    }
}

/**
 * The notification text for a new [title]: the title alone for an upload, with what it is in front
 * otherwise. [string] reads a resource with its arguments.
 */
internal fun NewVideoKind.text(
    title: String,
    startText: (Long) -> String,
    string: (Int, Array<Any>) -> String,
): String =
    when (this) {
        NewVideoKind.Upload -> title
        NewVideoKind.Live -> string(R.string.notification_new_video_live, arrayOf(title))
        NewVideoKind.UpcomingStream -> string(R.string.notification_new_video_upcoming_stream, arrayOf(title))
        is NewVideoKind.ScheduledStream -> string(R.string.notification_new_video_scheduled, arrayOf(startText(startMs), title))
        is NewVideoKind.Premiere -> string(R.string.notification_new_video_premiere, arrayOf(startText(startMs), title))
    }

/** The start time alone when it is today where the viewer is, otherwise its date and time. */
internal fun startTimeText(
    startMs: Long,
    nowMs: Long,
    zone: ZoneId,
    locale: Locale,
): String {
    val start = Instant.ofEpochMilli(startMs).atZone(zone)
    val sameDay = start.toLocalDate() == Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val formatter =
        if (sameDay) {
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        } else {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
        }
    return formatter.withLocale(locale).format(start)
}

/** New videos with their kind, and the lookups that told it; a video missing from [found] got no answer and stays an upload. */
internal class LookedUpVideos(
    val videos: List<SubscriptionNotifications.NewVideoEntry>,
    val found: Map<String, SubscriptionPlayerLookup>,
)

/** Looks up [videos] [LOOKUP_BATCH] at a time, then once more for the ones that got no answer. */
internal suspend fun lookUpNewVideos(
    videos: List<SubscriptionNotifications.NewVideoEntry>,
    dispatcher: CoroutineDispatcher,
    lookUp: suspend (SubscriptionNotifications.NewVideoEntry) -> SubscriptionPlayerLookup?,
): LookedUpVideos {
    val first = lookUpOnce(videos, dispatcher, lookUp)
    val unanswered = videos.filterNot { it.videoId in first }
    val found =
        if (unanswered.isEmpty()) {
            first
        } else {
            delay(LOOKUP_RETRY_DELAY_MS)
            first + lookUpOnce(unanswered, dispatcher, lookUp)
        }
    return LookedUpVideos(videos.map { it.copy(kind = NewVideoKind.of(found[it.videoId]?.enriched)) }, found)
}

private suspend fun lookUpOnce(
    videos: List<SubscriptionNotifications.NewVideoEntry>,
    dispatcher: CoroutineDispatcher,
    lookUp: suspend (SubscriptionNotifications.NewVideoEntry) -> SubscriptionPlayerLookup?,
): Map<String, SubscriptionPlayerLookup> =
    videos
        .chunked(LOOKUP_BATCH)
        .flatMap { batch ->
            coroutineScope {
                batch
                    .map { entry ->
                        async(dispatcher) {
                            try {
                                lookUp(entry)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }?.let { entry.videoId to it }
                        }
                    }.awaitAll()
            }
        }.filterNotNull()
        .toMap()
