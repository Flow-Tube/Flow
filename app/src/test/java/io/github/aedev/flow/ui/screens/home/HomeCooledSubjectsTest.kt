/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.CooledSubjects
import io.github.aedev.flow.data.recommendation.NeuroCooldown
import org.junit.Test

/** What Home does with a subject the viewer marked as repetitive (#1388). */
class HomeCooledSubjectsTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60L * 60L * 1000L

    private fun cooled(vararg cooledDaysAgo: Pair<String, Double>) =
        CooledSubjects(
            NeuroCooldown.active(cooledDaysAgo.associate { (subject, days) -> subject to now - (days * day).toLong() }, now),
        ) { text -> text.lowercase().split(' ').toSet() }

    private fun video(
        id: String,
        title: String,
    ) = Video(id, title, "Channel $id", "ch-$id", "", 600, 1_000, uploadDate = "1 day ago")

    private val regatta = (1..4).map { video("r$it", "Regatta day $it") }
    private val bread = (1..4).map { video("b$it", "Bread at home $it") }

    private fun fill(
        subjects: PageSubjects,
        candidates: List<Video>,
        size: Int = 8,
    ): List<Video> {
        val page = mutableListOf<Video>()
        val lane = subjects.Lane(FeedSource.DISCOVERY) { null }
        addUniquePageVideos(candidates, page, HashMap(), HashSet(), size, subjects = lane)
        return page
    }

    @Test
    fun `a resting subject stays off the page while other cards can fill it`() {
        val subjects = PageSubjects(cooled = cooled("regatta" to 1.0))

        val page = fill(subjects, regatta + bread)

        assertThat(page.map { it.id }).containsExactly("b1", "b2", "b3", "b4").inOrder()
        assertThat(subjects.waiting().map { it.id }).containsExactly("r1", "r2", "r3", "r4").inOrder()
    }

    @Test
    fun `a fading subject gets one card on the page`() {
        val subjects = PageSubjects(cooled = cooled("regatta" to 5.0))

        val page = fill(subjects, regatta + bread)

        assertThat(page.map { it.id }).containsExactly("r1", "b1", "b2", "b3", "b4").inOrder()
    }

    @Test
    fun `after a week the subject is back`() {
        val subjects = PageSubjects(cooled = cooled("regatta" to 7.5))

        assertThat(fill(subjects, regatta + bread)).hasSize(8)
    }

    @Test
    fun `a viewer whose only interest is cooled still gets a full page from what waited`() {
        val subjects = PageSubjects(cooled = cooled("regatta" to 1.0))
        val page = fill(subjects, regatta).toMutableList()

        assertThat(page).isEmpty()
        addUniquePageVideos(subjects.waiting(), page, HashMap(), HashSet(), 8)

        assertThat(page.map { it.id }).containsExactly("r1", "r2", "r3", "r4").inOrder()
    }

    @Test
    fun `the first page puts a resting subject last and leaves a fading one where it ranked`() {
        val ranked = listOf(regatta[0], bread[0], regatta[1], bread[1])

        assertThat(ranked.restingLast(cooled("regatta" to 1.0)).map { it.id }).containsExactly("b1", "b2", "r1", "r2").inOrder()
        assertThat(ranked.restingLast(cooled("regatta" to 5.0))).isEqualTo(ranked)
    }

    @Test
    fun `with nothing cooled the order and the page are untouched`() {
        val ranked = listOf(regatta[0], bread[0], regatta[1], bread[1])

        assertThat(ranked.restingLast(CooledSubjects.NONE)).isSameInstanceAs(ranked)
        assertThat(fill(PageSubjects(), regatta + bread)).isEqualTo(regatta + bread)
    }
}
