package io.github.aedev.flow.player.stream.instance

import io.github.aedev.flow.innertube.models.response.PlayerResponse.Captions
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.player.error.StreamDenialClassifier
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import java.util.Locale

private const val ORIGINAL_TRACK = 4
private const val DUBBED_TRACK = 3

/** `/api/v1/videos/<id>` of an Invidious server, as far as playback needs it. */
@Serializable
internal data class InvidiousVideo(
    val error: String? = null,
    val title: String? = null,
    val author: String? = null,
    val authorId: String? = null,
    val description: String? = null,
    val lengthSeconds: Long = 0,
    val liveNow: Boolean = false,
    val isPostLiveDvr: Boolean = false,
    val hlsUrl: String? = null,
    val adaptiveFormats: List<AdaptiveFormat> = emptyList(),
    val captions: List<Caption> = emptyList(),
) {
    @Serializable
    data class AdaptiveFormat(
        val url: String? = null,
        val itag: Int = 0,
        val type: String = "",
        val init: String? = null,
        val index: String? = null,
        val bitrate: Int = 0,
        val clen: Long? = null,
        val lmt: Long? = null,
        val fps: Int? = null,
        val size: String? = null,
        val qualityLabel: String? = null,
        val audioQuality: String? = null,
        val audioSampleRate: Int? = null,
        val audioChannels: Int? = null,
        val colorInfo: Format.ColorInfo? = null,
    )

    @Serializable
    data class Caption(
        val label: String = "",
        val language_code: String = "",
        val url: String = "",
    )

    fun toStreams(
        videoId: String,
        base: HttpUrl,
    ): InstanceVideo =
        InstanceVideo(
            videoId = videoId,
            title = title,
            author = author,
            channelId = authorId,
            description = description,
            lengthSeconds = lengthSeconds,
            isLive = liveNow,
            isPostLiveDvr = isPostLiveDvr,
            hlsUrl = hlsUrl?.let { hls -> InstanceUrls.onInstance(base, hls)?.let { "$it?local=true" } },
            formats = adaptiveFormats.mapNotNull { it.toFormat(base) },
            captions =
                captions.filter { it.url.isNotBlank() && it.language_code.isNotBlank() }.mapNotNull { caption ->
                    Captions.CaptionTrack(
                        baseUrl = InstanceUrls.onInstance(base, caption.url) ?: return@mapNotNull null,
                        name = Captions.Text(simpleText = caption.label),
                        languageCode = caption.language_code,
                        kind = "asr".takeIf { "auto-generated" in caption.label },
                        trackName = caption.label,
                    )
                },
        )

    private fun AdaptiveFormat.toFormat(base: HttpUrl): Format? {
        val relayed = url?.let { InstanceUrls.onInstance(base, it) } ?: return null
        val isVideo = type.startsWith("video/")
        if (itag <= 0 || (!isVideo && !type.startsWith("audio/"))) return null
        val dimensions = size?.split('x')?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 2 }
        if (isVideo && dimensions == null) return null
        val tags = xtagsOf(relayed)
        return instanceFormat(
            itag = itag,
            url = relayed,
            mimeType = type,
            bitrate = bitrate,
            width = dimensions?.get(0).takeIf { isVideo },
            height = dimensions?.get(1).takeIf { isVideo },
            contentLength = clen,
            fps = fps,
            qualityLabel = qualityLabel,
            initRange = init?.toRange(),
            indexRange = index?.toRange(),
            lastModified = lmt,
            audioQuality = audioQuality,
            audioSampleRate = audioSampleRate,
            audioChannels = audioChannels,
            audioTrack = if (isVideo) null else audioTrackOf(tags),
            isDrc = (tags["drc"] == "1").takeIf { it },
            colorInfo = colorInfo,
        )
    }

    private fun String.toRange(): Format.Range? {
        val (start, end) = split('-').takeIf { it.size == 2 } ?: return null
        return Format.Range(start, end)
    }

    /** Invidious leaves the audio track out of its answer, but the stream url still names it: `acont=dubbed:lang=es`. */
    private fun xtagsOf(url: String): Map<String, String> =
        StreamDenialClassifier
            .queryParam(url, "xtags")
            .orEmpty()
            .split(':')
            .mapNotNull { tag -> tag.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
            .toMap()

    private fun audioTrackOf(tags: Map<String, String>): Format.AudioTrack? {
        val language = tags["lang"]?.takeIf { it.isNotBlank() } ?: return null
        val content = tags["acont"]
        val isOriginal = content == null || content == "original"
        return Format.AudioTrack(
            displayName = Locale.forLanguageTag(language).displayName,
            id = "$language.${if (isOriginal) ORIGINAL_TRACK else DUBBED_TRACK}",
            isAutoDubbed = content == "dubbed-auto",
            audioIsDefault = isOriginal,
        )
    }
}
