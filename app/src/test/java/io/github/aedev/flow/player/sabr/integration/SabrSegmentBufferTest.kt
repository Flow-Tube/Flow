package io.github.aedev.flow.player.sabr.integration

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SabrSegmentBufferTest {
    @Test
    fun `queued bytes rise on append and fall as segments are read or cleared`() {
        val before = SabrSegmentBuffer.queuedBytes()
        val buffer = SabrSegmentBuffer()

        buffer.appendSegment(ByteArray(1_000))
        buffer.appendSegment(ByteArray(500))
        assertThat(SabrSegmentBuffer.queuedBytes() - before).isEqualTo(1_500)

        buffer.read(ByteArray(1_000), 0, 1_000)
        assertThat(SabrSegmentBuffer.queuedBytes() - before).isEqualTo(500)

        buffer.close()
        assertThat(SabrSegmentBuffer.queuedBytes() - before).isEqualTo(0)
    }

    @Test
    fun `a reset buffer holds nothing`() {
        val before = SabrSegmentBuffer.queuedBytes()
        val buffer = SabrSegmentBuffer()
        buffer.appendSegment(ByteArray(2_000))

        buffer.reset()

        assertThat(SabrSegmentBuffer.queuedBytes() - before).isEqualTo(0)
    }
}
