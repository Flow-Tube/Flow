package io.github.aedev.flow.auth.playback

import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.network.AppProxyManager
import io.github.aedev.flow.player.datasource.GoogleVideoRequestPolicy
import io.github.aedev.flow.player.datasource.StreamHostFallback
import io.github.aedev.flow.player.error.StreamDenialClassifier
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** That a stream of the account with the digest [account] read past its first minute at [atMs]. */
internal data class StreamCheck(
    val account: String,
    val atMs: Long,
) {
    fun encode(): String = "$account|$atMs"

    fun standsFor(
        account: String,
        nowMs: Long,
    ): Boolean = this.account == account && nowMs - atMs in 0 until STANDS_MS

    companion object {
        const val STANDS_MS = 24 * 60 * 60_000L

        fun decode(text: String?): StreamCheck? {
            val parts = text?.split('|')?.takeIf { it.size == 2 } ?: return null
            return StreamCheck(parts[0], parts[1].toLongOrNull() ?: return null)
        }
    }
}

/**
 * Reads a little of a stream from past its first minute. The host cuts a url it wants a token for off there and serves it
 * until then, so this shows up front what would otherwise break the song off.
 */
@Singleton
class StreamDepthCheck
    @Inject
    constructor() {
        private val http by lazy {
            AppProxyManager.buildLive(OkHttpClient.Builder().connectTimeout(1_500, TimeUnit.MILLISECONDS).readTimeout(3, TimeUnit.SECONDS))
        }

        /** True when the stream is served past the cut, false when it is refused, null when the network did not answer. */
        suspend fun plays(
            format: Format,
            userAgent: String,
        ): Boolean? {
            val url = format.url?.let { StreamHostFallback.shared.route(it) ?: it } ?: return null
            val from = depthOffset(format.contentLength ?: return null, format.approxDurationMs?.toLongOrNull() ?: return null)
            val client = StreamDenialClassifier.clientOf(url)

            fun request(
                from: Long,
                server: String,
            ) = Request
                .Builder()
                .url(server)
                .header("Range", "bytes=$from-${from + READ_BYTES - 1}")
                .header("User-Agent", GoogleVideoRequestPolicy.userAgent(client, userAgent))
                .apply { GoogleVideoRequestPolicy.headers(client).forEach { (name, value) -> header(name, value) } }
                .build()
            // Its own memory: a server slow once here is no reason for playback to avoid it.
            val servers = StreamHostFallback().apply { markUnreachable(url) }
            val code =
                withContext(PerformanceDispatcher.networkIO) {
                    status(request(from, url)) ?: servers.route(url)?.let { status(request(from, it)) }
                }
            return when (code) {
                200, 206 -> true
                403 -> false
                else -> null
            }
        }

        private suspend fun status(request: Request): Int? =
            suspendCancellableCoroutine { continuation ->
                val call = http.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(
                    object : Callback {
                        override fun onFailure(
                            call: Call,
                            e: IOException,
                        ) = continuation.resume(null)

                        override fun onResponse(
                            call: Call,
                            response: Response,
                        ) = response.use { continuation.resume(it.code) }
                    },
                )
            }

        companion object {
            const val READ_BYTES = 1024L
            private const val DEPTH_MS = 80_000L

            /** Where the check reads: [DEPTH_MS] into the song, or its end when it is shorter. */
            fun depthOffset(
                lengthBytes: Long,
                durationMs: Long,
            ): Long {
                val last = (lengthBytes - READ_BYTES).coerceAtLeast(0L)
                if (durationMs <= DEPTH_MS) return last
                return (lengthBytes * DEPTH_MS / durationMs).coerceAtMost(last)
            }
        }
    }
