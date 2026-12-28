/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Seeds spread over the viewer's interest groups, and the seeds no group holds are one lot (#907). */
class GraphSeedGroupsTest {
    private val now = 1_000_000_000L

    private fun seed(
        id: String,
        title: String = "topic $id",
        percentWatched: Double = 100.0,
        source: GraphSeedSource = GraphSeedSource.WATCH_HISTORY,
    ) = GraphSeedInput(
        id = id,
        title = title,
        channelId = "",
        source = source,
        engagementWeight = 1.0,
        timestamp = now,
        durationSec = 600,
        percentWatched = percentWatched,
    )

    private val odd =
        listOf(
            seed("odd1", "Better pancakes at home"),
            seed("odd2", "Rick rolls the crowd"),
            seed("odd3", "Together we walked for miles"),
            seed("odd4", "Painful mistakes of beginners"),
        )
    private val onInterest = seed("zig", "Zig server internals", percentWatched = 75.0)
    private val groupOf = { seed: GraphSeedInput -> if (seed.id.startsWith("odd")) NeuroSeedGroups.UNFILED else "systems" }

    @Test
    fun `filed by first words four odd videos take every seed`() {
        val selected = GraphSeedSelector.select(odd + onInterest, maxSeeds = 4, now = now)

        assertThat(selected).containsExactly("odd1", "odd2", "odd3", "odd4")
    }

    @Test
    fun `as one lot they leave the seed on an interest its place`() {
        val selected = GraphSeedSelector.select(odd + onInterest, maxSeeds = 4, now = now, groupOf = groupOf)

        assertThat(selected).contains("zig")
        assertThat(selected).hasSize(4)
    }

    @Test
    fun `the lot takes one seed while interests have seeds to give`() {
        val interests = listOf("a", "b", "c", "d").map { seed(it, percentWatched = 75.0) }
        val filed = { seed: GraphSeedInput -> if (seed.id.startsWith("odd")) NeuroSeedGroups.UNFILED else "group-${seed.id}" }

        val selected = GraphSeedSelector.select(odd + interests, maxSeeds = 4, now = now, groupOf = filed)

        assertThat(selected.count { it.startsWith("odd") }).isEqualTo(1)
    }

    @Test
    fun `what the interests leave open the lot still fills`() {
        val selected = GraphSeedSelector.select(odd, maxSeeds = 4, now = now, groupOf = groupOf)

        assertThat(selected).containsExactly("odd1", "odd2", "odd3", "odd4")
    }

    @Test
    fun `an interest group is still held to its own share`() {
        val binge = (1..5).map { seed("zig$it") }

        val selected =
            GraphSeedSelector.select(
                binge,
                maxSeeds = 4,
                now = now,
                communityMass = mapOf("systems" to 1.0),
                groupOf = { "systems" },
            )

        assertThat(selected).hasSize(2)
    }

    @Test
    fun `without groups a seed is filed as it always was`() {
        val seed = seed("zig", "Zig server internals")

        assertThat(GraphSeedSelector.filedUnder(seed)).isEqualTo(GraphSeedSelector.clusterKey(seed))
        assertThat(GraphSeedSelector.filedUnder(seed, communityOf = { "community of $it" }))
            .isEqualTo("community of ${GraphSeedSelector.clusterKey(seed)}")
    }

    @Test
    fun `the lasting seed goes to an interest by its group`() {
        val recent = listOf(seed("r1"), seed("r2"), seed("r3"), seed("r4"))
        val lasting = listOf(seed("old-baking", source = GraphSeedSource.LIKED), seed("old-odd", source = GraphSeedSource.LIKED))
        val filed = { seed: GraphSeedInput ->
            when {
                seed.id == "old-baking" -> "baking"
                seed.id == "old-odd" -> NeuroSeedGroups.UNFILED
                else -> "systems"
            }
        }

        val selected =
            GraphSeedSelector.selectWithLongTerm(
                candidates = recent,
                maxSeeds = 4,
                longTermCandidates = lasting,
                communityMass = mapOf("systems" to 2.0, "baking" to 1.0),
                communityOf = { it },
                now = now,
                groupOf = filed,
            )

        assertThat(selected.last()).isEqualTo("old-baking")
    }

    @Test
    fun `a rested interest gives its lasting seed to the next one`() {
        val recent = listOf(seed("r1"), seed("r2"), seed("r3"), seed("r4"))
        val lasting = listOf(seed("defence", source = GraphSeedSource.LIKED), seed("baking", source = GraphSeedSource.LIKED))
        val filed = { seed: GraphSeedInput -> if (seed.id.startsWith("r")) "systems" else seed.id }
        val mass = mapOf("systems" to 3.0, "defence" to 2.0, "baking" to 1.0)

        fun select(resting: Set<String>) =
            GraphSeedSelector.selectWithLongTerm(
                candidates = recent,
                maxSeeds = 4,
                longTermCandidates = lasting,
                communityMass = mass,
                communityOf = { it },
                now = now,
                groupOf = filed,
                restingCommunities = resting,
            )

        assertThat(select(emptySet()).last()).isEqualTo("defence")
        assertThat(select(setOf("defence")).last()).isEqualTo("baking")
    }

    @Test
    fun `with every lasting interest rested the place stays with a recent seed`() {
        val recent = listOf(seed("r1"), seed("r2"))
        val lasting = listOf(seed("defence", source = GraphSeedSource.LIKED))
        val filed = { seed: GraphSeedInput -> if (seed.id.startsWith("r")) "systems" else seed.id }

        val selected =
            GraphSeedSelector.selectWithLongTerm(
                candidates = recent,
                maxSeeds = 2,
                longTermCandidates = lasting,
                communityMass = mapOf("systems" to 3.0, "defence" to 2.0),
                communityOf = { it },
                now = now,
                groupOf = filed,
                restingCommunities = setOf("defence"),
            )

        assertThat(selected).containsExactly("r1", "r2")
    }
}
