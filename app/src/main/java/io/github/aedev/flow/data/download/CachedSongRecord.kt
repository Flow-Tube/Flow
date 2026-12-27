package io.github.aedev.flow.data.download

import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations

/**
 * What the music cache keeps about a song next to its bytes. A song played from the cache is never
 * resolved, so whatever playback needs from the resolve has to be saved here.
 */
internal data class CachedSongRecord(
    val fileId: String,
    val loudnessGainDb: Float?,
) {
    fun toMutations(): ContentMetadataMutations =
        ContentMetadataMutations().set(FILE_KEY, fileId).apply {
            if (loudnessGainDb == null) remove(LOUDNESS_GAIN_KEY) else set(LOUDNESS_GAIN_KEY, loudnessGainDb.toString())
        }

    companion object {
        private const val FILE_KEY = ContentMetadata.KEY_CUSTOM_PREFIX + "flow_song_file"
        private const val LOUDNESS_GAIN_KEY = ContentMetadata.KEY_CUSTOM_PREFIX + "flow_loudness_gain_db"

        /** Null for a song cached before its file was recorded. */
        fun from(metadata: ContentMetadata): CachedSongRecord? {
            val fileId = metadata.get(FILE_KEY, null as String?) ?: return null
            return CachedSongRecord(fileId, metadata.get(LOUDNESS_GAIN_KEY, null as String?)?.toFloatOrNull())
        }
    }
}
