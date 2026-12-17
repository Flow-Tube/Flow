package io.github.aedev.flow.player.dlna

import android.content.Context
import android.util.Log
import io.github.aedev.flow.player.stream.model.AudioStream
import io.github.aedev.flow.player.stream.model.VideoStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * DLNA/UPnP casting engine — zero Google Play Services dependencies.
 *
 * ## Protocol overview
 *  1. **SSDP discovery** — sends an M-SEARCH UDP multicast to 239.255.255.250:1900 and
 *     listens for UPnP AVTransport services.
 *  2. **Device description** — fetches the device description XML over HTTP and locates
 *     the control URL for the `urn:schemas-upnp-org:service:AVTransport:1` service.
 *  3. **SOAP control** — sends SetAVTransportURI, Play, Pause, and Stop actions to the
 *     control URL; no external library required.
 *
 * All network calls are made on [Dispatchers.IO]; state is exposed as [StateFlow]s so
 * Compose can collect them directly.
 */
object DlnaCastManager {
    private const val TAG = "DlnaCastManager"
    private const val STOP_TIMEOUT_MS = 5_000L
    private const val SEGMENTED_START_TIMEOUT_MS = 10_000L

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val http =
        OkHttpClient
            .Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

    private val _devices = MutableStateFlow<List<DlnaDevice>>(emptyList())
    val devices: StateFlow<List<DlnaDevice>> = _devices.asStateFlow()

    private val _currentDevice = MutableStateFlow<DlnaDevice?>(null)
    val currentDevice: StateFlow<DlnaDevice?> = _currentDevice.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    val isCasting: Boolean get() = _currentDevice.value != null

    private var discoveryJob: Job? = null
    private val discovery = SsdpDiscovery(http, scope)
    internal val transport = DlnaTransport(http)

    private val proxy = StreamProxyServer.getInstance()

    private val _castsSong = MutableStateFlow(false)

    /** Whether the current cast is the music queue's song, which [DlnaMusicDriver] follows itself. */
    val castsSong: StateFlow<Boolean> = _castsSong.asStateFlow()

    // In memory only: the first cast to a renderer after an app start probes the ladder again.
    private val failedCastModes = ConcurrentHashMap<String, MutableSet<CastMode>>()
    private var castJob: Job? = null

    // ── Discovery ──────────────────────────────────────────────────────────────

    /** Searches the network with [SsdpDiscovery] and lists each renderer once it is resolved. */
    fun startDiscovery(context: Context) {
        discoveryJob?.cancel()
        _devices.value = emptyList()

        // Start the proxy server when discovery begins
        proxy.start()

        discoveryJob =
            scope.launch {
                _isDiscovering.value = true
                try {
                    discovery.discover(context, ::addResolvedDevice)
                } finally {
                    _isDiscovering.value = false
                }
            }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _isDiscovering.value = false
    }

    private fun addResolvedDevice(resolved: DlnaDevice) {
        val current = _devices.value.toMutableList()
        val idx = current.indexOfFirst { it.usn.substringBefore("::") == resolved.usn.substringBefore("::") }
        if (idx >= 0) current[idx] = resolved else current.add(resolved)
        _devices.value = current
    }

    // ── Control ────────────────────────────────────────────────────────────────

    /**
     * Casts video to a DLNA renderer.
     *
     * YouTube's googlevideo.com URLs are IP-locked and session-bound.
     * DLNA renderers can't fetch them directly (403 Forbidden).
     * The proxy runs on the phone and relays the stream, so the renderer
     * connects to the phone instead of YouTube.
     *
     * Tries each [CastMode] in order, skipping those a renderer already failed. The muxed mode falls
     * back to [currentPlayerUrl].
     *
     * @param currentPlayerUrl the currently-playing media URI, supplied by the caller so this
     *   manager stays decoupled from the player engine; used as a last-resort fallback.
     * @return false when the video has no stream a renderer can be sent, so nothing is cast.
     */
    fun castStreamInfo(
        device: DlnaDevice,
        title: String,
        currentPlayerUrl: String?,
        videoOnlyStreams: List<VideoStream>,
        audioStreams: List<AudioStream>,
        muxedStreams: List<VideoStream>,
        durationSeconds: Long,
    ): Boolean {
        val choice = CastStreamChoice.of(videoOnlyStreams, audioStreams, muxedStreams, currentPlayerUrl)
        val modes = choice.modes(withAv1 = true)
        val deviceKey = device.usn.substringBefore("::")
        // A mode is skipped only once it failed on this renderer, never because a video lacked it.
        val ladder = (modes - failedCastModes[deviceKey].orEmpty()).ifEmpty { modes }
        if (ladder.isEmpty()) return false

        castJob?.cancel()
        _castsSong.value = false
        castJob =
            scope.launch {
                val host = castHost(device)
                for (mode in ladder) {
                    val segmented = mode == CastMode.SEGMENTED_AV1 || mode == CastMode.SEGMENTED
                    // A video that can't be registered says nothing about the renderer, so it isn't remembered.
                    val (castUrl, contentType) =
                        try {
                            proxy.registerCast(choice, mode, host, durationSeconds)
                        } catch (e: Exception) {
                            Log.e(TAG, "Cast $mode registration failed: ${e.message}")
                            continue
                        }
                    Log.i(TAG, "Casting $mode: $castUrl")
                    // Registration blocks, so a newer cast or stop() may have cancelled this one meanwhile.
                    ensureActive()
                    try {
                        startCast(device, CastItem(title), castUrl, contentType)
                        if (!segmented || awaitPlaying(device)) return@launch
                        Log.w(TAG, "Renderer did not start $mode within ${SEGMENTED_START_TIMEOUT_MS}ms, falling back")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Cast $mode failed: ${e.message}")
                    }
                    failedCastModes.getOrPut(deviceKey) { ConcurrentHashMap.newKeySet() } += mode
                }
                _currentDevice.value = null
            }
        return true
    }

    /**
     * Plays one song of the music queue on [device]. [DlnaMusicDriver] asks the renderer for its
     * state when it needs to.
     */
    internal suspend fun castSong(
        device: DlnaDevice,
        url: String,
        contentType: String,
        item: CastItem,
    ) {
        castJob?.cancel()
        _castsSong.value = true
        withContext(Dispatchers.IO) { startCast(device, item, url, contentType) }
    }

    /** The renderer's transport state and position, or null when it didn't answer. */
    internal fun status(device: DlnaDevice): CastStatus? {
        val state = transport.state(device) ?: return null
        val position = runCatching { transport.position(device) }.getOrNull()
        return CastStatus(state, position?.position?.times(1000), position?.duration?.times(1000))
    }

    internal fun hostFor(device: DlnaDevice): String = castHost(device)

    /** The address the renderer can reach this phone on, for the stream URLs it is handed. */
    private fun castHost(device: DlnaDevice): String =
        CastNetwork.advertisedHostFor(
            rendererIp = runCatching { URL(device.location).host }.getOrNull(),
            addresses = CastNetwork.localAddresses(),
            answeredOn = device.localHost,
        ) ?: "127.0.0.1"

    private suspend fun startCast(
        device: DlnaDevice,
        item: CastItem,
        castUrl: String,
        contentType: String,
    ) {
        // Renderers still holding a previous session reject SetAVTransportURI with UPnP 701.
        runCatching { transport.stop(device) }
        // Some only finish stopping after answering, and still reject the URI until then.
        withTimeoutOrNull(STOP_TIMEOUT_MS) {
            while (transport.state(device).let { it != null && it != "STOPPED" && it != "NO_MEDIA_PRESENT" }) delay(500)
        }
        transport.setUri(device, castUrl, CastXml.didlLite(castUrl, item, contentType))
        delay(500)
        // Renderers that buffer before answering can time Play out and still start playback.
        runCatching { transport.play(device) }.onFailure { Log.w(TAG, "Play failed: ${it.message}") }
        _currentDevice.value = device
    }

    private suspend fun awaitPlaying(device: DlnaDevice): Boolean =
        withTimeoutOrNull(SEGMENTED_START_TIMEOUT_MS) {
            while (transport.state(device) != "PLAYING") delay(1_000)
            true
        } ?: false

    fun stop() {
        castJob?.cancel()
        val device = _currentDevice.value ?: return
        scope.launch {
            try {
                transport.stop(device)
            } catch (e: Exception) {
                Log.e(TAG, "stop failed: ${e.message}")
            } finally {
                _castsSong.value = false
                _currentDevice.value = null
            }
        }
    }

    /**
     * Stops playback and fully shuts down the proxy server.
     * Call this when the user explicitly disconnects from the device.
     */
    fun disconnect() {
        stop()
        proxy.stop()
    }

    fun pause() {
        val device = _currentDevice.value ?: return
        scope.launch {
            try {
                transport.pause(device)
            } catch (e: Exception) {
                Log.e(TAG, "pause failed: ${e.message}")
            }
        }
    }

    fun seekTo(
        device: DlnaDevice,
        positionSeconds: Long,
    ) {
        scope.launch {
            try {
                transport.seek(device, positionSeconds)
            } catch (e: Exception) {
                Log.e(TAG, "seekTo failed: ${e.message}")
            }
        }
    }
}
