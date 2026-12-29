package io.github.aedev.flow.player.renderer

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.VideoDelayPreferences
import io.github.aedev.flow.data.local.VideoDelaySettings
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/** One live slider preview and one device listener across the video player and the Shorts pool. */
@Singleton
internal class VideoDelay
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @ApplicationScope private val scope: CoroutineScope,
        preferences: VideoDelayPreferences,
    ) {
        private val previewMs = MutableStateFlow<Int?>(null)
        private val requested =
            combine(preferences.timing, previewMs) { saved, preview ->
                if (preview == null) saved else saved.copy(milliseconds = preview)
            }.stateIn(scope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), VideoDelaySettings())
        private val effective =
            effectiveVideoDelay(requested, bluetoothAudioConnected(context))
                .stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), 0)

        fun preview(milliseconds: Int?) {
            previewMs.value = milliseconds
        }

        fun finishPreview(milliseconds: Int) {
            previewMs.compareAndSet(milliseconds, null)
        }

        fun observe(onChange: (Int) -> Unit) = effective.onEach(onChange).launchIn(scope)
    }

@OptIn(ExperimentalCoroutinesApi::class)
internal fun effectiveVideoDelay(
    requested: StateFlow<VideoDelaySettings>,
    bluetoothConnected: Flow<Boolean>,
): Flow<Int> {
    val connected =
        requested
            .map { it.bluetoothOnly && it.milliseconds != 0 }
            .distinctUntilChanged()
            .flatMapLatest { watch -> if (watch) bluetoothConnected else flowOf(false) }
    return combine(requested, connected) { settings, bluetooth ->
        if (settings.bluetoothOnly && !bluetooth) 0 else settings.milliseconds
    }.distinctUntilChanged()
}

private fun bluetoothAudioConnected(context: Context): Flow<Boolean> =
    callbackFlow {
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio == null) {
            Log.w("VideoDelay", "No audio service; Bluetooth-only video delay is inactive")
            trySend(false)
            close()
            return@callbackFlow
        }

        fun refresh() {
            val outputs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            trySend(outputs.any { isBluetoothAudioOutput(it.type) })
        }

        val callback =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
            }
        audio.registerAudioDeviceCallback(callback, null)
        try {
            refresh()
            awaitClose()
        } finally {
            audio.unregisterAudioDeviceCallback(callback)
        }
    }.distinctUntilChanged()

private fun isBluetoothAudioOutput(type: Int): Boolean =
    when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        -> true

        else -> false
    }

@androidx.annotation.OptIn(UnstableApi::class)
internal fun videoRenderPositionUs(
    positionUs: Long,
    delayMs: Int,
    speed: Float,
): Long {
    if (delayMs == 0 || positionUs < 0 || speed <= 0f || !speed.isFinite()) return positionUs
    // Media3 divides the frame-to-position difference by playback speed before scheduling the frame.
    val offsetUs = Util.getMediaDurationForPlayoutDuration(Util.msToUs(delayMs.toLong()), speed)
    return Util.subtractWithOverflowDefault(positionUs, offsetUs, positionUs).coerceAtLeast(0L)
}
