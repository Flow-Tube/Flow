/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** From the end of a view, through the engine's note, to the rows a rebuild learns from. */
class NeuroWatchGradesWiringTest {
    private val store = NeuroContentStore(mockk(relaxed = true), persisted = false)

    private fun engine(): FlowNeuroEngine {
        val brain = UserBrain(schemaVersion = NeuroMaintenance.TARGET_SCHEMA_VERSION, languageProfile = "en")
        val storage: NeuroStorage = mockk(relaxed = true) { coEvery { load() } returns brain }
        return FlowNeuroEngine(
            mockk(relaxed = true),
            storage,
            store,
            learningPaused = { false },
            titleSearching = { false },
            liveInterests = { false },
        )
    }

    private fun video(
        id: String,
        isShort: Boolean = false,
    ) = Video(
        id = id,
        title = "Pottery wheel basics",
        channelName = "Clay Corner",
        channelId = "ch-clay",
        thumbnailUrl = "",
        duration = 600,
        viewCount = 0L,
        uploadDate = "",
        isShort = isShort,
    )

    @Test
    fun `the engine notes what started by itself and what was marked, and nothing the viewer chose`() =
        runBlocking<Unit> {
            val engine = engine()
            engine.onVideoInteraction(video("chosen"), InteractionType.WATCHED, 0.9f)
            engine.onVideoInteraction(video("itself"), InteractionType.SKIPPED, 0.1f, viewerChose = false)
            engine.onVideoInteraction(video("chosen"), InteractionType.SKIPPED, 0.05f, viewerChose = false)
            engine.onVideoInteraction(video("reel", isShort = true), InteractionType.WATCHED, 0.9f, viewerChose = false)
            val first = engine.noteMarkedWatched("marked", played = 0f, stillPlaying = false)
            val second = engine.noteMarkedWatched("marked", played = 1f, stillPlaying = false)
            engine.noteMarkedWatched("undone", played = 0f, stillPlaying = false)
            engine.forgetMarkedWatched("undone")
            engine.shutdown()

            assertThat(store.grades.keys).containsExactly("itself", "marked")
            assertThat(store.grades.getValue("itself").chosen).isFalse()
            assertThat(first).isTrue()
            assertThat(second).isFalse()
        }

    @Test
    fun `replaying the history writes no notes of its own`() =
        runBlocking<Unit> {
            val engine = engine()
            engine.learningAt = 1L
            engine.onVideoInteraction(video("itself"), InteractionType.WATCHED, 0.9f, viewerChose = false)
            engine.shutdown()

            assertThat(store.grades).isEmpty()
        }

    @Test
    fun `a rebuild learns from the rows as they were really watched`() =
        runBlocking<Unit> {
            val storage: NeuroStorage = mockk(relaxed = true) { coEvery { keepCopyBeforeTitles(any()) } returns true }
            store.updateGrades { mapOf("v1" to StoredGrade(played = 0f), "v2" to StoredGrade(played = 0.4f, chosen = false)) }
            val rows =
                NeuroTitleRebuild.rows(
                    List(60) {
                        VideoHistoryEntry(
                            videoId = "v$it",
                            position = 600_000L,
                            duration = 600_000L,
                            timestamp = it * 86_400_000L,
                            title = "Pottery wheel basics",
                            thumbnailUrl = "",
                        )
                    },
                )
            var learnedFrom = emptyList<WatchedRow>()
            var live = UserBrain()

            NeuroTitleInterests(storage, store).sync(
                wanted = true,
                history = { rows },
                subjects = NeuroSubjects(NeuroTokenizer()),
                live = { live },
                learnAside = { _, _, taught, _ -> UserBrain().also { learnedFrom = taught } },
                adopt = { _, next -> next(live)?.let { live = it } },
            )

            val byId = learnedFrom.associateBy { it.video.id }
            assertThat(byId).hasSize(59)
            assertThat(byId).doesNotContainKey("v1")
            assertThat(byId.getValue("v2").share).isWithin(1e-4f).of(0.4f)
            assertThat(byId.getValue("v2").viewerChose).isFalse()
            assertThat(byId.getValue("v3").share).isEqualTo(1f)
        }
}
