/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.settings.taste

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.ContentVector
import io.github.aedev.flow.data.recommendation.NeuroClusters
import io.github.aedev.flow.data.recommendation.UserBrain
import org.junit.Test

/** With the interests learned from the history, a group is named by what was watched and sits under its pick (#907). */
class TasteNamingTest {
    private val weights =
        mapOf(
            "orbit nine" to 0.18,
            "lumen" to 0.17,
            "tech" to 0.15,
            "orbit" to 0.13,
            "orbit code" to 0.08,
            "orbit lumen" to 0.05,
            "ai" to 0.46,
            "buck bunni" to 0.05,
            "bunni 60fps" to 0.05,
            "big buck" to 0.05,
            "ergo" to 0.05,
        )
    private val brain = UserBrain(globalVector = ContentVector(topics = weights))
    private val models =
        NeuroClusters.TopicCluster(
            "orbit nine",
            listOf("orbit nine", "lumen", "tech", "orbit", "orbit code", "orbit lumen"),
            0.76,
        )
    private val clip = NeuroClusters.TopicCluster("buck bunni", listOf("buck bunni", "bunni 60fps", "big buck"), 0.15)
    private val watched =
        mapOf(
            "orbit nine" to 11,
            "lumen" to 5,
            "tech" to 4,
            "orbit" to 12,
            "orbit code" to 4,
            "orbit lumen" to 2,
            "buck bunni" to 1,
            "ergo" to 1,
        )

    private fun naming(
        subjects: Set<String> = setOf("orbit nine", "lumen", "orbit code", "orbit lumen"),
        counts: Map<String, Int> = watched,
        pickOver: (List<String>) -> String? = { null },
    ) = TasteNaming(subjects, counts, mapOf("ai" to "AI"), pickOver)

    private fun groups(
        clusters: List<NeuroClusters.TopicCluster>,
        naming: TasteNaming? = naming(),
        picks: Set<String> = setOf("ai"),
    ) = tasteGroups(brain, clusters, picks, { 1.0 }, count = 8, naming = naming)

    @Test
    fun `a group is named by its subjects, and a word gives its place to the phrase that holds it`() {
        assertThat(groups(listOf(models)).single().label).isEqualTo("Orbit Nine · Orbit Lumen · Orbit Code")
    }

    @Test
    fun `without title reading the name is the three strongest words as before`() {
        assertThat(groups(listOf(models), naming = null).single().label).isEqualTo("Orbit Nine · Lumen · Tech")
        assertThat(groups(listOf(models), naming = null).single().pick).isNull()
    }

    @Test
    fun `the interests that name a group lead its list, so the menu acts on what the title shows`() {
        val members = groups(listOf(models)).single().members.map { it.id }

        assertThat(members.take(3)).containsExactly("orbit nine", "orbit lumen", "orbit code").inOrder()
        assertThat(members).containsExactly("orbit nine", "orbit lumen", "orbit code", "tech").inOrder()
    }

    @Test
    fun `a phrase read from one title steps back when it repeats a word already named`() {
        assertThat(groups(listOf(clip)).single().label).isEqualTo("Buck Bunni")
    }

    @Test
    fun `a plain word names a group only from two watched videos`() {
        val few = NeuroClusters.TopicCluster("orbit nine", listOf("orbit nine", "tech", "ergo"), 0.38)

        assertThat(groups(listOf(few)).single().label).isEqualTo("Orbit Nine · Tech")
    }

    @Test
    fun `a group of plain words seen once is still named by its strongest`() {
        val once = NeuroClusters.TopicCluster("ergo", listOf("ergo"), 0.05)

        assertThat(groups(listOf(once)).single().label).isEqualTo("Ergo")
    }

    @Test
    fun `a group that holds a pick sits under it`() {
        val withPick = models.copy(topics = models.topics + "ai")

        val group = groups(listOf(withPick)).single()

        assertThat(group.pick).isEqualTo("AI")
        assertThat(group.members.map { it.id }).doesNotContain("ai")
    }

    @Test
    fun `a group without a pick sits under the one it was watched closest to`() {
        val group = groups(listOf(models), naming(pickOver = { topics -> "ai".takeIf { "orbit nine" in topics } })).single()

        assertThat(group.pick).isEqualTo("AI")
    }

    @Test
    fun `a group watched near no pick has no heading`() {
        assertThat(groups(listOf(models)).single().pick).isNull()
    }

    @Test
    fun `an interest counts the watched videos that held it when the ledger has none`() {
        val group = groups(listOf(NeuroClusters.TopicCluster("ergo", listOf("ergo"), 0.05))).single()

        assertThat(group.evidence).isEqualTo(1)
        assertThat(group.members.single().evidence).isEqualTo(1)
    }

    @Test
    fun `what is left of a group nobody watched is not listed`() {
        val leftover = NeuroClusters.TopicCluster("ai", listOf("ai", "big buck"), 0.9)

        assertThat(groups(listOf(leftover, models)).map { it.id }).containsExactly("orbit nine")
        assertThat(groups(listOf(leftover, models)).single().share).isEqualTo(1f)
    }
}
