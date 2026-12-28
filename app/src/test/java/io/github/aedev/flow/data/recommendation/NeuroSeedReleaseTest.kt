/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** A picked seed rests six hours; one whose list never came is taken off that rest and can be picked again (#907). */
class NeuroSeedReleaseTest {
    private val now = System.currentTimeMillis()
    private val brain =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5)),
            totalInteractions = 300,
            hasCompletedOnboarding = true,
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
            languageProfile = "en",
            keyLanguage = "en",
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
    ) = GraphSeedInput(
        id = id,
        title = title,
        channelId = "",
        source = GraphSeedSource.WATCH_HISTORY,
        engagementWeight = 1.0,
        timestamp = now - hoursAgo * 3_600_000L,
        durationSec = 600,
        percentWatched = 100.0,
    )

    private val seeds =
        listOf(seed("newer", "Zig server internals", hoursAgo = 1), seed("older", "Kettle descaling at home", hoursAgo = 30))

    @Test
    fun `a picked seed rests, so the next pick is another one`() =
        runBlocking<Unit> {
            val engine = engine()

            val first = engine.selectRelatedSeeds(seeds, maxSeeds = 1)
            val second = engine.selectRelatedSeeds(seeds, maxSeeds = 1)

            assertThat(second).isNotEqualTo(first)
        }

    @Test
    fun `a released seed is picked again`() =
        runBlocking<Unit> {
            val engine = engine()
            val first = engine.selectRelatedSeeds(seeds, maxSeeds = 1)

            engine.releaseRelatedSeeds(first)

            assertThat(engine.selectRelatedSeeds(seeds, maxSeeds = 1)).isEqualTo(first)
        }

    @Test
    fun `releasing one seed leaves the other on its rest`() =
        runBlocking<Unit> {
            val engine = engine()
            val picked = engine.selectRelatedSeeds(seeds, maxSeeds = 2)
            assertThat(picked).containsExactly("newer", "older")

            engine.releaseRelatedSeeds(listOf("older"))

            assertThat(engine.getBrainSnapshot().recentRelatedSeeds.keys).containsExactly("newer")
        }

    @Test
    fun `releasing a seed that was not picked changes nothing`() =
        runBlocking<Unit> {
            val engine = engine()
            engine.selectRelatedSeeds(seeds, maxSeeds = 1)
            val before = engine.getBrainSnapshot().recentRelatedSeeds

            engine.releaseRelatedSeeds(listOf("unknown"))
            engine.releaseRelatedSeeds(emptyList())

            assertThat(engine.getBrainSnapshot().recentRelatedSeeds).isEqualTo(before)
        }
}
