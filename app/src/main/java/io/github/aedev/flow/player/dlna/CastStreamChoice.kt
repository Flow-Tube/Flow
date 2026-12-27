package io.github.aedev.flow.player.dlna

import io.github.aedev.flow.player.stream.VideoCodecUtils
import io.github.aedev.flow.player.stream.model.AudioStream
import io.github.aedev.flow.player.stream.model.VideoStream

/**
 * How the proxy offers a video, best first: AV1 goes above 1080p but most renderers can't decode
 * it, segmented fMP4 HLS starts in seconds but older renderers can't play it, single-segment HLS
 * works there but downloads the whole file first, and a pre-muxed stream is the last resort.
 */
internal enum class CastMode { SEGMENTED_AV1, SEGMENTED, WHOLE_FILE, MUXED }

internal class CastAudio(
    val url: String,
    val mime: String,
    val bitrate: Int,
    val codec: String,
    val segmentRanges: CastSegmentRanges?,
)

/** The streams the proxy can offer for one video, picked from what the player already resolved. */
internal class CastStreamChoice(
    val h264: List<CastStreamVariant>,
    val av1: List<CastStreamVariant>,
    val audio: CastAudio?,
    val muxedUrl: String?,
) {
    private val canHls get() = h264.isNotEmpty() && audio != null

    /** The modes this video has streams for, in the order they are tried. */
    fun modes(withAv1: Boolean): List<CastMode> =
        listOfNotNull(
            CastMode.SEGMENTED_AV1.takeIf {
                withAv1 && canHls && av1.firstOrNull()?.segmentRanges != null && audio?.segmentRanges != null
            },
            CastMode.SEGMENTED.takeIf { canHls && h264.first().segmentRanges != null && audio?.segmentRanges != null },
            CastMode.WHOLE_FILE.takeIf { canHls },
            CastMode.MUXED.takeIf { muxedUrl != null },
        )

    companion object {
        fun of(
            videoOnlyStreams: List<VideoStream>,
            audioStreams: List<AudioStream>,
            muxedStreams: List<VideoStream>,
            currentPlayerUrl: String?,
        ): CastStreamChoice {
            // Renderers fail playlists that mix codecs, so each playlist carries a single variant.
            fun bestVariants(codecKey: String): List<CastStreamVariant> =
                listOfNotNull(
                    videoOnlyStreams
                        .filter { it.height > 0 && !(it.content ?: it.url).isNullOrEmpty() }
                        .filter { VideoCodecUtils.codecKeyFromStream(it) == codecKey }
                        // Renderers start on the first variant listed, and each one is probed before they get the playlist.
                        .maxByOrNull { VideoCodecUtils.qualityHeightFromStream(it) },
                ).map { stream ->
                    CastStreamVariant(
                        url = stream.content ?: stream.url ?: "",
                        width = stream.width.takeIf { it > 0 } ?: (stream.height * 16 / 9),
                        height = stream.height,
                        bitrate = stream.bitrate.takeIf { it > 0 } ?: 2_500_000,
                        mime = "video/mp4",
                        codec = stream.codec?.takeIf { it.isNotBlank() } ?: "avc1.64001F",
                        segmentRanges = stream.castSegmentRanges(),
                    )
                }
            val h264 = bestVariants("h264")
            // H.264 stops at 1080p, so AV1 is only worth trying when it goes higher.
            val av1 = bestVariants("av1").filter { it.height > (h264.firstOrNull()?.height ?: 0) }

            val bestAudio =
                audioStreams
                    .filter {
                        val mime = it.format?.mimeType ?: ""
                        mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac")
                    }.maxByOrNull { it.bitrate }
            val audio =
                bestAudio?.let { stream ->
                    val url = stream.content ?: stream.url ?: return@let null
                    CastAudio(
                        url = url,
                        mime =
                            stream.format?.mimeType?.let { if (it.contains("mp4") || it.contains("m4a")) "audio/mp4" else it }
                                ?: "audio/mp4",
                        bitrate = stream.bitrate.takeIf { it > 0 } ?: 128_000,
                        codec = stream.codec?.takeIf { it.isNotBlank() } ?: "mp4a.40.2",
                        segmentRanges = stream.castSegmentRanges(),
                    )
                }

            val bestMuxed = muxedStreams.filter { it.height > 0 }.maxByOrNull { VideoCodecUtils.qualityHeightFromStream(it) }
            val muxedUrl =
                (bestMuxed?.let { it.content ?: it.url } ?: currentPlayerUrl)
                    ?.takeIf { it.isNotEmpty() && !it.startsWith("local://") }
            return CastStreamChoice(h264, av1, audio, muxedUrl)
        }
    }
}

/**
 * Registers [choice] as [mode] for a client at [host] and returns its URL and content type. Blocks
 * on the network, and throws when the stream can't be registered.
 */
internal fun StreamProxyServer.registerCast(
    choice: CastStreamChoice,
    mode: CastMode,
    host: String,
    durationSeconds: Long,
): Pair<String, String> {
    if (mode == CastMode.MUXED) {
        val url = checkNotNull(choice.muxedUrl)
        val type = CastXml.guessContentType(url, "video/mp4")
        return registerStream(url, host, type) to type
    }
    val audio = checkNotNull(choice.audio)
    val (variants, audioRanges) =
        when (mode) {
            CastMode.SEGMENTED_AV1 -> choice.av1 to audio.segmentRanges
            CastMode.SEGMENTED -> choice.h264 to audio.segmentRanges
            else -> choice.h264.map { it.copy(segmentRanges = null) } to null
        }
    val url =
        registerHlsCast(
            host = host,
            videoVariants = variants,
            audioUrl = audio.url,
            audioMime = audio.mime,
            audioBitrate = audio.bitrate,
            audioCodec = audio.codec,
            audioSegmentRanges = audioRanges,
            durationSeconds = durationSeconds,
        )
    return url to "application/vnd.apple.mpegurl"
}
