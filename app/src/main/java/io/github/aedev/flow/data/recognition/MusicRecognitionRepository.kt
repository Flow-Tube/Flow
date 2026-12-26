package io.github.aedev.flow.data.recognition

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.recognition.audio.AudioFileDecoder
import io.github.aedev.flow.data.recognition.audio.AudioRecorder
import io.github.aedev.flow.data.recognition.audio.AudioResampler
import io.github.aedev.flow.data.recognition.audio.DecodedAudio
import io.github.aedev.flow.data.recognition.shazam.ShazamClient
import io.github.aedev.flow.data.recognition.signature.VibraSignature
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.measureTimedValue

// Music recognizer is built based on Metrolist's implementation, view https://github.com/MetrolistGroup/Metrolist

/**
 * Orchestrates one recognition: listen → resample → fingerprint → query Shazam, trying early clips
 * while still listening (see [recognizeWhileListening]). Owns the shared [status] so the screen
 * reflects progress in real time.
 */
@Singleton
class MusicRecognitionRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val shazamClient: ShazamClient,
    ) {
        private val _status = MutableStateFlow<RecognitionStatus>(RecognitionStatus.Ready)
        val status: StateFlow<RecognitionStatus> = _status.asStateFlow()

        /** The microphone's loudness while listening, 0 to 1. */
        val micLevel: StateFlow<Float> = AudioRecorder.level

        fun hasRecordPermission(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        fun reset() {
            _status.value = RecognitionStatus.Ready
        }

        suspend fun recognize(): RecognitionStatus =
            withContext(Dispatchers.IO) {
                if (!hasRecordPermission()) {
                    return@withContext RecognitionStatus
                        .Error("Microphone access is needed to recognize music.")
                        .also { _status.value = it }
                }

                _status.value = RecognitionStatus.Listening
                try {
                    val outcome =
                        recognizeWhileListening(
                            chunks = AudioRecorder.stream(),
                            bytesPerSecond = AudioRecorder.BYTES_PER_SECOND,
                            onListeningDone = { _status.value = RecognitionStatus.Processing },
                        ) { pcm ->
                            tryMatch(
                                DecodedAudio(
                                    data = pcm,
                                    channelCount = 1,
                                    sampleRate = AudioRecorder.RECORDING_SAMPLE_RATE,
                                    pcmEncoding = AudioRecorder.AUDIO_FORMAT,
                                ),
                            )
                        }
                    publish(outcome)
                } catch (ce: CancellationException) {
                    _status.value = RecognitionStatus.Ready
                    throw ce
                } catch (e: Exception) {
                    fail(e.message ?: "Recognition failed. Try again.")
                }
            }

        /** Recognizes the song in an audio or video file the user picked, instead of listening. */
        suspend fun recognizeFile(uri: Uri): RecognitionStatus =
            withContext(Dispatchers.IO) {
                _status.value = RecognitionStatus.Processing
                try {
                    val decoded =
                        try {
                            AudioFileDecoder.decode(context, uri)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            return@withContext fail(context.getString(R.string.recognition_file_unreadable))
                        }
                    publish(tryMatch(decoded))
                } catch (ce: CancellationException) {
                    _status.value = RecognitionStatus.Ready
                    throw ce
                } catch (e: Exception) {
                    fail(e.message ?: "Recognition failed. Try again.")
                }
            }

        private suspend fun tryMatch(decoded: DecodedAudio): TryOutcome {
            val resampled =
                AudioResampler
                    .resample(decoded, VibraSignature.REQUIRED_SAMPLE_RATE)
                    .getOrElse { return TryOutcome.Failed(Exception("Failed to process audio.")) }

            require(
                resampled.channelCount == 1 &&
                    resampled.sampleRate == VibraSignature.REQUIRED_SAMPLE_RATE &&
                    resampled.pcmEncoding == AudioFormat.ENCODING_PCM_16BIT &&
                    ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN &&
                    resampled.data.isNotEmpty() && resampled.data.size % 2 == 0,
            ) { "Invalid audio format for fingerprint generation" }

            val signature = VibraSignature.fromI16(resampled.data)
            val sampleDurationMs = (resampled.data.size / 2) * 1000L / VibraSignature.REQUIRED_SAMPLE_RATE

            val (outcome, took) =
                measureTimedValue {
                    shazamClient.recognize(signature, sampleDurationMs).fold(
                        onSuccess = { TryOutcome.Match(it) },
                        onFailure = { error ->
                            if (error is CancellationException) throw error
                            if (error.message?.contains("No match", ignoreCase = true) == true) {
                                TryOutcome.NoMatch
                            } else {
                                TryOutcome.Failed(error)
                            }
                        },
                    )
                }
            Log.d(TAG, "Try with ${sampleDurationMs / 1000} s of audio: ${outcome::class.simpleName} in ${took.inWholeMilliseconds} ms")
            return outcome
        }

        private fun publish(outcome: TryOutcome): RecognitionStatus =
            when (outcome) {
                is TryOutcome.Match -> RecognitionStatus.Success(outcome.result)
                TryOutcome.NoMatch -> RecognitionStatus.NoMatch("No match found. Try again with clearer audio.")
                is TryOutcome.Failed -> RecognitionStatus.Error(mapError(outcome.error.message ?: "Unknown error"))
            }.also { _status.value = it }

        private fun fail(message: String): RecognitionStatus = RecognitionStatus.Error(message).also { _status.value = it }

        private fun mapError(message: String): String =
            when {
                message.contains("Too many requests", ignoreCase = true) -> {
                    "Recognition is busy. Try again in a moment."
                }

                message.contains("timeout", ignoreCase = true) || message.contains("Unable to resolve host", ignoreCase = true) -> {
                    "Recognition needs an internet connection."
                }

                else -> {
                    message
                }
            }

        private companion object {
            const val TAG = "MusicRecognition"
        }
    }
