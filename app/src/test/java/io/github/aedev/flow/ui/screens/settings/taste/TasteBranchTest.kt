/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.settings.taste

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Two groups watched under one pick were listed as "Cooking: Bread" and "Cooking: Knives" rows
 * apart, which read as one interest written twice. They are branches of one heading.
 */
class TasteBranchTest {
    private fun group(
        id: String,
        pick: String?,
        share: Float,
        evidence: Int = 2,
    ) = TasteGroup(id = id, label = id, share = share, evidence = evidence, members = emptyList(), pick = pick)

    private val bread = group("bread", "Cooking", 1.0f, evidence = 9)
    private val chess = group("chess openings", null, 0.7f)
    private val trails = group("trail running", "Fitness", 0.5f)
    private val knives = group("knives", "Cooking", 0.3f, evidence = 1)

    @Test
    fun `groups of one pick are gathered beneath it, where the first of them stood`() {
        val branches = tasteBranches(listOf(chess, bread, trails, knives))

        assertThat(branches.map { it.pick }).containsExactly(null, "Cooking", "Fitness").inOrder()
        assertThat(branches[1].groups).containsExactly(bread, knives).inOrder()
        assertThat(branches[1].isTree).isTrue()
    }

    @Test
    fun `a group alone under its pick, or under none, stays a row of its own`() {
        val branches = tasteBranches(listOf(chess, trails, group("card tricks", null, 0.2f)))

        assertThat(branches.map { it.isTree }).containsExactly(false, false, false)
        assertThat(branches.map { it.groups.single().id }).containsExactly("chess openings", "trail running", "card tricks").inOrder()
    }

    @Test
    fun `a branch weighs what its groups weigh together and is watched as much as the most watched`() {
        val branch = tasteBranches(listOf(bread, knives)).single()

        assertThat(branch.share).isEqualTo(1.0f)
        assertThat(branch.evidence).isEqualTo(9)
        assertThat(
            tasteBranches(listOf(group("a", "Cooking", 0.3f), group("b", "Cooking", 0.25f))).single().share,
        ).isWithin(1e-6f).of(0.55f)
    }

    @Test
    fun `no group is lost or listed twice`() {
        val groups = listOf(bread, chess, trails, knives, group("sourdough", "Cooking", 0.1f))

        assertThat(tasteBranches(groups).flatMap { it.groups }).containsExactlyElementsIn(groups)
    }
}
