package io.github.aedev.flow.player.factory

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.upstream.DefaultAllocator
import com.google.common.truth.Truth.assertThat
import org.junit.Test

@UnstableApi
class PlayerBuffersTest {
    @Test
    fun `held bytes count the blocks in use and the free ones kept pooled`() {
        val allocator = DefaultAllocator(true, 1024)
        val before = PlayerBuffers.heldBytes()
        PlayerBuffers.track(allocator)
        val blocks = List(3) { allocator.allocate() }

        allocator.release(blocks.first())

        assertThat(allocator.totalBytesAllocated).isEqualTo(2 * 1024)
        assertThat(PlayerBuffers.heldBytes() - before).isEqualTo(3 * 1024L)
    }

    @Test
    fun `trimmed pool bytes are no longer held`() {
        val allocator = DefaultAllocator(true, 1024)
        val before = PlayerBuffers.heldBytes()
        PlayerBuffers.track(allocator)
        val blocks = List(2) { allocator.allocate() }
        blocks.forEach(allocator::release)

        allocator.trim()

        assertThat(PlayerBuffers.heldBytes() - before).isEqualTo(0L)
    }
}
