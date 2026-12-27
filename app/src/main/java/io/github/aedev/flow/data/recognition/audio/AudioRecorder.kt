package io.github.aedev.flow.data.recognition.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlin.math.sqrt

// Music recognizer is built based on Metrolist's implementation, view https://github.com/MetrolistGroup/Metrolist

/** Captures mono 16-bit PCM from the microphone for fingerprinting. */
object AudioRecorder {
    const val RECORDING_SAMPLE_RATE = 44100
    private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    const val RECORDING_DURATION_MS = 12000L

    /** Bytes of PCM the microphone delivers each second. */
    const val BYTES_PER_SECOND = RECORDING_SAMPLE_RATE * 2
    private const val LEVEL_INTERVAL_MS = 100L
    private const val LEVEL_SMOOTHING = 0.6f

    private val _level = MutableStateFlow(0f)

    /** The microphone's loudness while recording, 0 to 1, smoothed and updated about ten times a second. */
    val level: StateFlow<Float> = _level.asStateFlow()

    /**
     * The microphone's audio as it is read, for up to [durationMs], ending early when the collector
     * stops. Reading runs on the IO dispatcher, buffered, so a slow collector never stalls the
     * microphone.
     */
    @SuppressLint("MissingPermission")
    fun stream(durationMs: Long = RECORDING_DURATION_MS): Flow<ByteArray> =
        flow {
            val bufferSize = AudioRecord.getMinBufferSize(RECORDING_SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
            require(bufferSize > 0) { "Microphone is unavailable on this device" }

            val audioRecord =
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    RECORDING_SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize,
                )
            check(audioRecord.state == AudioRecord.STATE_INITIALIZED) { "Failed to initialize the microphone" }

            val buffer = ByteArray(bufferSize)
            val startTime = System.currentTimeMillis()
            var lastLevelAt = 0L
            try {
                audioRecord.startRecording()
                while (System.currentTimeMillis() - startTime < durationMs) {
                    currentCoroutineContext().ensureActive()
                    val bytesRead = audioRecord.read(buffer, 0, bufferSize)
                    if (bytesRead > 0) {
                        val now = System.currentTimeMillis()
                        if (now - lastLevelAt >= LEVEL_INTERVAL_MS) {
                            lastLevelAt = now
                            _level.value = _level.value * LEVEL_SMOOTHING + pcm16Level(buffer, bytesRead) * (1f - LEVEL_SMOOTHING)
                        }
                        emit(buffer.copyOf(bytesRead))
                    }
                }
            } finally {
                audioRecord.stop()
                audioRecord.release()
                _level.value = 0f
            }
        }.flowOn(Dispatchers.IO)
}

/**
 * Loudness of the first [length] bytes of little-endian 16-bit PCM, 0 to 1. The RMS is square-rooted
 * once more so ordinary room levels, which sit far below full scale, still move the meter.
 */
internal fun pcm16Level(
    pcm: ByteArray,
    length: Int,
): Float {
    val samples = length / 2
    if (samples == 0) return 0f
    var sum = 0.0
    for (i in 0 until samples) {
        val sample = (pcm[2 * i].toInt() and 0xFF) or (pcm[2 * i + 1].toInt() shl 8)
        sum += sample.toDouble() * sample
    }
    val rms = sqrt(sum / samples) / Short.MAX_VALUE
    return sqrt(rms).toFloat().coerceIn(0f, 1f)
}
