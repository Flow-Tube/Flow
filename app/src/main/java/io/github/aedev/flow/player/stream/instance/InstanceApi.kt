package io.github.aedev.flow.player.stream.instance

import io.github.aedev.flow.data.local.VideoInstance
import io.github.aedev.flow.data.local.VideoInstanceKind
import io.github.aedev.flow.network.ProxyAwareClient
import io.github.aedev.flow.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What an instance answered when asked for one video. */
internal sealed interface InstanceAnswer {
    data class Streams(
        val result: VideoExtractionResult,
    ) : InstanceAnswer

    /** It knows the video but gave nothing to play, as an Invidious server without its companion does. */
    data object NoStreams : InstanceAnswer

    /** It turned the request down, or can't serve this video: HTTP [code], and its own [reason] when it gave one. */
    data class Refused(
        val code: Int,
        val reason: String?,
    ) : InstanceAnswer

    /** Something answered, but not the API of the kind asked for. */
    data object NotAnInstance : InstanceAnswer

    data object Unreachable : InstanceAnswer
}

/** Asks an Invidious or Piped server for a video's streams, relayed through that server. */
internal class InstanceApi(
    private val client: () -> OkHttpClient = Http::get,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    suspend fun ask(
        instance: VideoInstance,
        videoId: String,
    ): InstanceAnswer {
        val base = instance.url.toHttpUrl()
        val url =
            when (instance.kind) {
                VideoInstanceKind.INVIDIOUS -> "${instance.url}/api/v1/videos/$videoId?local=true"
                VideoInstanceKind.PIPED -> "${instance.url}/streams/$videoId"
            }
        val (code, body) =
            try {
                runInterruptible(Dispatchers.IO) { get(url) }
            } catch (_: IOException) {
                return InstanceAnswer.Unreachable
            }
        val (error, video) =
            try {
                when (instance.kind) {
                    VideoInstanceKind.INVIDIOUS -> {
                        InstanceJson.decodeFromString<InvidiousVideo>(body).let {
                            it.error to
                                it.toStreams(videoId, base)
                        }
                    }

                    VideoInstanceKind.PIPED -> {
                        InstanceJson.decodeFromString<PipedVideo>(body).let { it.error to it.toStreams(videoId, base) }
                    }
                }
            } catch (_: SerializationException) {
                return if (code in SUCCESS || code == NOT_FOUND) InstanceAnswer.NotAnInstance else InstanceAnswer.Refused(code, null)
            }
        if (code !in SUCCESS) return InstanceAnswer.Refused(code, error)
        val result = video.toExtraction(instance.kind, nowSeconds())
        return when {
            result != null -> InstanceAnswer.Streams(result)
            video.title == null -> InstanceAnswer.NotAnInstance
            else -> InstanceAnswer.NoStreams
        }
    }

    /** Whether the instance really relays [result], which its owner can switch off apart from the API. */
    suspend fun relays(result: VideoExtractionResult): Boolean {
        val url = result.audioFormats.firstNotNullOfOrNull { it.url } ?: return result.liveHlsUrl != null
        val request =
            Request
                .Builder()
                .url(url)
                .header("Range", "bytes=0-1")
                .build()
        return try {
            runInterruptible(Dispatchers.IO) { client().newCall(request).execute().use { it.isSuccessful } }
        } catch (_: IOException) {
            false
        }
    }

    private fun get(url: String): Pair<Int, String> {
        val request =
            Request
                .Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
        return client().newCall(request).execute().use { response ->
            val source = response.body.source()
            if (source.request(MAX_RESPONSE_BYTES + 1)) throw IOException("Instance answer too large")
            response.code to source.readUtf8()
        }
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 8L * 1024 * 1024
        const val CALL_TIMEOUT_SECONDS = 12L
        const val NOT_FOUND = 404
        val SUCCESS = 200..299
        val InstanceJson =
            Json {
                ignoreUnknownKeys = true
                isLenient = true
                coerceInputValues = true
                explicitNulls = false
            }
        val Http = ProxyAwareClient { callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
    }
}
