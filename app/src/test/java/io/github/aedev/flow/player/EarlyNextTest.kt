package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Next on the last song used to do nothing while the radio was still fetching (#2883). */
class EarlyNextTest {
    private val request = EarlyNext(songId = "last", pressedAtMs = 1_000L)

    @Test
    fun `songs that arrive soon after answer the press`() {
        assertThat(request.stillWanted(currentId = "last", nowMs = 4_000L)).isTrue()
    }

    @Test
    fun `another song playing by then drops the press`() {
        assertThat(request.stillWanted(currentId = "other", nowMs = 4_000L)).isFalse()
        assertThat(request.stillWanted(currentId = null, nowMs = 4_000L)).isFalse()
    }

    @Test
    fun `songs that arrive much later never cut the song off`() {
        val late = request.pressedAtMs + EarlyNext.MAX_WAIT_MS + 1

        assertThat(request.stillWanted(currentId = "last", nowMs = late)).isFalse()
    }
}
