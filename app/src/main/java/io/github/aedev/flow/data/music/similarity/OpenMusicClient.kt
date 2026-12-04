package io.github.aedev.flow.data.music.similarity

import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.network.ProxyAwareClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * The ListenBrainz labs datasets and the MusicBrainz web service, neither of which needs an account.
 * Requests carry only names and MusicBrainz ids. MusicBrainz allows one request a second per client,
 * so its calls queue behind one another.
 */
internal class OpenMusicClient(
    private val http: () -> OkHttpClient = ProxyAwareClient()::get,
) {
    private val musicBrainzGate = Mutex()
    private var lastMusicBrainzAtMs = Long.MIN_VALUE / 2

    suspend fun searchRecordings(query: String): List<LabsRecording> =
        parseLabsRecordings(
            get(
                LABS_URL
                    .toHttpUrl()
                    .newBuilder()
                    .addPathSegments("recording-search/json")
                    .addQueryParameter("query", query)
                    .build()
                    .toString(),
            ),
        )

    suspend fun similarRecordings(recordingMbid: String): List<LabsRecording> =
        parseLabsRecordings(
            post(
                "$LABS_URL/similar-recordings/json",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            putJsonArray("recording_mbids") { add(recordingMbid) }
                            put("algorithm", SIMILAR_RECORDINGS_ALGORITHM)
                        },
                    )
                }.toString(),
            ),
        )

    suspend fun similarArtists(artistMbid: String): List<String> =
        parseLabsSimilarArtists(
            post(
                "$LABS_URL/similar-artists/json",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            putJsonArray("artist_mbids") { add(artistMbid) }
                            put("algorithm", SIMILAR_ARTISTS_ALGORITHM)
                        },
                    )
                }.toString(),
            ),
        )

    suspend fun artistId(name: String): String? {
        val url =
            MUSICBRAINZ_URL
                .toHttpUrl()
                .newBuilder()
                .addPathSegment("artist")
                .addQueryParameter("query", "artist:\"${name.replace(LUCENE_QUOTE_BREAKERS, "")}\"")
                .addQueryParameter("limit", ARTIST_HITS.toString())
                .addQueryParameter("fmt", "json")
                .build()
        return parseMusicBrainzArtistId(musicBrainz { get(url.toString()) }, name)
    }

    suspend fun artist(mbid: String): ArtistFacts {
        val url =
            MUSICBRAINZ_URL
                .toHttpUrl()
                .newBuilder()
                .addPathSegment("artist")
                .addPathSegment(mbid)
                .addQueryParameter("inc", "url-rels+genres")
                .addQueryParameter("fmt", "json")
                .build()
        return parseMusicBrainzArtist(musicBrainz { get(url.toString()) })
    }

    private suspend fun <T> musicBrainz(call: suspend () -> T): T =
        musicBrainzGate.withLock {
            val wait = lastMusicBrainzAtMs + MUSICBRAINZ_INTERVAL_MS - nowMs()
            if (wait > 0) delay(wait)
            try {
                call()
            } finally {
                lastMusicBrainzAtMs = nowMs()
            }
        }

    private suspend fun get(url: String): String =
        execute(
            Request
                .Builder()
                .url(url)
                .get(),
        )

    private suspend fun post(
        url: String,
        json: String,
    ): String =
        execute(
            Request
                .Builder()
                .url(url)
                .post(json.toRequestBody(JSON)),
        )

    private suspend fun execute(request: Request.Builder): String =
        withContext(Dispatchers.IO) {
            http().newCall(request.header("User-Agent", USER_AGENT).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body.string()
            }
        }

    private fun nowMs(): Long = System.nanoTime() / NANOS_PER_MS

    private companion object {
        const val LABS_URL = "https://labs.api.listenbrainz.org"
        const val MUSICBRAINZ_URL = "https://musicbrainz.org/ws/2/"
        const val SIMILAR_RECORDINGS_ALGORITHM =
            "session_based_days_7500_session_300_contribution_5_threshold_15_limit_50_skip_30_top_n_listeners_1000"
        const val SIMILAR_ARTISTS_ALGORITHM =
            "session_based_days_7500_session_300_contribution_5_threshold_10_limit_100_filter_True_skip_30"
        const val ARTIST_HITS = 5
        const val MUSICBRAINZ_INTERVAL_MS = 1_000L
        const val NANOS_PER_MS = 1_000_000L
        val USER_AGENT = "Flow/${BuildConfig.VERSION_NAME} ( https://github.com/Flow-Tube/Flow )"
        val JSON = "application/json; charset=utf-8".toMediaType()
        val LUCENE_QUOTE_BREAKERS = Regex("[\"\\\\]")
    }
}
