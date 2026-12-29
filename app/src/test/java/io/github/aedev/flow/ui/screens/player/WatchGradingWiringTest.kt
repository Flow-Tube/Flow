/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.player

import androidx.lifecycle.viewModelScope
import io.github.aedev.flow.data.engagement.VideoFeedbackUseCase
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.InteractionType
import io.github.aedev.flow.player.GlobalPlayerState
import io.github.aedev.flow.player.LifecyclePlaybackSettings
import io.github.aedev.flow.player.stream.UpcomingPremiereProbe
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsViewModel
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModelHarness.Companion.video
import io.mockk.Runs
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The screen tells the grading who started a video, and the mark whether the view is still to be graded. */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchGradingWiringTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var harness: VideoPlayerViewModelHarness
    private val opened = mutableListOf<VideoPlayerViewModel>()
    private val feedback: VideoFeedbackUseCase = mockk(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        harness = VideoPlayerViewModelHarness(testDispatcher)
        every { FlowNeuroEngine.onVideoInteractionAsync(any(), any(), any(), any(), any()) } just Runs
    }

    @After
    fun tearDown() {
        opened.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
        harness.close()
    }

    /** Closed after the test: a player left open keeps listening to the event bus every test shares. */
    private fun player() = harness.createViewModel().also(opened::add)

    private fun VideoPlayerViewModel.report(
        videoId: String,
        position: Long,
    ) = savePlaybackPosition(videoId, position, duration = 100_000L, title = "Title $videoId", thumbnailUrl = "")

    private fun verifySkip(
        videoId: String,
        viewerChose: Boolean,
    ) = verify(exactly = 1) {
        FlowNeuroEngine.onVideoInteractionAsync(any(), match { it.id == videoId }, InteractionType.SKIPPED, 0.12f, viewerChose)
    }

    @Test
    fun `a video the player started by itself is graded as one, and the next picked one is not`() =
        runTest(testDispatcher) {
            every { harness.playerManager.startedByItself("auto") } returns true
            val viewModel = player()

            viewModel.loadVideoInfo("auto", forceRefresh = true)
            viewModel.report("auto", 12_000L)
            viewModel.loadVideoInfo("picked", forceRefresh = true)
            viewModel.report("picked", 12_000L)
            viewModel.report("last", 0L)
            advanceUntilIdle()

            verifySkip("auto", viewerChose = false)
            verifySkip("picked", viewerChose = true)
        }

    private fun quickActions() =
        QuickActionsViewModel(
            repository = mockk(relaxed = true),
            playlistRepository = mockk(relaxed = true),
            videoDownloadManager = mockk(relaxed = true),
            engagement = mockk(relaxed = true),
            feedback = feedback,
            downloadOptions = mockk(),
            likedMedia = mockk(relaxed = true),
            playerManager = { mockk(relaxed = true) },
            musicVideos = mockk(relaxed = true),
            autoDownload = mockk(relaxed = true),
            aiReporter = mockk(relaxed = true),
            viewHistory = mockk(relaxed = true),
            musicPlaylists = mockk(relaxed = true),
            savedShorts = mockk(relaxed = true),
        )

    private fun marks(
        videoId: String,
        gradedAtEnd: Boolean,
    ) = coVerify(exactly = 1) { feedback.markWatched(match { it.id == videoId }, gradedAtEnd) }

    @Test
    fun `a card marked watched while its video plays leaves the teaching to the view`() =
        runTest(testDispatcher) {
            every { GlobalPlayerState.currentVideo } returns MutableStateFlow(video("playing"))
            val actions = quickActions()

            actions.markAsWatched(video("playing"))
            actions.markAsWatched(video("other"))
            advanceUntilIdle()

            marks("playing", gradedAtEnd = true)
            marks("other", gradedAtEnd = false)
        }

    @Test
    fun `the player's own mark leaves the teaching to the view, but for a Short, which it does not grade`() =
        runTest(testDispatcher) {
            val viewModel = playerWith(feedback)

            viewModel.setWatched(video("long"), watched = true) {}
            viewModel.setWatched(video("short").copy(isShort = true), watched = true) {}
            advanceUntilIdle()

            marks("long", gradedAtEnd = true)
            marks("short", gradedAtEnd = false)
        }

    private fun playerWith(feedback: VideoFeedbackUseCase): VideoPlayerViewModel =
        VideoPlayerViewModel(
            context = harness.context,
            repository = harness.repository,
            transcriptRepository = harness.transcriptRepository,
            viewHistory = harness.viewHistory,
            engagement = harness.engagement,
            playlistRepository = harness.playlistRepository,
            playerPreferences = harness.playerPreferences,
            videoDownloadManager = harness.videoDownloadManager,
            videoQueueStore = harness.videoQueueStore,
            recentQueues = harness.recentQueues,
            queueSources = harness.queueSources,
            watchLaterCleanup = mockk(relaxed = true),
            offlineSubtitleStore = harness.offlineSubtitleStore,
            localSubtitles = harness.localSubtitles,
            sponsorBlockRepository = harness.sponsorBlockRepository,
            liveChatRepository = harness.liveChatRepository,
            homeFeedCacheRepository = harness.homeFeedCacheRepository,
            playerManager = harness.playerManager,
            upcomingPremiereProbe = UpcomingPremiereProbe(),
            playbackResolver = mockk(relaxed = true),
            notesRepository = mockk(relaxed = true),
            videoStats = harness.videoStats,
            localMediaDetails = mockk(relaxed = true),
            lifecyclePlayback = mockk { every { settings } returns LifecyclePlaybackSettings() },
            autoDownload = harness.autoDownload,
            resetYouTubeSession = mockk(relaxed = true),
            feedback = feedback,
            externalPlayer = mockk(relaxed = true),
            networkDispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
        )
}
