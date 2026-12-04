package io.github.aedev.flow.data.music.similarity

import io.github.aedev.flow.data.music.YtMusicMatcher
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recommendation.music.isHiddenArtist
import io.github.aedev.flow.data.scrobble.matchKey
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A few songs similar to the one playing, found on YouTube Music, for endless radio to mix in. One
 * similarity lookup per call, then at most [PER_CALL] searches in a single parallel round.
 */
@Singleton
class SimilarRadioSongs
    @Inject
    constructor(
        private val similarity: MusicSimilarity,
        private val matcher: YtMusicMatcher,
    ) {
        suspend fun forTrack(
            seed: MusicTrack,
            known: List<MusicTrack>,
            hiddenArtists: Set<String>,
        ): List<MusicTrack> {
            val artist = seed.artists.firstOrNull()?.name ?: seed.artist
            if (artist.isBlank() || seed.title.isBlank()) return emptyList()
            val candidates =
                radioCandidates(similarity.similarTracks(artist, seed.title, CANDIDATES), known + seed, hiddenArtists, PER_CALL)
            return coroutineScope {
                candidates.map { (by, title) -> async { runCatching { matcher.find(by, title) }.getOrNull() } }.awaitAll()
            }.filterNotNull()
                .filterNot { it.isHiddenArtist(hiddenArtists) }
        }

        private companion object {
            const val CANDIDATES = 20
            const val PER_CALL = 3
        }
    }

/** Similar songs not already queued, pooled or by a hidden artist, best first, at most [limit]. */
internal fun radioCandidates(
    similar: List<Pair<String, String>>,
    known: List<MusicTrack>,
    hiddenArtists: Set<String>,
    limit: Int,
): List<Pair<String, String>> {
    val knownKeys = known.mapTo(HashSet()) { (it.artists.firstOrNull()?.name ?: it.artist).matchKey() to it.title.matchKey() }
    val hidden = hiddenArtists.mapTo(HashSet()) { it.matchKey() }
    return similar
        .filterNot { (artist, title) -> artist.matchKey() in hidden || (artist.matchKey() to title.matchKey()) in knownKeys }
        .distinctBy { (artist, title) -> artist.matchKey() to title.matchKey() }
        .take(limit)
}
