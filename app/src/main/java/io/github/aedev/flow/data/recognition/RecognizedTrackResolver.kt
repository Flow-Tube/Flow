package io.github.aedev.flow.data.recognition

import io.github.aedev.flow.data.local.entity.RecognitionHistoryEntity
import io.github.aedev.flow.data.music.YtMusicMatcher
import io.github.aedev.flow.data.music.model.MusicTrack
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

private const val RESOLVE_TIMEOUT_MS = 3_000L

/**
 * Turns a recognized song into something playable: Shazam's own YouTube id when it gave one, else
 * the YouTube Music song or video matching its title and artist. Null only when neither is found
 * within a few seconds, which is when search becomes the way to find it.
 */
@Singleton
class RecognizedTrackResolver
    @Inject
    constructor(
        private val matcher: YtMusicMatcher,
    ) {
        suspend fun resolve(result: RecognitionResult): MusicTrack? {
            result.toMusicTrack()?.let { return it }
            if (result.title.isBlank() || result.artist.isBlank()) return null
            return withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                matcher.find(result.artist, result.title, requireTitle = true, includeVideos = true)
            }
        }
    }

/** A playable track for a result that carries a YouTube id, else null. */
internal fun RecognitionResult.toMusicTrack(): MusicTrack? {
    val videoId = youtubeVideoId?.takeIf { it.isNotBlank() } ?: return null
    return MusicTrack(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = coverArtHqUrl ?: coverArtUrl ?: "",
        duration = 0,
        album = album.orEmpty(),
    )
}

fun RecognitionHistoryEntity.toRecognitionResult(): RecognitionResult =
    RecognitionResult(
        trackId = trackId,
        title = title,
        artist = artist,
        album = album,
        coverArtUrl = coverArtUrl,
        coverArtHqUrl = coverArtHqUrl,
        genre = genre,
        releaseDate = releaseDate,
        label = label,
        shazamUrl = shazamUrl,
        appleMusicUrl = appleMusicUrl,
        spotifyUrl = spotifyUrl,
        isrc = isrc,
        youtubeVideoId = youtubeVideoId,
    )
