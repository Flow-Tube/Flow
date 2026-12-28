/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.player

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.InteractionType
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Test

/** A view is graded once, by what really played, whoever started it and whatever the viewer marked meanwhile. */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchGradingTest {
    private class Taught(
        val videoId: String,
        val type: InteractionType,
        val fraction: Float,
        val viewerChose: Boolean,
    )

    private val testDispatcher = StandardTestDispatcher()
    private val trackerScope = CoroutineScope(testDispatcher)
    private val taught = mutableListOf<Taught>()
    private val tracker by lazy {
        WatchSessionTracker(
            context = mockk(relaxed = true),
            viewHistory = mockk(relaxed = true),
            repository = mockk(relaxed = true),
            homeFeedCacheRepository = mockk(relaxed = true),
            videoStats = mockk(relaxed = true),
            scope = trackerScope,
            networkDispatcher = testDispatcher,
            shortsEnabled = { true },
            relatedVideosFor = { emptyList() },
            richVideoFor = { null },
            elapsedRealtime = { 0L },
        )
    }

    @Before
    fun setUp() {
        mockkObject(FlowNeuroEngine.Companion)
        every { FlowNeuroEngine.onVideoInteractionAsync(any(), any(), any(), any(), any()) } answers {
            taught += Taught(secondArg<Video>().id, thirdArg(), arg(3), arg(4))
        }
    }

    @After
    fun tearDown() {
        trackerScope.cancel()
        unmockkAll()
    }

    private fun report(
        videoId: String,
        positionMs: Long,
        isShort: Boolean = false,
    ) = tracker.savePlaybackPosition(
        videoId = videoId,
        positionMs = positionMs,
        durationMs = DURATION_MS,
        title = "Title $videoId",
        thumbnailUrl = "",
        channelName = "Channel",
        channelId = "channel",
        isShort = isShort,
        isLocal = false,
    )

    private fun only(): Taught {
        assertThat(taught).hasSize(1)
        return taught.single()
    }

    @Test
    fun `a video marked watched is graded once, by where it got to after the mark`() {
        report("v1", 25_000L)
        tracker.holdWatched("v1")
        report("v1", 80_000L)
        tracker.finalizeActiveSession()

        assertThat(only().type).isEqualTo(InteractionType.WATCHED)
        assertThat(only().fraction).isEqualTo(0.8f)
    }

    @Test
    fun `leaving a marked video under a fifth is no skip`() {
        report("v1", 12_000L)
        tracker.holdWatched("v1")
        report("v1", 15_000L)
        report("v2", 0L)

        assertThat(taught).isEmpty()
    }

    @Test
    fun `a mark made before the first save counts for the session that opens after it`() {
        tracker.holdWatched("v1")
        report("v1", 15_000L)
        tracker.finalizeActiveSession()
        assertThat(taught).isEmpty()

        tracker.holdWatched("v2")
        report("v2", 90_000L)
        tracker.finalizeActiveSession()
        assertThat(only().fraction).isEqualTo(0.9f)
    }

    @Test
    fun `a mark taken back leaves the view graded as any other`() {
        report("v1", 12_000L)
        tracker.holdWatched("v1")
        tracker.releaseWatched("v1")
        report("v2", 0L)

        assertThat(only().type).isEqualTo(InteractionType.SKIPPED)
    }

    @Test
    fun `a mark on another video leaves the playing one graded as any other`() {
        report("v1", 12_000L)
        tracker.holdWatched("v0")
        report("v2", 0L)

        assertThat(only().type).isEqualTo(InteractionType.SKIPPED)
    }

    @Test
    fun `a video the viewer picked and left is their skip`() {
        tracker.onLoadStarted("v1", viewerChose = true)
        report("v1", 12_000L)
        tracker.finalizeActiveSession()

        assertThat(only().viewerChose).isTrue()
    }

    @Test
    fun `an autoplayed video left early is told apart, though the next load comes before it is graded`() {
        tracker.onLoadStarted("v1", viewerChose = false)
        report("v1", 12_000L)
        tracker.onLoadStarted("v2", viewerChose = true)
        report("v2", 12_000L)
        tracker.finalizeActiveSession()

        assertThat(taught.map { Triple(it.videoId, it.type, it.viewerChose) })
            .containsExactly(
                Triple("v1", InteractionType.SKIPPED, false),
                Triple("v2", InteractionType.SKIPPED, true),
            ).inOrder()
    }

    @Test
    fun `an autoplayed video that reloads is still autoplayed`() {
        tracker.onLoadStarted("v1", viewerChose = false)
        report("v1", 5_000L)
        tracker.onLoadStarted("v1", viewerChose = false)
        report("v1", 12_000L)
        tracker.finalizeActiveSession()

        assertThat(only().viewerChose).isFalse()
    }

    @Test
    fun `an autoplayed video under ten seconds teaches nothing, and past a fifth it is a watch`() {
        tracker.onLoadStarted("v1", viewerChose = false)
        report("v1", 9_000L)
        tracker.onLoadStarted("v2", viewerChose = false)
        report("v2", 50_000L)
        tracker.finalizeActiveSession()

        assertThat(only().videoId).isEqualTo("v2")
        assertThat(only().type).isEqualTo(InteractionType.WATCHED)
        assertThat(only().fraction).isEqualTo(0.5f)
    }

    private companion object {
        const val DURATION_MS = 100_000L
    }
}
