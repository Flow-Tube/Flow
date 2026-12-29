package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.RemotePlaylistPage
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class SavedShortsReadTest {
    private fun page(
        ids: List<String>,
        count: Int?,
    ): RemotePlaylistPage {
        val shorts = ids.map { id -> mockk<Video> { every { this@mockk.id } returns id } }
        return mockk {
            every { videos } returns shorts
            every { videoCount } returns count
        }
    }

    @Test
    fun `a full read answers for every saved Short`() {
        assertThat(page(listOf("a", "b"), 2).wholeIds()).containsExactly("a", "b")
        assertThat(page(listOf("a"), null).wholeIds()).containsExactly("a")
    }

    @Test
    fun `an empty or short read answers for none, so nothing leaves Flow's list`() {
        assertThat(page(emptyList(), 0).wholeIds()).isNull()
        assertThat(page(listOf("a"), 3).wholeIds()).isNull()
    }
}
