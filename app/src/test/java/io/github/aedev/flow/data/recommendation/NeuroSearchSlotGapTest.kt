/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

/**
 * Search places went to interests that cannot be searched, and a blocked word was read inside
 * other words: both hid subjects the viewer watches from Home's searches.
 */
class NeuroSearchSlotGapTest {
    private val strong =
        mapOf("kimi deck" to 0.45, "home server" to 0.42, "elit gen" to 0.40, "scarf pattern" to 0.38, "tini house" to 0.36)
    private val small = mapOf("sourdough bread" to 0.05, "dutch oven" to 0.05)
    private val oneVideoWords = listOf("meadow", "lantern", "harbor", "pebble", "orchard", "thimble", "canyon", "walnut")

    private suspend fun searched(oneVideo: List<String>): Set<String> {
        val brain =
            SyntheticViewer.brain().copy(
                globalVector = ContentVector(topics = strong + oneVideo.associateWith { 0.06 } + small),
                topicEvidence =
                    strong.keys.associateWith { SyntheticViewer.seen(6) } +
                        oneVideo.associateWith { SyntheticViewer.seen(1) } +
                        small.keys.associateWith { SyntheticViewer.seen(2) },
            )
        val engine = SyntheticViewer(brain).started()
        val searches = withTimeout(60_000) { List(10) { engine.generateDiscoveryQueries(resetDepth = true) } }.flatten().toSet()
        engine.shutdown()
        return searches
    }

    @Test
    fun `words one video brought leave the places to subjects two videos brought`() =
        runBlocking<Unit> {
            val alone = searched(emptyList())
            val crowded = searched(oneVideoWords)

            assertThat(alone).containsAtLeast("sourdough bread", "dutch oven")
            assertThat(crowded).containsAtLeast("sourdough bread", "dutch oven")
            assertThat(crowded).containsNoneIn(oneVideoWords)
        }

    @Test
    fun `a blocked word leaves the subjects that only hold its letters`() =
        runBlocking<Unit> {
            val homes = listOf("Tiny House Tour", "Tiny House on Wheels", "Scarf Pattern Review", "Best Scarf Pattern")
            val rows =
                NeuroTitleRebuild.rows(
                    List(30) { SyntheticViewer.entry("h$it", homes[it % homes.size], "Homes", 60 - it) } +
                        List(30) {
                            SyntheticViewer.entry(
                                "v$it",
                                SyntheticViewer.OTHERS[it % SyntheticViewer.OTHERS.size],
                                "Workbench",
                                100 - it,
                            )
                        },
                )

            suspend fun searches(blocked: Set<String>): List<String> {
                val engine = SyntheticViewer(SyntheticViewer.brain(blocked = blocked)).rebuilt(rows)
                val all = withTimeout(60_000) { List(6) { engine.generateDiscoveryQueries(resetDepth = true) } }.flatten()
                engine.shutdown()
                return all.map { it.lowercase() }
            }

            val free = searches(emptySet())
            val blocking = searches(setOf("tin", "car"))

            assertThat(free).containsAtLeast("tiny house", "scarf pattern")
            assertThat(blocking).containsAtLeast("tiny house", "scarf pattern")
            assertThat(searches(setOf("house", "pattern")).filter { "house" in it || "pattern" in it }).isEmpty()
        }
}
