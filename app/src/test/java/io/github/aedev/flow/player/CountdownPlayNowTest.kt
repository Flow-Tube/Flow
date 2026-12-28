/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** A countdown that runs out starts the next video by itself; "Play now" is the viewer picking it. */
@OptIn(ExperimentalCoroutinesApi::class)
class CountdownPlayNowTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var manager: EnhancedPlayerManager
    private val next =
        Video(
            id = "next",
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
        Dispatchers.setMain(testDispatcher)
        manager = EnhancedPlayerManager.getInstance()
        manager.setAutoplayCandidates(sourceVideoId = "ended", videos = listOf(next), enabled = true)
        manager.startAutoplayCountdown(totalSeconds = 5, nextVideo = next)
    }

    @After
    fun tearDown() {
        manager.cancelAutoplayCountdown()
        manager.setAutoplayCandidates(sourceVideoId = "ended", videos = emptyList(), enabled = true)
        manager.startedByItself("none")
        Dispatchers.resetMain()
    }

    @Test
    fun `a countdown that runs out starts the next video by itself`() =
        runTest(testDispatcher) {
            advanceTimeBy(6_000L)

            assertThat(manager.autoplayCountdown.value.isActive).isFalse()
            assertThat(manager.startedByItself("next")).isTrue()
        }

    @Test
    fun `play now is the viewer's own start`() =
        runTest(testDispatcher) {
            manager.skipAutoplayCountdown()

            assertThat(manager.autoplayCountdown.value.isActive).isFalse()
            assertThat(manager.startedByItself("next")).isFalse()
        }

    @Test
    fun `play now clears the mark an earlier advance left`() {
        val selfStarted = SelfStartedVideo()
        selfStarted.onAdvance("next", viewerAsked = false)
        assertThat(selfStarted.startedByItself("next")).isTrue()

        selfStarted.onAdvance("next", viewerAsked = true)
        assertThat(selfStarted.startedByItself("next")).isFalse()
    }
}
