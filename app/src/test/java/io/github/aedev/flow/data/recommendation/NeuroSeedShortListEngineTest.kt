/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** A related list that comes back empty or cut short judges no seed, and the engine counts that it happened. */
class NeuroSeedShortListEngineTest {
    private val now = System.currentTimeMillis()

    private fun engine(
        store: NeuroContentStore,
        interactions: Int = 300,
    ): FlowNeuroEngine {
        val brain =
            UserBrain(
                globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5)),
                totalInteractions = interactions,
                hasCompletedOnboarding = true,
                schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
                languageProfile = "en",
                keyLanguage = "en",
            )
        val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
        return FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            NeuroCategoryStore(mockk(relaxed = true)),
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { false },
        )
    }

    private fun store() = NeuroContentStore(mockk(relaxed = true), persisted = false)

    private fun wholeList() =
        List(12) {
            Video(
                id = "on-$it",
                title = "Zig server internals part $it",
                channelName = "Channel $it",
                channelId = "channel-$it",
                thumbnailUrl = "",
                duration = 900,
                viewCount = 0L,
                uploadDate = "2 days ago",
            )
        }

    @Test
    fun `an empty list and a cut one are counted and spend no seed`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store)
            engine.initialize()

            engine.noteSeedResults(
                mapOf(
                    "empty" to SeedList(0, emptyList()),
                    "cut" to SeedList(4, wholeList().take(4)),
                    "whole" to SeedList(12, wholeList()),
                ),
                emptySet(),
                now,
            )

            val day = store.seedDays().values.single()
            assertThat(day.short).isEqualTo(2)
            assertThat(day.lists).isEqualTo(1)
            assertThat(engine.spentSeeds(now)).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a load whose lists all came back empty is still counted`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store)
            engine.initialize()

            engine.noteSeedResults(mapOf("a" to SeedList(0, emptyList()), "b" to SeedList(0, emptyList())), emptySet(), now)

            assertThat(
                store
                    .seedDays()
                    .values
                    .single()
                    .short,
            ).isEqualTo(2)
            engine.shutdown()
        }

    @Test
    fun `nothing is counted while the floor is not applied yet`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, interactions = 3)
            engine.initialize()

            engine.noteSeedResults(mapOf("empty" to SeedList(0, emptyList()), "whole" to SeedList(12, wholeList())), emptySet(), now)

            assertThat(store.seedDays()).isEmpty()
            engine.shutdown()
        }
}
