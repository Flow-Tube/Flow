package io.github.aedev.flow.player.crossfade

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Keeps the platform watch of [CrossfadePlatformTrace] open while a crossfade tail exists and for
 * [LINGER_MS] after it is released, so the lines cover the moment the tail goes away and nothing is
 * registered between crossfades.
 */
internal class CrossfadePlatformWindow(
    private val open: () -> () -> Unit,
    private val postDelayed: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
) {
    private var close: (() -> Unit)? = null
    private val stopStep = Runnable { stop() }

    val isOpen: Boolean get() = close != null

    fun start() {
        cancel(stopStep)
        if (close == null) close = open()
    }

    fun stopLater() {
        if (close == null) return
        cancel(stopStep)
        postDelayed(stopStep, LINGER_MS)
    }

    fun stop() {
        cancel(stopStep)
        close?.invoke()
        close = null
    }

    companion object {
        const val LINGER_MS = 2_000L
    }
}

/** One of Flow's players as Android reports it: its player id, state and output device. */
internal data class PlatformPlayer(
    val id: String,
    val state: String,
    val device: String?,
)

/**
 * What Android itself does with Flow's sound around a crossfade's hand-over (#2450). The players' own
 * events showed nothing at a drop the user heard, so these lines show whether the phone re-routed or
 * re-mixed Flow's output at that moment: each change in Flow's active players, and each output device
 * added or removed.
 */
internal object CrossfadePlatformTrace {
    private val PLAYER_ID = Regex("""piid:(\d+)""")
    private val PLAYER_STATE = Regex("""state:(\w+)""")

    fun window(context: Context): CrossfadePlatformWindow {
        val handler = Handler(Looper.getMainLooper())
        val appContext = context.applicationContext
        return CrossfadePlatformWindow(
            open = { watch(appContext, handler) },
            postDelayed = { step, delayMs -> handler.postDelayed(step, delayMs) },
            cancel = handler::removeCallbacks,
        )
    }

    /** The player id and state are read from the platform's own description, the only public place that names them. */
    fun player(
        description: String,
        device: String?,
    ): PlatformPlayer =
        PlatformPlayer(
            id = PLAYER_ID.find(description)?.groupValues?.get(1) ?: "?",
            state = PLAYER_STATE.find(description)?.groupValues?.get(1) ?: "?",
            device = device,
        )

    fun playersLine(players: List<PlatformPlayer>): String =
        "players=${players.size}" +
            players.sortedBy { it.id }.joinToString("") { player ->
                " [p=${player.id} ${player.state}${player.device?.let { " dev=$it" }.orEmpty()}]"
            }

    fun routeLine(
        change: String,
        devices: List<String>,
    ): String = "route $change=${devices.joinToString(",")}"

    fun deviceName(
        type: Int,
        id: Int,
    ): String = "${typeName(type)}#$id"

    private fun typeName(type: Int): String =
        when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired_headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired_headphones"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "bt_sco"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "bt_a2dp"
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "usb"
            AudioDeviceInfo.TYPE_HEARING_AID -> "hearing_aid"
            AudioDeviceInfo.TYPE_BLE_HEADSET -> "ble_headset"
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> "ble_speaker"
            else -> "type$type"
        }

    private fun watch(
        context: Context,
        handler: Handler,
    ): () -> Unit {
        val audio = context.getSystemService(AudioManager::class.java) ?: return {}
        var lastPlayers: String? = null

        fun logPlayers(configs: List<AudioPlaybackConfiguration>) {
            val line = playersLine(configs.map(::playerOf))
            if (line == lastPlayers) return
            lastPlayers = line
            CrossfadeTrace.log("platform", line)
        }

        val playback =
            object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = logPlayers(configs)
            }
        // Registering reports every connected device as added; only devices that come or go later count.
        val known = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapTo(HashSet()) { it.id }
        val devices =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    val fresh = addedDevices.filter { it.isSink && known.add(it.id) }
                    if (fresh.isNotEmpty()) CrossfadeTrace.log("platform", routeLine("added", fresh.map(::nameOf)))
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    val gone = removedDevices.filter { it.isSink && known.remove(it.id) }
                    if (gone.isNotEmpty()) CrossfadeTrace.log("platform", routeLine("removed", gone.map(::nameOf)))
                }
            }
        logPlayers(audio.activePlaybackConfigurations)
        audio.registerAudioPlaybackCallback(playback, handler)
        audio.registerAudioDeviceCallback(devices, handler)
        return {
            audio.unregisterAudioPlaybackCallback(playback)
            audio.unregisterAudioDeviceCallback(devices)
        }
    }

    private fun nameOf(device: AudioDeviceInfo) = deviceName(device.type, device.id)

    @Suppress("DEPRECATION")
    private fun playerOf(config: AudioPlaybackConfiguration): PlatformPlayer {
        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) config.audioDeviceInfo?.let(::nameOf) else null
        return player(config.toString(), device)
    }
}
