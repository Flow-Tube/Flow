package io.github.aedev.flow.data.engagement

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountActions
import io.github.aedev.flow.data.account.AccountSavedShorts
import io.github.aedev.flow.data.account.AccountWatchLater
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.local.WatchLaterCleanup
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.model.VideoCollaborator
import io.github.aedev.flow.data.recommendation.BlockedChannelNames
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.InteractionType
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.stats.LedgerAction
import io.github.aedev.flow.data.stats.VideoStatsRecorder
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import java.util.Optional
import javax.inject.Inject

/** A channel a block applied to, named as the viewer knows it. */
data class BlockedChannel(
    val channelId: String,
    val channelName: String,
)

/**
 * What a video's menu tells the recommendation engine and the library: Watch later, not interested,
 * more like this, watched, and hiding a channel. Each call does the writes and the learning signal
 * that belong together, and says nothing to the viewer; the caller decides how to confirm it.
 */
class VideoFeedbackUseCase
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: YouTubeRepository,
        private val playlistRepository: PlaylistRepository,
        private val viewHistory: ViewHistory,
        private val videoStats: VideoStatsRecorder,
        private val watchLaterCleanup: WatchLaterCleanup,
        private val blockedNames: BlockedChannelNames,
        private val accountWatchLater: AccountWatchLater,
        private val accountSavedShorts: AccountSavedShorts,
        accountActions: Optional<AccountActions> = Optional.empty(),
    ) {
        private val account = accountActions.orElse(null)

        /** Adds [video] to Watch later, or takes it out; returns whether it is saved afterwards. */
        suspend fun toggleWatchLater(video: Video): Boolean {
            if (saveToWatchLater(video)) return true
            playlistRepository.removeFromWatchLater(video.id)
            setOnAccount(video, saved = false)
            return false
        }

        /** Adds [video] to Watch later unless it is there already; returns whether it was added. */
        suspend fun saveToWatchLater(video: Video): Boolean {
            if (playlistRepository.isInWatchLater(video.id)) return false
            playlistRepository.addToWatchLater(video)
            setOnAccount(video, saved = true)
            videoStats.onAction(LedgerAction.SAVE)
            runCatching { FlowNeuroEngine.onVideoInteraction(context, video, InteractionType.SAVED) }
            return true
        }

        suspend fun setWatchLater(
            video: Video,
            saved: Boolean,
        ) {
            if (saved) playlistRepository.addToWatchLater(video) else playlistRepository.removeFromWatchLater(video.id)
            setOnAccount(video, saved)
        }

        private fun setOnAccount(
            video: Video,
            saved: Boolean,
        ) = accountWatchLater.set(listOf(video.id), saved)

        /** Takes [videoId] out of Watch later; returns what left Flow's own list, or null when nothing was there to take out. */
        suspend fun takeFromWatchLater(videoId: String): List<PlaylistVideoCrossRef>? {
            val removed = playlistRepository.takeVideosFromPlaylist(PlaylistRepository.WATCH_LATER_ID, setOf(videoId))
            accountWatchLater.set(listOf(videoId), saved = false)
            return removed.takeIf { it.isNotEmpty() || accountWatchLater.mayHoldMore }
        }

        /** Puts back what a removal from a playlist took out, on the account too for Watch later and Saved Shorts. */
        suspend fun restorePlaylistVideos(entries: List<PlaylistVideoCrossRef>) {
            playlistRepository.restorePlaylistVideos(entries)
            accountWatchLater.putBack(entries.filter { it.playlistId == PlaylistRepository.WATCH_LATER_ID }.map { it.videoId })
            accountSavedShorts.putBack(entries.filter { it.playlistId == PlaylistRepository.SAVED_SHORTS_ID }.map { it.videoId })
        }

        /**
         * Hides [video]'s channel from every feed, or [collaborator] when the viewer picked one channel
         * of a collaboration, named as that channel rather than the whole byline. A live or premiere
         * entry can carry a handle instead of a channel id, so that case asks the watch page for the
         * real id first.
         */
        suspend fun blockChannel(
            video: Video,
            collaborator: VideoCollaborator? = null,
        ): BlockedChannel {
            val picked = collaborator?.takeIf { it.channelId.isNotBlank() }
            val metadata =
                if (picked != null || video.channelId.startsWith("UC")) null else repository.getLiveWatchMetadata(video.id)
            val channelId = picked?.channelId ?: metadata?.channelId.orEmpty().ifBlank { video.channelId }
            check(channelId.isNotBlank()) { context.getString(R.string.channel_metadata_unavailable) }
            val channelName = picked?.name?.ifBlank { null } ?: metadata?.channelName.orEmpty().ifBlank { video.channelName }
            FlowNeuroEngine.blockChannel(context, channelId)
            blockedNames.remember(channelId, channelName)
            videoStats.onAction(LedgerAction.BLOCK_CHANNEL)
            FeedInvalidationBus.emit(FeedInvalidationBus.Event.ChannelBlocked(channelId, video.id))
            if (picked == null || channelId == video.channelId) account?.onChannelHidden(video.id, channelId)
            return BlockedChannel(channelId, channelName)
        }

        suspend fun unblockChannel(channelId: String) {
            FlowNeuroEngine.unblockChannel(context, channelId)
            blockedNames.forget(channelId)
            account?.onChannelShown(channelId)
        }

        suspend fun markNotInterested(video: Video): FeedbackUndo {
            val brain = FlowNeuroEngine.markNotInterested(context, video)
            videoStats.onAction(LedgerAction.NOT_INTERESTED)
            account?.onNotInterested(video.id)
            FeedInvalidationBus.emit(FeedInvalidationBus.Event.NotInterested(video.id, video.channelId))
            return FeedbackUndo(video, brain = brain, ledger = LedgerAction.NOT_INTERESTED, returnsToFeeds = true)
        }

        suspend fun markRepetitive(video: Video): RepetitiveFeedback {
            val marked = FlowNeuroEngine.markRepetitive(context, video)
            FeedInvalidationBus.emit(FeedInvalidationBus.Event.Repetitive(video.id))
            return RepetitiveFeedback(FeedbackUndo(video, brain = marked.revision, returnsToFeeds = true), marked.subject)
        }

        suspend fun markInterested(video: Video): FeedbackUndo {
            val brain = FlowNeuroEngine.onVideoInteraction(context, video, InteractionType.LIKED, percentWatched = 0f)
            return FeedbackUndo(video, brain = brain)
        }

        /**
         * Records [video] as watched to the end, so every card shows it full. The engine learns only
         * the part that was played: the action also dismisses videos nobody watched.
         */
        suspend fun markWatched(video: Video): FeedbackUndo {
            val history = HistoryBefore(viewHistory.getEntries(listOf(video.id)).firstOrNull())
            val brain =
                playedFraction(history.entry?.position, history.entry?.duration)?.let { played ->
                    FlowNeuroEngine.onVideoInteraction(context, video, InteractionType.WATCHED, percentWatched = played)
                }
            val durationMs = if (video.duration > 0) video.duration * 1000L else 1000L
            viewHistory.savePlaybackPosition(
                videoId = video.id,
                position = durationMs,
                duration = durationMs,
                title = video.title,
                thumbnailUrl = video.thumbnailUrl.ifEmpty { ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(video.id) },
                channelName = video.channelName,
                channelId = video.channelId,
                isMusic = false,
                isShort = video.isShort,
            )
            FeedInvalidationBus.emit(FeedInvalidationBus.Event.MarkedWatched(video.id))
            val watchLater = watchLaterCleanup.onFinished(video.id)
            return FeedbackUndo(video, brain = brain, history = history, watchLater = watchLater, returnsToFeeds = true)
        }

        /**
         * Clears the progress that makes [video] read as watched. The history row stays, and the
         * recommendation signal from the earlier watched interaction is left as it was.
         */
        suspend fun markUnwatched(video: Video): FeedbackUndo {
            val history = HistoryBefore(viewHistory.getEntries(listOf(video.id)).firstOrNull())
            viewHistory.clearProgress(video.id)
            return FeedbackUndo(video, history = history)
        }

        /** Puts back everything [undo] recorded, newest change first. */
        suspend fun undo(undo: FeedbackUndo) {
            if (undo.watchLater.isNotEmpty()) restorePlaylistVideos(undo.watchLater)
            undo.history?.let { before ->
                val entry = before.entry
                if (entry == null) viewHistory.clearVideoHistory(undo.video.id) else viewHistory.restoreEntry(entry)
            }
            undo.ledger?.let(videoStats::onActionUndone)
            if (undo.ledger == LedgerAction.NOT_INTERESTED) account?.onNotInterested(undo.video.id, undone = true)
            undo.brain?.let { FlowNeuroEngine.revert(context, it) }
            if (undo.returnsToFeeds) FeedInvalidationBus.emit(FeedInvalidationBus.Event.Restored(undo.video))
        }
    }
