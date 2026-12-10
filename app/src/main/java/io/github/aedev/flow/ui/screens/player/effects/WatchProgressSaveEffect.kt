package io.github.aedev.flow.ui.screens.player.effects

import androidx.compose.runtime.*
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerUiState
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.coroutines.delay

internal fun VideoPlayerUiState.isCurrentLiveStream(): Boolean = isLive

internal data class WatchHistoryEntry(
    val videoId: String,
    val position: Long,
    val duration: Long,
    val title: String,
    val thumbnailUrl: String,
    val channelName: String,
    val channelId: String,
    val isShort: Boolean,
)

private fun resolveHistoryChannelName(
    video: Video,
    extractedName: String?,
): String {
    val cachedName = video.channelName
    val normalized = " ${cachedName.trim().lowercase()} "
    val isCollaboration =
        normalized.contains(" and ") ||
            normalized.contains(" & ") ||
            normalized.contains(" x ") ||
            normalized.contains(" with ")

    return when {
        isCollaboration && cachedName.isNotBlank() -> cachedName
        !extractedName.isNullOrBlank() -> extractedName
        else -> cachedName
    }
}

/**
 * The one description of a watch-history write, shared by the initial save, the 10 s loop and the
 * player host's dispose block. Null means the entry must not be written at all: a live stream has
 * no meaningful resume position, and a zero duration or empty title would poison the row.
 */
internal fun buildWatchHistoryEntry(
    video: Video,
    uiState: VideoPlayerUiState,
    position: Long,
    duration: Long,
): WatchHistoryEntry? {
    if (uiState.isCurrentLiveStream() || duration <= 0L) return null
    val title = video.title
    if (title.isEmpty()) return null

    return WatchHistoryEntry(
        videoId = video.id,
        position = position,
        duration = duration,
        title = title,
        thumbnailUrl =
            video.thumbnailUrl.takeIf { it.isNotEmpty() }
                ?: ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(video.id),
        channelName = resolveHistoryChannelName(video, null),
        channelId = video.channelId,
        isShort = video.isShort,
    )
}

internal fun saveWatchProgress(
    viewModel: VideoPlayerViewModel,
    video: Video,
    uiState: VideoPlayerUiState,
    position: Long,
    duration: Long,
) {
    if (uiState.isCurrentLiveStream()) {
        viewModel.trackLivePlayback(video, position)
        return
    }
    val entry = buildWatchHistoryEntry(video, uiState, position, duration) ?: return
    viewModel.savePlaybackPosition(
        videoId = entry.videoId,
        position = entry.position,
        duration = entry.duration,
        title = entry.title,
        thumbnailUrl = entry.thumbnailUrl,
        channelName = entry.channelName,
        channelId = entry.channelId,
        isShort = entry.isShort,
    )
}

/**
 * The position a history save writes. The screen's copy stops following the player once the app is
 * stopped, so a video playing in the background is read from the player: the saves would otherwise
 * keep writing where it was when the screen went off, and that is where it would resume. A live
 * stream keeps the screen's own measure, which is not the player's raw position.
 */
internal fun watchProgressPosition(
    screenStarted: Boolean,
    isLive: Boolean,
    screenPosition: Long,
    playerPosition: Long?,
): Long = if (screenStarted || isLive || playerPosition == null) screenPosition else playerPosition.coerceAtLeast(0L)

/**
 * The player's position as progress for [videoId], or null when it is not that video's to give. A
 * player that was stopped or has moved to another video reads zero or someone else's position, and
 * saving that would wipe the progress this video already has.
 */
internal fun playerPositionFor(
    videoId: String,
    playerVideoId: String?,
    playerIdle: Boolean,
    position: Long,
): Long? = position.takeIf { playerVideoId == videoId && !playerIdle }

/**
 * [isScreenStarted] and [playerPosition] are for a screen whose [currentPosition] is a copy that stops
 * following the player in the background; see [watchProgressPosition]. A screen that reads the player
 * directly leaves them out.
 */
@Composable
internal fun WatchProgressSaveEffect(
    video: Video,
    isPlaying: Boolean,
    currentPosition: () -> Long,
    duration: () -> Long,
    uiState: VideoPlayerUiState,
    viewModel: VideoPlayerViewModel,
    isScreenStarted: () -> Boolean = { true },
    playerPosition: () -> Long? = { null },
) {
    val currentDurProvider by rememberUpdatedState(duration)
    val currentUi by rememberUpdatedState(uiState)
    val screenPosition by rememberUpdatedState(currentPosition)
    val started by rememberUpdatedState(isScreenStarted)
    val fromPlayer by rememberUpdatedState(playerPosition)
    val currentPosProvider = {
        watchProgressPosition(started(), currentUi.isCurrentLiveStream(), screenPosition(), fromPlayer())
    }

    LaunchedEffect(video.id) {
        delay(3000)
        saveWatchProgress(
            viewModel = viewModel,
            video = video,
            uiState = currentUi,
            position = currentPosProvider(),
            duration = currentDurProvider(),
        )
    }

    LaunchedEffect(video.id, isPlaying) {
        while (isPlaying) {
            delay(10000)
            saveWatchProgress(
                viewModel = viewModel,
                video = video,
                uiState = currentUi,
                position = currentPosProvider(),
                duration = currentDurProvider(),
            )
        }
    }
}
