package io.github.aedev.flow.data.download

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format

/** The audio a song is played from: one of YouTube's streams, or the file of its download, which has no [itag]. */
data class SongStream(
    val itag: Int?,
    val mimeType: String? = null,
    val bitrate: Long? = null,
    val sampleRate: Int? = null,
    val sizeBytes: Long? = null,
)

/**
 * What the song plays from when [cachedFileId] is the file its cache holds, else [best]. With that file no longer among
 * [offered], only its itag is known.
 */
internal fun songStream(
    cachedFileId: String?,
    best: Format?,
    offered: List<Format>,
): SongStream? {
    val format = best?.let { streamToContinue(cachedFileId, it, offered) }
    if (format != null) {
        return SongStream(
            format.itag,
            format.mimeType,
            format.bitrate.toLong().takeIf { it > 0 },
            format.audioSampleRate,
            format.contentLength,
        )
    }
    return cachedFileId?.substringBefore('.')?.toIntOrNull()?.let { SongStream(itag = it) }
}

/** The audio track of the song file at [uri], or null when it can't be read. */
internal fun readSongFile(
    context: Context,
    uri: Uri,
): SongStream? {
    val extractor = MediaExtractor()
    return try {
        val sizeBytes = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.takeIf { length -> length > 0 } }
        extractor.setDataSource(context, uri, null)
        (0 until extractor.trackCount)
            .map(extractor::getTrackFormat)
            .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            ?.let { track ->
                val seconds = track.longOrNull(MediaFormat.KEY_DURATION)?.div(1_000_000)?.takeIf { it > 0 }
                SongStream(
                    itag = null,
                    mimeType = track.getString(MediaFormat.KEY_MIME),
                    bitrate =
                        track.intOrNull(MediaFormat.KEY_BIT_RATE)?.toLong()
                            ?: seconds?.let { sizeBytes?.times(8)?.div(it) },
                    sampleRate = track.intOrNull(MediaFormat.KEY_SAMPLE_RATE),
                    sizeBytes = sizeBytes,
                )
            }
    } catch (e: Exception) {
        null
    } finally {
        extractor.release()
    }
}

private fun MediaFormat.intOrNull(key: String): Int? = if (containsKey(key)) getInteger(key) else null

private fun MediaFormat.longOrNull(key: String): Long? = if (containsKey(key)) getLong(key) else null
