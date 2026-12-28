/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.settings.taste

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.ContentVector
import io.github.aedev.flow.data.recommendation.DisplayForm
import io.github.aedev.flow.data.recommendation.NeuroClusters
import io.github.aedev.flow.data.recommendation.UserBrain
import org.junit.Test

/** Your taste lists a word only ever watched inside a phrase as that phrase (#907). */
class TastePhrasesTest {
    private val weights =
        mapOf(
            "orbit nine" to 0.3,
            "tool" to 0.2,
            "engineering" to 0.15,
            "kimi" to 0.1,
            "garden tool" to 0.05,
            "shed" to 0.04,
        )
    private val brain = UserBrain(globalVector = ContentVector(topics = weights))
    private val watched =
        mapOf(
            "orbit nine" to 4,
            "tool" to 3,
            "engineering" to 1,
            "kimi" to 2,
            "engineering tool" to 1,
            "garden tool" to 2,
            "shed" to 1,
        )

    private fun naming(bound: Map<String, String>) = TasteNaming(setOf("orbit nine"), watched, emptyMap(), bound = bound)

    private fun groups(
        clusters: List<NeuroClusters.TopicCluster>,
        bound: Map<String, String>,
    ) = tasteGroups(brain, clusters, emptySet(), { 1.0 }, count = 8, naming = naming(bound))

    private val models = NeuroClusters.TopicCluster("orbit nine", listOf("orbit nine", "tool", "engineering", "kimi"), 0.75)

    @Test
    fun `a bound word is listed as the phrase it was watched in`() {
        val members = groups(listOf(models), mapOf("tool" to "engineering tool")).single().members

        assertThat(members.map { it.id }).containsExactly("orbit nine", "kimi", "engineering tool", "engineering")
        assertThat(members.map { it.id }).doesNotContain("tool")
    }

    @Test
    fun `two words of one phrase list it once`() {
        val bound = mapOf("tool" to "engineering tool", "engineering" to "engineering tool")

        val members = groups(listOf(models), bound).single().members.map { it.id }

        assertThat(members).containsExactly("orbit nine", "kimi", "engineering tool")
    }

    @Test
    fun `a phrase already an interest is not listed again for its word`() {
        val garden = NeuroClusters.TopicCluster("garden tool", listOf("garden tool", "shed"), 0.09)

        val listed = groups(listOf(models, garden), mapOf("tool" to "garden tool")).flatMap { group -> group.members.map { it.id } }

        assertThat(listed.count { it == "garden tool" }).isEqualTo(1)
        assertThat(listed).doesNotContain("tool")
    }

    @Test
    fun `a group of nothing but words already listed elsewhere is dropped`() {
        val garden = NeuroClusters.TopicCluster("garden tool", listOf("garden tool"), 0.9)
        val leftover = NeuroClusters.TopicCluster("tool", listOf("tool"), 0.2)

        assertThat(groups(listOf(garden, leftover), mapOf("tool" to "garden tool")).map { it.id }).containsExactly("garden tool")
    }

    @Test
    fun `a phrase from one video is listed but does not name the group`() {
        val group = groups(listOf(models), mapOf("tool" to "engineering tool")).single()

        assertThat(group.label).isEqualTo("Orbit Nine · Kimi")
        assertThat(group.members.single { it.id == "engineering tool" }.evidence).isEqualTo(1)
    }

    @Test
    fun `a phrase two videos share may name the group`() {
        val group = groups(listOf(models), mapOf("tool" to "garden tool")).single()

        assertThat(group.label).isEqualTo("Orbit Nine · Garden Tool · Kimi")
    }

    @Test
    fun `a group of one-video phrases is still named by its strongest`() {
        val once = NeuroClusters.TopicCluster("shed", listOf("shed"), 0.04)

        assertThat(groups(listOf(once), mapOf("shed" to "tool shed")).single().label).isEqualTo("Tool Shed")
    }

    @Test
    fun `a phrase no title taught whole is spelled word by word`() {
        val forms = mapOf("tool" to DisplayForm("Tools", 3), "engineering tool" to DisplayForm("Engineering Tools", 1))
        val naming = naming(emptyMap())

        assertThat(naming.label(forms, "engineering tool")).isEqualTo("Engineering Tools")
        assertThat(naming.label(forms, "garden tool")).isEqualTo("Garden Tools")
        assertThat(naming.label(forms, "kimi")).isEqualTo("Kimi")
    }

    @Test
    fun `without bound words the groups are as they were`() {
        val with = groups(listOf(models), emptyMap()).single().members.map { it.id }

        assertThat(with).containsExactly("orbit nine", "tool", "engineering", "kimi")
    }
}
