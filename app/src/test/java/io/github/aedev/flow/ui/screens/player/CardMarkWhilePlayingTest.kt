/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.player

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.engagement.VideoFeedbackUseCase
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.InteractionType
import io.github.aedev.flow.player.GlobalPlayerState
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionMessage
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsViewModel
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModelHarness.Companion.video
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * A card marked watched while its video plays in the mini player: the next progress save wrote the
 * partial position back over the mark. The player now holds it, as it does for its own button (#2632).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CardMarkWhilePlayingTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var harness: VideoPlayerViewModelHarness
    private val opened = mutableListOf<VideoPlayerViewModel>()

    /** Every position written to history, in order: progress saves and the mark alike. */
    private val written = mutableListOf<Pair<String, Long>>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        harness = VideoPlayerViewModelHarness(testDispatcher)
        every { FlowNeuroEngine.onVideoInteractionAsync(any(), any(), any(), any(), any()) } just Runs
        every { GlobalPlayerState.currentVideo } returns MutableStateFlow(video("playing"))
        coEvery { harness.viewHistory.getEntries(any()) } returns emptyList()
        coEvery {
            harness.viewHistory.savePlaybackPosition(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers { written += firstArg<String>() to secondArg<Long>() }
    }

    @After
    fun tearDown() {
        opened.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
        harness.close()
    }

    /** Closed after the test: a player left open keeps listening to the event bus every test shares. */
    private fun player() = harness.createViewModel().also(opened::add)

    private val card by lazy {
        QuickActionsViewModel(
            repository = mockk(relaxed = true),
            playlistRepository = mockk(relaxed = true),
            videoDownloadManager = mockk(relaxed = true),
            engagement = mockk(relaxed = true),
            feedback =
                VideoFeedbackUseCase(
                    context = harness.context,
                    repository = mockk(relaxed = true),
                    playlistRepository = mockk(relaxed = true),
                    viewHistory = harness.viewHistory,
                    videoStats = mockk(relaxed = true),
                    watchLaterCleanup = mockk(relaxed = true),
                    blockedNames = mockk(relaxed = true),
                    accountWatchLater = mockk(relaxed = true),
                ),
            downloadOptions = mockk(),
            likedMedia = mockk(relaxed = true),
            playerManager = { mockk(relaxed = true) },
            musicVideos = mockk(relaxed = true),
            autoDownload = mockk(relaxed = true),
            aiReporter = mockk(relaxed = true),
            viewHistory = harness.viewHistory,
            musicPlaylists = mockk(relaxed = true),
            savedShorts = mockk(relaxed = true),
        )
    }

    private fun TestScope.plays(
        viewModel: VideoPlayerViewModel,
        positionMs: Long,
        videoId: String = "playing",
    ) {
        viewModel.savePlaybackPosition(videoId, positionMs, duration = 120_000L, title = "Title $videoId", thumbnailUrl = "")
        advanceUntilIdle()
    }

    private suspend fun TestScope.does(action: QuickActionsViewModel.() -> Unit): QuickActionMessage {
        val message = async { card.messages.first() }
        runCurrent()
        card.action()
        advanceUntilIdle()
        return message.await()
    }

    @Test
    fun `the mark stays while the video plays on, and the view is graded by what played`() =
        runTest(testDispatcher) {
            val player = player()
            plays(player, 10_000L)
            does { markAsWatched(video("playing")) }
            plays(player, 20_000L)
            plays(player, 60_000L)
            plays(player, 0L, videoId = "next")

            assertThat(written.filter { it.first == "playing" }.map { it.second }).containsExactly(10_000L, 120_000L).inOrder()
            verify(exactly = 1) {
                FlowNeuroEngine.onVideoInteractionAsync(any(), match { it.id == "playing" }, InteractionType.WATCHED, 0.5f, true)
            }
        }

    @Test
    fun `a mark on another card leaves the playing video's progress alone`() =
        runTest(testDispatcher) {
            val player = player()
            plays(player, 10_000L)
            does { markAsWatched(video("other")) }
            plays(player, 20_000L)

            assertThat(written).containsExactly("playing" to 10_000L, "other" to 120_000L, "playing" to 20_000L).inOrder()
        }

    @Test
    fun `a video marked before it is opened saves its progress when it plays`() =
        runTest(testDispatcher) {
            val player = player()
            does { markAsWatched(video("later")) }
            plays(player, 20_000L, videoId = "later")

            assertThat(written).containsExactly("later" to 120_000L, "later" to 20_000L).inOrder()
        }

    @Test
    fun `undoing the card's mark lets the progress save again`() =
        runTest(testDispatcher) {
            val player = player()
            plays(player, 10_000L)
            val undo = does { markAsWatched(video("playing")) }.undo
            card.undo(checkNotNull(undo))
            advanceUntilIdle()
            plays(player, 20_000L)

            assertThat(written.last()).isEqualTo("playing" to 20_000L)
        }

    @Test
    fun `taking the mark back from the card lets the progress save again, and its undo holds it`() =
        runTest(testDispatcher) {
            val player = player()
            plays(player, 10_000L)
            does { markAsWatched(video("playing")) }
            val undo = does { markAsUnwatched(video("playing")) }.undo
            plays(player, 20_000L)
            assertThat(written.last()).isEqualTo("playing" to 20_000L)

            card.undo(checkNotNull(undo))
            advanceUntilIdle()
            plays(player, 30_000L)
            assertThat(written.last()).isEqualTo("playing" to 20_000L)
        }

    @Test
    fun `a mark that could not be written holds nothing`() =
        runTest(testDispatcher) {
            val player = player()
            plays(player, 10_000L)
            coEvery {
                harness.viewHistory.savePlaybackPosition("playing", 120_000L, any(), any(), any(), any(), any(), any(), any(), any())
            } throws IOException("full disk")
            does { markAsWatched(video("playing")) }
            plays(player, 20_000L)

            assertThat(written).containsExactly("playing" to 10_000L, "playing" to 20_000L).inOrder()
        }
}
