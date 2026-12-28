/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.player

import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.InteractionType
import io.github.aedev.flow.player.state.EnhancedPlayerState
import io.github.aedev.flow.ui.screens.player.effects.updateScreenPositionFromPlayer
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.mockk.Runs
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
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

/**
 * Autoplay names the next video before its streams are there, while the player still holds the one that
 * ended. The next video was then saved and graded with that one's position and length: a short video
 * after a long one read as a skip, or as a full view the moment it started.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AutoplayLoadingGapTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var harness: VideoPlayerViewModelHarness
    private val opened = mutableListOf<VideoPlayerViewModel>()
    private val player: Player = mockk(relaxed = true)
    private val screen = PlayerScreenState()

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

    private fun playerHolds(
        positionMs: Long,
        durationMs: Long,
    ) {
        every { player.currentPosition } returns positionMs
        every { player.bufferedPosition } returns positionMs
        every { player.duration } returns durationMs
        every { player.isCurrentMediaItemLive } returns false
    }

    private fun advanceTo(
        videoId: String,
        loaded: Boolean,
    ) {
        harness.playerState.value = EnhancedPlayerState(currentVideoId = videoId, isPrepared = loaded)
    }

    @Test
    fun `the screen never takes the ended video's place for the next one's`() {
        advanceTo("long", loaded = true)
        playerHolds(positionMs = ENDED_MS, durationMs = ENDED_MS)
        updateScreenPositionFromPlayer(player, screen)
        assertThat(screen.duration).isEqualTo(ENDED_MS)

        advanceTo("next", loaded = false)
        screen.resetForNewVideo("next")
        updateScreenPositionFromPlayer(player, screen)
        assertThat(screen.currentPosition).isEqualTo(0L)
        assertThat(screen.duration).isEqualTo(0L)

        advanceTo("next", loaded = true)
        playerHolds(positionMs = 0L, durationMs = C.TIME_UNSET)
        updateScreenPositionFromPlayer(player, screen)
        assertThat(screen.duration).isEqualTo(0L)

        playerHolds(positionMs = 1_000L, durationMs = NEXT_MS)
        updateScreenPositionFromPlayer(player, screen)
        assertThat(screen.currentPosition).isEqualTo(1_000L)
        assertThat(screen.duration).isEqualTo(NEXT_MS)
    }

    @Test
    fun `a save while the next video loads is dropped, and the view is graded by its own length`() =
        runTest(testDispatcher) {
            val viewModel = player()

            fun save(
                videoId: String,
                positionMs: Long,
                durationMs: Long,
            ) = viewModel.savePlaybackPosition(videoId, positionMs, durationMs, title = "Title $videoId", thumbnailUrl = "")

            advanceTo("next", loaded = false)
            save("next", ENDED_MS, ENDED_MS)
            advanceTo("next", loaded = true)
            save("next", 30_000L, NEXT_MS)
            advanceTo("last", loaded = true)
            save("last", 0L, NEXT_MS)
            advanceUntilIdle()

            coVerify(exactly = 0) {
                harness.viewHistory.savePlaybackPosition(any(), ENDED_MS, any(), any(), any(), any(), any(), any(), any(), any())
            }
            verify(exactly = 1) {
                FlowNeuroEngine.onVideoInteractionAsync(any(), match { it.id == "next" }, InteractionType.WATCHED, 0.5f, any())
            }
        }

    @Test
    fun `a closed player still lets the last position be saved`() {
        assertThat(positionBelongsTo("a", playerVideoId = null, playerLoaded = false)).isTrue()
        assertThat(positionBelongsTo("a", playerVideoId = "a", playerLoaded = false)).isFalse()
        assertThat(positionBelongsTo("a", playerVideoId = "a", playerLoaded = true)).isTrue()
        assertThat(positionBelongsTo("a", playerVideoId = "b", playerLoaded = true)).isFalse()
    }

    private companion object {
        const val ENDED_MS = 1_800_000L
        const val NEXT_MS = 60_000L
    }
}
