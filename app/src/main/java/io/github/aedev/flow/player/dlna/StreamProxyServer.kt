package io.github.aedev.flow.player.dlna

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import io.github.aedev.flow.network.AppProxyManager
import io.github.aedev.flow.player.datasource.GoogleVideoRequestPolicy
import io.github.aedev.flow.player.datasource.YouTubeHttpDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local HTTP proxy server that relays YouTube streams to DLNA renderers.
 *
 * YouTube's googlevideo.com URLs are IP-locked and session-bound.
 * DLNA renderers (Kodi, smart TVs, etc.) can't fetch them directly
 * because the request comes from a different device/user-agent.
 *
 * This proxy runs on the phone, accepts HTTP requests from DLNA devices
 * on the local network, and relays the content from YouTube's CDN using
 * the phone's own network session.
 *
 * Architecture:
 * - Runs a minimal HTTP/1.1 server on a random port
 * - Supports Range requests (required for seeking on DLNA renderers)
 * - Supports HEAD requests (required for some renderers to probe content)
 * - Streams data in chunks without buffering the entire video in memory
 * - Handles multiple concurrent connections (audio + video streams)
 * - Generates HLS master playlists (.m3u8) with video variants + audio,
 *   allowing renderers to handle adaptive quality selection and
 *   synchronized audio/video playback natively.
 *
 * Usage:
 *   val proxy = StreamProxyServer.getInstance()
 *   proxy.start()
 *   // Single stream:
 *   val localUrl = proxy.registerStream(youtubeStreamUrl, host, contentType)
 *   // HLS (multiple video qualities + audio):
 *   val m3u8 = proxy.registerHlsCast(host, videoVariants, audioUrl, ...)
 *   proxy.stop()
 */
class StreamProxyServer private constructor() {
    companion object {
        private const val TAG = "StreamProxy"
        private const val BUFFER_SIZE = 64 * 1024 // 64KB chunks
        private const val MAX_CONNECTIONS = 8
        const val LOOPBACK_HOST = "127.0.0.1"

        @Volatile
        private var instance: StreamProxyServer? = null

        fun getInstance(): StreamProxyServer =
            instance ?: synchronized(this) {
                instance ?: StreamProxyServer().also { instance = it }
            }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val http =
        AppProxyManager.buildLive(
            OkHttpClient
                .Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true),
        )

    private var serverSocket: ServerSocket? = null
    private val isRunning = AtomicBoolean(false)
    private var localPort: Int = 0
    private var boundLoopback = false

    private val _activity = MutableStateFlow(ProxyActivity())

    /** Requests in progress and handled so far, changing at the start and end of each one. */
    val activity: StateFlow<ProxyActivity> = _activity.asStateFlow()

    /** Whether anything on the network can reach this proxy, as a cast needs, or only this phone. */
    val servesNetwork: Boolean get() = isRunning.get() && !boundLoopback

    /**
     * Map of path → StreamEntry.
     * Path is a short random ID like "/s/abc123"
     * StreamEntry holds the real YouTube URL and content type.
     */
    private val streams = ConcurrentHashMap<String, StreamEntry>()

    private data class StreamEntry(
        val realUrl: String,
        val contentType: String,
        val contentLength: Long = -1,
        val headers: Map<String, String> = emptyMap(),
    )

    private val hlsPlaylists = ConcurrentHashMap<String, String>()

    private val localFiles = ConcurrentHashMap<String, LocalCastFile>()

    /** Starts listening on every interface, as a renderer elsewhere on the network needs; see [bind]. */
    fun start() {
        scope.launch { bind(loopbackOnly = false) }
    }

    /**
     * Listens on a random port from now on, and returns false when no socket could be opened.
     * [loopbackOnly] serves apps on this phone alone. A listener already on every interface is
     * kept as it is, and a loopback one asked to serve the network reopens on the same port, so
     * the URLs handed out before keep working.
     */
    @Synchronized
    fun bind(loopbackOnly: Boolean): Boolean {
        if (isRunning.get() && (loopbackOnly || !boundLoopback)) return true
        val port = if (isRunning.get()) localPort else 0
        isRunning.set(false)
        runCatching { serverSocket?.close() }
        val address = InetAddress.getByName(if (loopbackOnly) LOOPBACK_HOST else "0.0.0.0")
        val socket =
            runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(address, port), MAX_CONNECTIONS)
                }
            }.recoverCatching { ServerSocket(0, MAX_CONNECTIONS, address) }
                .getOrElse {
                    Log.e(TAG, "Proxy could not listen", it)
                    return false
                }
        serverSocket = socket
        localPort = socket.localPort
        boundLoopback = loopbackOnly
        isRunning.set(true)
        Log.i(TAG, "Proxy listening on ${address.hostAddress}:$localPort")
        scope.launch { accept(socket) }
        return true
    }

    private fun accept(socket: ServerSocket) {
        try {
            while (isRunning.get() && serverSocket === socket) {
                try {
                    val clientSocket = socket.accept()
                    scope.launch { handleClient(clientSocket) }
                } catch (e: SocketException) {
                    if (socket.isClosed) break
                    Log.e(TAG, "Accept error", e)
                }
            }
        } finally {
            synchronized(this) { if (serverSocket === socket) isRunning.set(false) }
        }
    }

    /**
     * Stops the proxy server and clears all registered streams.
     */
    @Synchronized
    fun stop() {
        isRunning.set(false)
        streams.clear()
        hlsPlaylists.clear()
        localFiles.clear()
        try {
            serverSocket?.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing server socket", e)
        }
        serverSocket = null
        Log.i(TAG, "Proxy stopped")
    }

    /**
     * Registers a YouTube stream URL and returns a local proxy URL
     * that can be sent to DLNA devices.
     *
     * @param realUrl The actual googlevideo.com stream URL
     * @param host This phone's address on the renderer's network
     * @param contentType MIME type (e.g., "video/mp4", "audio/mp4")
     * @param headers what the upstream request must carry, as for the client that minted [realUrl]
     * @return Local URL like "http://192.168.1.5:8080/s/abc123.mp4"
     */
    fun registerStream(
        realUrl: String,
        host: String,
        contentType: String = "video/mp4",
        headers: Map<String, String> = emptyMap(),
    ): String {
        if (!isRunning.get()) {
            Log.w(TAG, "Proxy not running, cannot register stream")
            return realUrl
        }

        val pathId =
            java.util.UUID
                .randomUUID()
                .toString()
                .take(8)
        val path = "/s/$pathId.${CastPlaylists.segmentFileExtension(contentType)}"

        val upstream = upstreamHeaders(realUrl, headers)
        val contentLength = probeContentLength(realUrl, upstream)

        streams[path] = StreamEntry(realUrl, contentType, contentLength, upstream)

        val proxyUrl = "http://$host:$localPort$path"
        Log.i(TAG, "Registered stream: $proxyUrl → ${realUrl.take(80)}...")
        return proxyUrl
    }

    /** Registers a song or download on this device (content:// or file://) and returns the URL a renderer fetches it at. */
    fun registerLocal(
        resolver: ContentResolver,
        uri: Uri,
        host: String,
        contentType: String,
    ): String {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(contentType) ?: CastPlaylists.segmentFileExtension(contentType)
        val path = "/l/${java.util.UUID.randomUUID().toString().take(8)}.$extension"
        localFiles[path] = LocalCastFile(resolver, uri, contentType)
        return "http://$host:$localPort$path"
    }

    // ── HLS Playlist Generation ───────────────────────────────────────────────

    /**
     * Registers multiple video quality variants + audio and generates an HLS
     * master playlist (.m3u8) that the DLNA renderer fetches.
     * @param host          This phone's address on the renderer's network
     * @param videoVariants List of video quality options (360p, 720p, 1080p, etc.)
     * @param audioUrl      Direct audio-only stream URL (googlevideo.com)
     * @param audioMime     MIME type of the audio stream
     * @param audioBitrate  Bitrate of the audio stream in bps
     * @param audioCodec    Codec string for audio (e.g., "mp4a.40.2")
     * @param durationSeconds Approximate duration of the video in seconds
     * @return Local URL to the generated master .m3u8 playlist
     */
    fun registerHlsCast(
        host: String,
        videoVariants: List<CastStreamVariant>,
        audioUrl: String,
        audioMime: String = "audio/mp4",
        audioBitrate: Int = 128_000,
        audioCodec: String = "mp4a.40.2",
        audioSegmentRanges: CastSegmentRanges? = null,
        durationSeconds: Long = 0,
    ): String {
        if (!isRunning.get() || videoVariants.isEmpty()) {
            Log.w(TAG, "Proxy not running or no variants, cannot register HLS")
            return videoVariants.firstOrNull()?.url ?: ""
        }

        val sessionId =
            java.util.UUID
                .randomUUID()
                .toString()
                .take(8)
        val durationSec = if (durationSeconds > 0) durationSeconds else 7200
        val targetDuration = durationSec + 1

        val proxyAudioUrl = registerStream(audioUrl, host, audioMime)
        val audioMediaPath = "/h/audio_$sessionId.m3u8"
        val audioMediaPlaylist =
            audioSegmentRanges?.let {
                CastPlaylists.buildSegmentedMediaPlaylist(http, upstreamHeaders(audioUrl), proxyAudioUrl, audioUrl, audioMime, it)
            }
                ?: CastPlaylists.buildMediaPlaylist(proxyAudioUrl, durationSec, targetDuration)
        hlsPlaylists[audioMediaPath] = audioMediaPlaylist

        val audioMediaUrl = "http://$host:$localPort$audioMediaPath"

        data class VariantEntry(
            val mediaUrl: String,
            val variant: CastStreamVariant,
            val proxyUrl: String,
        )

        val variantEntries =
            videoVariants.mapIndexed { index, variant ->
                val proxyVideoUrl = registerStream(variant.url, host, variant.mime)
                val videoMediaPath = "/h/v${variant.height}p_${sessionId}_$index.m3u8"
                val videoMediaPlaylist =
                    variant.segmentRanges?.let {
                        CastPlaylists.buildSegmentedMediaPlaylist(
                            http,
                            upstreamHeaders(variant.url),
                            proxyVideoUrl,
                            variant.url,
                            variant.mime,
                            it,
                        )
                    } ?: CastPlaylists.buildMediaPlaylist(proxyVideoUrl, durationSec, targetDuration)
                hlsPlaylists[videoMediaPath] = videoMediaPlaylist

                val videoMediaUrl = "http://$host:$localPort$videoMediaPath"
                VariantEntry(videoMediaUrl, variant, proxyVideoUrl)
            }

        val masterPlaylist =
            CastPlaylists.buildMasterPlaylist(
                variantEntries = variantEntries.map { Triple(it.mediaUrl, it.variant, it.proxyUrl) },
                audioMediaUrl = audioMediaUrl,
                audioBitrate = audioBitrate,
                audioCodec = audioCodec,
            )

        val masterPath = "/h/master_$sessionId.m3u8"
        hlsPlaylists[masterPath] = masterPlaylist

        val masterUrl = "http://$host:$localPort$masterPath"
        Log.i(
            TAG,
            "Registered HLS cast: $masterUrl " +
                "(${variantEntries.size} variants, audio=${audioBitrate / 1000}kbps)",
        )
        variantEntries.forEach { entry ->
            Log.d(
                TAG,
                "  Variant: ${entry.variant.width}x${entry.variant.height} " +
                    "${entry.variant.bitrate / 1000}kbps",
            )
        }

        return masterUrl
    }

    // ── Request Handling ──────────────────────────────────────────────────────

    /**
     * Handles an incoming HTTP request from a DLNA renderer.
     * Supports GET (with optional Range header) and HEAD.
     */
    private fun handleClient(clientSocket: Socket) {
        _activity.update { it.copy(open = it.open + 1, handled = it.handled + 1) }
        try {
            clientSocket.soTimeout = 30_000

            val input = clientSocket.getInputStream()
            val output = clientSocket.getOutputStream()

            val requestLine = ProxyHttp.readLine(input) ?: return
            val headers = mutableMapOf<String, String>()

            while (true) {
                val line = ProxyHttp.readLine(input) ?: break
                if (line.isEmpty()) break
                val colonIdx = line.indexOf(':')
                if (colonIdx > 0) {
                    headers[line.substring(0, colonIdx).trim().lowercase()] =
                        line.substring(colonIdx + 1).trim()
                }
            }

            Log.d(TAG, "Request: $requestLine")

            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                ProxyHttp.sendError(output, 400, "Bad Request")
                return
            }

            val method = parts[0].uppercase()
            // Renderers may append their own query parameters; the proxy keys purely on the path.
            val path = parts[1].substringBefore('?')

            // HLS playlist endpoint (/h/…)
            if (path.startsWith("/h/") && path.endsWith(".m3u8")) {
                val playlist = hlsPlaylists[path]
                if (playlist == null) {
                    Log.w(TAG, "Unknown HLS playlist path: $path")
                    ProxyHttp.sendError(output, 404, "Not Found")
                    return
                }
                when (method) {
                    "HEAD", "GET" -> ProxyHttp.servePlaylist(output, playlist, head = method == "HEAD")
                    else -> ProxyHttp.sendError(output, 405, "Method Not Allowed")
                }
                return
            }

            localFiles[path]?.let { file ->
                val served =
                    method in setOf("GET", "HEAD") && LocalCastSource.serve(file, output, headers["range"], head = method == "HEAD")
                if (!served) ProxyHttp.sendError(output, if (method in setOf("GET", "HEAD")) 404 else 405, "Not Served")
                return
            }

            // Direct stream proxy endpoint (/s/…)
            val streamEntry = streams[path]
            if (streamEntry == null) {
                Log.w(TAG, "Unknown path: $path")
                ProxyHttp.sendError(output, 404, "Not Found")
                return
            }

            when (method) {
                "HEAD" -> handleHead(output, streamEntry)
                "GET" -> handleGet(output, streamEntry, headers["range"])
                else -> ProxyHttp.sendError(output, 405, "Method Not Allowed")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Client handler error: ${e.message}")
        } finally {
            _activity.update { it.copy(open = it.open - 1) }
            try {
                clientSocket.close()
            } catch (_: Exception) {
            }
        }
    }

    // ── Direct stream proxy ───────────────────────────────────────────────────

    /**
     * Handles HEAD requests. DLNA renderers use this to probe
     * content type and length before starting playback.
     */
    private fun handleHead(
        output: OutputStream,
        entry: StreamEntry,
    ) {
        val headers =
            buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: ${entry.contentType}\r\n")
                if (entry.contentLength > 0) {
                    append("Content-Length: ${entry.contentLength}\r\n")
                }
                append("Accept-Ranges: bytes\r\n")
                append("Access-Control-Allow-Origin: *\r\n")
                append("Connection: close\r\n")
                append("\r\n")
            }
        output.write(headers.toByteArray())
        output.flush()
    }

    /**
     * Handles GET requests with optional Range support.
     * Fetches the content from YouTube and streams it to the DLNA renderer.
     */
    private fun handleGet(
        output: OutputStream,
        entry: StreamEntry,
        rangeHeader: String?,
    ) {
        try {
            val requestBuilder = Request.Builder().url(entry.realUrl)
            entry.headers.forEach { (name, value) -> requestBuilder.header(name, value) }

            if (rangeHeader != null) {
                requestBuilder.addHeader("Range", rangeHeader)
            }

            val response = http.newCall(requestBuilder.build()).execute()

            if (!response.isSuccessful && response.code != 206) {
                Log.e(TAG, "YouTube returned ${response.code} for ${entry.realUrl.take(80)}")
                ProxyHttp.sendError(output, response.code, "Upstream Error")
                response.close()
                return
            }

            val body =
                response.body ?: run {
                    ProxyHttp.sendError(output, 502, "No Body")
                    response.close()
                    return
                }

            val responseHeaders =
                buildString {
                    if (response.code == 206) {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        response.header("Content-Range")?.let {
                            append("Content-Range: $it\r\n")
                        }
                    } else {
                        append("HTTP/1.1 200 OK\r\n")
                    }

                    val contentType = response.header("Content-Type") ?: entry.contentType
                    append("Content-Type: $contentType\r\n")

                    val contentLength = response.header("Content-Length")
                    if (contentLength != null) {
                        append("Content-Length: $contentLength\r\n")
                    }

                    append("Accept-Ranges: bytes\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Connection: close\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    append("\r\n")
                }

            output.write(responseHeaders.toByteArray())
            output.flush()

            val buffer = ByteArray(BUFFER_SIZE)
            val inputStream = body.byteStream()
            var bytesWritten = 0L

            while (true) {
                val read = inputStream.read(buffer)
                if (read == -1) break
                try {
                    output.write(buffer, 0, read)
                    bytesWritten += read
                } catch (e: SocketException) {
                    Log.d(TAG, "Client disconnected after ${bytesWritten / 1024}KB")
                    break
                }
            }

            output.flush()
            response.close()
            Log.d(TAG, "Streamed ${bytesWritten / 1024}KB to renderer")
        } catch (e: Exception) {
            Log.e(TAG, "GET handler error: ${e.message}")
            try {
                ProxyHttp.sendError(output, 502, "Proxy Error")
            } catch (_: Exception) {
            }
        }
    }

    // ── Utility ───────────────────────────────────────────────────────────────

    /** Without headers of its own, a googlevideo URL is fetched as the client that minted it would. */
    private fun upstreamHeaders(
        url: String,
        given: Map<String, String> = emptyMap(),
    ): Map<String, String> = given.ifEmpty { GoogleVideoRequestPolicy.mediaHeaders(url, YouTubeHttpDataSource.DEFAULT_USER_AGENT) }

    private fun probeContentLength(
        url: String,
        headers: Map<String, String>,
    ): Long =
        try {
            val request =
                Request
                    .Builder()
                    .url(url)
                    .apply { headers.forEach { (name, value) -> header(name, value) } }
                    .head()
                    .build()
            val response = http.newCall(request).execute()
            val length = response.header("Content-Length")?.toLongOrNull() ?: -1
            response.close()
            length
        } catch (e: Exception) {
            Log.d(TAG, "Content length probe failed: ${e.message}")
            -1
        }
}

/** [open] requests in progress, and [handled] since the proxy was created. */
data class ProxyActivity(
    val open: Int = 0,
    val handled: Long = 0,
)
