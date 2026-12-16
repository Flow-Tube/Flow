package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FailedPlaybackMarksTest {
    private val now = 1_800_000_000_000L

    @Test
    fun `a mark hides the video for a day, then lets it back`() {
        val marks = mapOf("fresh" to now - FAILED_PLAYBACK_HIDE_MS + 1, "old" to now - FAILED_PLAYBACK_HIDE_MS)

        assertThat(recentPlaybackFailures(marks, now)).containsExactly("fresh")
    }

    @Test
    fun `marks round-trip newest first, and junk lines are skipped`() {
        val marks = withFailedPlayback(withFailedPlayback(emptyMap(), "a", now - 10), "b", now)
        val stored = encodeFailedPlaybackMarks(marks) + "\nbroken\n\tlonely\nc\tnot-a-number"

        assertThat(decodeFailedPlaybackMarks(stored).toList()).containsExactly("b" to now, "a" to now - 10).inOrder()
        assertThat(decodeFailedPlaybackMarks(null)).isEmpty()
    }

    @Test
    fun `failing again moves a video to the front with the new time`() {
        val marks = withFailedPlayback(mapOf("a" to 1L, "b" to 2L), "b", now)

        assertThat(marks.toList()).containsExactly("b" to now, "a" to 1L).inOrder()
    }

    @Test
    fun `the list keeps only the newest marks`() {
        val full = (1..MAX_FAILED_PLAYBACK_MARKS).associate { "v$it" to it.toLong() }

        val marks = withFailedPlayback(full, "new", now)

        assertThat(marks).hasSize(MAX_FAILED_PLAYBACK_MARKS)
        assertThat(marks.keys.first()).isEqualTo("new")
        assertThat(marks).doesNotContainKey("v$MAX_FAILED_PLAYBACK_MARKS")
    }
}
