/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.sqrt

/** A subject played lately is live, one left weeks of play ago has passed, and a thin history judges nothing. */
class NeuroLiveInterestsTest {
    private fun axis(index: Int) = FloatArray(NeuroTitleVectors.DIMENSIONS).also { it[index] = 1f }

    /** A unit vector at [cosine] to [axis] of the same index. */
    private fun near(
        index: Int,
        cosine: Double,
    ) = FloatArray(NeuroTitleVectors.DIMENSIONS).also {
        it[index] = cosine.toFloat()
        it[index + 64] = sqrt(1 - cosine * cosine).toFloat()
    }

    private fun day(n: Int) = n * DAY

    /** [count] plays of subject [index], one a day, the last on [lastDay]. */
    private fun plays(
        index: Int,
        count: Int,
        lastDay: Int,
    ) = (0 until count).map { LivePlay(axis(index), day(lastDay - it) + it) }

    @Test
    fun `a thin history judges nothing`() {
        val interests = NeuroLiveInterests(plays(0, NeuroLiveInterests.MIN_PLAYS - 1, lastDay = 100))
        assertThat(interests.ready).isFalse()
        assertThat(interests.isLive(axis(5))).isTrue()
        val split = interests.split(listOf("a", "b")) { axis(5) }
        assertThat(split.live).containsExactly("a", "b").inOrder()
        assertThat(split.passed).isEmpty()
        assertThat(split.nearest).isEmpty()
        assertThat(split.weak).isEmpty()
        assertThat(NeuroLiveInterests(emptyList()).ready).isFalse()
    }

    @Test
    fun `the subject of the latest plays is live and an unrelated one has passed`() {
        val interests = NeuroLiveInterests(plays(0, 60, lastDay = 100))
        assertThat(interests.ready).isTrue()
        assertThat(interests.liveness(axis(0))).isWithin(1e-9).of(1.0)
        assertThat(interests.isLive(near(0, 0.6))).isTrue()
        assertThat(interests.isLive(near(0, 0.2))).isFalse()
        assertThat(interests.isLive(axis(7))).isFalse()
    }

    @Test
    fun `a subject left behind fades by half every half-life of play days`() {
        val old = (0 until 30).map { LivePlay(axis(1), day(it)) }
        val recent = (0 until 60).map { LivePlay(axis(0), day(30 + it)) }
        val interests = NeuroLiveInterests(old + recent)
        // The newest play of the old subject is 60 active days behind the newest play: outside the window.
        assertThat(interests.liveness(axis(1))).isLessThan(NeuroLiveInterests.FLOOR)
        assertThat(interests.isLive(axis(1))).isFalse()

        val halfLife = NeuroLiveInterests.HALF_LIFE_DAYS.toInt()
        val shifted =
            (0 until 30).map { LivePlay(axis(1), day(it)) } + (0 until halfLife).map { LivePlay(axis(0), day(30 + it)) } +
                (0 until 20).map { LivePlay(axis(0), day(29 + halfLife) + 1 + it) }
        assertThat(NeuroLiveInterests(shifted).liveness(axis(1))).isWithin(1e-9).of(0.5)
    }

    @Test
    fun `days without any play do not age a subject`() {
        val before = plays(0, 60, lastDay = 100)
        val afterAYearAway = before + LivePlay(axis(3), day(465))
        val interests = NeuroLiveInterests(afterAYearAway)
        // One play after the gap is one more day of play, not a year.
        assertThat(interests.liveness(axis(0))).isGreaterThan(0.95)
        assertThat(interests.isLive(axis(0))).isTrue()
    }

    @Test
    fun `passed items come back nearest first and live ones keep their order`() {
        val interests = NeuroLiveInterests(plays(0, 60, lastDay = 100))
        val items =
            listOf(
                "far" to axis(9),
                "live1" to near(0, 0.9),
                "nearly" to near(0, 0.25),
                "unreadable" to null,
                "live2" to near(0, 0.5),
            )
        val split = interests.split(items) { it.second }
        assertThat(split.live.map { it.first }).containsExactly("live1", "unreadable", "live2").inOrder()
        assertThat(split.passed.map { it.first }).containsExactly("nearly", "far").inOrder()
        assertThat(split.nearest.map { it.first }).containsExactly("live1", "live2").inOrder()
        assertThat(split.weak).isEmpty()
        val fading = interests.split(listOf("strong" to near(0, 0.8), "fading" to near(0, 0.4), "fainter" to near(0, 0.35))) { it.second }
        assertThat(fading.live.map { it.first }).containsExactly("strong", "fading", "fainter").inOrder()
        assertThat(fading.weak.map { it.first }).containsExactly("fading", "fainter").inOrder()
    }

    @Test
    fun `only the newest plays inside the window are kept`() {
        val many = (0 until 2_000).map { LivePlay(axis(it % 8), day(1_000) + it) }
        val interests = NeuroLiveInterests(many)
        assertThat(interests.ready).isTrue()
        assertThat(interests.liveness(axis(3))).isWithin(1e-9).of(1.0)
        val stale = plays(2, 50, lastDay = 60) + plays(0, 45, lastDay = 200)
        assertThat(NeuroLiveInterests(stale).isLive(axis(2))).isFalse()
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
