package io.github.aedev.flow.ui.components.musicplayer.lyrics

import io.github.aedev.flow.data.local.LyricsAnimationStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMotionTest {
    @Test
    fun `each letter style has its own motion and the word styles have none`() {
        assertSame(CadenceMotion, lyricsMotion(LyricsAnimationStyle.CADENCE))
        assertSame(AppleMusicMotion, lyricsMotion(LyricsAnimationStyle.APPLE_MUSIC))
        assertSame(BraccatoMotion, lyricsMotion(LyricsAnimationStyle.BRACCATO))
        assertNull(lyricsMotion(LyricsAnimationStyle.CLASSIC))
        assertNull(lyricsMotion(LyricsAnimationStyle.CALM))
    }

    @Test
    fun `Cadence keeps the crest and the settled height it had before the styles were added`() {
        assertEquals(0.4f, rippleLift(10_000, 0, 1_000, 0f, 1f, 0f), 0f)
        assertEquals(1f, heldNoteSwell(0, 0, 800), 0f)
        assertEquals(CADENCE_EXIT_MS, CadenceMotion.exitMs)
    }

    @Test
    fun `Apple Music words stay up at their crest once sung`() {
        assertEquals(1f, rippleLift(10_000, 0, 1_000, 0f, 1f, 0f, AppleMusicMotion), 0f)
    }

    @Test
    fun `Apple Music's emphasis is a short word held a second or more`() {
        assertTrue(isEmphasisWord("baby", 1_200))
        assertFalse(isEmphasisWord("baby", 600))
        assertFalse(isEmphasisWord("everything", 1_500))
    }

    @Test
    fun `a Braccato note held past a second and a half swells more than Cadence's`() {
        val braccato = heldNoteSwell(1_500, 0, 3_000, BraccatoMotion)
        val cadence = heldNoteSwell(1_500, 0, 3_000)
        assertTrue(braccato > cadence)
        assertEquals(1f, heldNoteSwell(500, 0, 1_000, BraccatoMotion), 0f)
    }

    @Test
    fun `a Braccato front trails the word's timing`() {
        val frame = CadenceFrame().apply { motion = BraccatoMotion }
        val word = KaraokeWord(1_000, 2_000)
        assertEquals(1_300L, frame.wordClock(1_500, word))
        assertEquals(1_500L, CadenceFrame().wordClock(1_500, word))
    }

    @Test
    fun `every style lets go with its fill complete before its colour fades`() {
        listOf(CadenceMotion, AppleMusicMotion, BraccatoMotion).forEach { motion ->
            assertEquals(1f, exitFill(motion.exitFillMs / motion.exitMs, motion), 1e-4f)
            assertEquals(1f, exitLitAlpha(motion.exitFillMs / motion.exitMs, motion), 1e-4f)
            assertEquals(0f, exitLitAlpha(1f, motion), 1e-4f)
        }
    }
}
