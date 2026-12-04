package io.github.aedev.flow.data.music.similarity

import io.github.aedev.flow.data.scrobble.matchKey
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Similar songs, similar artists and artist facts for everyone. Last.fm answers first while its key
 * works; ListenBrainz and MusicBrainz fill in when it does not, unless the viewer turned open music
 * data off. Answers are kept for six hours per input, and a lookup already in flight is shared.
 */
@Singleton
class MusicSimilarity internal constructor(
    private val sources: List<SimilaritySource>,
    scope: CoroutineScope,
    clock: () -> Long,
) {
    @Inject
    constructor(
        lastFm: LastFmSimilaritySource,
        open: OpenMusicSource,
    ) : this(
        sources = listOf(lastFm, open),
        scope = CoroutineScope(SupervisorJob() + PerformanceDispatcher.networkIO),
        clock = System::currentTimeMillis,
    )

    private val tracks = SimilarityCache<List<Pair<String, String>>>(scope, clock)
    private val artists = SimilarityCache<List<String>>(scope, clock)
    private val facts = SimilarityCache<ArtistFacts>(scope, clock)

    /** Songs as artist to title, closest first; empty when no source answered. */
    suspend fun similarTracks(
        artist: String,
        title: String,
        limit: Int,
    ): List<Pair<String, String>> =
        tracks
            .get(listOf(artist.matchKey(), title.matchKey(), limit).joinToString(KEY_SEPARATOR)) {
                firstAnswer { it.similarTracks(artist, title, limit) }
            }.orEmpty()

    suspend fun similarArtists(
        artist: String,
        limit: Int,
    ): List<String> =
        artists
            .get(listOf(artist.matchKey(), limit).joinToString(KEY_SEPARATOR)) {
                firstAnswer { it.similarArtists(artist, limit) }
            }.orEmpty()

    /** Facts from every source that has some, the earlier source's where both do. */
    suspend fun artistFacts(name: String): ArtistFacts? =
        facts
            .get(name.matchKey()) {
                val answers = sources.filter { it.isAvailable() }.map { it.artistFacts(name) }
                if (answers.all { it.isFailure }) return@get null
                answers.mapNotNull { it.getOrNull() }.fold(ArtistFacts(), ArtistFacts::filledFrom)
            }?.takeUnless { it.isEmpty }

    /** The first non-empty answer in source order; an empty one only when nothing better came. */
    private suspend fun <T> firstAnswer(ask: suspend (SimilaritySource) -> Result<List<T>>): List<T>? {
        var empty: List<T>? = null
        for (source in sources) {
            if (!source.isAvailable()) continue
            val answer = ask(source).getOrNull() ?: continue
            if (answer.isNotEmpty()) return answer
            empty = answer
        }
        return empty
    }

    private companion object {
        const val KEY_SEPARATOR = "\u0000"
    }
}
