/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verifyOrder
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Turning title reading on learns the interests again from the watch history, keeping what the viewer set themselves (#907). */
class NeuroTitleRebuildTest {
    private val subjects = NeuroSubjects(NeuroTokenizer())

    private fun entry(
        id: String,
        title: String = "Sourdough bread for beginners",
        position: Long = 540_000L,
        duration: Long = 600_000L,
        at: Long = DAY,
        isMusic: Boolean = false,
        isShort: Boolean = false,
        isLocal: Boolean = false,
    ) = VideoHistoryEntry(
        videoId = id,
        position = position,
        duration = duration,
        timestamp = at,
        title = title,
        thumbnailUrl = "thumb-$id",
        channelName = "Channel $id",
        channelId = "ch-$id",
        isMusic = isMusic,
        isShort = isShort,
        isLocal = isLocal,
    )

    private fun row(
        id: String,
        title: String = "Sourdough bread for beginners",
        position: Long = 540_000L,
        duration: Long = 600_000L,
        at: Long = DAY,
    ) = NeuroTitleRebuild.rows(listOf(entry(id, title, position, duration, at))).single()

    @Test
    fun `a history row becomes the video it was with how far it played`() {
        val row = NeuroTitleRebuild.rows(listOf(entry("a", at = 7 * DAY))).single()

        assertThat(row.video.id).isEqualTo("a")
        assertThat(row.video.title).isEqualTo("Sourdough bread for beginners")
        assertThat(row.video.channelId).isEqualTo("ch-a")
        assertThat(row.video.channelName).isEqualTo("Channel a")
        assertThat(row.video.duration).isEqualTo(600)
        assertThat(row.video.timestamp).isEqualTo(7 * DAY)
        assertThat(row.video.isShort).isFalse()
        assertThat(row.share).isWithin(1e-6f).of(0.9f)
    }

    @Test
    fun `Shorts, music, local files and rows without a length, id or title are not learned from`() {
        val rows =
            NeuroTitleRebuild.rows(
                listOf(
                    entry("short", isShort = true),
                    entry("music", isMusic = true),
                    entry("local", isLocal = true),
                    entry("no-length", duration = 0L),
                    entry(""),
                    entry("untitled", title = " "),
                    entry("kept"),
                ),
            )

        assertThat(rows.map { it.video.id }).containsExactly("kept")
    }

    @Test
    fun `the share played stays between nothing and all`() {
        assertThat(row("a", position = 900_000L).share).isEqualTo(1f)
        assertThat(row("a", position = -5L).share).isEqualTo(0f)
        assertThat(WatchedRow(row("a").video, positionMs = 10L, durationMs = 0L).share).isEqualTo(0f)
    }

    @Test
    fun `a row counts as watched from a fifth of the video`() {
        val rows = listOf(row("a", position = 120_000L), row("b", position = 119_000L), row("c"))

        assertThat(NeuroTitleRebuild.watchedCount(rows)).isEqualTo(2)
    }

    @Test
    fun `reading keeps each readable title's subjects with its share and day`() {
        val reading =
            NeuroTitleRebuild.read(
                listOf(
                    row("a", "Sourdough bread for beginners", at = 3 * DAY),
                    row("b", "My sourdough bread failed again", position = 300_000L, at = 4 * DAY),
                    row("c", "!!! ???"),
                ),
                subjects,
                now = 5 * DAY,
            )

        assertThat(reading.watched.keys).containsExactly("a", "b")
        assertThat(reading.watched.getValue("a")).isEqualTo(NeuroContentStore.StoredWatch(listOf("sourdough bread"), 0.9f, 3 * DAY))
        assertThat(reading.watched.getValue("b").share).isWithin(1e-6f).of(0.5f)
        assertThat(reading.lexicon.interests.map { it.key }).containsExactly("sourdough bread")
    }

    @Test
    fun `a title sampled and left is read but makes no subject`() {
        val reading =
            NeuroTitleRebuild.read(
                listOf(row("a"), row("b", "My sourdough bread failed again", position = 30_000L)),
                subjects,
                now = 5 * DAY,
            )

        assertThat(reading.watched.keys).containsExactly("a", "b")
        assertThat(reading.lexicon.isEmpty).isTrue()
    }

    @Test
    fun `the history is replayed oldest first, each row as the open and the watch it was`() =
        runBlocking<Unit> {
            val engine: FlowNeuroEngine = mockk(relaxed = true)
            val newer = row("newer", at = 9 * DAY)
            val older = row("older", position = 300_000L, at = 2 * DAY)

            NeuroTitleRebuild.replay(engine, listOf(newer, older))

            coVerifyOrder {
                engine.onVideoInteraction(older.video, InteractionType.CLICK, 0f)
                engine.onVideoInteraction(older.video, InteractionType.WATCHED, 0.5f)
                engine.onVideoInteraction(newer.video, InteractionType.CLICK, 0f)
                engine.onVideoInteraction(newer.video, InteractionType.WATCHED, 0.9f)
            }
        }

    @Test
    fun `each row is learned at the time it was watched and the clock is given back`() =
        runBlocking<Unit> {
            val engine: FlowNeuroEngine = mockk(relaxed = true)

            NeuroTitleRebuild.replay(engine, listOf(row("a", at = 2 * DAY), row("b", at = 9 * DAY)))

            verifyOrder {
                engine.learningAt = 2 * DAY
                engine.learningAt = 9 * DAY
                engine.learningAt = null
            }
        }

    @Test
    fun `a video left after ten seconds is replayed as a skip and one left sooner only as an open`() =
        runBlocking<Unit> {
            val engine: FlowNeuroEngine = mockk(relaxed = true)
            val skipped = row("skipped", position = 30_000L, at = 1 * DAY)
            val bounced = row("bounced", position = 9_000L, at = 2 * DAY)

            NeuroTitleRebuild.replay(engine, listOf(skipped, bounced))

            coVerifyOrder {
                engine.onVideoInteraction(skipped.video, InteractionType.CLICK, 0f)
                engine.onVideoInteraction(skipped.video, InteractionType.SKIPPED, 0.05f)
                engine.onVideoInteraction(bounced.video, InteractionType.CLICK, 0f)
            }
            io.mockk.coVerify(exactly = 0) { engine.onVideoInteraction(bounced.video, InteractionType.SKIPPED, any()) }
            io.mockk.coVerify(exactly = 0) { engine.onVideoInteraction(bounced.video, InteractionType.WATCHED, any()) }
        }

    private val live =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("old" to 0.9)),
            totalInteractions = 500,
            blockedTopics = setOf("blocked topic"),
            blockedChannels = setOf("blocked-channel"),
            preferredTopics = setOf("Baking"),
            hasCompletedOnboarding = true,
            suppressedVideoIds = mapOf("hidden" to DAY),
            suppressedChannels = mapOf("turned-down-channel" to DAY),
            cooledSubjects = mapOf("cooled" to DAY),
            staleQueries = mapOf("rested search" to DAY),
            idfWordFrequency = mapOf("bread" to 12),
            idfTotalDocuments = 300,
            displayForms = mapOf("sourdough bread" to DisplayForm("Sourdough Bread")),
            languageProfile = "en",
            keyLanguage = "en",
            schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION,
        )

    private val learned =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("sourdough bread" to 0.7)),
            totalInteractions = 80,
            idfWordFrequency = mapOf("bread" to 40),
            idfTotalDocuments = 380,
            displayForms = mapOf("sourdough bread" to DisplayForm("Sourdough Bread", votes = 9)),
            languageProfile = "de",
        )

    @Test
    fun `the learned brain takes over what was learned from watching`() {
        val adopted = NeuroTitleRebuild.carrying(live, learned)

        assertThat(adopted.globalVector).isEqualTo(learned.globalVector)
        assertThat(adopted.totalInteractions).isEqualTo(80)
        assertThat(adopted.displayForms).isEqualTo(learned.displayForms)
    }

    @Test
    fun `what the viewer picked, blocked, hid and rested is carried over`() {
        val adopted = NeuroTitleRebuild.carrying(live, learned)

        assertThat(adopted.blockedTopics).isEqualTo(live.blockedTopics)
        assertThat(adopted.blockedChannels).isEqualTo(live.blockedChannels)
        assertThat(adopted.preferredTopics).isEqualTo(live.preferredTopics)
        assertThat(adopted.hasCompletedOnboarding).isTrue()
        assertThat(adopted.suppressedVideoIds).isEqualTo(live.suppressedVideoIds)
        assertThat(adopted.suppressedChannels).isEqualTo(live.suppressedChannels)
        assertThat(adopted.cooledSubjects).isEqualTo(live.cooledSubjects)
        assertThat(adopted.staleQueries).isEqualTo(live.staleQueries)
        assertThat(adopted.rejectionPatterns).isEqualTo(live.rejectionPatterns)
        assertThat(adopted.channelMemory).isEqualTo(live.channelMemory)
        assertThat(adopted.shortsVector).isEqualTo(live.shortsVector)
    }

    @Test
    fun `word counts, language and schema stay the live brain's`() {
        val adopted = NeuroTitleRebuild.carrying(live, learned)

        assertThat(adopted.idfWordFrequency).isEqualTo(live.idfWordFrequency)
        assertThat(adopted.idfTotalDocuments).isEqualTo(300)
        assertThat(adopted.languageProfile).isEqualTo("en")
        assertThat(adopted.keyLanguage).isEqualTo("en")
        assertThat(adopted.schemaVersion).isEqualTo(NeuroMaintenance.TARGET_SCHEMA_VERSION)
    }

    @Test
    fun `the rebuild starts from a brain that learned nothing but knows the words`() {
        val start = NeuroTitleRebuild.emptied(live)

        assertThat(start.globalVector.topics).isEmpty()
        assertThat(start.totalInteractions).isEqualTo(0)
        assertThat(start.idfWordFrequency).isEqualTo(live.idfWordFrequency)
        assertThat(start.idfTotalDocuments).isEqualTo(300)
        assertThat(start.displayForms).isEqualTo(live.displayForms)
        assertThat(start.blockedTopics).isEqualTo(live.blockedTopics)
        assertThat(start.languageProfile).isEqualTo("en")
    }

    @Test
    fun `the start has no picks so they are set again as onboarding sets them`() {
        val start = NeuroTitleRebuild.emptied(live)

        assertThat(start.preferredTopics).isEmpty()
        assertThat(start.hasCompletedOnboarding).isFalse()
    }

    @Test
    fun `as many rows are read as the store keeps watched videos for`() {
        assertThat(NeuroTitleRebuild.HISTORY_ROWS).isEqualTo(800)
        assertThat(NeuroTitleRebuild.MIN_WATCHED).isEqualTo(40)
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
