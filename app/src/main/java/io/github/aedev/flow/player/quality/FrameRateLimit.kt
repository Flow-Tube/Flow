package io.github.aedev.flow.player.quality

import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.player.sabr.integration.SabrUrlResolver
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import io.github.aedev.flow.player.stream.model.VideoStream

/**
 * The "Limit to 30 fps" setting (#2260). Each height keeps its streams of 30 fps or less, and a
 * height YouTube only serves above 30 fps is dropped, as long as some other height is left. A video
 * with nothing at 30 fps or less keeps every stream, so the limit never leaves it unplayable. A
 * stream whose frame rate is not known is kept.
 *
 * It applies where playback takes its streams from an extraction, so Auto, the quality menu and a
 * SABR session all see the same list. Downloads are chosen by hand and are not limited.
 */
object FrameRateLimit {
    const val MAX_FRAME_RATE = 30

    fun <T> keep(
        items: List<T>,
        frameRate: (T) -> Int?,
    ): List<T> {
        val allowed = items.filter { (frameRate(it) ?: 0) <= MAX_FRAME_RATE }
        return allowed.ifEmpty { items }
    }

    fun streams(streams: List<VideoStream>): List<VideoStream> = keep(streams) { it.fps }

    fun formats(formats: List<PlayerResponse.StreamingData.Format>): List<PlayerResponse.StreamingData.Format> = keep(formats) { it.fps }

    /**
     * [result] as playback sees it with the limit [enabled]: fewer video formats, and a SABR session
     * moved onto the best allowed video. A live stream plays from its manifest and is left alone.
     */
    fun extraction(
        result: VideoExtractionResult,
        enabled: Boolean,
        preferredCodec: String? = null,
    ): VideoExtractionResult {
        if (!enabled || result.isLive) return result
        return result.copy(
            videoFormats = formats(result.videoFormats),
            sabrInfo = result.sabrInfo?.let { SabrUrlResolver.withAllowedVideo(it, result.playerResponse, ::formats, preferredCodec) },
        )
    }

    /** Whether [limited] lost any video format of [original], so the quality menu says why. */
    fun hidesAny(
        original: VideoExtractionResult,
        limited: VideoExtractionResult,
    ): Boolean = limited.videoFormats.size < original.videoFormats.size
}
