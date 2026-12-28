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

/** The engine scores a video's length against the lengths the viewer watches, once Home has read them (#907). */
class NeuroLengthEngineTest {
    private val brain =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("zig" to 0.8, "server" to 0.5), duration = 0.75),
            totalInteractions = 300,
            hasCompletedOnboarding = true,
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
            languageProfile = "en",
            keyLanguage = "en",
        )
    private val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
    private val plays = List(40) { NeuroLengthBand.Play(900 + it * 30, 600) }

    private fun engine(paused: Boolean = false) =
        FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            NeuroContentStore(mockk(relaxed = true), persisted = false),
            NeuroCategoryStore(mockk(relaxed = true)),
            learningPaused = { paused },
            titleSearching = { false },
            liveInterests = { false },
        )

    private fun card(
        id: String,
        seconds: Int,
        isShort: Boolean = false,
    ) = Video(
        id = id,
        title = "Zig Server Internals",
        channelName = "Channel $id",
        channelId = "channel-$id",
        thumbnailUrl = "",
        duration = seconds,
        viewCount = 0L,
        uploadDate = "",
        isShort = isShort,
    )

    private val clip = card("clip", 120)
    private val talk = card("talk", 1200)
    private val film = card("film", 7200)

    @Test
    fun `until the plays were read every length is scored as it always was`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }

            val taste = engine.tasteAffinity(listOf(clip, talk, film))

            assertThat(engine.lengthBand().learned).isFalse()
            assertThat(taste.getValue("talk")).isGreaterThan(taste.getValue("clip"))
            assertThat(taste.getValue("talk")).isGreaterThan(taste.getValue("film"))
            engine.shutdown()
        }

    @Test
    fun `a video shorter than the viewer watches loses taste score`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val before = engine.tasteAffinity(listOf(clip, talk))

            engine.syncLengthBand { plays }

            val after = engine.tasteAffinity(listOf(clip, talk))
            assertThat(after.getValue("clip")).isLessThan(before.getValue("clip"))
            assertThat(after.getValue("talk")).isAtLeast(before.getValue("talk"))
            engine.shutdown()
        }

    @Test
    fun `a long video is no longer held far from a viewer whose time goes to long ones`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val before = engine.tasteAffinity(listOf(film, talk))

            engine.syncLengthBand { plays + List(20) { NeuroLengthBand.Play(7200, 5400) } }

            val after = engine.tasteAffinity(listOf(film, talk))
            assertThat(after.getValue("film")).isGreaterThan(before.getValue("film"))
            assertThat(engine.lengthBand().fitOf(film)).isEqualTo(1.0)
            engine.shutdown()
        }

    @Test
    fun `too few plays change nothing`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val before = engine.tasteAffinity(listOf(clip, talk, film))

            engine.syncLengthBand { plays.take(NeuroLengthBand.MIN_PLAYS - 1) }

            assertThat(engine.tasteAffinity(listOf(clip, talk, film))).isEqualTo(before)
            engine.shutdown()
        }

    @Test
    fun `a Short keeps its score`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            val short = card("short", 40, isShort = true)
            val before = engine.tasteAffinity(listOf(short))

            engine.syncLengthBand { plays }

            assertThat(engine.tasteAffinity(listOf(short))).isEqualTo(before)
            assertThat(engine.lengthBand().isRare(short)).isFalse()
            engine.shutdown()
        }

    @Test
    fun `the plays are not read while learning is paused`() =
        runBlocking<Unit> {
            val engine = engine(paused = true).apply { initialize() }
            var reads = 0

            engine.syncLengthBand {
                reads++
                plays
            }

            assertThat(reads).isEqualTo(0)
            assertThat(engine.lengthBand().learned).isFalse()
            engine.shutdown()
        }

    @Test
    fun `the ranking puts the clip under the talk once the plays were read`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            engine.syncLengthBand { plays }

            val ranked = engine.rank(listOf(clip, talk), emptySet()).map { it.id }

            assertThat(ranked.indexOf("talk")).isLessThan(ranked.indexOf("clip").let { if (it < 0) Int.MAX_VALUE else it })
            engine.shutdown()
        }

    @Test
    fun `a rare length is told from one the viewer watches`() =
        runBlocking<Unit> {
            val engine = engine().apply { initialize() }
            assertThat(engine.lengthBand().isRare(clip)).isFalse()

            engine.syncLengthBand { plays }

            assertThat(engine.lengthBand().isRare(clip)).isTrue()
            assertThat(engine.lengthBand().isRare(talk)).isFalse()
            engine.shutdown()
        }
}
