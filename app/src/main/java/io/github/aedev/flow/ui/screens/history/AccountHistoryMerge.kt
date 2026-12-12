package io.github.aedev.flow.ui.screens.history

import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video

/**
 * Flow's history with the videos the account watched elsewhere, such as on another device. YouTube's history is newest
 * first but carries no times, so each video Flow does not have takes its place from the nearest one above it that Flow
 * does have, a millisecond older per step; the ones above every shared video sit just newer than the first shared one,
 * or at [nowMs] when nothing is shared.
 */
internal fun withAccountHistory(
    local: List<VideoHistoryEntry>,
    account: List<Video>,
    nowMs: Long,
): List<VideoHistoryEntry> {
    if (account.isEmpty()) return local
    val known = local.associateBy { it.videoId }
    val firstShared = account.indexOfFirst { it.id in known }
    val added = mutableListOf<VideoHistoryEntry>()
    var anchor = if (firstShared >= 0) known.getValue(account[firstShared].id).timestamp + firstShared + 1 else nowMs
    var steps = 0
    account.forEach { video ->
        val shared = known[video.id]
        if (shared != null) {
            anchor = shared.timestamp
            steps = 0
            return@forEach
        }
        steps++
        added +=
            VideoHistoryEntry(
                videoId = video.id,
                position = 0L,
                duration = video.duration * 1_000L,
                timestamp = anchor - steps,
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
