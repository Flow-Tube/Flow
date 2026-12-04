package io.github.aedev.flow.data.music.similarity

import io.github.aedev.flow.data.scrobble.ScrobbleStore
import io.github.aedev.flow.data.scrobble.matchKey
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ListenBrainz and MusicBrainz, free and without an account: similar songs from ListenBrainz's
 * listening sessions, similar artists likewise, and facts from MusicBrainz. Off when the viewer
 * turns open music data off.
 */
@Singleton
class OpenMusicSource internal constructor(
    private val enabled: suspend () -> Boolean,
    private val client: OpenMusicClient,
) : SimilaritySource {
    @Inject
    constructor(store: ScrobbleStore) : this(enabled = store::openMusicDataEnabled, client = OpenMusicClient())

    private val idLock = Mutex()
    private val artistIds =
        object : LinkedHashMap<String, String>(ID_CACHE, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > ID_CACHE
        }

    override suspend fun isAvailable(): Boolean = enabled()

    /** Two requests: the recording's id, then the songs heard next to it in listening sessions. */
    override suspend fun similarTracks(
        artist: String,
        title: String,
        limit: Int,
    ): Result<List<Pair<String, String>>> =
        runCatching {
            val seed = pickRecording(client.searchRecordings("$artist $title"), artist, title) ?: return@runCatching emptyList()
            val similar =
                client
                    .similarRecordings(seed.mbid)
                    .filterNot { it.mbid == seed.mbid }
                    .map { it.artist to it.title }
            spreadByArtist(similar, limit)
        }

    override suspend fun similarArtists(
        artist: String,
        limit: Int,
    ): Result<List<String>> =
        runCatching {
            val id = artistId(artist) ?: return@runCatching emptyList()
            val self = artist.matchKey()
            client.similarArtists(id).filterNot { it.matchKey() == self }.take(limit)
        }

    override suspend fun artistFacts(artist: String): Result<ArtistFacts?> = runCatching { artistId(artist)?.let { client.artist(it) } }

    private suspend fun artistId(name: String): String? {
        val key = name.matchKey()
        idLock.withLock { artistIds[key] }?.let { return it }
        val id = client.artistId(name) ?: return null
        idLock.withLock { artistIds[key] = id }
        return id
    }

    private companion object {
        const val ID_CACHE = 128
        const val LOAD_FACTOR = 0.75f
    }
}
