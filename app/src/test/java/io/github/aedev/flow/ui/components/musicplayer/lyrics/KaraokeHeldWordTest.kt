package io.github.aedev.flow.ui.components.musicplayer.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class KaraokeHeldWordTest {
    @Test
    fun `letters of a held word start one after another`() {
        val emphasis = heldWordEmphasis(wordMs = 2_000, letters = 4)
        assertThat(emphasis.letterDelayMs).isWithin(0.01f).of(200f)
        val fractions = (0 until 4).map { emphasis.fraction(1_000, 0, it) }
        assertThat(fractions).isInStrictOrder(Comparator.reverseOrder<Float>())
        assertThat(heldWordEmphasis(wordMs = 9_000, letters = 2).letterDelayMs).isWithin(0.01f).of(400f)
    }

    @Test
    fun `each letter lifts on a spring and stays up, while its swell rises and falls away`() {
        val emphasis = heldWordEmphasis(wordMs = 2_000, letters = 4)
        val samples = (0..100).map { it / 100f }
        assertThat(emphasis.lift(0f)).isEqualTo(0f)
        assertThat(emphasis.lift(1f)).isEqualTo(1f)
        assertThat(samples.map(emphasis::lift)).isInOrder()
        val pulses = samples.map(emphasis::pulse)
        assertThat(pulses.max()).isGreaterThan(0.5f)
        assertThat(pulses.max()).isAtMost(1f)
        assertThat(emphasis.pulse(1f)).isEqualTo(0f)
        assertThat(pulses.last()).isEqualTo(0f)
    }

    @Test
    fun `a word held one second barely swells, two seconds swells fully`() {
        assertThat(heldWordEmphasis(1_000, 3).strength).isEqualTo(0f)
        assertThat(heldWordEmphasis(1_500, 3).strength).isWithin(1e-4f).of(0.5f)
        assertThat(heldWordEmphasis(2_500, 3).strength).isEqualTo(1f)
        assertThat(heldWordEmphasis(1_250, 3).glowShare).isWithin(1e-4f).of(0.5f)
    }

    @Test
    fun `letters spread out from the middle of the word`() {
        assertThat((0 until 5).map { letterSpread(it, 5) }).containsExactly(-1f, -0.5f, 0f, 0.5f, 1f).inOrder()
        assertThat(letterSpread(0, 1)).isEqualTo(0f)
        assertThat(letterSpread(0, 2)).isEqualTo(-0.5f)
    }

    @Test
    fun `the glow flares early and fades slowly`() {
        assertThat(heldWordGlow(0f)).isEqualTo(0f)
        assertThat(heldWordGlow(0.3f)).isWithin(1e-4f).of(1f)
        assertThat(heldWordGlow(0.15f)).isWithin(1e-4f).of(0.8f)
        assertThat(heldWordGlow(0.8f)).isLessThan(heldWordGlow(0.5f))
        assertThat(heldWordGlow(1f)).isEqualTo(0f)
        assertThat(heldWordEmphasis(1_000, 3).glowLevel(500, 0)).isEqualTo(-1)
        assertThat(heldWordEmphasis(2_000, 3).glowLevel(Long.MIN_VALUE, 0)).isEqualTo(-1)
    }

    @Test
    fun `a line letting go settles its held word`() {
        val emphasis = heldWordEmphasis(wordMs = 2_000, letters = 4)
        val pose = HeldLetterPose()
        emphasis.pose(pose, clockMs = 900, wordStartMs = 0, letter = 3, letters = 4, peakPx = 6f, fontPx = 100f, lineLift = 1f)
        assertThat(pose.scale).isGreaterThan(1f)
        assertThat(pose.dxPx).isGreaterThan(0f)
        assertThat(pose.liftPx).isGreaterThan(0f)
        emphasis.pose(pose, clockMs = 900, wordStartMs = 0, letter = 3, letters = 4, peakPx = 6f, fontPx = 100f, lineLift = 0f)
        assertThat(pose.scale).isEqualTo(1f)
        assertThat(pose.dxPx).isEqualTo(0f)
        assertThat(pose.liftPx).isEqualTo(0f)
    }
}
