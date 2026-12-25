package io.github.aedev.flow.data.music.artwork

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.network.ProxyAwareClient
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Motion artwork for the music player, from the artwork service that sits beside the BetterLyrics
 * lyrics API. It returns Apple Music's loops for an album, or a song's Spotify Canvas, which it
 * matches and looks up itself, so nothing is sent to Spotify from here. Each lookup sends nothing
 * but the song's title, artist, album and length, and needs no account. Each album is asked about once;
 * the answer, loop or none, is kept for days, as the service asks of its clients. A row with no
 * album, usually a music video, is asked about again under its song version's album on a miss.
 * Apple often has several releases of a song and the service can land on one with no loop, so a
 * remaining miss looks the song up in Apple's public search and asks about its other releases.
 * The sources are asked in the listener's order, and one of them can be the song's official music video.
 */
@Singleton
class AnimatedArtworkRepository internal constructor(
    private val fetch: suspend (Map<String, String>) -> ArtworkAnswer,
    private val fetchCanvas: suspend (Map<String, String>) -> CanvasAnswer,
    private val searchSongs: suspend (String) -> List<SongItem>,
    private val searchCatalog: suspend (String, String) -> List<CatalogSong>,
    private val cache: AnimatedArtworkCache,
    private val storefront: suspend () -> String,
    private val now: () -> Long,
    private val musicVideoLoop: suspend (MusicTrack, MusicVideoArtworkOptions, String?) -> AnimatedLoop? = { _, _, _ -> null },
    private val forgetMusicVideo: suspend (songId: String, streamOnly: Boolean) -> Unit = { _, _ -> },
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        preferences: PlayerPreferences,
        musicVideo: MusicVideoArtwork,
    ) : this(
        fetch = ArtworkService::fetch,
        fetchCanvas = ArtworkService::fetchCanvas,
        // Not YouTubeMusicService.searchMusic: it turns a failed search into an empty list, which would be kept as a miss for days.
        searchSongs = { query ->
            withContext(PerformanceDispatcher.networkIO) {
                YouTube
                    .search(query, YouTube.SearchFilter.FILTER_SONG)
                    .getOrThrow()
                    .items
                    .filterIsInstance<SongItem>()
            }
        },
        searchCatalog = ArtworkService::searchCatalog,
        cache = DataStoreAnimatedArtworkCache(context),
        storefront = { preferences.trendingRegion.first() },
        now = System::currentTimeMillis,
        musicVideoLoop = musicVideo::loopFor,
        forgetMusicVideo = { songId, streamOnly -> if (streamOnly) musicVideo.forgetStream(songId) else musicVideo.forget(songId) },
    )

    private val lock = Mutex()

    /**
     * The first loop [sources] have for [row], asked in order and stopping at the first one found: its album's
     * HLS loops from Apple Music, its Spotify Canvas, or clips of its official music video. Null when none has
     * one. A music video plays as [musicVideo] asks. A [choice] made for the song replaces the order: only its
     * source is asked, or none at all to keep the cover still, and a search result picked from it is the only one
     * asked about. Throws when a source could not answer and none after it found a
     * loop.
     */
    internal suspend fun loopFor(
        row: MusicTrack,
        sources: List<ArtworkSource> = listOf(ArtworkSource.APPLE_MUSIC),
        musicVideo: MusicVideoArtworkOptions = MusicVideoArtworkOptions(),
        choice: ArtworkChoice? = null,
    ): AnimatedLoop? =
        lock.withLock {
            val asked = if (choice == null) sources.distinct() else listOfNotNull(choice.source)
            if (asked.isEmpty()) return@withLock null
            choice?.pick?.let { return@withLock pickedLoop(row, asked.first(), it, musicVideo) }
            val track = withKnownLength(AnimatedArtworkLookup.withKnownAlbum(row))

            suspend fun album() = remembered(AnimatedArtworkLookup.key(track)) { lookUp(track, mutableSetOf()) }

            // The Canvas service finds a song only by its length, so a miss asked without one says nothing about the song.
            suspend fun canvas() =
                remembered(AnimatedArtworkLookup.canvasKey(track), keepMiss = track.duration > 0, missTtlMs = CANVAS_MISSING_TTL_MS) {
                    canvas(track)
                }

            var failure: Exception? = null
            for (source in asked) {
                try {
                    val found =
                        when (source) {
                            ArtworkSource.APPLE_MUSIC -> album()
                            ArtworkSource.SPOTIFY_CANVAS -> canvas()
                            ArtworkSource.MUSIC_VIDEO -> musicVideoLoop(track, musicVideo, null)
                        }
                    if (found != null) return@withLock found
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (failure == null) failure = e
                }
            }
            failure?.let { throw it }
            null
        }

    private suspend fun pickedLoop(
        row: MusicTrack,
        source: ArtworkSource,
        pick: ArtworkPick,
        musicVideo: MusicVideoArtworkOptions,
    ): AnimatedLoop? =
        when (source) {
            ArtworkSource.APPLE_MUSIC -> {
                pick.id?.let { id ->
                    remembered(AnimatedArtworkLookup.pickKey(row, pick)) {
                        fetch(mapOf("id" to id, "storefront" to storefront().lowercase())).loop()
                    }
                }
            }

            ArtworkSource.SPOTIFY_CANVAS -> {
                pick.words?.let { words ->
                    remembered(AnimatedArtworkLookup.pickKey(row, pick), missTtlMs = CANVAS_MISSING_TTL_MS) {
                        fetchCanvas(AnimatedArtworkLookup.canvasParams(AnimatedArtworkLookup.asSearched(row, words))).loop()
                    }
                }
            }

            ArtworkSource.MUSIC_VIDEO -> {
                pick.id?.let { musicVideoLoop(row, musicVideo, it) }
            }
        }

    /** Drops [row]'s answers, and the one for the [choice] made for it, for a loop that no longer plays. */
    suspend fun forget(
        row: MusicTrack,
        choice: ArtworkChoice? = null,
    ) {
        choice?.pick?.let { cache.remove(AnimatedArtworkLookup.pickKey(row, it)) }
        val track = AnimatedArtworkLookup.withKnownAlbum(row)
        cache.remove(AnimatedArtworkLookup.key(track))
        cache.remove(AnimatedArtworkLookup.canvasKey(track))
        forgetMusicVideo(row.videoId, false)
    }

    /** Drops the stream resolved for [row]'s music video, whose URL no longer plays, keeping what is known about the pairing. */
    suspend fun forgetMusicVideoStream(row: MusicTrack) = forgetMusicVideo(row.videoId, true)

    private suspend fun remembered(
        key: String,
        keepMiss: Boolean = true,
        missTtlMs: Long = MISSING_TTL_MS,
        answer: suspend () -> AnimatedLoop?,
    ): AnimatedLoop? {
        cache.get(key)?.takeIf { now() - it.atMs < if (it.loop != null) FOUND_TTL_MS else missTtlMs }?.let { return it.loop }
        return answer().also { if (it != null || keepMiss) cache.put(key, CachedLoop(it, now())) }
    }

    /** Some song rows carry no length, which both services match on, so it is taken from the song's own row. */
    private suspend fun withKnownLength(track: MusicTrack): MusicTrack {
        if (track.duration > 0) return track
        return AnimatedArtworkLookup.withLength(track, searchSongs(AnimatedArtworkLookup.songSearch(track))) ?: track
    }

    /**
     * A music video runs longer than its song, so the service finds no song of that length; it is
     * asked once more under the song version's album and length.
     */
    private suspend fun canvas(track: MusicTrack): AnimatedLoop? {
        val answer = fetchCanvas(AnimatedArtworkLookup.canvasParams(track))
        if (answer.matched) return answer.loop()
        val version = albumVersion(track) ?: return null
        return fetchCanvas(AnimatedArtworkLookup.canvasParams(version)).loop()
    }

    private suspend fun ask(
        track: MusicTrack,
        asked: MutableSet<String>,
    ): AnimatedLoop? {
        val country = storefront().lowercase()
        for (query in AnimatedArtworkLookup.queries(track)) {
            val params =
                buildMap {
                    put("s", query.title)
                    put("a", query.artist)
                    track.album.takeIf(String::isNotBlank)?.let { put("al", it) }
                    track.duration.takeIf { it > 0 }?.let { put("d", it.toString()) }
                    put("storefront", country)
                }
            val answer = fetch(params)
            if (AnimatedArtworkLookup.accepts(track, answer)) {
                answer.albumId?.let(asked::add)
                return answer.loop()
            }
        }
        return null
    }

    private suspend fun lookUp(
        track: MusicTrack,
        asked: MutableSet<String>,
    ): AnimatedLoop? {
        ask(track, asked)?.let { return it }
        val version = albumVersion(track)
        version?.let { ask(it, asked) }?.let { return it }
        return askOtherReleases(version ?: track, asked)
    }

    private suspend fun albumVersion(track: MusicTrack): MusicTrack? {
        if (track.album.isNotBlank()) return null
        return AnimatedArtworkLookup.albumVersion(track, searchSongs(AnimatedArtworkLookup.songSearch(track)))
    }

    private suspend fun askOtherReleases(
        track: MusicTrack,
        asked: Set<String>,
    ): AnimatedLoop? {
        val country = storefront().lowercase()
        val songs = searchCatalog(AnimatedArtworkLookup.songSearch(track), country)
        for (albumId in AnimatedArtworkLookup.otherReleases(track, songs, asked)) {
            fetch(mapOf("id" to albumId, "storefront" to country)).loop()?.let { return it }
        }
        return null
    }

    private companion object {
        const val FOUND_TTL_MS = 14L * 24 * 60 * 60 * 1000
        const val MISSING_TTL_MS = 3L * 24 * 60 * 60 * 1000

        /** Spotify adds Canvases to songs that had none, and the service's match can miss on one day and land on the next (#2816). */
        const val CANVAS_MISSING_TTL_MS = 24L * 60 * 60 * 1000
    }
}

internal object ArtworkService {
    private const val ENDPOINT = "https://artwork.boidu.dev/"
    private const val CANVAS_ENDPOINT = "https://artwork.boidu.dev/canvas"
    private const val CATALOG_SEARCH = "https://itunes.apple.com/search"
    private const val CATALOG_RESULTS = "25"
    private val http = ProxyAwareClient()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(params: Map<String, String>): ArtworkAnswer = json.decodeFromString(ArtworkAnswer.serializer(), get(ENDPOINT, params))

    suspend fun fetchCanvas(params: Map<String, String>): CanvasAnswer =
        json.decodeFromString(CanvasAnswer.serializer(), get(CANVAS_ENDPOINT, params))

    suspend fun searchCatalog(
        term: String,
        country: String,
    ): List<CatalogSong> {
        val params = mapOf("term" to term, "entity" to "song", "country" to country, "limit" to CATALOG_RESULTS)
        return json.decodeFromString(CatalogSearch.serializer(), get(CATALOG_SEARCH, params)).results
    }

    private suspend fun get(
        endpoint: String,
        params: Map<String, String>,
    ): String =
        withContext(PerformanceDispatcher.networkIO) {
            val url =
                endpoint
                    .toHttpUrl()
                    .newBuilder()
                    .apply { params.forEach { (name, value) -> addQueryParameter(name, value) } }
                    .build()
            http.get().newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("$endpoint answered ${response.code}")
                response.body.string()
            }
        }
}
