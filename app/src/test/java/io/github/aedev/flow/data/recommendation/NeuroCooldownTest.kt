/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** "Seen enough for now": a subject rests, comes back slowly, and is then forgotten (#1388). */
class NeuroCooldownTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    private fun subjects(vararg cooledDaysAgo: Pair<String, Double>) =
        CooledSubjects(
            NeuroCooldown.active(cooledDaysAgo.associate { (subject, days) -> subject to now - (days * day).toLong() }, now),
        ) { text -> text.lowercase().split(' ').toSet() }

    @Test
    fun `the strength falls from one to nothing over seven days`() {
        assertThat(NeuroCooldown.strength(now, now)).isEqualTo(1.0)
        assertThat(NeuroCooldown.strength(now - 7 * day / 2, now)).isWithin(1e-9).of(0.5)
        assertThat(NeuroCooldown.strength(now - 7 * day, now)).isEqualTo(0.0)
        assertThat(NeuroCooldown.strength(now - 30 * day, now)).isEqualTo(0.0)
    }

    @Test
    fun `a clock set back does not make a cooldown stronger than new`() {
        assertThat(NeuroCooldown.strength(now + day, now)).isEqualTo(1.0)
    }

    @Test
    fun `a page takes none of a resting subject and one of a fading one`() {
        assertThat(NeuroCooldown.pageLimit(1.0)).isEqualTo(0)
        assertThat(NeuroCooldown.pageLimit(0.5)).isEqualTo(0)
        assertThat(NeuroCooldown.pageLimit(0.49)).isEqualTo(1)
        assertThat(NeuroCooldown.pageLimit(0.01)).isEqualTo(1)
    }

    @Test
    fun `the subject of a video is its strongest topic without the domain tag`() {
        val vector = ContentVector(topics = mapOf("metal:music" to 0.7, "guitar" to 0.4))

        assertThat(NeuroCooldown.subjectOf(vector)).isEqualTo("metal")
        assertThat(NeuroCooldown.subjectOf(ContentVector())).isNull()
    }

    @Test
    fun `cooling a subject drops the expired ones and keeps the rest`() {
        val cooled = NeuroCooldown.cool(mapOf("old" to now - 8 * day, "recent" to now - day), "regatta", now)

        assertThat(cooled).containsExactly("recent", now - day, "regatta", now)
    }

    @Test
    fun `cooling a subject again starts its week over`() {
        val cooled = NeuroCooldown.cool(mapOf("regatta" to now - 6 * day), "regatta", now)

        assertThat(cooled).containsExactly("regatta", now)
    }

    @Test
    fun `only the newest forty subjects are kept`() {
        var cooled = emptyMap<String, Long>()
        repeat(45) { cooled = NeuroCooldown.cool(cooled, "subject $it", now + it) }

        assertThat(cooled).hasSize(40)
        assertThat(cooled).containsKey("subject 44")
        assertThat(cooled).doesNotContainKey("subject 0")
    }

    @Test
    fun `an expired subject is not active`() {
        assertThat(NeuroCooldown.active(mapOf("old" to now - 7 * day, "recent" to now - day), now).keys).containsExactly("recent")
    }

    @Test
    fun `a title is on a cooled subject when it carries every word of it`() {
        val cooled = subjects("sailing regatta" to 1.0, "chess" to 1.0)

        assertThat(cooled.subjectOf("The Sailing Regatta of the year")).isEqualTo("sailing regatta")
        assertThat(cooled.subjectOf("Regatta highlights")).isNull()
        assertThat(cooled.subjectOf("A chess opening")).isEqualTo("chess")
        assertThat(cooled.subjectOf("Bread at home")).isNull()
    }

    @Test
    fun `a title on two cooled subjects takes the one cooled last`() {
        val cooled = subjects("chess" to 5.0, "regatta" to 1.0)

        assertThat(cooled.subjectOf("chess at the regatta")).isEqualTo("regatta")
    }

    @Test
    fun `a subject rests for the first half of the week and fades for the second`() {
        val cooled = subjects("regatta" to 1.0, "chess" to 5.0)

        assertThat(cooled.isResting("regatta highlights")).isTrue()
        assertThat(cooled.isResting("chess opening")).isFalse()
        assertThat(cooled.pageLimit("chess")).isEqualTo(1)
        assertThat(cooled.isResting("bread at home")).isFalse()
    }

    @Test
    fun `nothing cooled matches nothing`() {
        assertThat(CooledSubjects.NONE.isEmpty).isTrue()
        assertThat(CooledSubjects.NONE.subjectOf("regatta")).isNull()
        assertThat(CooledSubjects.NONE.isResting("regatta")).isFalse()
    }

    @Test
    fun `undo takes the cooldown back and keeps one made since`() {
        val before = UserBrain(cooledSubjects = mapOf("chess" to 1L))
        val after = before.copy(cooledSubjects = before.cooledSubjects + ("regatta" to 2L))
        val current = after.copy(cooledSubjects = after.cooledSubjects + ("bread" to 3L))

        assertThat(undo(BrainRevision(before, after), current).cooledSubjects).containsExactly("chess", 1L, "bread", 3L)
        assertThat(undo(BrainRevision(before, after), after)).isEqualTo(before)
    }

    @Test
    fun `the cooldown is read back from the saved brain`() {
        val saved = NeuroStorage.SerializableBrain(cooledSubjects = mapOf("regatta" to 7L))

        assertThat(saved.toUserBrain().cooledSubjects).containsExactly("regatta", 7L)
        assertThat(NeuroStorage.SerializableBrain().toUserBrain().cooledSubjects).isEmpty()
    }
}
