/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.engagement

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.InteractionType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Mark as watched never teaches a view the engine already learned from, or will when the view ends. */
@OptIn(ExperimentalCoroutinesApi::class)
class MarkWatchedOnceTest {
    private val viewHistory: ViewHistory = mockk(relaxed = true)
    private val taught = mutableListOf<Float>()
    private var learnedBefore = false
    private val feedback =
        VideoFeedbackUseCase(
            context = mockk(relaxed = true),
            repository = mockk(relaxed = true),
            playlistRepository = mockk(relaxed = true),
            viewHistory = viewHistory,
            videoStats = mockk(relaxed = true),
            watchLaterCleanup = mockk(relaxed = true),
            blockedNames = mockk(relaxed = true),
            accountWatchLater = mockk(relaxed = true),
        )
    private val video =
        Video(
            id = "v1",
            title = "Pottery wheel basics",
            channelName = "Clay Corner",
            channelId = "ch-clay",
            thumbnailUrl = "",
            duration = 600,
            viewCount = 0L,
            uploadDate = "",
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        mockkObject(FlowNeuroEngine.Companion)
        coEvery { FlowNeuroEngine.hasLearnedWatch(any(), any()) } coAnswers { learnedBefore }
        coEvery { FlowNeuroEngine.onVideoInteraction(any(), any(), any(), any()) } coAnswers {
            assertThat(thirdArg<InteractionType>()).isEqualTo(InteractionType.WATCHED)
            taught += arg<Float>(3)
            null
        }
        coEvery { viewHistory.getEntries(listOf("v1")) } returns
            listOf(
                VideoHistoryEntry(
                    videoId = "v1",
                    position = 300_000L,
                    duration = 600_000L,
                    timestamp = 0L,
                    title = video.title,
                    thumbnailUrl = "",
                ),
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun showsFull() =
        coVerify(exactly = 1) {
            viewHistory.savePlaybackPosition("v1", 600_000L, 600_000L, any(), any(), any(), any(), any(), any(), any())
        }

    @Test
    fun `a view the engine never learned from is taught at the share played`() =
        runBlocking<Unit> {
            feedback.markWatched(video)

            assertThat(taught).containsExactly(0.5f)
            showsFull()
        }

    @Test
    fun `a view its session already taught is not taught again`() =
        runBlocking<Unit> {
            learnedBefore = true

            feedback.markWatched(video)

            assertThat(taught).isEmpty()
            showsFull()
        }

    @Test
    fun `a view still playing is left to its session`() =
        runBlocking<Unit> {
            feedback.markWatched(video, gradedAtEnd = true)

            assertThat(taught).isEmpty()
            showsFull()
        }
}
