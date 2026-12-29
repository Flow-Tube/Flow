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
import kotlin.math.cos
import kotlin.math.sin

/** Not interested lasts: cards like the turned-down title are held back unless the viewer watches something nearer (#907). */
class NeuroTurnedDownTest {
    private val tokenizer = NeuroTokenizer()

    /** A unit vector at [degrees] from the first axis, so the cosine of two is the cosine of their angle. */
    private fun at(degrees: Double) = floatArrayOf(cos(Math.toRadians(degrees)).toFloat(), sin(Math.toRadians(degrees)).toFloat())

    private val productTitles =
        listOf(
            "Robot vacuum cleaner review after six months",
            "Best robot vacuum cleaner for pet hair",
            "Robot vacuum cleaner buying guide",
        )
    private val showTitles =
        listOf(
            "Sourdough bread for beginners",
            "My sourdough bread failed again",
            "Sourdough bread in a dutch oven",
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
    fun `nothing turned down holds nothing`() {
        assertThat(NeuroTurnedDown.NONE.isEmpty).isTrue()
        assertThat(NeuroTurnedDown.NONE.holds(at(0.0))).isFalse()
        assertThat(NeuroTurnedDown(emptyList(), listOf(at(0.0))).holds(at(0.0))).isFalse()
    }

    @Test
    fun `a card like a turned-down title is held and one about something else is not`() {
        val down = NeuroTurnedDown(listOf(at(0.0)), emptyList())

        assertThat(down.isEmpty).isFalse()
        assertThat(down.holds(at(10.0))).isTrue()
        assertThat(down.holds(at(80.0))).isFalse()
    }

    @Test
    fun `the line between like and unlike is the nearness`() {
        val down = NeuroTurnedDown(listOf(at(0.0)), emptyList())
        val edge = Math.toDegrees(kotlin.math.acos(NeuroTurnedDown.NEAR))

        assertThat(down.holds(at(edge - 1))).isTrue()
        assertThat(down.holds(at(edge + 1))).isFalse()
    }

    @Test
    fun `a card nearer to something played is not held`() {
        val down = NeuroTurnedDown(listOf(at(0.0)), listOf(at(40.0)))

        assertThat(down.holds(at(30.0))).isFalse()
        assertThat(down.holds(at(5.0))).isTrue()
    }

    @Test
    fun `a card as near to a play as to the turned-down title is not held`() {
        val down = NeuroTurnedDown(listOf(at(0.0)), listOf(at(40.0)))

        assertThat(down.holds(at(20.0))).isFalse()
    }

    @Test
    fun `the nearest of several turned-down titles and of several plays decide`() {
        val down = NeuroTurnedDown(listOf(at(0.0), at(90.0)), listOf(at(45.0), at(200.0)))

        assertThat(down.holds(at(85.0))).isTrue()
        assertThat(down.holds(at(50.0))).isFalse()
    }

    @Test
    fun `the store keeps a turned-down title until it is taken back`() {
        val store = store()

        store.putTurnedDown("a", "packed", 5 * DAY)
        assertThat(store.turnedDown(6 * DAY).map { it.at }).containsExactly(5 * DAY)

        store.removeTurnedDown("a")
        assertThat(store.turnedDown(6 * DAY)).isEmpty()
    }

    @Test
    fun `the store counts a change when a title is turned down or taken back and not otherwise`() {
        val store = store()
        val start = store.revision

        store.putTurnedDown("", "packed", DAY)
        store.putTurnedDown("a", "", DAY)
        store.removeTurnedDown("a")
        assertThat(store.revision).isEqualTo(start)

        store.putTurnedDown("a", "packed", DAY)
        assertThat(store.revision).isEqualTo(start + 1)
        store.removeTurnedDown("a")
        assertThat(store.revision).isEqualTo(start + 2)
    }

    @Test
    fun `a turned-down title lasts ninety days`() {
        val store = store()
        store.putTurnedDown("a", "packed", 0L)

        assertThat(store.turnedDown(NeuroTurnedDown.LASTS_MS - 1)).hasSize(1)
        assertThat(store.turnedDown(NeuroTurnedDown.LASTS_MS)).isEmpty()
        assertThat(NeuroTurnedDown.LASTS_MS).isEqualTo(90 * DAY)
    }

    @Test
    fun `turning the same subject down again keeps it held from the later day`() {
        val store = store()
        store.putTurnedDown("a", "packed", 0L)
        store.putTurnedDown("b", "packed", 60 * DAY)

        assertThat(store.turnedDown(100 * DAY).map { it.at }).containsExactly(60 * DAY)
    }

    @Test
    fun `clearing the store forgets what was turned down`() =
        runBlocking<Unit> {
            val store = store()
            store.putTurnedDown("a", "packed", DAY)

            store.clear()

            assertThat(store.turnedDown(2 * DAY)).isEmpty()
        }

    @Test
    fun `live interests are judged by the newest plays while all kept plays are compared with`() {
        val store = store()
        repeat(NeuroLiveInterests.MAX_PLAYS + 50) { store.putPlay("v$it", "packed", (it + 1) * DAY) }

        assertThat(store.plays()).hasSize(NeuroLiveInterests.MAX_PLAYS)
        assertThat(store.plays().minOf { it.at }).isEqualTo(51 * DAY)
        assertThat(store.playsKept()).hasSize(NeuroLiveInterests.MAX_PLAYS + 50)
        assertThat(store.playsKept().first().at).isEqualTo((NeuroLiveInterests.MAX_PLAYS + 50) * DAY)
    }

    @Test
    fun `no more than eight hundred plays are kept`() {
        val store = store()
        repeat(850) { store.putPlay("v$it", "packed", (it + 1) * DAY) }

        assertThat(store.playsKept()).hasSize(800)
        assertThat(store.playsKept().last().at).isEqualTo(51 * DAY)
    }

    @Test
    fun `a card like a turned-down title goes with the held ones and the rest stay`() {
        val store = store()
        val live = NeuroLiveTitles(tokenizer, store)
        live.turnedDown(video("down", productTitles[0]), System.currentTimeMillis())

        val split = live.split(listOf(video("p", productTitles[1]), video("s", showTitles[0])))

        assertThat(split.passed.map { it.id }).containsExactly("p")
        assertThat(split.live.map { it.id }).containsExactly("s")
    }

    @Test
    fun `a subject the viewer plays is not held with the one they turned down`() {
        val store = store()
        val live = NeuroLiveTitles(tokenizer, store)
        live.played(video("watched", productTitles[2]), System.currentTimeMillis())
        live.turnedDown(video("down", productTitles[0]), System.currentTimeMillis())

        val split = live.split(listOf(video("p", productTitles[2] + " part 2")))

        assertThat(split.passed).isEmpty()
        assertThat(split.live.map { it.id }).containsExactly("p")
    }

    @Test
    fun `a title turned down more than ninety days ago holds nothing`() {
        val store = store()
        val live = NeuroLiveTitles(tokenizer, store)
        live.turnedDown(video("down", productTitles[0]), System.currentTimeMillis() - NeuroTurnedDown.LASTS_MS - DAY)

        val split = live.split(listOf(video("p", productTitles[1])))

        assertThat(split.passed).isEmpty()
        assertThat(split.live.map { it.id }).containsExactly("p")
    }

    @Test
    fun `a title turned down is kept as a vector only`() {
        val store = store()
        NeuroLiveTitles(tokenizer, store).turnedDown(video("down", productTitles[0]), DAY)

        val kept = store.turnedDown(DAY).single()
        assertThat(kept.v).doesNotContain("vacuum")
        assertThat(NeuroTitleVectors.unpack(kept.v)).isNotNull()
    }

    @Test
    fun `Not interested holds cards like it and undo lets them back`() =
        runBlocking<Unit> {
            val store = store()
            val engine = engine(store, following = true)
            engine.initialize()
            val cards = listOf(video("p", productTitles[1]), video("s", showTitles[0]))

            val revision = engine.markNotInterested(video("down", productTitles[0]))
            assertThat(engine.splitLive(cards).passed.map { it.id }).containsExactly("p")

            engine.revert(revision)
            assertThat(engine.splitLive(cards).passed).isEmpty()
            assertThat(store.turnedDown()).isEmpty()
        }

    @Test
    fun `Not interested on a Short or with title reading off holds nothing`() =
        runBlocking<Unit> {
            val store = store()
            val off = engine(store, following = false)
            off.initialize()
            off.markNotInterested(video("down", productTitles[0]))
            assertThat(store.turnedDown()).isEmpty()

            val on = engine(store, following = true)
            on.initialize()
            on.markNotInterested(video("short", productTitles[0], isShort = true))
            assertThat(store.turnedDown()).isEmpty()
        }

    private companion object {
        const val DAY = 86_400_000L
    }
}
