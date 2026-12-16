package io.github.aedev.flow.data.local

import kotlin.time.Duration.Companion.hours

/** How long a video whose playback gave up stays out of Subscriptions with "Hide unplayable videos" on. */
internal val FAILED_PLAYBACK_HIDE_MS = 24.hours.inWholeMilliseconds

internal const val MAX_FAILED_PLAYBACK_MARKS = 200

/**
 * Videos whose playback gave up, newest first, with when. Unlike the lasting refusals in the
 * unplayable list, a bot wall, a network drop or a video still processing passes, so a fresh upload
 * that failed once must not leave Subscriptions for good (#2748).
 */
internal fun decodeFailedPlaybackMarks(stored: String?): Map<String, Long> {
    if (stored.isNullOrBlank()) return emptyMap()
    val marks = LinkedHashMap<String, Long>()
    stored.lineSequence().forEach { line ->
        val id = line.substringBefore('\t')
        val at = line.substringAfter('\t', "").toLongOrNull()
        if (id.isNotBlank() && at != null && id !in marks) marks[id] = at
    }
    return marks
}

internal fun encodeFailedPlaybackMarks(marks: Map<String, Long>): String = marks.entries.joinToString("\n") { (id, at) -> "$id\t$at" }

/** [marks] with [videoId] stamped [now] at the front, trimmed to the newest [MAX_FAILED_PLAYBACK_MARKS]. */
internal fun withFailedPlayback(
    marks: Map<String, Long>,
    videoId: String,
    now: Long,
): Map<String, Long> {
    val updated = LinkedHashMap<String, Long>(marks.size + 1)
    updated[videoId] = now
    marks.forEach { (id, at) -> if (id != videoId && updated.size < MAX_FAILED_PLAYBACK_MARKS) updated[id] = at }
    return updated
}

/** The videos whose playback gave up within the last [FAILED_PLAYBACK_HIDE_MS]. */
internal fun recentPlaybackFailures(
    marks: Map<String, Long>,
    now: Long,
): Set<String> = marks.filterValues { now - it < FAILED_PLAYBACK_HIDE_MS }.keys
