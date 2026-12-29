package io.github.aedev.flow.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves where podcast episodes and other long tracks stop, on the player's own events: a pause, leaving
 * the track, and the service going away. No timer runs. Episodes are always saved, of any length; other
 * long tracks only while the setting is on.
 * A video played from a video list in the car (#1657) is saved to the watch history whatever its length,
 * as the video player would save it.
 */
@Singleton
class MusicResumeTracker
    @Inject
    constructor(
        private val viewHistory: ViewHistory,
        private val preferences: PlayerPreferences,
    ) {
        // Outlives the service, so the save from onDestroy still lands.
        private val writes = SupervisorJob()
        private val scope = CoroutineScope(writes + PerformanceDispatcher.diskIO)

        /** The length of an item whose metadata has none, read while it plays: it is gone once the item is left. */
        private var playedLength: Pair<String, Long>? = null

        /** Waits for saves still being written, before a profile switch restarts the process. */
        suspend fun awaitWrites() = writes.children.toList().joinAll()

        fun attach(player: Player) {
            player.addListener(
                object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) noteLength(player) else saveCurrent(player)
                    }

                    override fun onTimelineChanged(
                        timeline: Timeline,
                        reason: Int,
                    ) = noteLength(player)

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int,
                    ) {
                        val left = oldPosition.mediaItem ?: return
                        if (left.mediaId == newPosition.mediaItem?.mediaId) return
                        val durationMs =
                            left.mediaMetadata.durationMs ?: playedLength?.takeIf { it.first == left.mediaId }?.second ?: return
                        val finished = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
                        save(left, if (finished) durationMs else oldPosition.positionMs, durationMs)
                    }
                },
            )
        }

        private fun noteLength(player: Player) {
            val item = player.currentMediaItem ?: return
            val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: return
            playedLength = item.mediaId to durationMs
        }

        fun saveCurrent(player: Player) {
            val item = player.currentMediaItem ?: return
            val durationMs = item.mediaMetadata.durationMs ?: player.duration.takeIf { it != C.TIME_UNSET } ?: return
            save(item, player.currentPosition, durationMs)
        }

        private fun save(
            item: MediaItem,
            positionMs: Long,
            durationMs: Long,
        ) {
            val metadata = item.mediaMetadata
            if (item.isVideoListItem) {
                scope.launch {
                    viewHistory.savePlaybackPosition(
                        videoId = item.mediaId,
                        position = positionMs.coerceIn(0L, durationMs),
                        duration = durationMs,
                        title = metadata.title?.toString().orEmpty(),
                        thumbnailUrl = metadata.webArtworkUrl.orEmpty(),
                        channelName = metadata.artist?.toString().orEmpty(),
                    )
                }
                return
            }
            val taggedShow = item.episodeShowId
            scope.launch {
                val show = taggedShow ?: preferences.musicPodcasts.first().episodes[item.mediaId]
                if (show != null) {
                    if (preferences.isWatchHistorySavingBlocked()) return@launch
                    preferences.updateMusicPodcasts { it.withEpisode(item.mediaId, show) }
                } else if (!MusicResumePolicy.isLongTrack(durationMs) || !preferences.musicResumeLongTracks.first()) {
                    return@launch
                }
                viewHistory.saveMusicPosition(
                    videoId = item.mediaId,
                    position = positionMs.coerceIn(0L, durationMs),
                    duration = durationMs,
                    title = metadata.title?.toString().orEmpty(),
                    thumbnailUrl = metadata.webArtworkUrl.orEmpty(),
                    channelName = metadata.artist?.toString().orEmpty(),
                )
            }
        }
    }
