package io.github.aedev.flow.data.recognition.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class Pcm16LevelTest {
    private fun pcm(vararg samples: Int): ByteArray =
        ByteArray(samples.size * 2).also { bytes ->
            samples.forEachIndexed { i, sample ->
                bytes[2 * i] = (sample and 0xFF).toByte()
                bytes[2 * i + 1] = (sample shr 8).toByte()
            }
        }

    @Test
    fun `silence is zero`() {
        assertThat(pcm16Level(pcm(0, 0, 0, 0), 8)).isEqualTo(0f)
    }

    @Test
    fun `full scale is one`() {
        assertThat(pcm16Level(pcm(Short.MAX_VALUE.toInt(), -Short.MAX_VALUE.toInt()), 4)).isWithin(1e-4f).of(1f)
    }

    @Test
    fun `quiet audio still registers`() {
        val level = pcm16Level(pcm(1000, -1000, 1000, -1000), 8)

        assertThat(level).isGreaterThan(0.1f)
        assertThat(level).isLessThan(0.5f)
    }

    @Test
    fun `only the bytes read count`() {
        assertThat(pcm16Level(pcm(0, 0, Short.MAX_VALUE.toInt()), 4)).isEqualTo(0f)
        assertThat(pcm16Level(pcm(1000), 1)).isEqualTo(0f)
    }
}
