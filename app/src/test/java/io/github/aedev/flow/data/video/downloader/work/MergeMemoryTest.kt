package io.github.aedev.flow.data.video.downloader.work

import coil3.ImageLoader
import coil3.memory.MemoryCache
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeMemoryTest {
    private val images = mockk<MemoryCache>(relaxed = true)
    private val imageLoader = mockk<ImageLoader> { every { memoryCache } returns images }
    private val memory = MergeMemory { imageLoader }

    @Test
    fun `free heap counts what the heap can still grow by`() {
        assertEquals(176L, freeHeapBytes(maxBytes = 256L, heldBytes = 100L, unusedBytes = 20L))
    }

    @Test
    fun `a merge that fits keeps the images`() {
        assertTrue(memory.hasRoomFor(1L))
        verify(exactly = 0) { images.clear() }
    }

    @Test
    fun `a merge that cannot fit drops the images and says so`() {
        assertFalse(memory.hasRoomFor(Long.MAX_VALUE))
        verify(exactly = 1) { images.clear() }
    }
}
