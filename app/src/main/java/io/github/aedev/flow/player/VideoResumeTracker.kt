package io.github.aedev.flow.player

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Player
import dagger.Lazy
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Told where the video player is, on the main thread and by the player itself, so it works with no screen up. */
interface VideoPlaceListener {
    fun onPlaying(videoId: String)

    /** The player pauses at, or is about to leave, [positionMs] of [videoId]. */
    fun onPlace(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
    )

    /** [onPlace] every 30 seconds of playback. */
    fun onPlayedOn(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
    )

    /** Keeps [videoId]'s watched mark, set while it plays, from being pulled back to a partial bar; null lets go. */
    fun onWatchedHeld(videoId: String?)
}

/** Where [player] is, or null when that is no place to resume from: it holds nothing, or the video has ended. */
internal fun resumablePlace(player: Player): Pair<Long, Long>? {
    if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) return null
    if (player.isCurrentMediaItemLive) return null
    val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: return null
    return player.currentPosition.coerceIn(0L, durationMs) to durationMs
}

/**
 * Saves where a video stops, on the player's own events: a pause, leaving the video, and a stop. The player
 * screen saves every ten seconds as well, but it hears nothing from the player while the app is in the
 * background, where a video can be resumed from the notification or give way to the next one (#3110). There
 * the player's own check saves as it plays on.
 */
@Singleton
class VideoResumeTracker internal constructor(
    private val viewHistory: () -> ViewHistory,
    dispatcher: CoroutineDispatcher,
    private val shownVideo: () -> Video?,
    private val inBackground: () -> Boolean,
) : VideoPlaceListener {
    @Inject
    constructor(viewHistory: Lazy<ViewHistory>) : this(
        viewHistory = viewHistory::get,
        dispatcher = PerformanceDispatcher.diskIO,
        shownVideo = { GlobalPlayerState.currentVideo.value },
        inBackground = {
            !ProcessLifecycleOwner
                .get()
                .lifecycle.currentState
                .isAtLeast(Lifecycle.State.STARTED)
        },
    )

    // Outlives the service and the screen, so the save from a stop still lands.
    private val writes = SupervisorJob()
    private val scope = CoroutineScope(writes + dispatcher)

    /** The video that last played: the one shown has already changed when a video is left for the next. */
    private var played: Video? = null
    private var heldWatchedId: String? = null

    /** Waits for saves still being written, before the process ends. */
    suspend fun awaitWrites() = writes.children.toList().joinAll()

    override fun onWatchedHeld(videoId: String?) {
        heldWatchedId = videoId
    }

    override fun onPlaying(videoId: String) {
        shownVideo()?.takeIf { it.id == videoId }?.let { played = it }
    }

    override fun onPlayedOn(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (inBackground()) onPlace(videoId, positionMs, durationMs)
    }

    override fun onPlace(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
    ) {
        // A video loaded paused and never started is not one that was watched.
        if (positionMs > 0L) onPlaying(videoId)
        val video = played?.takeIf { it.id == videoId } ?: return
        if (videoId == heldWatchedId || video.isLive || video.title.isEmpty() || videoId.startsWith("recovered_")) return
        scope.launch {
            viewHistory().savePlaybackPosition(
                videoId = videoId,
                position = positionMs,
                duration = durationMs,
                title = video.title,
                thumbnailUrl = video.thumbnailUrl.ifEmpty { ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(videoId) },
                channelName = video.channelName,
                channelId = video.channelId,
                isShort = video.isShort,
            )
        }
    }
}
