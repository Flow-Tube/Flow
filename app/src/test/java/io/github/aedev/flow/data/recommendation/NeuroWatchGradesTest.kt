/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Learning the interests again must not take a marked or a self-started video for one the viewer chose and watched. */
class NeuroWatchGradesTest {
    private fun row(
        id: String,
        share: Float = 1f,
    ) = WatchedRow(
        Video(
            id = id,
            title = "Pottery wheel basics",
            channelName = "Clay Corner",
            channelId = "ch-clay",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 0L,
            uploadDate = "",
            timestamp = 1L,
        ),
        positionMs = (share * 600_000L).toLong(),
        durationMs = 600_000L,
    )

    private fun marked(
        played: Float,
        stillPlaying: Boolean = false,
        grades: Map<String, StoredGrade> = emptyMap(),
    ) = NeuroWatchGrades.afterMark(grades, "v", played, stillPlaying, now = 1L)

    private fun viewed(
        played: Float,
        viewerChose: Boolean,
        learnedBefore: Boolean = false,
        grades: Map<String, StoredGrade> = emptyMap(),
    ) = NeuroWatchGrades.afterView(grades, "v", played, viewerChose, learnedBefore, now = 2L)

    @Test
    fun `a video marked and never played is not learned from`() {
        assertThat(NeuroWatchGrades.applied(listOf(row("v"), row("other")), marked(0f)).map { it.video.id }).containsExactly("other")
    }

    @Test
    fun `a video marked half way counts for the half that played`() {
        val row = NeuroWatchGrades.applied(listOf(row("v")), marked(0.5f)).single()

        assertThat(row.share).isWithin(1e-4f).of(0.5f)
        assertThat(row.viewerChose).isTrue()
    }

    @Test
    fun `a marked video played on afterwards counts for what was played in the end`() {
        val grades = viewed(0.9f, viewerChose = true, grades = marked(0.3f, stillPlaying = true))

        val row = NeuroWatchGrades.applied(listOf(row("v")), grades).single()

        assertThat(row.share).isWithin(1e-4f).of(0.9f)
        assertThat(row.viewerChose).isTrue()
    }

    @Test
    fun `marking again keeps what is known`() {
        assertThat(marked(1f, grades = marked(0.4f))).isEqualTo(marked(0.4f))
    }

    @Test
    fun `a video the player started is remembered as such until the viewer opens it`() {
        val byItself = viewed(0.6f, viewerChose = false)
        assertThat(NeuroWatchGrades.applied(listOf(row("v", 0.6f)), byItself).single().viewerChose).isFalse()

        val opened = viewed(0.2f, viewerChose = true, grades = byItself)
        assertThat(NeuroWatchGrades.applied(listOf(row("v", 0.6f)), opened).single().viewerChose).isTrue()
        assertThat(opened.getValue("v").played).isEqualTo(0.6f)
    }

    @Test
    fun `a video the viewer chose needs no note, also when it later comes up by itself`() {
        assertThat(viewed(0.8f, viewerChose = true)).isEmpty()
        assertThat(viewed(0.1f, viewerChose = false, learnedBefore = true)).isEmpty()
    }

    @Test
    fun `progress taken back after the mark is not put back`() {
        assertThat(NeuroWatchGrades.applied(listOf(row("v", 0f)), marked(0.5f)).single().share).isEqualTo(0f)
    }

    @Test
    fun `the newest notes are kept`() {
        val full = (1..NeuroWatchGrades.MAX_KEPT).associate { "v$it" to StoredGrade(at = it.toLong()) }

        val next = NeuroWatchGrades.afterMark(full, "new", 0f, stillPlaying = false, now = 10_000L)

        assertThat(next).hasSize(NeuroWatchGrades.MAX_KEPT)
        assertThat(next).containsKey("new")
        assertThat(next).doesNotContainKey("v1")
    }

    @Test
    fun `a self-started video is replayed without the open nobody made`() =
        runBlocking<Unit> {
            val engine: FlowNeuroEngine = mockk(relaxed = true)
            val rows = NeuroWatchGrades.applied(listOf(row("v", 0.1f)), viewed(0.1f, viewerChose = false))

            NeuroTitleRebuild.replay(engine, rows)

            coVerify(exactly = 0) { engine.onVideoInteraction(any(), InteractionType.CLICK, any(), any()) }
            coVerify(exactly = 1) { engine.onVideoInteraction(any(), InteractionType.SKIPPED, any(), viewerChose = false) }
        }

    @Test
    fun `the notes outlive a reset, which leaves the history they correct`() =
        runBlocking<Unit> {
            val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
            store.updateGrades { marked(0.5f) }

            store.clear()

            assertThat(store.index().grades).containsKey("v")
        }
}
