package io.github.aedev.flow.data.recognition.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Decodes a clip of the first audio track in an audio or video file into mono 16-bit PCM, with the
 * platform's extractor and codecs, for recognizing a song from a file instead of the microphone.
 */
object AudioFileDecoder {
    private const val CLIP_US = 12_000_000L
    private const val TIMEOUT_US = 10_000L

    suspend fun decode(
        context: Context,
        uri: Uri,
    ): DecodedAudio =
        withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                val track =
                    (0 until extractor.trackCount).firstOrNull { index ->
                        extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                    } ?: throw IOException("No audio track")
                extractor.selectTrack(track)
                val format = extractor.getTrackFormat(track)
                val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                val startUs = PcmMix.clipStartUs(durationUs, CLIP_US)
                if (startUs > 0) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
                try {
                    codec.configure(format, null, null, 0)
                    codec.start()
                    decodeClip(extractor, codec, format, startUs)
                } finally {
                    codec.release()
                }
            } finally {
                extractor.release()
            }
        }

    private suspend fun decodeClip(
        extractor: MediaExtractor,
        codec: MediaCodec,
        inputFormat: MediaFormat,
        startUs: Long,
    ): DecodedAudio {
        val pcm = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var float = false
        var inputDone = false
        var firstUs = -1L
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!inputDone) {
                val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                if (inIndex >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(inIndex)!!, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val out = codec.outputFormat
                    sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }

                outIndex >= 0 -> {
                    val buffer = codec.getOutputBuffer(outIndex)
                    // A seek lands on the sync frame before the clip; frames before it are dropped.
                    if (buffer != null && info.size > 0 && info.presentationTimeUs >= startUs) {
                        if (firstUs < 0) firstUs = info.presentationTimeUs
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        pcm.write(PcmMix.bytesOf(PcmMix.downmix(PcmMix.shortsOf(buffer.slice(), float), channels)))
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    val clipDone = firstUs >= 0 && info.presentationTimeUs - firstUs >= CLIP_US
                    if (clipDone || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        }
        val data = pcm.toByteArray()
        if (data.isEmpty()) throw IOException("No audio decoded")
        return DecodedAudio(data = data, channelCount = 1, sampleRate = sampleRate, pcmEncoding = AudioFormat.ENCODING_PCM_16BIT)
    }
}
