package io.github.aedev.flow.data.music.similarity

import io.github.aedev.flow.data.music.YtMusicMatcher
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recommendation.music.MusicBrainEngine
import io.github.aedev.flow.data.scrobble.matchKey
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Songs other listeners pair with what the viewer has on repeat: a second opinion beside YouTube's
 * own suggestions, for everyone with listening history. Fetched when the shelf is first shown and
 * kept for [TTL_MS] while the seeds stay the same.
 */
@Singleton
class SimilarDiscovery
    @Inject
    constructor(
        private val similarity: MusicSimilarity,
        private val musicBrain: MusicBrainEngine,
        private val matcher: YtMusicMatcher,
    ) {
        private class Cached(
            val seeds: List<String>,
            val atMs: Long,
            val tracks: List<MusicTrack>,
        )

        private val lock = Mutex()
        private var cached: Cached? = null

        suspend fun tracks(): List<MusicTrack> =
            lock.withLock {
                withContext(PerformanceDispatcher.networkIO) {
                    val seeds = musicBrain.heavyRotationTracks(SEEDS)
                    val seedIds = seeds.map { it.videoId }
                    val now = System.currentTimeMillis()
                    cached?.takeIf { it.seeds == seedIds && now - it.atMs < TTL_MS }?.let { return@withContext it.tracks }
                    if (seeds.isEmpty()) return@withContext emptyList()
                    val seedPairs = seeds.map { (it.artists.firstOrNull()?.name ?: it.artist) to it.title }
                    val similar =
                        coroutineScope {
                            seedPairs.map { (artist, title) -> async { similarity.similarTracks(artist, title, PER_SEED) } }.awaitAll()
                        }
                    val picks =
                        discoveryPicks(
                            similar = similar,
                            seeds = seedPairs,
                            hiddenArtists = musicBrain.hiddenArtists.value,
                            limit = SHOWN,
                        )
                    resolve(picks).also { cached = Cached(seedIds, now, it) }
                }
            }

        /** One bounded round of searches per chunk; a song is kept only when its artist matches. */
        private suspend fun resolve(picks: List<Pair<String, String>>): List<MusicTrack> =
            picks
                .chunked(PARALLEL_SEARCHES)
                .flatMap { chunk ->
                    coroutineScope {
                        chunk
                            .map { (artist, title) ->
                                async { runCatching { matcher.find(artist, title, requireTitle = false) }.getOrNull() }
                            }.awaitAll()
                    }
                }.filterNotNull()
                .distinctBy { it.videoId }

        private companion object {
            const val SEEDS = 3
            const val PER_SEED = 15
            const val SHOWN = 12
            const val PARALLEL_SEARCHES = 4
            const val TTL_MS = 6 * 60 * 60 * 1000L
        }
    }

/**
 * Takes from each seed in turn, so one song's neighbourhood cannot fill the shelf, and leaves out
 * the seeds themselves and any artist the viewer hid.
 */
internal fun discoveryPicks(
    similar: List<List<Pair<String, String>>>,
    seeds: List<Pair<String, String>>,
    hiddenArtists: Set<String>,
    limit: Int,
): List<Pair<String, String>> {
    val seedKeys = seeds.mapTo(HashSet()) { (artist, title) -> artist.matchKey() to title.matchKey() }
    val hidden = hiddenArtists.mapTo(HashSet()) { it.matchKey() }
    val longest = similar.maxOfOrNull { it.size } ?: 0
    return (0 until longest)
        .flatMap { index -> similar.mapNotNull { it.getOrNull(index) } }
        .filterNot { (artist, title) -> (artist.matchKey() to title.matchKey()) in seedKeys || artist.matchKey() in hidden }
        .distinctBy { (artist, title) -> artist.matchKey() to title.matchKey() }
        .take(limit)
}
