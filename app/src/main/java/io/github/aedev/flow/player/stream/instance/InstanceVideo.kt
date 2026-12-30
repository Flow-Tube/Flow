package io.github.aedev.flow.player.stream.instance

import io.github.aedev.flow.data.local.VideoInstanceKind
import io.github.aedev.flow.innertube.models.ResponseContext
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.innertube.models.response.PlayerResponse.Captions
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.player.datasource.YouTubeHttpDataSource
import io.github.aedev.flow.player.error.StreamDenialClassifier
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import okhttp3.HttpUrl

/** One video as an instance of either kind describes it, every url already leading to the instance. */
internal data class InstanceVideo(
    val videoId: String,
    val title: String?,
    val author: String?,
    val channelId: String?,
    val description: String?,
    val lengthSeconds: Long,
    val isLive: Boolean,
    val isPostLiveDvr: Boolean = false,
    val hlsUrl: String?,
    val formats: List<Format>,
    val captions: List<Captions.CaptionTrack>,
) {
    /** The shape the rest of the player reads, or null when the instance gave nothing it can play. */
    fun toExtraction(
        kind: VideoInstanceKind,
        nowSeconds: Long,
    ): VideoExtractionResult? {
        val (audio, video) = formats.partition { it.isAudio }
        val playsLive = isLive && !hlsUrl.isNullOrBlank()
        if (!playsLive && (isLive || audio.isEmpty() || video.isEmpty())) return null
        return VideoExtractionResult(
            videoFormats = if (playsLive) emptyList() else video,
            audioFormats = if (playsLive) emptyList() else audio,
            playerResponse = playerResponse(nowSeconds),
            usedClient = clientOf(kind),
            sabrInfo = null,
            isLive = playsLive,
            liveHlsUrl = hlsUrl.takeIf { playsLive },
        )
    }

    private fun playerResponse(nowSeconds: Long) =
        PlayerResponse(
            responseContext =
                ResponseContext(visitorData = null, serviceTrackingParams = null),
            playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK", reason = null),
            playerConfig = null,
            streamingData =
                PlayerResponse.StreamingData(
                    adaptiveFormats = formats,
                    expiresInSeconds = expiresInSeconds(nowSeconds),
                    hlsManifestUrl = hlsUrl,
                ),
            videoDetails =
                PlayerResponse.VideoDetails(
                    videoId = videoId,
                    title = title,
                    author = author,
                    channelId = channelId.orEmpty(),
                    shortDescription = description,
                    lengthSeconds = lengthSeconds.toString(),
                    isLive = isLive,
                    isPostLiveDvr = isPostLiveDvr,
                ),
            captions =
                captions.takeIf { it.isNotEmpty() }?.let {
                    Captions(playerCaptionsTracklistRenderer = Captions.PlayerCaptionsTracklistRenderer(captionTracks = it))
                },
            playbackTracking = null,
        )

    private fun expiresInSeconds(nowSeconds: Long): Int =
        formats
            .mapNotNull { StreamDenialClassifier.expiresInSeconds(it.url, nowSeconds) }
            .minOrNull()
            ?.coerceIn(0, MAX_EXPIRY_SECONDS)
            ?.toInt()
            ?: DEFAULT_EXPIRY_SECONDS

    companion object {
        private const val MAX_EXPIRY_SECONDS = 21_600L
        private const val DEFAULT_EXPIRY_SECONDS = 3_600

        private val Clients =
            VideoInstanceKind.entries.associateWith { kind ->
                YouTubeClient(
                    clientName = kind.name,
                    clientVersion = "",
                    clientId = "",
                    userAgent = YouTubeHttpDataSource.DEFAULT_USER_AGENT,
                )
            }

        fun clientOf(kind: VideoInstanceKind): YouTubeClient = Clients.getValue(kind)

        fun isInstance(client: YouTubeClient): Boolean = client in Clients.values
    }
}

/**
 * Keeps every stream on the instance. A googlevideo url is bound to the address that asked for it, which was the
 * instance's, so it would be refused here, and reaching googlevideo is what the user is avoiding.
 */
internal object InstanceUrls {
    /**
     * [url] on the server at [base], as Invidious relays it: the same path and query, with the stream's own server in
     * `host`. Invidious writes the address its owner configured, which is not always the one that reaches it from here.
     */
    fun onInstance(
        base: HttpUrl,
        url: String,
    ): String? {
        val parsed = base.resolve(url) ?: return null
        return base
            .newBuilder()
            .encodedPath(base.encodedPath.trimEnd('/') + parsed.encodedPath)
            .encodedQuery(parsed.encodedQuery)
            .apply {
                if (isGoogleVideo(parsed.host) && parsed.queryParameter("host") == null) addQueryParameter("host", parsed.host)
            }.build()
            .toString()
    }

    /** [url] unless it leaves the instance: Piped relays from a server of its own, named only in the url. */
    fun relayedOnly(
        base: HttpUrl,
        url: String,
    ): String? =
        base
            .resolve(url)
            ?.takeUnless { isGoogleVideo(it.host) || it.host.endsWith("youtube.com") }
            ?.toString()

    private fun isGoogleVideo(host: String) = host.endsWith(".googlevideo.com")
}

internal fun instanceFormat(
    itag: Int,
    url: String,
    mimeType: String,
    bitrate: Int,
    width: Int?,
    height: Int?,
    contentLength: Long?,
    fps: Int?,
    qualityLabel: String?,
    initRange: Format.Range?,
    indexRange: Format.Range?,
    lastModified: Long? = null,
    audioQuality: String? = null,
    audioSampleRate: Int? = null,
    audioChannels: Int? = null,
    audioTrack: Format.AudioTrack? = null,
    isDrc: Boolean? = null,
    colorInfo: Format.ColorInfo? = null,
) = Format(
    itag = itag,
    url = url,
    mimeType = mimeType,
    bitrate = bitrate,
    width = width,
    height = height,
    contentLength = contentLength?.takeIf { it > 0 },
    quality = "",
    fps = fps,
    qualityLabel = qualityLabel,
    averageBitrate = null,
    audioQuality = audioQuality,
    approxDurationMs = null,
    audioSampleRate = audioSampleRate,
    audioChannels = audioChannels,
    loudnessDb = null,
    lastModified = lastModified,
    signatureCipher = null,
    audioTrack = audioTrack,
    isDrc = isDrc,
    initRange = initRange,
    indexRange = indexRange,
    colorInfo = colorInfo,
)
