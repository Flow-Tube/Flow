package io.github.aedev.flow.data.repository

import io.github.aedev.flow.data.model.DeArrowContent
import io.github.aedev.flow.di.NetworkIoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * DeArrow branding (community titles and thumbnails, https://dearrow.ajay.app/) per video.
 *
 * A video nobody has submitted for answers 404 with a usable body (the random frame time), so 404
 * is cached like any answer. One request per video per [TTL_MS]: concurrent asks share a request
 * that finishes even when its askers leave, and [MAX_PARALLEL] keeps a fast scroll from filling the
 * network pool. An answer older than [TTL_MS] is still shown, up to [STALE_MS], while it is asked
 * again, so cards seen an hour ago don't wait for DeArrow a second time. A request gets
 * [CALL_TIMEOUT_S] rather than the shared client's minute: a card is waiting on it, and a slow one
 * would hold one of the few slots (#2708).
 */
@Singleton
class DeArrowRepository internal constructor(
    client: OkHttpClient,
    private val dispatcher: CoroutineDispatcher,
    private val clockMs: () -> Long,
) {
    @Inject
    constructor(
        client: OkHttpClient,
        @NetworkIoDispatcher dispatcher: CoroutineDispatcher,
    ) : this(client, dispatcher, { System.nanoTime() / 1_000_000 })

    private class Entry(
        val content: DeArrowContent?,
        val atMs: Long,
    )

    private val answers =
        object : LinkedHashMap<String, Entry>(CAPACITY, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > CAPACITY
        }
    private val brandingClient = client.newBuilder().callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS).build()
    private val lookups = SharedLookups<Entry?>(CoroutineScope(SupervisorJob() + dispatcher), MAX_PARALLEL)

    /** What a request already answered, for a card's first frame. */
    fun cached(videoId: String): DeArrowContent? = known(videoId)?.content

    /** Whether a request already answered for [videoId], even when the answer was nothing. */
    fun isCached(videoId: String): Boolean = known(videoId) != null

    /** Whether the answer [cached] gives is old enough that [branding] asks DeArrow again. */
    fun isStale(videoId: String): Boolean = known(videoId)?.let(::expired) ?: false

    /** The answer for [videoId]; a stale one is asked again, and kept when that request fails. */
    suspend fun branding(videoId: String): DeArrowContent? {
        val known = known(videoId)
        if (known != null && !expired(known)) return known.content
        return (lookups.await(videoId) { fetch(videoId) } ?: known)?.content
    }

    private fun expired(entry: Entry) = clockMs() - entry.atMs >= TTL_MS

    private suspend fun fetch(videoId: String): Entry? =
        withContext(dispatcher) {
            val url =
                BRANDING_URL
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("videoID", videoId)
                    .build()
            try {
                brandingClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful && response.code != 404) return@use null
                    Entry(parse(response.body.string()), clockMs()).also { store(videoId, it) }
                }
            } catch (e: IOException) {
                null
            }
        }

    @Synchronized
    private fun known(videoId: String): Entry? {
        val entry = answers[videoId] ?: return null
        if (clockMs() - entry.atMs < STALE_MS) return entry
        answers.remove(videoId)
        return null
    }

    @Synchronized
    private fun store(
        videoId: String,
        entry: Entry,
    ) {
        answers[videoId] = entry
    }

    internal companion object {
        const val BRANDING_URL = "https://sponsor.ajay.app/api/branding"
        const val CAPACITY = 1_000
        const val MAX_PARALLEL = 4
        const val CALL_TIMEOUT_S = 10L
        const val TTL_MS = 60 * 60 * 1000L
        const val STALE_MS = 24 * TTL_MS

        private val json = Json { ignoreUnknownKeys = true }

        fun parse(body: String): DeArrowContent? = runCatching { json.decodeFromString<DeArrowContent>(body) }.getOrNull()
    }
}
