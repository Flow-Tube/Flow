package io.github.aedev.flow.data.local

import io.github.aedev.flow.data.account.AccountWatchLater
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Takes watched videos out of Watch later when the viewer turned that on (#1060). A video leaves
 * as its progress crosses the watched threshold, and opening Watch later sweeps out any that were
 * watched elsewhere, with an Undo. A signed-in account's Watch later loses them too.
 */
@Singleton
class WatchLaterCleanup
    @Inject
    constructor(
        private val playlists: PlaylistRepository,
        private val preferences: PlayerPreferences,
        private val viewHistory: ViewHistory,
        private val account: AccountWatchLater,
    ) {
        suspend fun onProgress(
            videoId: String,
            positionMs: Long,
            durationMs: Long,
        ) {
            if (!preferences.removeWatchedFromWatchLater.first()) return
            if (!preferences.watchedThreshold.first().isWatched(positionMs, durationMs)) return
            if (!playlists.isInWatchLater(videoId)) return
            playlists.removeFromWatchLater(videoId)
            account.set(listOf(videoId), saved = false)
        }

        /** The viewer marked [videoId] as watched, or it played to its end; returns what Undo needs to put it back. */
        suspend fun onFinished(videoId: String): List<PlaylistVideoCrossRef> {
            if (!preferences.removeWatchedFromWatchLater.first()) return emptyList()
            return takeOut(listOf(videoId))
        }

        /** Removes the watched ones among [videos] and returns what Undo needs to put them back. */
        suspend fun sweep(videos: List<Video>): List<PlaylistVideoCrossRef> {
            if (videos.isEmpty() || !preferences.removeWatchedFromWatchLater.first()) return emptyList()
            val watched =
                watchedIds(
                    videos,
                    viewHistory.getEntries(videos.map { it.id }).filter { !it.isMusic && !it.isLocal },
                    preferences.watchedThreshold.first(),
                    preferences.countImportedAsWatched.first(),
                )
            if (watched.isEmpty()) return emptyList()
            return takeOut(watched)
        }

        private suspend fun takeOut(videoIds: List<String>): List<PlaylistVideoCrossRef> =
            playlists.takeVideosFromPlaylist(PlaylistRepository.WATCH_LATER_ID, videoIds).also { taken ->
                account.set(taken.map { it.videoId }, saved = false)
            }
    }

internal fun watchedIds(
    videos: List<Video>,
    history: List<VideoHistoryEntry>,
    threshold: WatchedThreshold,
    countImported: Boolean = false,
): List<String> {
    val progress = history.associateBy { it.videoId }
    return videos.mapNotNull { video ->
        video.id.takeIf { progress[it]?.let { entry -> threshold.isWatched(entry.position, entry.duration, countImported) } == true }
    }
}
