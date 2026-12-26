package io.github.aedev.flow.data.recognition.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Turns a decoder's interleaved output into the mono 16-bit samples the fingerprint takes. */
internal object PcmMix {
    /** Averages each frame of interleaved 16-bit [samples] across its [channels]. */
    fun downmix(
        samples: ShortArray,
        channels: Int,
    ): ShortArray {
        if (channels <= 1) return samples
        val frames = samples.size / channels
        return ShortArray(frames) { frame ->
            var sum = 0
            for (channel in 0 until channels) sum += samples[frame * channels + channel]
            (sum / channels).toShort()
        }
    }

    fun shortsOf(
        buffer: ByteBuffer,
        float: Boolean,
    ): ShortArray {
        val ordered = buffer.order(ByteOrder.nativeOrder())
        return if (float) {
            val floats = ordered.asFloatBuffer()
            ShortArray(floats.remaining()) { (floats.get().coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort() }
        } else {
            val shorts = ordered.asShortBuffer()
            ShortArray(shorts.remaining()).also { shorts.get(it) }
        }
    }

    fun bytesOf(samples: ShortArray): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        ByteBuffer
            .wrap(bytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .put(samples)
        return bytes
    }

    /**
     * Where to start reading a clip of [windowUs] from a file [durationUs] long: a third of the way in,
     * past an intro or a video's talking, but never so late that the clip runs out.
     */
    fun clipStartUs(
        durationUs: Long,
        windowUs: Long,
    ): Long = if (durationUs <= windowUs) 0L else minOf(durationUs / 3, durationUs - windowUs)
}
