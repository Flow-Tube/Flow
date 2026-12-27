package io.github.aedev.flow.player.datasource

import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

/**
 * A googlevideo url names every server holding its stream in `mn`, the first being the one in its
 * host. When a network can't reach that one, the same signed url opens on the next with only the
 * host changed, so a song moves on instead of waiting on a server that never answers (#1974).
 * Servers are remembered as unreachable for [forgetAfterMs], since a route can come back, and by the
 * name in `mn`: each video gets another `rr` machine of the same server, on the same dead route.
 */
internal class StreamHostFallback(
    private val forgetAfterMs: Long = FORGET_AFTER_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val unreachable = ConcurrentHashMap<String, Long>()

    fun markUnreachable(url: String) {
        hostOf(url)?.let { unreachable[serverOf(it)] = clock() }
    }

    /** [url] on the first server it names that can be reached, or null when none is left. */
    fun route(url: String): String? {
        val host = hostOf(url) ?: return url
        if (!isUnreachable(host)) return url
        return otherHosts(url, host).firstOrNull { !isUnreachable(it) }?.let { url.onHost(host, it) }
    }

    /** Like [route], but with none left it goes back to the server that failed longest ago. */
    fun routeOrOldest(url: String): String {
        route(url)?.let { return it }
        val host = hostOf(url) ?: return url
        val oldest = (listOf(host) + otherHosts(url, host)).minBy { unreachable[serverOf(it)] ?: 0L }
        return url.onHost(host, oldest)
    }

    private fun otherHosts(
        url: String,
        host: String,
    ): List<String> {
        val prefix = host.substringBefore(SERVER_SEPARATOR, missingDelimiterValue = "")
        if (prefix.isEmpty() || !host.endsWith(GOOGLEVIDEO_SUFFIX)) return emptyList()
        return servers(url).map { "$prefix$SERVER_SEPARATOR$it$GOOGLEVIDEO_SUFFIX" }.filter { it != host }
    }

    private fun String.onHost(
        from: String,
        to: String,
    ): String = replaceFirst("://$from/", "://$to/")

    private fun serverOf(host: String): String = host.substringAfter(SERVER_SEPARATOR)

    private fun isUnreachable(host: String): Boolean {
        val server = serverOf(host)
        val markedAt = unreachable[server] ?: return false
        if (clock() - markedAt < forgetAfterMs) return true
        unreachable.remove(server, markedAt)
        return false
    }

    private fun servers(url: String): List<String> =
        runCatching { URI(url).rawQuery }
            .getOrNull()
            ?.split('&')
            ?.firstOrNull { it.startsWith("mn=") }
            ?.removePrefix("mn=")
            ?.let { URLDecoder.decode(it, Charsets.UTF_8.name()) }
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    private fun hostOf(url: String): String? = runCatching { URI(url).host }.getOrNull()

    companion object {
        /** What music, videos and Shorts share, so a server one of them can't reach is skipped by all. */
        val shared = StreamHostFallback()

        private const val FORGET_AFTER_MS = 10 * 60 * 1000L
        private const val SERVER_SEPARATOR = "---"
        private const val GOOGLEVIDEO_SUFFIX = ".googlevideo.com"
    }
}
