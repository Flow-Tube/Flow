package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.LiveStrength
import io.github.aedev.flow.data.recommendation.LiveTier
import org.junit.Test
import java.util.Random

/** Fading and passed subjects are moved down only as far as the viewer's own opens prove. */
class HomeLiveYieldTest {
    private fun yieldOf(
        live: Pair<Int, Int>,
        fading: Pair<Int, Int>,
        passed: Pair<Int, Int>,
    ) = HomeLiveYield(
        shown =
            mapOf(
                LiveTier.LIVE to live.first.toDouble(),
                LiveTier.FADING to fading.first.toDouble(),
                LiveTier.PASSED to passed.first.toDouble(),
            ),
        opened =
            mapOf(
                LiveTier.LIVE to live.second.toDouble(),
                LiveTier.FADING to fading.second.toDouble(),
                LiveTier.PASSED to passed.second.toDouble(),
            ),
    )

    @Test
    fun `a viewer Home knows nothing about keeps the page as it is`() {
        assertThat(HomeLiveYield().strength()).isEqualTo(LiveStrength.NONE)
        assertThat(yieldOf(40 to 3, 40 to 0, 40 to 0).strength()).isEqualTo(LiveStrength.NONE)
    }

    @Test
    fun `a viewer who opens every tier alike keeps the page as it is`() {
        assertThat(yieldOf(400 to 20, 400 to 20, 400 to 20).strength()).isEqualTo(LiveStrength.NONE)
        assertThat(yieldOf(400 to 20, 400 to 16, 400 to 15).strength()).isEqualTo(LiveStrength.NONE)
    }

    @Test
    fun `a viewer who opens passed subjects more than live ones keeps the page as it is`() {
        assertThat(yieldOf(400 to 12, 400 to 20, 400 to 30).strength()).isEqualTo(LiveStrength.NONE)
    }

    @Test
    fun `a viewer who leaves passed subjects alone has them moved down`() {
        val strength = yieldOf(400 to 32, 400 to 24, 400 to 4).strength()
        assertThat(strength.passed).isEqualTo(1.0)
        assertThat(strength.fading).isEqualTo(0.0)
        val both = yieldOf(600 to 60, 500 to 10, 500 to 6).strength()
        assertThat(both.passed).isEqualTo(1.0)
        assertThat(both.fading).isGreaterThan(0.8)
    }

    @Test
    fun `more of the same evidence moves a tier further and never past the end`() {
        val small = yieldOf(100 to 8, 100 to 6, 100 to 2).strength()
        val more = yieldOf(300 to 24, 300 to 18, 300 to 6).strength()
        val most = yieldOf(900 to 72, 900 to 54, 900 to 18).strength()
        assertThat(small.passed).isLessThan(more.passed)
        assertThat(more.passed).isLessThan(most.passed)
        assertThat(most.passed).isAtMost(1.0)
        assertThat(small.passed).isLessThan(0.2)
    }

    @Test
    fun `a passed tier the viewer has hardly seen is left where it is`() {
        assertThat(yieldOf(500 to 40, 300 to 20, 12 to 0).strength().passed).isEqualTo(0.0)
        assertThat(yieldOf(500 to 40, 300 to 20, 0 to 0).strength()).isEqualTo(LiveStrength.NONE)
    }

    @Test
    fun `fading subjects are never moved down further than passed ones`() {
        val strength = yieldOf(600 to 60, 500 to 5, 500 to 45).strength()
        assertThat(strength.passed).isEqualTo(0.0)
        assertThat(strength.fading).isEqualTo(0.0)
    }

    @Test
    fun `old counts fade as new cards are seen`() {
        var counts = yieldOf(900 to 72, 900 to 54, 900 to 9)
        assertThat(counts.strength().passed).isEqualTo(1.0)
        repeat(40) {
            counts = counts.plusShown(mapOf(LiveTier.PASSED to 100, LiveTier.LIVE to 100))
            repeat(8) { counts = counts.plusOpened(LiveTier.PASSED).plusOpened(LiveTier.LIVE) }
        }
        assertThat(counts.shown.getValue(LiveTier.PASSED)).isAtMost(HomeLiveYield.MEMORY_CARDS)
        assertThat(counts.strength().passed).isEqualTo(0.0)
    }

    /** 400 made-up viewers with no preference over 150 visits of 30 seen cards: the page is rarely touched. */
    @Test
    fun `viewers with no preference are almost never held`() {
        val random = Random(7)
        var visits = 0
        var held = 0
        repeat(400) {
            var counts = HomeLiveYield()
            repeat(150) {
                val shown = LiveTier.entries.associateWith { 10 }
                counts = counts.plusShown(shown)
                LiveTier.entries.forEach { tier -> repeat(10) { if (random.nextDouble() < 0.05) counts = counts.plusOpened(tier) } }
                visits++
                if (counts.strength().passed >= 0.5) held++
            }
        }
        assertThat(held.toDouble() / visits).isLessThan(0.01)
    }

    /** The same visits for viewers who open live subjects four times as often as passed ones. */
    @Test
    fun `viewers with a clear preference are held within weeks of visits`() {
        val random = Random(7)
        val rates = mapOf(LiveTier.LIVE to 0.08, LiveTier.FADING to 0.05, LiveTier.PASSED to 0.02)
        var reached = 0
        repeat(200) {
            var counts = HomeLiveYield()
            repeat(60) {
                counts = counts.plusShown(LiveTier.entries.associateWith { 10 })
                LiveTier.entries.forEach { tier ->
                    repeat(10) {
                        if (random.nextDouble() <
                            rates.getValue(tier)
                        ) {
                            counts = counts.plusOpened(tier)
                        }
                    }
                }
            }
            if (counts.strength().passed >= 0.8) reached++
        }
        assertThat(reached).isAtLeast(180)
    }
}
