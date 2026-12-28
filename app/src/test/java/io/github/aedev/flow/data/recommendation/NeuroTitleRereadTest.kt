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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

/** Vectors kept from an earlier title table do not compare with the new one's: their titles are read again, once. */
class NeuroTitleRereadTest {
    private val tokenizer = NeuroTokenizer()
    private val recipes = listOf("Борщ простой рецепт", "Пельмени как у бабушки", "Сырники пошаговый рецепт", "Плов секреты приготовления")
    private val oldVector = NeuroTitleVectors.pack(FloatArray(NeuroTitleVectors.DIMENSIONS) { if (it == 0) 1f else 0f })
    private val history = List(NeuroLiveInterests.MIN_PLAYS + 5) { LiveTitlePlay("v$it", recipes[it % recipes.size], 900L + it) }

    private fun readNow(title: String): String =
        NeuroTitleVectors.pack(checkNotNull(NeuroLiveTitles(tokenizer, store(NeuroContentStore.ContentIndex())).vectorOf(title)))

    private fun store(index: NeuroContentStore.ContentIndex) =
        NeuroContentStore(mockk(relaxed = true), persisted = false).apply { adopt(index) }

    /** Enough plays to judge by, kept at their own times, as a version with the table before this one wrote them. */
    private fun fromBefore(
        plays: Int = history.size,
        turnedDown: Map<String, NeuroContentStore.StoredPlay> = emptyMap(),
    ) = NeuroContentStore.ContentIndex(
        plays = (0 until plays).associate { "v$it" to NeuroContentStore.StoredPlay(oldVector, 100L + it) },
        turnedDown = turnedDown,
    )

    private fun engine(store: NeuroContentStore): FlowNeuroEngine {
        val storage: NeuroStorage =
            mockk(relaxed = true) {
                coEvery { load() } returns UserBrain(schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION, languageProfile = "ru")
            }
        return FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { true },
        )
    }

    @Test
    fun `kept plays are read again from the watch history at the time they were kept`() =
        runBlocking<Unit> {
            val store = store(fromBefore())
            val engine = engine(store)
            assertThat(store.titlesOutdated).isTrue()

            engine.backfillLivePlays { history }

            assertThat(store.titlesOutdated).isFalse()
            assertThat(store.playsById()).hasSize(history.size)
            assertThat(store.playsById().getValue("v1")).isEqualTo(NeuroContentStore.StoredPlay(readNow(recipes[1]), 101L))
            assertThat(store.plays().map { it.v }).doesNotContain(oldVector)
            engine.shutdown()
        }

    @Test
    fun `they are read again once and the next start leaves the history alone`() =
        runBlocking<Unit> {
            val store = store(fromBefore())
            val first = engine(store)
            first.backfillLivePlays { history }
            first.shutdown()
            val written = Json.encodeToString(store.index())

            var reads = 0
            val next = engine(store(Json.decodeFromString(written)))
            next.backfillLivePlays {
                reads++
                history
            }

            assertThat(reads).isEqualTo(0)
            next.shutdown()
        }

    @Test
    fun `a history that cannot be read keeps the plays and leaves the reading for the next start`() =
        runBlocking<Unit> {
            val store = store(fromBefore())
            val engine = engine(store)

            engine.backfillLivePlays { error("database closed") }

            assertThat(store.plays()).hasSize(history.size)
            assertThat(store.index().titleTable).isEqualTo(0)
            engine.shutdown()

            val restarted = store(store.index())
            val next = engine(restarted)
            next.backfillLivePlays { history }
            assertThat(restarted.titlesOutdated).isFalse()
            next.shutdown()
        }

    @Test
    fun `a play the history no longer holds stays and one whose title is no longer read goes`() =
        runBlocking<Unit> {
            val store = store(fromBefore())
            val engine = engine(store)
            val rows =
                history.drop(1).map {
                    if (it.videoId ==
                        "v2"
                    ) {
                        LiveTitlePlay("v2", "როგორ გამოვაცხოთ სახლის პური 2026", it.at)
                    } else {
                        it
                    }
                }

            engine.backfillLivePlays { rows }

            assertThat(store.playsById().getValue("v0").v).isEqualTo(oldVector)
            assertThat(store.playsById()).doesNotContainKey("v2")
            assertThat(store.playsById()).hasSize(history.size - 1)
            engine.shutdown()
        }

    @Test
    fun `a turned-down video that was also watched is read again and the others keep their time to lapse`() =
        runBlocking<Unit> {
            val now = System.currentTimeMillis()
            val down =
                mapOf(
                    "v3" to NeuroContentStore.StoredPlay(oldVector, now),
                    "never-played" to NeuroContentStore.StoredPlay(oldVector, now),
                )
            val store = store(fromBefore(turnedDown = down))
            val engine = engine(store)

            engine.backfillLivePlays { history }

            assertThat(store.turnedDown(now)).containsExactly(
                NeuroContentStore.StoredPlay(readNow(recipes[3]), now),
                NeuroContentStore.StoredPlay(oldVector, now),
            )
            engine.shutdown()
        }

    @Test
    fun `too few plays from before are read again and filled up from the same history`() =
        runBlocking<Unit> {
            val store = store(fromBefore(plays = 3))
            val engine = engine(store)
            var reads = 0

            engine.backfillLivePlays {
                reads++
                history
            }

            assertThat(reads).isEqualTo(1)
            assertThat(store.playsById()).hasSize(history.size)
            assertThat(store.playsById().getValue("v0")).isEqualTo(NeuroContentStore.StoredPlay(readNow(recipes[0]), 100L))
            assertThat(store.playsById().getValue("v4").at).isEqualTo(904L)
            engine.shutdown()
        }

    @Test
    fun `plays read with the table before the six added scripts are read again too`() {
        val before = fromBefore().copy(titleTable = 2)
        assertThat(store(before).titlesOutdated).isTrue()
        assertThat(store(before.copy(titleTable = NeuroTitleVectors.TABLE_VERSION)).titlesOutdated).isFalse()
    }

    @Test
    fun `a store that kept no titles has nothing to read again`() {
        assertThat(store(NeuroContentStore.ContentIndex()).titlesOutdated).isFalse()
        assertThat(NeuroContentStore(mockk(relaxed = true)).titlesOutdated).isFalse()
    }
}
