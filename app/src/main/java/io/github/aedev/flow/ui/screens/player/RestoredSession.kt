package io.github.aedev.flow.ui.screens.player

import io.github.aedev.flow.data.local.dao.WatchProgress
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.video.SavedVideoQueue

/** What the launch mini player brings back: a video, where it was left, and the queue it belongs to. */
internal data class RestoredSession(
    val video: Video,
    val positionMs: Long,
    val queue: SavedVideoQueue? = null,
)

/**
 * The session a launch restores. The saved queue comes first, because a video played on its own drops it, so
 * a queue that is still there was the last thing playing. It does not need the video in history: that video
 * may have ended, or history may be paused (#1117). A video watched after the queue was saved, which a sync
 * can bring from another device, wins over it.
 */
internal object RestoredSessionPolicy {
    private const val FINISHED_FRACTION = 0.95
    private const val FINISHED_REMAINING_MS = 30_000L

    // Without this, a video shorter than FINISHED_REMAINING_MS counts as finished from its first second.
    private const val NEAR_END_FRACTION = 0.9

    // History keeps writing the previous video for a moment after the queue has moved on.
    private const val SAVE_LAG_MS = 60_000L

    // Opening a video renews its history time but keeps the old position until the first save. A finish
    // recorded this close to the queue's save is from an earlier watch, so the video is being replayed.
    private const val OPENING_LAG_MS = 5_000L

    fun choose(
        queue: SavedVideoQueue?,
        queueProgress: WatchProgress?,
        lastUnfinished: WatchHistoryEntity?,
    ): RestoredSession? {
        val current = queue?.videos?.getOrNull(queue.index)
        val fromHistory = lastUnfinished?.let { RestoredSession(it.toVideo(), it.position) }
        if (current == null || LocalMediaIds.isLocal(current.id)) return fromHistory
        if (lastUnfinished != null && lastUnfinished.videoId != current.id && lastUnfinished.timestamp > queue.savedAtMs + SAVE_LAG_MS) {
            return fromHistory
        }
        if (queueProgress == null || !queueProgress.isFinished()) {
            return RestoredSession(current, queueProgress?.position ?: 0L, queue)
        }
        if (queueProgress.timestamp <= queue.savedAtMs + OPENING_LAG_MS) return RestoredSession(current, 0L, queue)
        val next = queue.videos.getOrNull(queue.index + 1)?.takeUnless { LocalMediaIds.isLocal(it.id) } ?: return fromHistory
        return RestoredSession(next, 0L, queue.copy(index = queue.index + 1))
    }

    private fun WatchProgress.isFinished(): Boolean =
        duration > 0L &&
            (
                position >= duration * FINISHED_FRACTION ||
                    (duration - position <= FINISHED_REMAINING_MS && position >= duration * NEAR_END_FRACTION)
            )
}
