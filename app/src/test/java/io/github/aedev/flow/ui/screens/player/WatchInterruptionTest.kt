/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.player

import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.HomeFeedCacheRepository
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.InteractionType
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.stats.ViewFormat
import io.github.aedev.flow.player.state.PlaybackCompletion
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** A view the app going away cut short is not a choice to stop (#1388, #2563). */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchInterruptionTest {
    private val testDispatcher = StandardTestDispatcher()
    private val context: Context = mockk(relaxed = true)
    private val trackerScope = CoroutineScope(testDispatcher)
    private val sent = mutableListOf<Pair<String, InteractionType>>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkObject(FlowNeuroEngine.Companion)
        every { FlowNeuroEngine.onVideoInteractionAsync(any(), any(), any(), any()) } answers {
            sent += secondArg<Video>().id to thirdArg<InteractionType>()
        }
    }

    @After
    fun tearDown() {
        trackerScope.cancel()
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun tracker(): WatchSessionTracker {
        val repository: YouTubeRepository = mockk(relaxed = true)
        coEvery { repository.getRelatedCandidates(any()) } returns emptyList()
        return WatchSessionTracker(
            context = context,
            viewHistory = mockk<ViewHistory>(relaxed = true),
            repository = repository,
            homeFeedCacheRepository = mockk<HomeFeedCacheRepository>(relaxed = true),
            videoStats = mockk(relaxed = true),
            scope = trackerScope,
            networkDispatcher = testDispatcher,
            shortsEnabled = { true },
            relatedVideosFor = { emptyList() },
            richVideoFor = { null },
            elapsedRealtime = { 0L },
        )
    }

    private fun WatchSessionTracker.report(
        videoId: String,
        positionMs: Long,
    ) = savePlaybackPosition(
        videoId = videoId,
        positionMs = positionMs,
        durationMs = DURATION_MS,
        title = "Title $videoId",
        thumbnailUrl = "https://example.invalid/$videoId.jpg",
        channelName = "Channel",
        channelId = "channel",
        isShort = false,
        isLocal = false,
    )

    @Test
    fun `a video left when the app went away, never played again, sends no skip`() =
        runTest(testDispatcher) {
            val tracker = tracker()

            tracker.report("v1", positionMs = 12_000L)
            tracker.checkpoint()
            tracker.report("v2", positionMs = 0L)
            advanceUntilIdle()

            assertThat(sent).isEmpty()
        }

    @Test
    fun `the same view without the app going away is still a skip`() =
        runTest(testDispatcher) {
            val tracker = tracker()

            tracker.report("v1", positionMs = 12_000L)
            tracker.report("v2", positionMs = 0L)
            advanceUntilIdle()

            assertThat(sent).containsExactly("v1" to InteractionType.SKIPPED)
        }

    @Test
    fun `a video played on after the app came back and then left is a skip`() =
        runTest(testDispatcher) {
            val tracker = tracker()

            tracker.report("v1", positionMs = 12_000L)
            tracker.checkpoint()
            tracker.report("v1", positionMs = 15_000L)
            tracker.report("v2", positionMs = 0L)
            advanceUntilIdle()

            assertThat(sent).containsExactly("v1" to InteractionType.SKIPPED)
        }

    @Test
    fun `a save at the place the app stopped at is not playback`() =
        runTest(testDispatcher) {
            val tracker = tracker()

            tracker.report("v1", positionMs = 12_000L)
            tracker.checkpoint()
            tracker.report("v1", positionMs = 12_400L)
            tracker.finalizeActiveSession()
            advanceUntilIdle()

            assertThat(sent).isEmpty()
        }

    @Test
    fun `a video watched far enough before the app went away is still a watch`() =
        runTest(testDispatcher) {
            val tracker = tracker()

            tracker.report("v1", positionMs = 60_000L)
            tracker.checkpoint()
            tracker.finalizeActiveSession()
            advanceUntilIdle()

            assertThat(sent).containsExactly("v1" to InteractionType.WATCHED)
        }

    @Test
    fun `only a skip is held back`() {
        val skip = WatchSignal(InteractionType.SKIPPED, 0.1f)
        val watch = WatchSignal(InteractionType.WATCHED, 0.5f)

        assertThat(engineSignalFor(skip, interrupted = true)).isNull()
        assertThat(engineSignalFor(skip, interrupted = false)).isEqualTo(skip)
        assertThat(engineSignalFor(watch, interrupted = true)).isEqualTo(watch)
        assertThat(engineSignalFor(null, interrupted = true)).isNull()
    }

    @Test
    fun `playback a second past the stop ends the interruption`() {
        assertThat(stillInterrupted(stoppedAtMs = null, positionMs = 0L)).isFalse()
        assertThat(stillInterrupted(stoppedAtMs = 12_000L, positionMs = 12_000L)).isTrue()
        assertThat(stillInterrupted(stoppedAtMs = 12_000L, positionMs = 13_000L)).isTrue()
        assertThat(stillInterrupted(stoppedAtMs = 12_000L, positionMs = 13_001L)).isFalse()
        assertThat(stillInterrupted(stoppedAtMs = 12_000L, positionMs = 3_000L)).isTrue()
    }

    private companion object {
        const val DURATION_MS = 120_000L
    }
}
