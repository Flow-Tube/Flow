package io.github.aedev.flow.player.external

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.video.VideoDownloadManager
import io.github.aedev.flow.data.video.storage.DownloadFiles
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.dlna.CastStreamChoice
import io.github.aedev.flow.player.dlna.StreamProxyServer
import io.github.aedev.flow.player.dlna.registerCast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hands the video open in the player to another player app on this phone, such as mpv or VLC.
 * googlevideo URLs need the user agent of the client that minted them, and above 360p video and
 * audio are separate streams, so the app gets the cast proxy's HLS playlist on loopback instead.
 * A download goes as its file, through the same proxy.
 */
@Singleton
class ExternalPlayerHandoff
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val playerManager: EnhancedPlayerManager,
        private val proxy: StreamProxyServer,
        private val downloads: VideoDownloadManager,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var idleStop: Job? = null

        fun open(
            videoId: String,
            title: String,
            isShort: Boolean,
            isLive: Boolean,
        ) {
            val state = playerManager.playerState.value
            if (!ExternalPlayerPolicy.canHandOff(videoId, isShort, isLive, state.currentVideoId, state.isLive)) {
                toast(R.string.external_player_unavailable)
                return
            }
            // The player is read on its own thread, before the work moves off it.
            val position = ExternalPlayerPolicy.startPosition(playerManager.getCurrentPosition())
            val durationSeconds = playerManager.getDuration().coerceAtLeast(0) / 1000
            val (videoOnly, muxed) = playerManager.getCastVideoStreams().partition { it.isVideoOnly }
            val choice = CastStreamChoice.of(videoOnly, playerManager.getCastAudioStreams(), muxed, currentPlayerUrl = null)
            scope.launch {
                val url = withContext(Dispatchers.IO) { proxyUrl(videoId, choice, durationSeconds) }
                if (url == null) {
                    toast(R.string.external_player_unavailable)
                    return@launch
                }
                stopWhenIdle()
                playerManager.pause()
                launchChooser(url.toUri(), title, position)
            }
        }

        private suspend fun proxyUrl(
            videoId: String,
            choice: CastStreamChoice,
            durationSeconds: Long,
        ): String? {
            if (!proxy.bind(loopbackOnly = true)) return null
            localCopy(videoId)?.let { return it }
            for (mode in ExternalPlayerPolicy.modes(choice)) {
                try {
                    return proxy.registerCast(choice, mode, StreamProxyServer.LOOPBACK_HOST, durationSeconds).first
                } catch (e: Exception) {
                    Log.w(TAG, "Hand-off $mode registration failed: ${e.message}")
                }
            }
            return null
        }

        private suspend fun localCopy(videoId: String): String? {
            val path = downloads.localCopyPath(videoId)?.takeIf { DownloadFiles.exists(context, it) } ?: return null
            val uri = if (DownloadFiles.isDocument(path)) path.toUri() else Uri.fromFile(File(path))
            val type = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: DOWNLOAD_TYPE
            return proxy.registerLocal(context.contentResolver, uri, StreamProxyServer.LOOPBACK_HOST, type)
        }

        /** Closes the proxy once the other app has asked nothing of it for a while, unless a cast now needs it. */
        private fun stopWhenIdle() {
            idleStop?.cancel()
            idleStop =
                scope.launch {
                    ExternalPlayerPolicy.awaitIdle(proxy.activity)
                    if (!proxy.servesNetwork) proxy.stop()
                }
        }

        private fun launchChooser(
            uri: Uri,
            title: String,
            position: Int?,
        ) {
            val view =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, ExternalPlayerPolicy.VIDEO_TYPE)
                    .putExtra(ExternalPlayerPolicy.TITLE_EXTRA, title)
            position?.let { view.putExtra(ExternalPlayerPolicy.POSITION_EXTRA, it) }
            val ownActivities =
                context.packageManager
                    .queryIntentActivities(view, 0)
                    .map { it.activityInfo }
                    .filter { it.packageName == context.packageName }
                    .map { ComponentName(it.packageName, it.name) }
            val chooser =
                Intent
                    .createChooser(view, context.getString(R.string.open_in_external_player))
                    .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ownActivities.toTypedArray())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(chooser)
            } catch (_: ActivityNotFoundException) {
                toast(R.string.external_player_unavailable)
            }
        }

        private fun toast(message: Int) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }

        private companion object {
            const val TAG = "ExternalPlayerHandoff"
            const val DOWNLOAD_TYPE = "video/mp4"
        }
    }
