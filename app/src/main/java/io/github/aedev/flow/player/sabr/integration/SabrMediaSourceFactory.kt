package io.github.aedev.flow.player.sabr.integration

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ExtractorsFactory
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.player.sabr.core.SabrCpn
import io.github.aedev.flow.player.sabr.core.SabrSessionState
import io.github.aedev.flow.player.sabr.core.SabrStreamController
import io.github.aedev.flow.player.sabr.network.SabrDataSource
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor
import io.github.aedev.flow.player.stream.VideoCodecUtils

@UnstableApi
object SabrMediaSourceFactory {
    private const val TAG = "SabrMediaSrcFactory"

    fun create(
        info: SabrStreamInfo,
        videoId: String,
        durationMs: Long,
        startPositionMs: Long = 0L,
        mediaId: String = videoId,
        mediaMetadata: MediaMetadata = MediaMetadata.EMPTY,
    ): SabrMediaSourceResult {
        val sessionState =
            SabrSessionState().apply {
                this.streamingUrl = info.streamingUrl
                this.videoId = videoId
                this.selectedAudioItag = info.audioItag
                this.selectedAudioLmt = info.audioLmt
                this.selectedVideoItag = info.videoItag
                this.selectedVideoLmt = info.videoLmt
                this.audioTrackId = info.audioTrackId
                this.selectedAudioXtags = info.audioXtags
                this.selectedVideoXtags = info.videoXtags
                // stickyResolution = the user's explicit pick (0 in auto); selectedVideoHeight is
                // the actual chosen format height, used to floor sticky_resolution so auto mode
                // still asks the server for full quality instead of dropping to 360p.
                this.stickyResolution = info.targetHeight
                this.selectedVideoHeight = info.videoHeight
                this.playheadPositionMs = startPositionMs
                this.poToken = info.poToken
                this.visitorId = info.visitorId
                this.ustreamerConfig = info.ustreamerConfig
                this.durationMs = durationMs
                this.clientNameId = info.clientNameId
                this.clientVersion = info.clientVersion.ifEmpty { YouTubeClient.WEB.clientVersion }
                // A real web streamer_context carries no OS fields — the browser client reports
                // clientName/version + hl/gl only. Sending osName/osVersion made our streaming
                // request fingerprint-inconsistent with the player response, a RELOAD_PLAYER_RESPONSE
                // trigger.
                this.osName = ""
                this.osVersion = ""
                this.cpn = info.cpn.ifEmpty(SabrCpn::generate)
            }
        if (startPositionMs > 0) sessionState.lastSeekAtMs = System.currentTimeMillis()

        // The GVS/SABR request must be made as the same client that minted the PoToken, so the
        // user-agent comes from the session rather than being assumed to be WEB.
        val userAgent = info.clientUserAgent.ifEmpty { YouTubeClient.USER_AGENT_WEB }
        val dataSource = SabrDataSource(userAgent)
        val controller = SabrStreamController(dataSource, sessionState)
        val reloadHeight = info.targetHeight.takeIf { it > 0 } ?: info.videoHeight
        val reloadCodec = VideoCodecUtils.codecKeyFromMimeType(info.videoMimeType)
        // Keep the content-playback nonce stable across reloads — a fresh cpn each reload reads
        // as a new playback session and re-triggers the server's RELOAD_PLAYER_RESPONSE demand.
        val sessionCpn = sessionState.cpn
        val reloadClient = SabrClientIdentity.sabrClientFor(info.clientNameId)
        val orchestrator =
            SabrOrchestrator(controller) { event ->
                InnerTubeVideoStreamExtractor.resolveSabrDownload(
                    videoId = videoId,
                    targetHeight = reloadHeight,
                    preferredCodec = reloadCodec,
                    reloadToken = event.reloadToken,
                    cpn = sessionCpn.ifEmpty(SabrCpn::generate),
                    client = reloadClient,
                )
            }

        val audioDataSourceFactory =
            SabrExoPlayerDataSource
                .Factory(
                    orchestrator.audioBuffer,
                    orchestrator.videoBuffer,
                    orchestrator::seek,
                ).setAudio(true)

        val videoDataSourceFactory =
            SabrExoPlayerDataSource
                .Factory(
                    orchestrator.audioBuffer,
                    orchestrator.videoBuffer,
                    orchestrator::seek,
                ).setAudio(false)

        val audioUri = Uri.parse("sabr://$videoId/audio")
        val videoUri = Uri.parse("sabr://$videoId/video")

        val audioItemBuilder =
            MediaItem
                .Builder()
                .setUri(audioUri)
                .setMediaId(mediaId)
                .setMediaMetadata(mediaMetadata)
        containerMimeType(info.audioMimeType, isAudio = true)?.let { audioItemBuilder.setMimeType(it) }
        val videoItemBuilder =
            MediaItem
                .Builder()
                .setUri(videoUri)
                .setMediaId(mediaId)
                .setMediaMetadata(mediaMetadata)
        containerMimeType(info.videoMimeType, isAudio = false)?.let { videoItemBuilder.setMimeType(it) }

        val extractors = SabrSeekPosition.extractors(if (durationMs > 0) Util.msToUs(durationMs) else C.TIME_UNSET)
        val audioSource = progressiveSource(audioDataSourceFactory, extractors, audioItemBuilder.build())
        val videoSource = progressiveSource(videoDataSourceFactory, extractors, videoItemBuilder.build())

        val mergedSource = MergingMediaSource(true, true, videoSource, audioSource)

        Log.d(
            TAG,
            "Created SABR MediaSource: video=$videoId, " +
                "audioItag=${info.audioItag} (${info.audioMimeType}), videoItag=${info.videoItag} (${info.videoMimeType}), " +
                "startPos=${startPositionMs}ms",
        )

        return SabrMediaSourceResult(
            mediaSource = mergedSource,
            orchestrator = orchestrator,
        )
    }

    /**
     * A progressive loader parks after every [ProgressiveMediaSource.Factory.setContinueLoadingCheckIntervalBytes]
     * until the player resumes it, and the merged period resumes only the loader that is furthest behind.
     * Here that is often the audio loader, blocked on bytes the SABR server holds back while the
     * playhead is still, so the parked video loader was never woken and playback froze with segments
     * already queued. The server paces delivery itself, so neither loader parks.
     */
    private fun progressiveSource(
        dataSourceFactory: SabrExoPlayerDataSource.Factory,
        extractors: ExtractorsFactory,
        mediaItem: MediaItem,
    ): MediaSource =
        ProgressiveMediaSource
            .Factory(dataSourceFactory, extractors)
            .setContinueLoadingCheckIntervalBytes(Int.MAX_VALUE)
            .createMediaSource(mediaItem)

    /**
     * Map a YouTube format mimeType (e.g. `audio/webm; codecs="opus"`) to an ExoPlayer
     * container MIME constant. Returns null when unknown so ExoPlayer sniffs the stream.
     */
    private fun containerMimeType(
        mimeType: String,
        isAudio: Boolean,
    ): String? {
        val mt = mimeType.lowercase()
        return when {
            mt.contains("webm") -> if (isAudio) MimeTypes.AUDIO_WEBM else MimeTypes.VIDEO_WEBM
            mt.contains("mp4") -> if (isAudio) MimeTypes.AUDIO_MP4 else MimeTypes.VIDEO_MP4
            else -> null
        }
    }
}

data class SabrMediaSourceResult(
    val mediaSource: MediaSource,
    val orchestrator: SabrOrchestrator,
)
