package io.github.aedev.flow.player.stream

import io.github.aedev.flow.data.local.MusicAudioQuality
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.player.sabr.integration.SabrStreamInfo
import io.github.aedev.flow.player.stream.model.AudioStream

/**
 * Moves a video's sound to the chosen audio quality within the language track that was picked, from
 * the formats its `/player` response already listed. High is what the pickers choose on their own.
 */
internal object VideoAudioQuality {
    /** YouTube's middle Opus copy is near 70 kbps; the music target of 128 kbps is a video's highest. */
    private const val MEDIUM_BITRATE_TARGET = 70_000

    /** The copy of [current]'s track in [streams] that [quality] asks for, or [current] when it is that one. */
    fun stream(
        current: AudioStream?,
        streams: List<AudioStream>,
        quality: MusicAudioQuality,
    ): AudioStream? {
        if (current == null || streams.isEmpty()) return current
        val picked = pick(StreamProcessor.streamsOfTrack(streams, current), quality) ?: return current
        return picked.takeIf { it.content != current.content } ?: current
    }

    fun pick(
        streams: List<AudioStream>,
        quality: MusicAudioQuality,
    ): AudioStream? =
        AudioStreamSelector.byQuality(streams, quality, MEDIUM_BITRATE_TARGET) { stream ->
            stream.averageBitrate.takeIf { it > 0 } ?: stream.bitrate
        }

    /** The session asking GVS for the chosen copy. It keeps its container, which decides whether SABR audio plays. */
    fun sabr(
        info: SabrStreamInfo?,
        formats: List<Format>,
        quality: MusicAudioQuality,
        stable: Boolean,
    ): SabrStreamInfo? {
        if (info == null) return null
        val trackId = info.audioTrackId.ifEmpty { null }
        val container = containerOf(info.audioMimeType)
        val candidates =
            formats
                .ifEmpty { info.audioFormats }
                .filter { it.isAudio && it.audioTrack?.id == trackId && containerOf(it.mimeType) == container }
                .selectAudioVariants(stable)
        val picked = pickFormat(candidates, quality) ?: return info
        if (picked.itag == info.audioItag) return info
        return info.copy(
            audioItag = picked.itag,
            audioLmt = picked.lastModified ?: 0L,
            audioXtags = picked.xtags.orEmpty(),
            audioMimeType = picked.mimeType,
        )
    }

    /** [formats] with only the chosen copy of each audio track, for data estimates. High leaves them as they are. */
    fun formats(
        formats: List<Format>,
        quality: MusicAudioQuality,
    ): List<Format> {
        if (quality == MusicAudioQuality.HIGH) return formats
        val kept =
            formats
                .filter { it.isAudio }
                .groupBy { it.audioTrack?.id }
                .values
                .mapNotNullTo(mutableSetOf()) { pickFormat(it, quality) }
        return formats.filter { !it.isAudio || it in kept }
    }

    private fun pickFormat(
        formats: List<Format>,
        quality: MusicAudioQuality,
    ): Format? = AudioStreamSelector.byQuality(formats, quality, MEDIUM_BITRATE_TARGET) { it.averageBitrate ?: it.bitrate }

    private fun containerOf(mimeType: String): String = mimeType.substringBefore(';').trim().lowercase()
}
