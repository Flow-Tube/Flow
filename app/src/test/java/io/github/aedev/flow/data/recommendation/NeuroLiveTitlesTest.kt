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

/** Played titles are kept as vectors only, and Home is told which candidates and searches are on a live subject. */
class NeuroLiveTitlesTest {
    private val tokenizer = NeuroTokenizer()

    private val serverTitles =
        listOf(
            "Building a tiny home server from an old laptop",
            "Home server setup guide for beginners",
            "My home server rack tour",
            "Best cheap mini PC for a home server",
            "Home server storage: which drives to buy",
            "Running a home server on 10 watts",
            "Home server backups done right",
            "Home lab networking for a home server",
        )

    private fun video(
        id: String,
        title: String,
        isShort: Boolean = false,
    ) = Video(
        id = id,
        title = title,
        channelName = "Channel $id",
        channelId = "ch-$id",
        thumbnailUrl = "",
        duration = 900,
        viewCount = 10_000,
        uploadDate = "2 days ago",
        timestamp = 0L,
        isShort = isShort,
    )

    private fun store() = NeuroContentStore(mockk(relaxed = true))

    /** [count] plays of home-server titles, one a day, ending on day [lastDay]. */
    private fun play(
        live: NeuroLiveTitles,
        count: Int,
        lastDay: Int = 400,
        titles: List<String> = serverTitles,
        prefix: String = "server",
    ) {
        repeat(
            count,
        ) { live.played(video("$prefix-$it", "${titles[it % titles.size]} part ${it / titles.size + 1}"), (lastDay - it) * DAY) }
    }

    private fun engine(
        store: NeuroContentStore,
        following: Boolean,
    ): FlowNeuroEngine {
        val brain = UserBrain(schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION, languageProfile = "en")
        val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
        return FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { following },
        )
    }

    @Test
    fun `a play is kept as a packed vector and a time, never as its title`() {
        val store = store()
        NeuroLiveTitles(tokenizer, store).played(video("a", serverTitles[0]), 5 * DAY)
        val play = store.plays().single()
        assertThat(play.at).isEqualTo(5 * DAY)
        assertThat(NeuroTitleVectors.unpack(play.v)).isNotNull()
        assertThat(play.v).doesNotContain("server")
        assertThat(play.v.length).isLessThan(180)
    }

    @Test
    fun `playing a video again moves its play instead of adding one, and the oldest plays are dropped`() {
        val store = store()
        val live = NeuroLiveTitles(tokenizer, store)
        live.played(video("a", serverTitles[0]), 1 * DAY)
        live.played(video("a", serverTitles[0]), 9 * DAY)
        assertThat(store.plays().single().at).isEqualTo(9 * DAY)
        repeat(NeuroLiveInterests.MAX_PLAYS + 50) { live.played(video("v$it", serverTitles[it % serverTitles.size]), (20 + it) * DAY) }
        assertThat(store.plays()).hasSize(NeuroLiveInterests.MAX_PLAYS)
        assertThat(store.plays().minOf { it.at }).isAtLeast(60 * DAY)
    }

    @Test
    fun `a candidate on the played subject is live and one on another subject has passed`() {
        val store = store()
        val live = NeuroLiveTitles(tokenizer, store).apply { strength = LiveStrength.FULL }
        play(live, 60)
        assertThat(live.interests().ready).isTrue()
        val candidates =
            listOf(
                video("c1", "Slow cooked lamb shoulder | Sunday roast"),
                video("c2", "I built a home server for 100 dollars"),
                video("c3", "The best budget phones of the year, ranked"),
                video("c4", "Home server mistakes I made in my first year"),
            )
        val split = live.split(candidates)
        assertThat(split.live.map { it.id }).containsExactly("c2", "c4").inOrder()
        assertThat(split.passed.map { it.id }).containsExactly("c1", "c3")
    }

    @Test
    fun `a subject played weeks of play ago has passed and comes back when it is played again`() {
        val store = store()
        val live = NeuroLiveTitles(tokenizer, store).apply { strength = LiveStrength.FULL }
        val phones =
            listOf("iPhone 18 Pro review", "Pixel 11 Pro camera test", "Galaxy Z Fold 8 unboxing", "Best phones of the year ranked")
        play(live, 30, lastDay = 300, titles = phones, prefix = "phone")
        play(live, 60, lastDay = 400)
        val phone = video("p", "Pixel 11 Pro vs iPhone 18 Pro: which phone to buy")
        assertThat(live.split(listOf(phone)).passed).containsExactly(phone)
        live.played(video("phone-new", "Pixel 11 Pro long term review"), 401 * DAY)
        assertThat(live.split(listOf(phone)).live).containsExactly(phone)
    }

    @Test
    fun `searches on a live subject go first and a thin history leaves the order alone`() {
        val store = store()
        val live = NeuroLiveTitles(tokenizer, store).apply { strength = LiveStrength.FULL }
        val queries = listOf("sunday roast recipes", "home server build", "budget phones", "home server backups")
        play(live, 10)
        assertThat(live.liveFirst(queries)).isEqualTo(queries)
        play(live, 60)
        assertThat(
            live.liveFirst(queries),
        ).containsExactly("home server build", "home server backups", "sunday roast recipes", "budget phones").inOrder()
    }

    @Test
    fun `with the switch off the engine keeps no play and holds nothing back`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, following = false)
            repeat(60) { engine.onVideoInteraction(video("s$it", serverTitles[it % serverTitles.size]), InteractionType.WATCHED, 0.9f) }
            val candidates = listOf(video("c1", "Slow cooked lamb shoulder | Sunday roast"))
            assertThat(store.plays()).isEmpty()
            assertThat(engine.splitLive(candidates).live).isEqualTo(candidates)
            engine.shutdown()
        }

    @Test
    fun `with the switch on the engine keeps opened videos but not Shorts or thumbs-downs`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, following = true)
            repeat(
                50,
            ) { engine.onVideoInteraction(video("s$it", "${serverTitles[it % serverTitles.size]} $it"), InteractionType.WATCHED, 0.9f) }
            engine.onVideoInteraction(video("sampled", "Home server power draw test"), InteractionType.SKIPPED, 0.05f)
            engine.onVideoInteraction(video("short", "Home server in 30 seconds", isShort = true), InteractionType.WATCHED, 0.9f)
            engine.onVideoInteraction(video("disliked", "Home server clickbait"), InteractionType.DISLIKED)
            assertThat(store.plays()).hasSize(51)
            engine.allowLive(LiveStrength.FULL)
            val split =
                engine.splitLive(
                    listOf(video("c1", "Slow cooked lamb shoulder | Sunday roast"), video("c2", "I built a home server for 100 dollars")),
                )
            assertThat(split.live.map { it.id }).containsExactly("c2")
            assertThat(split.passed.map { it.id }).containsExactly("c1")
            assertThat(engine.splitLive(emptyList()).live).isEmpty()
            engine.shutdown()
        }

    @Test
    fun `turning the switch on takes the plays from the watch history once and never overwrites a kept play`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, following = true)
            engine.onVideoInteraction(video("server-0", serverTitles[0]), InteractionType.WATCHED, 0.9f)
            val keptAt = store.plays().single().at
            var reads = 0
            val history: suspend () -> List<LiveTitlePlay> = {
                reads++
                (0 until 60).map { LiveTitlePlay("server-$it", "${serverTitles[it % serverTitles.size]} $it", (100 - it) * DAY) }
            }
            engine.backfillLivePlays(history)
            engine.backfillLivePlays(history)
            assertThat(reads).isEqualTo(1)
            assertThat(store.plays()).hasSize(60)
            assertThat(store.plays().count { it.at == keptAt }).isEqualTo(1)
            val offSubject = listOf(video("c1", "Slow cooked lamb shoulder | Sunday roast"))
            assertThat(engine.splitLive(offSubject).passed).isEmpty()
            assertThat(engine.liveTiers(offSubject)).containsExactly("c1", LiveTier.PASSED)
            engine.allowLive(LiveStrength.FULL)
            assertThat(engine.splitLive(offSubject).passed).hasSize(1)
            engine.shutdown()
        }

    @Test
    fun `nothing is read from the watch history while the switch is off or enough plays are kept`() =
        runBlocking<Unit> {
            var reads = 0
            val history: suspend () -> List<LiveTitlePlay> = {
                reads++
                emptyList()
            }
            val off = engine(store(), following = false)
            off.backfillLivePlays(history)
            off.shutdown()
            val full = store()
            play(NeuroLiveTitles(tokenizer, full), NeuroLiveInterests.MIN_PLAYS)
            val on = engine(full, following = true)
            on.backfillLivePlays(history)
            on.shutdown()
            assertThat(reads).isEqualTo(0)
        }

    @Test
    fun `a watch history that cannot be read leaves Home loading as it did`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, following = true)
            engine.backfillLivePlays { error("database closed") }
            val candidates = listOf(video("c1", "Slow cooked lamb shoulder | Sunday roast"))
            assertThat(store.plays()).isEmpty()
            assertThat(engine.splitLive(candidates).live).isEqualTo(candidates)
            engine.shutdown()
        }

    @Test
    fun `a history title the table cannot read is left out of the fill`() {
        val store = store()
        NeuroLiveTitles(
            tokenizer,
            store,
        ).backfill(listOf(LiveTitlePlay("a", "", DAY), LiveTitlePlay("", serverTitles[0], DAY), LiveTitlePlay("b", serverTitles[1], DAY)))
        assertThat(store.plays()).hasSize(1)
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
