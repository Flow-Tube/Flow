/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** A first load reads the brain ahead and picks its related seeds from it while the search queries are made (#907). */
class NeuroSeedPickAheadTest {
    private val now = System.currentTimeMillis()
    private val brain =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5)),
            totalInteractions = 300,
            hasCompletedOnboarding = true,
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
            languageProfile = "en",
            keyLanguage = "en",
            blockedChannels = setOf("blocked-channel"),
        )

    private fun engine() =
        FlowNeuroEngine(
            mockk(relaxed = true),
            mockk(relaxed = true) { coEvery { load() } returns brain },
            NeuroContentStore(mockk(relaxed = true), persisted = false),
            NeuroCategoryStore(mockk(relaxed = true)),
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { false },
        )

    private fun seed(
        id: String,
        title: String,
        hoursAgo: Long,
        channelId: String = "",
    ) = GraphSeedInput(
        id = id,
        title = title,
        channelId = channelId,
        source = GraphSeedSource.WATCH_HISTORY,
        engagementWeight = 1.0,
        timestamp = now - hoursAgo * 3_600_000L,
        durationSec = 600,
        percentWatched = 100.0,
    )

    private val recent =
        listOf(
            seed("zig", "Zig server internals", hoursAgo = 1),
            seed("kettle", "Kettle descaling at home", hoursAgo = 5),
            seed("blocked", "Zig server tuning", hoursAgo = 2, channelId = "blocked-channel"),
            seed("bread", "Sourdough bread for beginners", hoursAgo = 30),
        )
    private val lasting = listOf(seed("old", "Zig allocators in practice", hoursAgo = 900))

    @Test
    fun `the brain read ahead is the engine's brain`() =
        runBlocking<Unit> {
            val engine = engine()

            assertThat(engine.seedPickBrain()).isEqualTo(engine.getBrainSnapshot())
            engine.shutdown()
        }

    @Test
    fun `a pick from the brain read ahead is the pick the engine makes itself`() =
        runBlocking<Unit> {
            val plain = engine()
            val ahead = engine()

            val picked = ahead.selectRelatedSeedsFrom(ahead.seedPickBrain(), recent, 3, lasting)

            assertThat(picked).isEqualTo(plain.selectRelatedSeeds(recent, 3, lasting))
            assertThat(picked).isNotEmpty()
            plain.shutdown()
            ahead.shutdown()
        }

    @Test
    fun `it leaves out what the brain blocks`() =
        runBlocking<Unit> {
            val engine = engine()

            assertThat(engine.selectRelatedSeedsFrom(engine.seedPickBrain(), recent, 4, lasting)).doesNotContain("blocked")
            engine.shutdown()
        }

    @Test
    fun `its seeds rest afterwards as after any pick`() =
        runBlocking<Unit> {
            val engine = engine()

            val first = engine.selectRelatedSeedsFrom(engine.seedPickBrain(), recent, 1, emptyList())
            val second = engine.selectRelatedSeeds(recent, maxSeeds = 1)

            assertThat(engine.getBrainSnapshot().recentRelatedSeeds.keys).containsAtLeastElementsIn(first)
            assertThat(second).isNotEqualTo(first)
            engine.shutdown()
        }

    @Test
    fun `nothing to pick from picks nothing`() =
        runBlocking<Unit> {
            val engine = engine()

            assertThat(engine.selectRelatedSeedsFrom(engine.seedPickBrain(), emptyList(), 4, lasting)).isEmpty()
            assertThat(engine.getBrainSnapshot().recentRelatedSeeds).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a pick made while the queries are generated is the same pick and the same queries are made`() =
        runBlocking<Unit> {
            val alone = engine()
            val beside = engine()
            val queriesAlone = alone.generateDiscoveryQueries(resetDepth = true)
            val pickedAlone = alone.selectRelatedSeeds(recent, 3, lasting)

            val from = beside.seedPickBrain()
            val picking = async { beside.selectRelatedSeedsFrom(from, recent, 3, lasting) }
            val queries = beside.generateDiscoveryQueries(resetDepth = true)

            assertThat(picking.await()).isEqualTo(pickedAlone)
            assertThat(queries).containsExactlyElementsIn(queriesAlone)
            alone.shutdown()
            beside.shutdown()
        }
}
