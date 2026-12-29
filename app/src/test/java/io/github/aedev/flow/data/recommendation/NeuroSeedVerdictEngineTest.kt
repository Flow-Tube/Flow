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

/** The engine weighs a seed's verdict before it holds the seed back: a second look, the seed's interest, the viewer's other seeds (#907). */
class NeuroSeedVerdictEngineTest {
    private val now = System.currentTimeMillis()
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    private fun engine(store: NeuroContentStore): FlowNeuroEngine {
        val brain =
            UserBrain(
                globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5)),
                totalInteractions = 300,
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

    private fun video(
        id: String,
        title: String,
    ) = Video(
        id = id,
        title = title,
        channelName = "Channel $id",
        channelId = "channel-$id",
        thumbnailUrl = "",
        duration = 900,
        viewCount = 0L,
        uploadDate = "2 days ago",
    )

    private fun onSubject(count: Int) = List(count) { video("on-$it", "Zig server internals part $it") }

    private fun offSubject(count: Int) = List(count) { video("off-$it", "Banana bread baking afternoon $it") }

    private fun list(
        fetched: Int,
        videos: List<Video>,
    ) = SeedList(fetched, videos)

    private val works = "works" to list(12, onSubject(12))
    private val dead = list(12, offSubject(12))

    private fun seed(
        id: String,
        title: String,
        percentWatched: Double = 100.0,
    ) = GraphSeedInput(
        id = id,
        title = title,
        channelId = "",
        source = GraphSeedSource.WATCH_HISTORY,
        engagementWeight = 1.0,
        timestamp = now,
        durationSec = 600,
        percentWatched = percentWatched,
    )

    @Test
    fun `one result in a whole list waits for a second look`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store).apply { initialize() }

            engine.noteSeedResults(mapOf("seed" to list(12, onSubject(1)), works), emptySet(), now)

            assertThat(store.seedYields(now).getValue("seed").passed).isEqualTo(1)
            assertThat(engine.spentSeeds(now)).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `one result again some hours later spends the seed`() =
        runBlocking<Unit> {
            val engine = engine(store()).apply { initialize() }
            engine.noteSeedResults(mapOf("seed" to list(12, onSubject(1)), works), emptySet(), now)

            engine.noteSeedResults(mapOf("seed" to list(12, onSubject(1))), emptySet(), now + 6 * hour)

            assertThat(engine.spentSeeds(now + 6 * hour)).containsExactly("seed")
            engine.shutdown()
        }

    @Test
    fun `two results at the second look keep it`() =
        runBlocking<Unit> {
            val engine = engine(store()).apply { initialize() }
            engine.noteSeedResults(mapOf("seed" to list(12, onSubject(1)), works), emptySet(), now)

            engine.noteSeedResults(mapOf("seed" to list(12, onSubject(2))), emptySet(), now + 6 * hour)

            assertThat(engine.spentSeeds(now + 6 * hour)).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a spent seed is asked again after a week`() =
        runBlocking<Unit> {
            val engine = engine(store()).apply { initialize() }
            engine.noteSeedResults(mapOf("seed" to dead, works), emptySet(), now)

            assertThat(engine.spentSeeds(now + 6 * day)).containsExactly("seed")
            assertThat(engine.spentSeeds(now + 7 * day)).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `results only too old for Home spend a seed for Home and not for the chips`() =
        runBlocking<Unit> {
            val engine = engine(store()).apply { initialize() }
            val oldButOnSubject = SeedList(fetched = 12, showable = emptyList(), ofAnyAge = onSubject(9))
            val nothingOfAnyAge = SeedList(fetched = 12, showable = emptyList(), ofAnyAge = offSubject(9))

            engine.noteSeedResults(mapOf("old" to oldButOnSubject, "dead" to nothingOfAnyAge, works), emptySet(), now)

            assertThat(engine.spentSeeds(now)).containsExactly("old", "dead")
            assertThat(engine.seedsSpentAtAnyAge(now)).containsExactly("dead")
            engine.shutdown()
        }

    @Test
    fun `with too few seeds that bring anything none is held back`() =
        runBlocking<Unit> {
            val engine = engine(store()).apply { initialize() }
            val seeds = List(5) { seed("dead-$it", "Qworp flumbit handbook $it", 100.0 - it) }
            engine.noteSeedResults(seeds.take(4).associate { it.id to dead } + works, emptySet(), now)
            assertThat(engine.spentSeeds(now)).hasSize(4)

            engine.noteSeedResults(mapOf("dead-4" to dead), emptySet(), now)

            assertThat(engine.spentSeeds(now)).isEmpty()
            assertThat(engine.selectRelatedSeeds(seeds, maxSeeds = 2)).isNotEmpty()
            engine.shutdown()
        }

    @Test
    fun `before the interests were learned from titles a spent seed is left out whatever its neighbours brought`() =
        runBlocking<Unit> {
            val engine = engine(store()).apply { initialize() }
            val seeds = listOf(seed("spent", "Zig server internals"), seed("good", "Zig server tuning", 90.0))
            engine.noteSeedResults(mapOf("spent" to dead, "good" to list(12, onSubject(12))), emptySet(), now)

            assertThat(engine.selectRelatedSeeds(seeds, maxSeeds = 4)).containsExactly("good")
            engine.shutdown()
        }

    @Test
    fun `once they were, a spent seed of an interest that works is asked after its other seeds`() =
        runBlocking<Unit> {
            val store = store()
            store.replaceWatched(
                mapOf("good" to NeuroContentStore.StoredWatch(share = 0.9f, at = now, words = listOf("zig", "server"))),
                now,
            )
            val engine = engine(store).apply { initialize() }
            val seeds = listOf(seed("spent", "Zig server internals"), seed("good", "Zig server tuning", 90.0))
            engine.noteSeedResults(mapOf("spent" to dead, "good" to list(12, onSubject(12))), emptySet(), now)

            assertThat(engine.spentSeeds(now)).containsExactly("spent")
            assertThat(engine.selectRelatedSeeds(seeds, maxSeeds = 4)).containsExactly("good", "spent").inOrder()
            engine.shutdown()
        }

    @Test
    fun `a spent seed of an interest with no working seed is left out as before`() =
        runBlocking<Unit> {
            val store = store()
            store.replaceWatched(
                mapOf("good" to NeuroContentStore.StoredWatch(share = 0.9f, at = now, words = listOf("zig", "server"))),
                now,
            )
            val engine = engine(store).apply { initialize() }
            val seeds = listOf(seed("spent", "Qworp flumbit handbook"), seed("good", "Zig server tuning", 90.0))
            engine.noteSeedResults(mapOf("spent" to dead, "good" to list(12, onSubject(12))), emptySet(), now)

            assertThat(engine.selectRelatedSeeds(seeds, maxSeeds = 4)).containsExactly("good")
            engine.shutdown()
        }
}
