package io.github.aedev.flow.ui.screens.player.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.ui.components.shared.SaveVideoSheet
import io.github.aedev.flow.ui.components.shared.rememberVideoShareAction
import io.github.aedev.flow.ui.components.shared.shareMediaFiles
import io.github.aedev.flow.ui.components.videoplayer.info.ShareSubject
import io.github.aedev.flow.ui.components.videoplayer.info.VideoShareSheet

/** The Save and Share sheets of one video, raised by the watch page and the fullscreen action row alike. */
@Stable
internal class PlayerSaveShareState {
    var saveVideo by mutableStateOf<Video?>(null)
    var shareSubject by mutableStateOf<ShareSubject?>(null)
}

@Composable
internal fun rememberPlayerSaveShareState(videoId: String): PlayerSaveShareState = remember(videoId) { PlayerSaveShareState() }

/**
 * Share as the watch page does: a device file through the system sheet, the combined sheet when
 * the user chose it, the plain share otherwise. [playbackSeconds] is read only for the combined sheet.
 */
@Composable
internal fun rememberPlayerShare(
    state: PlayerSaveShareState,
    combineShare: Boolean,
): (video: Video, title: String, isLive: Boolean, playbackSeconds: () -> Long) -> Unit {
    val context = LocalContext.current
    val shareVideoAction = rememberVideoShareAction()
    return remember(state, combineShare, context, shareVideoAction) {
        { video, title, isLive, playbackSeconds ->
            val fileUri = LocalMediaIds.videoUri(video.id)
            when {
                fileUri != null -> {
                    context.shareMediaFiles(listOf(fileUri), mimeType = "video/*")
                }

                combineShare -> {
                    val timed = !video.isShort && !video.isLive && !isLive
                    val start = playbackSeconds().takeIf { timed && it >= 1 }
                    state.shareSubject = ShareSubject(video.id, title, video.isShort, start, isLive = video.isLive || isLive)
                }

                else -> {
                    shareVideoAction(video.id, title, video.isShort)
                }
            }
        }
    }
}

@Composable
internal fun PlayerSaveShareSheets(
    state: PlayerSaveShareState,
    onOpenInPlayer: (ShareSubject) -> Unit,
) {
    state.saveVideo?.let { video ->
        SaveVideoSheet(video = video, onDismiss = { state.saveVideo = null })
    }
    state.shareSubject?.let { subject ->
        VideoShareSheet(
            subject = subject,
            onOpenInPlayer = { onOpenInPlayer(subject) },
            onDismiss = { state.shareSubject = null },
        )
    }
}
