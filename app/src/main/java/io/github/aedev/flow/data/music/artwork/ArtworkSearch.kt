package io.github.aedev.flow.data.music.artwork

import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One thing a search found, and the [choice] that picking it makes. [year] is only known for a release. */
data class ArtworkResult(
    val choice: ArtworkChoice,
    val title: String,
    val artist: String,
    val year: String? = null,
    val thumbnailUrl: String? = null,
)

/**
 * Finds artwork by a listener's own words, one request for each source. Apple's releases are listed without
 * asking whether they have a loop, since the artwork service allows only so many requests a minute; that is
 * asked when one is picked. A Canvas search is the lookup itself, so it is listed only when there is one.
 */
class ArtworkSearch internal constructor(
    private val searchCatalog: suspend (term: String) -> List<CatalogSong>,
    private val searchVideos: suspend (term: String) -> List<SongItem>,
    private val hasLoop: suspend (MusicTrack, ArtworkChoice) -> Boolean,
) {
    @Inject
    constructor(
        repository: AnimatedArtworkRepository,
        preferences: PlayerPreferences,
    ) : this(
        searchCatalog = { term -> ArtworkService.searchCatalog(term, preferences.trendingRegion.first().lowercase()) },
        searchVideos = { term ->
            withContext(PerformanceDispatcher.networkIO) {
                YouTube
                    .search(term, YouTube.SearchFilter.FILTER_VIDEO)
                    .getOrThrow()
                    .items
                    .filterIsInstance<SongItem>()
            }
        },
        hasLoop = { track, choice -> repository.loopFor(track, choice = choice) != null },
    )

    suspend fun search(
        source: ArtworkSource,
        track: MusicTrack,
        words: ArtworkWords,
    ): List<ArtworkResult> =
        when (source) {
            ArtworkSource.APPLE_MUSIC -> releases(words)
            ArtworkSource.SPOTIFY_CANVAS -> listOfNotNull(canvas(track, words))
            ArtworkSource.MUSIC_VIDEO -> videos(words)
        }

    private suspend fun releases(words: ArtworkWords): List<ArtworkResult> =
        searchCatalog(listOf(words.title, words.artist, words.album).joinedTerm())
            .filter { it.collectionId != null && !it.collectionName.isNullOrBlank() }
            .distinctBy { it.collectionId }
            .take(MAX_RESULTS)
            .map { song ->
                val name = song.collectionName.orEmpty()
                ArtworkResult(
                    choice = ArtworkChoice(ArtworkSource.APPLE_MUSIC, ArtworkPick(label = name, id = song.collectionId.toString())),
                    title = name,
                    artist = song.collectionArtistName ?: song.artistName.orEmpty(),
                    year = song.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.length == YEAR_LENGTH },
                    thumbnailUrl = song.artworkUrl100,
                )
            }

    private suspend fun canvas(
        track: MusicTrack,
        words: ArtworkWords,
    ): ArtworkResult? {
        val choice = ArtworkChoice(ArtworkSource.SPOTIFY_CANVAS, ArtworkPick(label = words.title, words = words))
        return if (hasLoop(track, choice)) ArtworkResult(choice, words.title, words.artist) else null
    }

    private suspend fun videos(words: ArtworkWords): List<ArtworkResult> =
        searchVideos(listOf(words.title, words.artist).joinedTerm())
            .distinctBy { it.id }
            .take(MAX_RESULTS)
            .map { video ->
                ArtworkResult(
                    choice = ArtworkChoice(ArtworkSource.MUSIC_VIDEO, ArtworkPick(label = video.title, id = video.id)),
                    title = video.title,
                    artist = video.artists.joinToString { it.name },
                    thumbnailUrl = video.thumbnail,
                )
            }

    private fun List<String>.joinedTerm(): String = filter(String::isNotBlank).joinToString(" ")

    private companion object {
        const val MAX_RESULTS = 8
        const val YEAR_LENGTH = 4
    }
}
