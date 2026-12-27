package io.github.aedev.flow.data.playlist

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WatchLaterEntriesTest {
    @Test
    fun `videos saved together keep their order above anything saved before`() {
        val entries = watchLaterEntries(listOf("a", "b", "c"), savedAt = 1_000L)
        val savedBefore = -500L

        assertThat(entries.sortedBy { it.position }.map { it.videoId }).containsExactly("a", "b", "c").inOrder()
        assertThat(entries.maxOf { it.position }).isLessThan(savedBefore)
    }
}
