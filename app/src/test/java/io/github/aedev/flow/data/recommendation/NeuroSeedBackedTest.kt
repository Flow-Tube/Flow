/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.NeuroContentStore.StoredSeedYield
import org.junit.Test

/** A spent seed of an interest whose other seeds bring results is kept and asked after them (#907). */
class NeuroSeedBackedTest {
    private val now = 1_000_000_000L

    private fun found(passed: Int): StoredSeedYield = NeuroSeedYield.next(null, 20, passed, passed, now)!!

    private fun seed(
        id: String,
        percentWatched: Double = 100.0,
        source: GraphSeedSource = GraphSeedSource.WATCH_HISTORY,
    ) = GraphSeedInput(
        id = id,
        title = "topic $id",
        channelId = "",
        source = source,
        engagementWeight = 1.0,
        timestamp = now,
        durationSec = 600,
        percentWatched = percentWatched,
    )

    private val groupOf = { seed: GraphSeedInput -> seed.id.substringBefore('-') }

    private fun select(
        seeds: List<GraphSeedInput>,
        maxSeeds: Int,
        last: Set<String>,
    ) = GraphSeedSelector.select(seeds, maxSeeds, now, groupOf = groupOf, lastInGroup = last)

    @Test
    fun `a spent seed is backed by another seed of its interest whose last list filled a lane`() {
        val groups = mapOf("a" to "stories", "b" to "stories", "c" to "films")
        val yields = mapOf("a" to found(0), "b" to found(8), "c" to found(0))

        assertThat(NeuroSeedYield.backed(setOf("a", "c"), groups, yields)).containsExactly("a")
    }

    @Test
    fun `a seed that worked once and brings nothing now backs no other`() {
        val groups = mapOf("a" to "stories", "b" to "stories")
        val yields = mapOf("a" to found(0), "b" to found(0).copy(best = 9))

        assertThat(NeuroSeedYield.backed(setOf("a", "b"), groups, yields)).isEmpty()
    }

    @Test
    fun `the seeds no interest holds back no one`() {
        val groups = mapOf("a" to NeuroSeedGroups.UNFILED, "b" to NeuroSeedGroups.UNFILED)
        val yields = mapOf("a" to found(0), "b" to found(8))

        assertThat(NeuroSeedYield.backed(setOf("a"), groups, yields)).isEmpty()
    }

    @Test
    fun `a backed seed is asked after the other seeds of its interest`() {
        val seeds = listOf(seed("stories-spent"), seed("stories-b", 90.0), seed("stories-c", 80.0))

        assertThat(select(seeds, maxSeeds = 2, last = emptySet())).containsExactly("stories-spent", "stories-b").inOrder()
        assertThat(select(seeds, maxSeeds = 2, last = setOf("stories-spent"))).containsExactly("stories-b", "stories-c").inOrder()
    }

    @Test
    fun `its interest keeps its turn among the others`() {
        val seeds = listOf(seed("stories-spent"), seed("stories-b", 95.0), seed("films-a", 90.0), seed("games-a", 85.0))

        val picked = select(seeds, maxSeeds = 3, last = setOf("stories-spent"))

        assertThat(picked).containsExactly("stories-b", "films-a", "games-a").inOrder()
    }

    @Test
    fun `alone of its interest it takes the interest's turn`() {
        val seeds = listOf(seed("stories-spent"), seed("films-a", 90.0))

        assertThat(select(seeds, maxSeeds = 2, last = setOf("stories-spent"))).containsExactly("stories-spent", "films-a").inOrder()
    }

    @Test
    fun `the lasting seed of an interest is the backed one only when it has no other`() {
        val mass = mapOf("stories" to 0.6)
        val liked = seed("stories-spent", source = GraphSeedSource.LIKED)
        val saved = seed("stories-saved", source = GraphSeedSource.PLAYLIST)

        fun lasting(candidates: List<GraphSeedInput>) =
            GraphSeedSelector.selectLongTermSeed(
                candidates,
                emptySet(),
                mass,
                { it },
                groupOf = groupOf,
                lastInGroup = setOf("stories-spent"),
            )

        assertThat(lasting(listOf(liked, saved))).isEqualTo("stories-saved")
        assertThat(lasting(listOf(liked))).isEqualTo("stories-spent")
    }
}
