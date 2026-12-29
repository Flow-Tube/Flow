package io.github.aedev.flow.data.account

import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import java.time.LocalDate
import java.time.ZoneId

/**
 * Flow's history with the videos the account watched elsewhere, such as on another device. YouTube's history is newest
 * first and carries no times, only the day each video sits under ([days], by video id; a video without one shares the
 * day of the one above it). Each video Flow does not have takes its place from the nearest one above it that Flow has
 * on the same day, a millisecond older per step, or from the end of its day ([nowMs] for today) when there is none.
 * [positions] are how far the account is into each. Without days, the ones above every shared video sit just newer than the first shared one, or at [nowMs].
 */
fun withAccountHistory(
    local: List<VideoHistoryEntry>,
    account: List<Video>,
    nowMs: Long,
    days: Map<String, LocalDate> = emptyMap(),
    zone: ZoneId = ZoneId.systemDefault(),
    positions: Map<String, Long> = emptyMap(),
): List<VideoHistoryEntry> {
    if (account.isEmpty()) return local
    val known = local.associateBy { it.videoId }
    val firstShared = account.indexOfFirst { it.id in known }
    val added = mutableListOf<VideoHistoryEntry>()
    var anchor = if (firstShared >= 0) known.getValue(account[firstShared].id).timestamp + firstShared + 1 else nowMs
    var steps = 0
    var day: LocalDate? = null
    var dayRange: LongRange? = null
    account.forEach { video ->
        val videoDay = days[video.id] ?: day
        if (videoDay != null && videoDay != day) {
            val range =
                videoDay.atStartOfDay(zone).toInstant().toEpochMilli() until
                    minOf(
                        videoDay
                            .plusDays(1)
                            .atStartOfDay(zone)
                            .toInstant()
                            .toEpochMilli(),
                        nowMs + 1,
                    )
            day = videoDay
            dayRange = range
            anchor = range.last + 1
            steps = 0
        }
        val shared = known[video.id]
        if (shared != null) {
            if (dayRange?.contains(shared.timestamp) != false) {
                anchor = shared.timestamp
                steps = 0
            }
            return@forEach
        }
        steps++
        val at = dayRange?.let { (anchor - steps).coerceIn(it.first, it.last) } ?: (anchor - steps)
        added +=
            VideoHistoryEntry(
                videoId = video.id,
                position = positions[video.id] ?: 0L,
                duration = video.duration * 1_000L,
                timestamp = at,
                title = video.title,
                thumbnailUrl = video.thumbnailUrl,
                channelName = video.channelName,
                channelId = video.channelId,
                isMusic = video.isMusic,
                isShort = video.isShort,
            )
    }
    return local + added.distinctBy { it.videoId }
}
