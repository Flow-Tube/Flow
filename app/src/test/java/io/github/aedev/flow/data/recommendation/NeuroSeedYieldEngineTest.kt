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

/** The engine remembers what a related seed's list brought and stops asking the ones that bring nothing (#907). */
class NeuroSeedYieldEngineTest {
    private val now = System.currentTimeMillis()

    private fun brain(
        interactions: Int = 300,
        blockedChannels: Set<String> = emptySet(),
        topics: Map<String, Double> = mapOf("zig" to 0.8, "server" to 0.5),
    ) = UserBrain(
        globalVector = ContentVector(topics = topics),
        totalInteractions = interactions,
        hasCompletedOnboarding = true,
        schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
        languageProfile = "en",
        keyLanguage = "en",
        blockedChannels = blockedChannels,
    )

    private fun engine(
        store: NeuroContentStore,
        brain: UserBrain = brain(),
    ): FlowNeuroEngine {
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
        channelId: String = "channel-$id",
    ) = Video(
        id = id,
        title = title,
        channelName = "Channel $id",
        channelId = channelId,
        thumbnailUrl = "",
        duration = 900,
        viewCount = 0L,
        uploadDate = "2 days ago",
    )

    private fun onSubject(
        count: Int,
        channelId: String? = null,
    ) = List(count) { video("on-$it", "Zig server internals part $it", channelId ?: "channel-on-$it") }

    private fun offSubject(
        count: Int,
        channelId: String? = null,
    ) = List(count) { video("off-$it", "Banana bread baking afternoon $it", channelId ?: "channel-off-$it") }

    private fun list(videos: List<Video>) = SeedList(videos.size, videos)

    /** A seed whose list fills a lane: with none, a spent seed does not tell a dead list from a floor that passes nothing. */
    private val works = "works" to list(onSubject(12))

    private fun seed(
        id: String,
        title: String,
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

    @Test
    fun `a list on the viewer's subjects is kept as what its seed brought`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store).apply { initialize() }

            engine.noteSeedResults(mapOf("seed" to list(onSubject(12))), emptySet(), now)

            assertThat(store.seedYields(now).getValue("seed").passed).isEqualTo(12)
            assertThat(engine.spentSeeds(now)).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a list with nothing on them spends its seed`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store).apply { initialize() }

            engine.noteSeedResults(mapOf("seed" to list(offSubject(12)), works), emptySet(), now)

            assertThat(store.seedYields(now).getValue("seed").judged).isEqualTo(12)
            assertThat(engine.spentSeeds(now)).containsExactly("seed")
            engine.shutdown()
        }

    @Test
    fun `results Home could not show count as fetched and not as brought`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store).apply { initialize() }

            engine.noteSeedResults(mapOf("seed" to SeedList(fetched = 14, showable = emptyList()), works), emptySet(), now)

            assertThat(engine.spentSeeds(now)).containsExactly("seed")
            engine.shutdown()
        }

    @Test
    fun `videos of a blocked channel are not brought`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, brain(blockedChannels = setOf("blocked"))).apply { initialize() }

            engine.noteSeedResults(mapOf("seed" to list(onSubject(12, channelId = "blocked")), works), emptySet(), now)

            assertThat(engine.spentSeeds(now)).containsExactly("seed")
            engine.shutdown()
        }

    @Test
    fun `videos of a followed channel are, whatever their titles`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store).apply { initialize() }

            engine.noteSeedResults(mapOf("seed" to list(offSubject(12, channelId = "followed"))), setOf("followed"), now)

            assertThat(engine.spentSeeds(now)).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a list cut short spends nothing`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store).apply { initialize() }

            engine.noteSeedResults(mapOf("seed" to list(offSubject(4)), "none" to SeedList(0, emptyList())), emptySet(), now)

            assertThat(engine.spentSeeds(now)).isEmpty()
            assertThat(store.seedYields(now)).doesNotContainKey("none")
            engine.shutdown()
        }

    @Test
    fun `nothing is noted for a viewer the relevance floor does not judge yet`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, brain(interactions = NeuroScoring.COLD_START_THRESHOLD - 1)).apply { initialize() }

            engine.noteSeedResults(mapOf("seed" to list(offSubject(12))), emptySet(), now)

            assertThat(store.seedYields(now)).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a spent seed is not picked and the next one takes its place`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store).apply { initialize() }
            val seeds =
                listOf(
                    seed("first", "Zig server internals"),
                    seed("second", "Sourdough starter care", 90.0),
                    seed("third", "Fountain pen inks", 80.0),
                )
            engine.noteSeedResults(mapOf("first" to list(offSubject(12)), works), emptySet(), now)

            val picked = engine.selectRelatedSeeds(seeds, maxSeeds = 2)

            assertThat(picked).containsExactly("second", "third")
            engine.shutdown()
        }

    @Test
    fun `a spent seed stays out even when it is the only one`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store).apply { initialize() }
            engine.noteSeedResults(mapOf("only" to list(offSubject(12)), works), emptySet(), now)

            assertThat(engine.selectRelatedSeeds(listOf(seed("only", "Zig server internals")), maxSeeds = 4)).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `a spent seed is not the lasting seed either`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, brain(topics = mapOf("zig" to 0.8, "server" to 0.5, "sourdough" to 0.6))).apply { initialize() }
            val recent = listOf(seed("r1", "Zig server internals"), seed("r2", "Zig server tuning", 90.0))
            val lasting = listOf(seed("liked", "Sourdough starter care", source = GraphSeedSource.LIKED))
            assertThat(engine.selectRelatedSeeds(recent, maxSeeds = 2, longTermCandidates = lasting)).contains("liked")
            engine.noteSeedResults(mapOf("liked" to list(offSubject(12)), works), emptySet(), now)

            assertThat(engine.selectRelatedSeeds(recent, maxSeeds = 2, longTermCandidates = lasting)).doesNotContain("liked")
            engine.shutdown()
        }

    private val odd =
        listOf(
            seed("odd1", "Qworp flumbit handbook"),
            seed("odd2", "Zanth orvil diaries"),
            seed("odd3", "Mibble crant evening"),
            seed("odd4", "Trusk wenlo journey"),
        )

    @Test
    fun `filed by first words four odd videos push the viewer's subject out`() =
        runBlocking<Unit> {
            val engine = engine(store()).apply { initialize() }

            val picked = engine.selectRelatedSeeds(odd + seed("zig", "Zig server internals", 75.0), maxSeeds = 4)

            assertThat(picked).doesNotContain("zig")
            engine.shutdown()
        }

    @Test
    fun `once the interests were learned from titles the subject keeps a seed`() =
        runBlocking<Unit> {
            val store = store()
            store.replaceWatched(
                mapOf("zig" to NeuroContentStore.StoredWatch(share = 0.75f, at = now, words = listOf("zig", "server"))),
                now,
            )
            val engine = engine(store).apply { initialize() }

            val picked = engine.selectRelatedSeeds(odd + seed("zig", "Zig server internals", 75.0), maxSeeds = 4)

            assertThat(picked).contains("zig")
            assertThat(picked).hasSize(4)
            engine.shutdown()
        }

    @Test
    fun `a liked video never watched is filed by its title read the same way`() =
        runBlocking<Unit> {
            val store = store()
            store.replaceWatched(
                mapOf("watched" to NeuroContentStore.StoredWatch(share = 1f, at = now, words = listOf("zig", "server"))),
                now,
            )
            val engine = engine(store).apply { initialize() }
            val liked = seed("liked", "Zig server tuning", 75.0, GraphSeedSource.LIKED)

            val picked = engine.selectRelatedSeeds(odd + liked, maxSeeds = 4)

            assertThat(picked).contains("liked")
            engine.shutdown()
        }
}
