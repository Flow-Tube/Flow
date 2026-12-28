package io.github.aedev.flow.data.engagement

import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.BrainRevision
import io.github.aedev.flow.data.stats.LedgerAction

/**
 * Everything one piece of feedback on [video] changed, kept so Undo can put it back: what it taught
 * the engine, the recap count, the history row as it was, the Watch later entry it took out,
 * whether feeds dropped the video, whether it marked the video watched or took that mark back, and
 * whether the engine noted that the mark was no watch.
 */
class FeedbackUndo internal constructor(
    val video: Video,
    internal val brain: BrainRevision? = null,
    internal val ledger: LedgerAction? = null,
    internal val history: HistoryBefore? = null,
    internal val watchLater: List<PlaylistVideoCrossRef> = emptyList(),
    internal val returnsToFeeds: Boolean = false,
    internal val markedWatched: Boolean? = null,
    internal val markNoted: Boolean = false,
)

/** The video's history row before the feedback; a null [entry] means it had none. */
internal class HistoryBefore(
    val entry: VideoHistoryEntry?,
)

/** What "Mark as repetitive" did: how to take it back, and the [subject] it rests when it has a name. */
class RepetitiveFeedback(
    val undo: FeedbackUndo,
    val subject: String?,
)
