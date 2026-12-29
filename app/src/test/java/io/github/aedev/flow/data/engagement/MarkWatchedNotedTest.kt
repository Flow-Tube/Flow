package io.github.aedev.flow.data.engagement

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Marking fills the history row, so the engine is told how much of the video really played. */
class MarkWatchedNotedTest {
    private val viewHistory: ViewHistory = mockk(relaxed = true)
    private var row: VideoHistoryEntry? = null
    private var noted = true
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
        coEvery { FlowNeuroEngine.hasLearnedWatch(any(), any()) } returns false
        coEvery { FlowNeuroEngine.onVideoInteraction(any(), any(), any(), any()) } returns null
        coEvery { FlowNeuroEngine.noteMarkedWatched(any(), any(), any(), any()) } coAnswers { noted }
        coEvery { FlowNeuroEngine.forgetMarkedWatched(any(), any()) } returns Unit
        coEvery { viewHistory.getEntries(listOf("v1")) } coAnswers { listOfNotNull(row) }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun played(positionMs: Long) =
        VideoHistoryEntry(
            videoId = "v1",
            position = positionMs,
            duration = 600_000L,
            timestamp = 0L,
            title = video.title,
            thumbnailUrl = "",
        )

    @Test
    fun `a video nobody played is noted as not played`() =
        runBlocking<Unit> {
            feedback.markWatched(video)

            coVerify(exactly = 1) { FlowNeuroEngine.noteMarkedWatched(any(), "v1", 0f, stillPlaying = false) }
        }

    @Test
    fun `the share played is noted, also below what is learned from`() =
        runBlocking<Unit> {
            row = played(60_000L)

            feedback.markWatched(video, gradedAtEnd = true)

            coVerify(exactly = 1) { FlowNeuroEngine.noteMarkedWatched(any(), "v1", 0.1f, stillPlaying = true) }
        }

    @Test
    fun `undo takes the note back, and only one this mark made`() =
        runBlocking<Unit> {
            feedback.undo(feedback.markWatched(video))
            coVerify(exactly = 1) { FlowNeuroEngine.forgetMarkedWatched(any(), "v1") }

            noted = false
            feedback.undo(feedback.markWatched(video))
            coVerify(exactly = 1) { FlowNeuroEngine.forgetMarkedWatched(any(), "v1") }
        }

    @Test
    fun `an engine that cannot note it does not stop the mark`() =
        runBlocking<Unit> {
            coEvery { FlowNeuroEngine.noteMarkedWatched(any(), any(), any(), any()) } throws IllegalStateException("not ready")

            assertThat(feedback.markWatched(video).markNoted).isFalse()
        }
}
