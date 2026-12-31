package io.github.aedev.flow.player.audio

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import com.google.common.collect.ImmutableList
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.player.audio.eq.EqualizerAudioProcessor
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.sin

class PlayerAudioProcessorChainTest {
    private val format = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)

    @Test
    fun `a drain after a pitch change always ends`() {
        val stuck = mutableListOf<Pair<Int, Int>>()
        for (semitones in -1 downTo -12) {
            for (buffers in 1..60) {
                val chain = PlayerAudioProcessorChain(EqualizerAudioProcessor())
                chain.applyPlaybackParameters(PlaybackParameters(1f, pitch(semitones)))
                val pipeline = pipeline(chain.audioProcessors.toList())
                feed(pipeline, buffers)
                if (drain(pipeline) == null) stuck += semitones to buffers
            }
        }

        assertThat(stuck).isEmpty()
    }

    @Test
    fun `bare Sonic still repeats end of stream, so the wrapper is still needed`() {
        var stuck = 0
        for (buffers in 1..60) {
            val sonic = SonicAudioProcessor().apply { setPitch(pitch(-8)) }
            val pipeline = pipeline(listOf(EqualizerAudioProcessor(), sonic))
            feed(pipeline, buffers)
            if (drain(pipeline) == null) stuck++
        }

        assertThat(stuck).isGreaterThan(0)
    }

    @Test
    fun `speed and pitch still reach Sonic`() {
        val chain = PlayerAudioProcessorChain(EqualizerAudioProcessor())
        chain.applyPlaybackParameters(PlaybackParameters(1.25f, pitch(-10)))
        val pipeline = pipeline(chain.audioProcessors.toList())
        val fed = feed(pipeline, 40)
        val drained = drain(pipeline)

        assertThat(drained).isNotNull()
        assertThat((fed + drained!!).toDouble()).isWithin(BUFFER_BYTES.toDouble()).of(INPUT_BYTES * 40 / 1.25)
    }

    @Test
    fun `a flush lets the next stream end too`() {
        val chain = PlayerAudioProcessorChain(EqualizerAudioProcessor())
        chain.applyPlaybackParameters(PlaybackParameters(1f, pitch(-12)))
        val pipeline = pipeline(chain.audioProcessors.toList())
        feed(pipeline, 7)
        assertThat(drain(pipeline)).isNotNull()

        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        feed(pipeline, 13)

        assertThat(drain(pipeline)).isNotNull()
    }

    private fun pitch(semitones: Int) = 2.0.pow(semitones / 12.0).toFloat()

    private fun pipeline(processors: List<AudioProcessor>) =
        AudioProcessingPipeline(ImmutableList.copyOf(processors)).apply {
            configure(format)
            flush(AudioProcessor.StreamMetadata.DEFAULT)
        }

    /** Feeds [buffers] buffers of a sine and returns the bytes that came out meanwhile. */
    private fun feed(
        pipeline: AudioProcessingPipeline,
        buffers: Int,
    ): Long {
        var out = 0L
        var phase = 0
        repeat(buffers) {
            val input = ByteBuffer.allocateDirect(INPUT_BYTES).order(ByteOrder.nativeOrder())
            repeat(INPUT_BYTES / 4) {
                val sample = (8_000 * sin(0.0577 * phase++)).toInt().toShort()
                input.putShort(sample).putShort(sample)
            }
            input.flip()
            while (input.hasRemaining()) {
                pipeline.queueInput(input)
                out += consume(pipeline)
            }
        }
        return out
    }

    /** Ends the stream and returns the bytes drained, or null if it had not ended after many reads. */
    private fun drain(pipeline: AudioProcessingPipeline): Long? {
        pipeline.queueEndOfStream()
        var out = 0L
        repeat(MAX_DRAIN_READS) {
            if (pipeline.isEnded) return out
            val output = pipeline.output
            out += output.remaining()
            output.position(output.limit())
        }
        return if (pipeline.isEnded) out else null
    }

    private fun consume(pipeline: AudioProcessingPipeline): Long {
        var bytes = 0L
        while (true) {
            val output = pipeline.output
            if (!output.hasRemaining()) return bytes
            bytes += output.remaining()
            output.position(output.limit())
        }
    }

    private companion object {
        const val INPUT_BYTES = 3_840
        const val BUFFER_BYTES = 4 * INPUT_BYTES
        const val MAX_DRAIN_READS = 2_000
    }
}
