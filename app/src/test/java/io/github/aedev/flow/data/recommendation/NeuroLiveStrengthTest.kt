package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.sqrt

/** How much of the live-interest rule applies is set from outside, by what the viewer's opens allow. */
class NeuroLiveStrengthTest {
    private fun axis(index: Int) = FloatArray(NeuroTitleVectors.DIMENSIONS).also { it[index] = 1f }

    private fun near(cosine: Double) =
        FloatArray(NeuroTitleVectors.DIMENSIONS).also {
            it[0] = cosine.toFloat()
            it[64] = sqrt(1 - cosine * cosine).toFloat()
        }

    private val interests = NeuroLiveInterests((0 until 60).map { LivePlay(axis(0), (100 - it) * DAY + it) })
    private val items = listOf("live" to near(0.9), "fading" to near(0.4), "passed" to near(0.2), "far" to axis(9), "unreadable" to null)

    private fun split(strength: LiveStrength) = interests.split(items, strength) { it.second }

    @Test
    fun `with no strength nothing is held back and every readable card still has its tier`() {
        val split = split(LiveStrength.NONE)
        assertThat(split.live).isEqualTo(items)
        assertThat(split.passed).isEmpty()
        assertThat(split.weak).isEmpty()
        assertThat(items.mapNotNull { (name, vector) -> vector?.let { name to interests.tier(interests.liveness(it)) } })
            .containsExactly("live" to LiveTier.LIVE, "fading" to LiveTier.FADING, "passed" to LiveTier.PASSED, "far" to LiveTier.PASSED)
        assertThat(interests.isLive(axis(9), LiveStrength.NONE)).isTrue()
    }

    @Test
    fun `full strength is the measured rule`() {
        val split = split(LiveStrength.FULL)
        assertThat(split.live.map { it.first }).containsExactly("live", "fading", "unreadable").inOrder()
        assertThat(split.passed.map { it.first }).containsExactly("passed", "far").inOrder()
        assertThat(split.weak.map { it.first }).containsExactly("fading")
        assertThat(interests.split(items) { it.second }.passed).hasSize(2)
    }

    @Test
    fun `half strength holds back the farther half of the passed subjects`() {
        val split = split(LiveStrength(passed = 0.5, fading = 0.0))
        assertThat(split.passed.map { it.first }).containsExactly("far")
        assertThat(split.live.map { it.first }).containsExactly("live", "fading", "passed", "unreadable").inOrder()
        assertThat(split.weak).isEmpty()
        assertThat(split.pull).isEqualTo(0.5)
        val many = (1..10).map { "p$it" to near(0.29 - it * 0.02) }
        val third = interests.split(many, LiveStrength(passed = 0.3, fading = 0.0)) { it.second }
        assertThat(third.passed.map { it.first }).containsExactly("p8", "p9", "p10").inOrder()
    }

    @Test
    fun `a passed subject that is let through with fading ones moved down only fills`() {
        val split = split(LiveStrength(passed = 0.5, fading = 0.5))
        assertThat(split.passed.map { it.first }).containsExactly("far")
        assertThat(split.weak.map { it.first }).containsExactly("fading", "passed").inOrder()
    }

    @Test
    fun `searches are reordered only from half strength up`() {
        assertThat(interests.isLive(axis(9), LiveStrength(0.4, 0.0))).isTrue()
        assertThat(interests.isLive(axis(9), LiveStrength(0.5, 0.0))).isFalse()
        assertThat(interests.isLive(near(0.4), LiveStrength.FULL)).isTrue()
    }

    @Test
    fun `passed subjects can be held while fading ones stay in their lanes`() {
        val split = split(LiveStrength(passed = 1.0, fading = 0.0))
        assertThat(split.passed.map { it.first }).containsExactly("passed", "far").inOrder()
        assertThat(split.weak).isEmpty()
    }

    @Test
    fun `fading subjects are not moved down on their own`() {
        val split = split(LiveStrength(passed = 0.0, fading = 1.0))
        assertThat(split.passed).isEmpty()
        assertThat(split.weak).isEmpty()
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
