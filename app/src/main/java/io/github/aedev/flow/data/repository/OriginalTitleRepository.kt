package io.github.aedev.flow.data.repository

import android.util.Log
import io.github.aedev.flow.di.NetworkIoDispatcher
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.player.error.PlayerDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Titles in the video's own language. Every list response YouTube sends is translated into the
 * request language, and no request setting turns that off; oEmbed is the one cheap response that
 * is not (about 500 bytes against 200 KB for `/player`). Live-probed 2026-10-16 (#1230).
 *
 * oEmbed refuses a video whose embedding is off, though it has a title. Those, and any other failure, are
 * asked of `/player` masked to the title alone, which is under 100 bytes but took twice as long (#3098).
 *
 * One request per video per process: answers and refusals are cached, concurrent asks share one
 * request that finishes even when its askers leave, and [MAX_PARALLEL] keeps a fast scroll from filling the network pool.
 * A request gets [CALL_TIMEOUT_S] rather than the shared client's minute, since a card is waiting on it (#2708).
 */
@Singleton
class OriginalTitleRepository
    internal constructor(
        client: OkHttpClient,
        private val dispatcher: CoroutineDispatcher,
        private val playerTitle: suspend (String) -> Result<String?>,
        private val log: (String) -> Unit,
    ) {
        @Inject
        constructor(
            client: OkHttpClient,
            @NetworkIoDispatcher dispatcher: CoroutineDispatcher,
        ) : this(client, dispatcher, YouTube::videoTitle, ::logOutcome)

        private val answers = BoundedCache(CAPACITY)
        private val titleClient = client.newBuilder().callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS).build()
        private val lookups = SharedLookups<String?>(CoroutineScope(SupervisorJob() + dispatcher), MAX_PARALLEL)
        private val refused = AtomicInteger()
        private val failed = AtomicInteger()
        private val answered =
            MutableSharedFlow<String>(extraBufferCapacity = ANSWER_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

        /** What a request already answered, for a card's first frame. */
        fun cached(videoId: String): String? = answers[videoId]?.ifEmpty { null }

        /** Whether a request already answered for [videoId], even when the answer was no title. */
        fun isAnswered(videoId: String): Boolean = answers[videoId] != null

        /** [cached], updated when a lookup started elsewhere answers; never requests anything itself. */
        fun cachedUpdates(videoId: String): Flow<String?> =
            answered
                .filter { it == videoId }
                .map { cached(videoId) }
                .onStart { emit(cached(videoId)) }

        suspend fun originalTitle(videoId: String): String? {
            answers[videoId]?.let { return it.ifEmpty { null } }
            return lookups.await(videoId) { fetch(videoId) }
        }

        /**
         * [originalTitle] for a card that stays on screen: a lookup that failed is asked again after each of
         * [RETRY_WAITS_MS], so one bad moment does not leave the translated title there for good.
         */
        suspend fun originalTitleWithRetry(videoId: String): String? {
            for (waitMs in RETRY_WAITS_MS) {
                val title = originalTitle(videoId)
                if (title != null || isAnswered(videoId)) return title
                delay(waitMs)
            }
            return originalTitle(videoId)
        }

        private suspend fun fetch(videoId: String): String? {
            when (val answer = askOEmbed(videoId)) {
                is OEmbedAnswer.Title -> return answer.title.also { store(videoId, it) }
                OEmbedAnswer.Gone -> return null.also { store(videoId, "") }
                OEmbedAnswer.Refused -> refused.incrementAndGet()
                OEmbedAnswer.Failed -> failed.incrementAndGet()
            }
            val fallback =
                try {
                    withTimeout(CALL_TIMEOUT_S * 1_000L) { playerTitle(videoId) }
                } catch (e: TimeoutCancellationException) {
                    Result.failure(e)
                }
            fallback.exceptionOrNull()?.let { if (it is CancellationException && it !is TimeoutCancellationException) throw it }
            log("original titles: oEmbed refused ${refused.get()}, failed ${failed.get()}; the player answered: ${fallback.isSuccess}")
            return fallback.onSuccess { store(videoId, it.orEmpty()) }.getOrNull()
        }

        private suspend fun askOEmbed(videoId: String): OEmbedAnswer =
            withContext(dispatcher) {
                val url =
                    OEMBED_URL
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("url", "https://www.youtube.com/watch?v=$videoId")
                        .addQueryParameter("format", "json")
                        .build()
                try {
                    titleClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        when {
                            response.isSuccessful -> {
                                parseTitle(response.body.string())?.let(OEmbedAnswer::Title) ?: OEmbedAnswer.Failed
                            }

                            response.code == HTTP_NOT_FOUND -> {
                                OEmbedAnswer.Gone
                            }

                            else -> {
                                OEmbedAnswer.Refused
                            }
                        }
                    }
                } catch (e: IOException) {
                    OEmbedAnswer.Failed
                }
            }

        private fun store(
            videoId: String,
            title: String,
        ) {
            answers[videoId] = title
            answered.tryEmit(videoId)
        }

        private sealed interface OEmbedAnswer {
            data class Title(
                val title: String,
            ) : OEmbedAnswer

            /** The video does not exist, which is final. */
            data object Gone : OEmbedAnswer

            /** Embedding is off, or YouTube is turning this network away. */
            data object Refused : OEmbedAnswer

            data object Failed : OEmbedAnswer
        }

        private class BoundedCache(
            private val capacity: Int,
        ) {
            private val map =
                object : LinkedHashMap<String, String>(capacity, 0.75f, true) {
                    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > capacity
                }

            @Synchronized
            operator fun get(key: String): String? = map[key]

            @Synchronized
            operator fun set(
                key: String,
                value: String,
            ) {
                map[key] = value
            }
        }

        internal companion object {
            const val OEMBED_URL = "https://www.youtube.com/oembed"
            const val CAPACITY = 1_000
            const val MAX_PARALLEL = 4
            const val CALL_TIMEOUT_S = 10L
            private const val ANSWER_BUFFER = 64
            private const val HTTP_NOT_FOUND = 404
            private const val TAG = "OriginalTitles"

            /** How long a card on screen waits before each new try. */
            val RETRY_WAITS_MS = longArrayOf(3_000L, 15_000L)

            private fun logOutcome(line: String) {
                Log.i(TAG, line)
                PlayerDiagnostics.logInfo(TAG, line)
            }

            private val json = Json { ignoreUnknownKeys = true }

            @Serializable
            private data class OEmbed(
                val title: String? = null,
            )

            fun parseTitle(body: String): String? =
                runCatching { json.decodeFromString<OEmbed>(body).title }
                    .getOrNull()
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
        }
    }
