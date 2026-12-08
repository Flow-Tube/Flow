package io.github.aedev.flow.innertube

import io.github.aedev.flow.innertube.models.YouTubeLocale
import io.github.aedev.flow.innertube.models.responseMaxAgeSeconds
import io.github.aedev.flow.utils.ExpiringLruCache
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Channel browse responses, reused for as long as the response's own `maxAgeSeconds` allows (300 s on
 * channel and posts browses), so reopening a channel inside that window sends nothing. A response that
 * names no lifetime is never kept.
 *
 * Entries are keyed by the locale and visitor they were fetched under: after a language, region or identity
 * change the old answer is simply never matched again. A profile switch restarts the process.
 *
 * The body text is kept rather than its parsed tree, which is several times its size.
 */
internal class ChannelBrowseCache(
    capacity: Int = CAPACITY,
    private val gate: InnerTubeBodyGate = InnerTubeBodyGate(),
    now: () -> Long = System::currentTimeMillis,
) {
    data class Key(
        val browseId: String?,
        val params: String?,
        val continuation: String?,
        val locale: YouTubeLocale,
        val visitorData: String?,
    )

    private val responses = ExpiringLruCache<Key, String>(capacity, weigh = { it.length.toLong() }, now = now)

    /** Characters of body text kept, expired bodies included until they are dropped. */
    val heldChars: Long get() = responses.heldWeight()

    /** The tree for [key], from a fresh kept body or else from [request]; [text] reads its body under a [gate] permit. */
    suspend fun <R> read(
        key: Key,
        request: suspend () -> R,
        text: suspend (R) -> String,
    ): JsonElement {
        responses.fresh(key)?.let { return gate.withPermit { Json.parseToJsonElement(it) } }
        val response = request()
        return gate.withPermit {
            val body = text(response)
            val json = Json.parseToJsonElement(body)
            json.responseMaxAgeSeconds()?.let { seconds -> responses.put(key, body, seconds * MS_PER_SECOND) }
            json
        }
    }

    fun clear() = responses.clear()

    /** Holds at most [maxChars] of body text, so a small heap keeps about one channel. */
    fun limitChars(maxChars: Long) = responses.limitWeight(maxChars)

    companion object {
        /** About one channel's pages: six kept pages came to 6.35 M characters in #2684. */
        const val SMALL_HEAP_MAX_CHARS = 1_500_000L

        // A channel open is the landing, its About panel and a tab or two; this holds about two channels.
        private const val CAPACITY = 6
        private const val MS_PER_SECOND = 1_000L
    }
}
