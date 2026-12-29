package io.github.aedev.flow.ui.components.musicplayer.lyrics

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.LyricsAnimationStyle
import io.github.aedev.flow.data.lyrics.LyricsEntry
import io.github.aedev.flow.data.lyrics.WordTimestamp
import org.junit.Test

class LyricsLineTransitionsTest {
    private fun classicAlpha(distance: Int) =
        lyricsLineAlpha(smooth = false, isSynced = true, isActiveLine = false, followsSong = true, lineDistance = distance)

    @Test
    fun `only Apple Music and Braccato use the smooth line transitions`() {
        assertThat(LyricsAnimationStyle.entries.filter { it.smoothLines() })
            .containsExactly(LyricsAnimationStyle.APPLE_MUSIC, LyricsAnimationStyle.BRACCATO)
    }

    @Test
    fun `styles that wind up before a word light its line early`() {
        assertThat(LyricsAnimationStyle.entries.filterNot { it.lightsEarly() })
            .containsExactly(LyricsAnimationStyle.CADENCE, LyricsAnimationStyle.CLASSIC, LyricsAnimationStyle.CALM)
    }

    @Test
    fun `far lines never get brighter than the lines nearer the sung one`() {
        val ladder = (0..8).map(::classicAlpha)
        assertThat(ladder).isInOrder(Comparator.reverseOrder<Float>())
        assertThat(ladder.take(4)).containsExactly(0.45f, 0.4f, 0.35f, 0.3f).inOrder()
        assertThat(ladder.drop(3).toSet()).containsExactly(0.3f)
    }

    @Test
    fun `smooth styles dim every other line the same and light the sung one fully`() {
        (0..6).forEach { distance ->
            assertThat(lyricsLineAlpha(true, isSynced = true, isActiveLine = false, followsSong = true, lineDistance = distance))
                .isEqualTo(SMOOTH_UNLIT_ALPHA)
        }
        assertThat(lyricsLineAlpha(true, isSynced = true, isActiveLine = true, followsSong = true, lineDistance = 0)).isEqualTo(1f)
        assertThat(lyricsLineAlpha(true, isSynced = false, isActiveLine = false, followsSong = true, lineDistance = 3)).isEqualTo(1f)
    }

    @Test
    fun `smooth lines shrink in steps with their distance and stay full while browsing`() {
        val steps = (0..6).map { smoothLineScale(isSynced = true, isActiveLine = false, followsSong = true, lineDistance = it) }
        assertThat(steps).containsExactly(0.97f, 0.97f, 0.93f, 0.93f, 0.9f, 0.85f, 0.85f).inOrder()
        assertThat(smoothLineScale(isSynced = true, isActiveLine = false, followsSong = false, lineDistance = 5)).isEqualTo(1f)
        assertThat(smoothLineScale(isSynced = true, isActiveLine = true, followsSong = true, lineDistance = 0)).isEqualTo(1f)
    }

    @Test
    fun `the look of farther lines takes a little longer, up to a fifth of a second`() {
        assertThat((0..6).map(::lineLookStaggerMs)).containsExactly(0, 45, 90, 135, 180, 200, 200).inOrder()
    }

    @Test
    fun `other styles keep the outward stagger from the sung row`() {
        assertThat((0..12).map { lyricsRowDelayMs(10 + it, 10, cascade = null) })
            .containsExactly(0L, 20L, 40L, 60L, 80L, 100L, 120L, 140L, 160L, 180L, 200L, 200L, 200L)
            .inOrder()
        assertThat(lyricsRowDelayMs(7, 10, cascade = null)).isEqualTo(60L)
    }

    @Test
    fun `going forward the rows cascade top down from the first row on screen`() {
        val cascade = lyricsCascade(previousIndex = 9, targetIndex = 10, seek = false, firstVisible = 8, lastVisible = 20)
        val delays = (6..22).map { lyricsRowDelayMs(it, 10, cascade) }
        assertThat(delays.take(3)).containsExactly(0L, 0L, 0L)
        assertThat(delays.subList(2, 8)).isInOrder()
        assertThat(lyricsRowDelayMs(9, 10, cascade)).isEqualTo(45L)
        assertThat(lyricsRowDelayMs(20, 10, cascade)).isEqualTo(12 * 45L)
        assertThat(lyricsRowDelayMs(22, 10, cascade)).isEqualTo(12 * 45L)
    }

    @Test
    fun `the cascade starts at most four lines above the new line`() {
        val cascade = lyricsCascade(previousIndex = 19, targetIndex = 20, seek = false, firstVisible = 2, lastVisible = 30)
        assertThat(cascade.reference).isEqualTo(16)
        assertThat(lyricsRowDelayMs(16, 20, cascade)).isEqualTo(0L)
        assertThat(lyricsRowDelayMs(20, 20, cascade)).isEqualTo(4 * 45L)
    }

    @Test
    fun `going back the rows cascade bottom up`() {
        val cascade = lyricsCascade(previousIndex = 15, targetIndex = 10, seek = false, firstVisible = 6, lastVisible = 13)
        assertThat(cascade.down).isFalse()
        assertThat(lyricsRowDelayMs(13, 10, cascade)).isEqualTo(0L)
        assertThat(lyricsRowDelayMs(12, 10, cascade)).isEqualTo(45L)
        assertThat(lyricsRowDelayMs(6, 10, cascade)).isEqualTo(7 * 45L)
    }

    @Test
    fun `after a seek the cascade starts at the new line and is shorter`() {
        val cascade = lyricsCascade(previousIndex = 3, targetIndex = 40, seek = true, firstVisible = 36, lastVisible = 50)
        assertThat(lyricsRowDelayMs(40, 40, cascade)).isEqualTo(0L)
        assertThat(lyricsRowDelayMs(38, 40, cascade)).isEqualTo(0L)
        assertThat(lyricsRowDelayMs(41, 40, cascade)).isEqualTo(45L)
        assertThat(lyricsRowDelayMs(50, 40, cascade)).isEqualTo(6 * 45L)
    }

    private fun worded(
        start: Long,
        end: Long,
        text: String,
    ) = LyricsEntry(start, text, words = listOf(WordTimestamp(text, start, end)))

    @Test
    fun `the scroll leads more when the next line follows a pause`() {
        val straightOn = listOf(worded(1_000L, 3_000L, "one"), worded(3_000L, 5_000L, "two"))
        val afterPause = listOf(worded(1_000L, 3_000L, "one"), worded(4_000L, 6_000L, "two"))
        val halfway = listOf(worded(1_000L, 3_000L, "one"), worded(3_475L, 6_000L, "two"))
        assertThat(lyricsScrollLeadMs(straightOn, 2_000L)).isEqualTo(310L)
        assertThat(lyricsScrollLeadMs(afterPause, 2_000L)).isEqualTo(910L)
        assertThat(lyricsScrollLeadMs(halfway, 2_000L)).isEqualTo(610L)
        assertThat(lyricsScrollLeadMs(afterPause, 9_000L)).isEqualTo(910L)
    }

    @Test
    fun `the next line lights up a little early while the last word still finishes`() {
        val lines = listOf(worded(0L, 900L, "zero"), worded(1_000L, 3_000L, "one"), worded(3_000L, 5_000L, "two"))
        assertThat(activeLinesAhead(lines, 2_700L, hasWordTimings = true)).containsExactly(1)
        assertThat(activeLinesAhead(lines, 2_850L, hasWordTimings = true)).containsExactly(1, 2)
        assertThat(activeLinesAhead(lines, 3_050L, hasWordTimings = true)).containsExactly(2)
    }

    @Test
    fun `without word timings only the newest line is lit`() {
        val lines = listOf(LyricsEntry(0L, ""), LyricsEntry(1_000L, "one"), LyricsEntry(3_000L, "two"), LyricsEntry(5_000L, "three"))
        assertThat(activeLinesAhead(lines, 2_700L, hasWordTimings = false)).containsExactly(1)
        assertThat(activeLinesAhead(lines, 2_850L, hasWordTimings = false)).containsExactly(2)
    }

    @Test
    fun `guessed timings are marked and never glow`() {
        val lineTimed = lineWordTimings(LyricsEntry(1_000L, "never gonna"), "never gonna", romanized = false, nextLineMs = 5_000L)
        assertThat(lineTimed.guessed).isTrue()
        assertThat(lineTimed.words.map { it.endTime - it.startTime }.max()).isAtLeast(1_100L)
        assertThat(lineTimed.words.none { isHeldNote(it.endTime - it.startTime, lineTimed.guessed) }).isTrue()

        val wordTimed = lineWordTimings(worded(1_000L, 2_500L, "hold"), "hold", romanized = false, nextLineMs = 5_000L)
        assertThat(wordTimed.guessed).isFalse()
        assertThat(isHeldNote(1_500L, wordTimed.guessed)).isTrue()
    }
}
