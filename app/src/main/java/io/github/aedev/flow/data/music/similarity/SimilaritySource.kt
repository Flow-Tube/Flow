package io.github.aedev.flow.data.music.similarity

/**
 * One place similar songs, similar artists and artist facts come from. A failed or empty answer lets
 * [MusicSimilarity] ask the next source.
 */
interface SimilaritySource {
    suspend fun isAvailable(): Boolean

    /** Songs as artist to title, closest first. */
    suspend fun similarTracks(
        artist: String,
        title: String,
        limit: Int,
    ): Result<List<Pair<String, String>>>

    suspend fun similarArtists(
        artist: String,
        limit: Int,
    ): Result<List<String>>

    suspend fun artistFacts(artist: String): Result<ArtistFacts?>
}

/** What open music data and Last.fm know about an artist. Every field may be missing. */
data class ArtistFacts(
    val type: String? = null,
    val area: String? = null,
    val beginArea: String? = null,
    val beginDate: String? = null,
    val genres: List<String> = emptyList(),
    val links: List<ArtistLink> = emptyList(),
    val listeners: Long? = null,
    val playCount: Long? = null,
) {
    val isEmpty: Boolean get() = this == ArtistFacts()

    /** These facts, with any gap filled from [other]. */
    fun filledFrom(other: ArtistFacts): ArtistFacts =
        ArtistFacts(
            type = type ?: other.type,
            area = area ?: other.area,
            beginArea = beginArea ?: other.beginArea,
            beginDate = beginDate ?: other.beginDate,
            genres = genres.ifEmpty { other.genres },
            links = links.ifEmpty { other.links },
            listeners = listeners ?: other.listeners,
            playCount = playCount ?: other.playCount,
        )
}

/** An official link, [kind] as MusicBrainz names the relation ("official homepage", "social network"). */
data class ArtistLink(
    val kind: String,
    val url: String,
)
