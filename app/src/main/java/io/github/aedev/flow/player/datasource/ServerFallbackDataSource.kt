package io.github.aedev.flow.player.datasource

import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import io.github.aedev.flow.player.error.PlayerDiagnostics
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Collections

/**
 * Opens a googlevideo stream on another server its url names when the first can't be reached (#2965).
 * A connection that never answers takes 15 s to fail, and Media3 retries a failed load three times. So
 * until a stream has served its first bytes, a retry right after every server timed out fails at once
 * and leaves the next step to the player's own recovery. A stream already playing keeps every retry.
 */
@UnstableApi
internal class ServerFallbackDataSource(
    private val upstream: DataSource,
    private val state: State,
) : DataSource by upstream {
    override fun open(dataSpec: DataSpec): Long {
        val url = dataSpec.uri.toString()
        state.freshTimeout(url)?.let { throw it }
        return try {
            openRouted(dataSpec, url)
        } catch (e: IOException) {
            val failedUrl = UnreachableHostRetryDataSource.unreachableUrl(e) ?: throw e
            state.hosts.markUnreachable(failedUrl)
            if (state.hosts.route(url) == null) {
                state.noteAllUnreachable(url, e)
                throw e
            }
            log("could not reach ${Uri.parse(failedUrl).host}, trying another server")
            upstream.close()
            openOnLastServer(dataSpec, url)
        }
    }

    private fun openOnLastServer(
        dataSpec: DataSpec,
        url: String,
    ): Long =
        try {
            openRouted(dataSpec, url)
        } catch (e: IOException) {
            UnreachableHostRetryDataSource.unreachableUrl(e)?.let {
                state.hosts.markUnreachable(it)
                if (state.hosts.route(url) == null) state.noteAllUnreachable(url, e)
            }
            throw e
        }

    private fun openRouted(
        dataSpec: DataSpec,
        url: String,
    ): Long {
        val routed = state.hosts.routeOrOldest(url)
        val opened = upstream.open(if (routed == url) dataSpec else dataSpec.withUri(Uri.parse(routed)))
        state.noteServed(url)
        return opened
    }

    private fun log(message: String) {
        Log.w(TAG, message)
        PlayerDiagnostics.logWarning(TAG, message)
    }

    /** What every source of one factory knows: the servers, the streams that served, the last timeouts. */
    class State(
        val hosts: StreamHostFallback,
        private val clock: () -> Long = System::currentTimeMillis,
    ) {
        private class Timeout(
            val error: IOException,
            val atMs: Long,
        )

        private val served = boundedMap<Boolean>()
        private val timeouts = boundedMap<Timeout>()

        fun noteServed(url: String) {
            val stream = streamOf(url) ?: return
            served[stream] = true
            timeouts.remove(stream)
        }

        fun noteAllUnreachable(
            url: String,
            error: IOException,
        ) {
            val stream = streamOf(url) ?: return
            if (error.hasTimeout() && served[stream] == null) timeouts[stream] = Timeout(error, clock())
        }

        /** The timeout to repeat for [url] instead of waiting it out again, or null to open it. */
        fun freshTimeout(url: String): IOException? {
            val stream = streamOf(url) ?: return null
            return timeouts[stream]?.takeIf { clock() - it.atMs in 0 until LOAD_RETRIES_MS }?.error
        }

        /** With several addresses OkHttp throws the last failure and keeps the others, a timeout too, as suppressed. */
        private fun IOException.hasTimeout(): Boolean =
            generateSequence<Throwable>(this) { it.cause }
                .take(MAX_CAUSE_DEPTH)
                .any { it is SocketTimeoutException || it.suppressed.any { other -> other is SocketTimeoutException } }

        private fun streamOf(url: String): String? = StreamFile.of(url)?.setId

        private fun <T> boundedMap(): MutableMap<String, T> =
            Collections.synchronizedMap(
                object : LinkedHashMap<String, T>() {
                    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean = size > MAX_STREAMS
                },
            )
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val state: State = State(StreamHostFallback.shared),
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = ServerFallbackDataSource(upstream.createDataSource(), state)
    }

    companion object {
        private const val TAG = "ServerFallback"
        private const val MAX_CAUSE_DEPTH = 8
        private const val MAX_STREAMS = 32

        /** Media3 retries a load 0, 1 and 3 s after it failed; the player's own reload comes a second later. */
        private const val LOAD_RETRIES_MS = 3_500L
    }
}
