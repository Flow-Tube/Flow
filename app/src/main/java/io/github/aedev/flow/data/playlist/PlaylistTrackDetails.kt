package io.github.aedev.flow.data.playlist

import android.util.Log
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.toMusicTrack
import io.github.aedev.flow.data.music.model.toVideo
import io.github.aedev.flow.data.newmusic.InnertubeMusicService
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Titles, artists and lengths for songs and videos stored by id alone, as a Google Takeout playlist
 * saves them. Songs come from the music queue lookup, many ids a request; what it leaves unnamed
 * (plain videos get no title there) comes from the video details lookup, a few at a time.
 */
@Singleton
class PlaylistTrackDetails
    @Inject
    constructor(
        private val youtube: YouTubeRepository,
        private val playlists: PlaylistRepository,
    ) {
        private val _unnamed = MutableStateFlow<Set<String>>(emptySet())

        /** The stored videos the last lookup had no title for: deleted, private, or not answered for. */
        val unnamed: StateFlow<Set<String>> = _unnamed.asStateFlow()

        /** The songs among [ids] the music service names. */
        suspend fun songs(ids: List<String>): List<MusicTrack> =
            withContext(PerformanceDispatcher.networkIO) {
                lookUpInChunks(ids.distinct(), QUEUE_CHUNK, ::isUnknownId) { chunk -> YouTube.queue(videoIds = chunk) }
                    .mapNotNull(InnertubeMusicService::convertToMusicTrack)
                    .filter { it.title.isNotEmpty() }
            }

        /** Songs and videos among [ids] by id, from the music lookup first and the video lookup for the rest. */
        suspend fun tracks(ids: List<String>): Map<String, MusicTrack> {
            val songs = songs(ids).associateBy { it.videoId }
            val videos = videos(ids.distinct().filterNot(songs::containsKey))
            return songs + videos.associate { it.id to it.toMusicTrack() }
        }

        /** Fills in what the stored rows for [ids] lack, never replacing what they know. Returns how many were named. */
        suspend fun fill(ids: List<String>): Int {
            val tracks = tracks(ids)
            playlists.updateVideosMetadata(tracks.values.map { it.toVideo() })
            _unnamed.update { it - tracks.keys + (ids - tracks.keys) }
            Log.d(TAG, "Named ${tracks.size} of ${ids.size}")
            return tracks.size
        }

        private suspend fun videos(ids: List<String>): List<Video> =
            withContext(PerformanceDispatcher.networkIO) {
                ids.chunked(VIDEO_ROUND).flatMapIndexed { round, chunk ->
                    if (round > 0) delay(VIDEO_ROUND_GAP_MS)
                    coroutineScope {
                        chunk
                            .map { id -> async { runCatching { youtube.getVideo(id) }.getOrNull() } }
                            .awaitAll()
                            .filterNotNull()
                            .filter { it.title.isNotEmpty() }
                    }
                }
            }

        private companion object {
            const val TAG = "PlaylistTrackDetails"
            const val QUEUE_CHUNK = 50
            const val VIDEO_ROUND = 5
            const val VIDEO_ROUND_GAP_MS = 300L

            /** The music queue lookup answers 404 for a whole request when any one id in it is unknown. */
            fun isUnknownId(failure: Throwable): Boolean = (failure as? ResponseException)?.response?.status == HttpStatusCode.NotFound
        }
    }

/**
 * Looks [ids] up [chunkSize] at a time. A chunk that fails because one of its ids is unknown
 * ([splitOn]) is halved until that id stands alone, so the rest are still answered; any other
 * failure leaves the chunk unanswered.
 */
internal suspend fun <T> lookUpInChunks(
    ids: List<String>,
    chunkSize: Int,
    splitOn: (Throwable) -> Boolean,
    fetch: suspend (List<String>) -> Result<List<T>>,
): List<T> = ids.chunked(chunkSize).flatMap { lookUpSplitting(it, splitOn, fetch) }

private suspend fun <T> lookUpSplitting(
    ids: List<String>,
    splitOn: (Throwable) -> Boolean,
    fetch: suspend (List<String>) -> Result<List<T>>,
): List<T> {
    val result = fetch(ids)
    result.getOrNull()?.let { return it }
    val failure = result.exceptionOrNull()
    if (ids.size == 1 || failure == null || !splitOn(failure)) return emptyList()
    val half = ids.size / 2
    return lookUpSplitting(ids.subList(0, half), splitOn, fetch) + lookUpSplitting(ids.subList(half, ids.size), splitOn, fetch)
}
