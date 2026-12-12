package io.github.aedev.flow.data.recognition.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcmMixTest {
    @Test
    fun `stereo frames average to mono`() {
        assertThat(PcmMix.downmix(shortArrayOf(100, 300, -200, 200, 32767, 32767), 2).toList())
            .containsExactly(200.toShort(), 0.toShort(), 32767.toShort())
            .inOrder()
    }

    @Test
    fun `mono passes through`() {
        val mono = shortArrayOf(1, 2, 3)
        assertThat(PcmMix.downmix(mono, 1)).isSameInstanceAs(mono)
    }

    @Test
    fun `float output scales to 16-bit and clips`() {
        val buffer = ByteBuffer.allocate(12).order(ByteOrder.nativeOrder())
        buffer.asFloatBuffer().put(floatArrayOf(0f, 1f, -2f))
        assertThat(PcmMix.shortsOf(buffer, float = true).toList())
            .containsExactly(0.toShort(), Short.MAX_VALUE, (-Short.MAX_VALUE).toShort())
            .inOrder()
    }

    @Test
    fun `a long file is read from a third of the way in`() {
        assertThat(PcmMix.clipStartUs(durationUs = 180_000_000, windowUs = 12_000_000)).isEqualTo(60_000_000)
    }

    @Test
    fun `a clip never runs past the end of the file`() {
        assertThat(PcmMix.clipStartUs(durationUs = 15_000_000, windowUs = 12_000_000)).isEqualTo(3_000_000)
        assertThat(PcmMix.clipStartUs(durationUs = 8_000_000, windowUs = 12_000_000)).isEqualTo(0)
        assertThat(PcmMix.clipStartUs(durationUs = 0, windowUs = 12_000_000)).isEqualTo(0)
    }
}
