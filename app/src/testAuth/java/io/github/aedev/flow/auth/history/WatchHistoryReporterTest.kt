package io.github.aedev.flow.auth.history

import android.os.SystemClock
import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.library.AccountHistory
import io.github.aedev.flow.data.account.WatchKind
import io.github.aedev.flow.data.local.PrivacyGate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Before
import org.junit.Test

class WatchHistoryReporterTest {
    private var now = 1_000_000L
    private val accounts = mockk<YouTubeAccounts>(relaxed = true)
    private val player =
        """{"playbackTracking":{"videostatsPlaybackUrl":{"baseUrl":"https://s.youtube.com/api/stats/playback"},
           "videostatsWatchtimeUrl":{"baseUrl":"https://s.youtube.com/api/stats/watchtime"}}}"""

    @Before
    fun setUp() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { now }
        coEvery { accounts.call("player", any(), any(), any(), any(), any()) } returns
            SignedResult.Ok(Json.parseToJsonElement(player).jsonObject, emptyList())
        coEvery { accounts.ping(any(), any(), any()) } returns true
    }

    @After
    fun tearDown() = unmockkStatic(SystemClock::class)

    private fun reporter(): WatchHistoryReporter {
        val settings = mockk<AccountSettings> { every { reportHistory } returns flowOf(true) }
        val privacy = mockk<PrivacyGate> { coEvery { allowsListeningHistory() } returns true }
        val history = mockk<AccountHistory> { coEvery { isPaused() } returns false }
        return WatchHistoryReporter(accounts, settings, CoroutineScope(Dispatchers.Default), mockk(relaxed = true), privacy, history)
    }

    private fun playsReported(count: Int) =
        coVerify(timeout = 5_000, exactly = count) { accounts.ping(match { it.encodedPath.endsWith("playback") }, "video", false) }

    private fun watchtimesReported(count: Int) =
        coVerify(timeout = 5_000, exactly = count) { accounts.ping(match { it.encodedPath.endsWith("watchtime") }, "video", false) }

    @Test
    fun `a video closed and played again later is a new play`() {
        val reporter = reporter()
        reporter.onProgress("video", 12_000L, WatchKind.VIDEO)
        watchtimesReported(1)
        Thread.sleep(SETTLE_MS)
        reporter.onClosed("video", 20_000L)
        watchtimesReported(2)

        now += 120_000L
        reporter.onProgress("video", 12_000L, WatchKind.VIDEO)

        playsReported(2)
    }

    @Test
    fun `a video opened again at once goes on as the same play`() {
        val reporter = reporter()
        reporter.onProgress("video", 12_000L, WatchKind.VIDEO)
        watchtimesReported(1)
        Thread.sleep(SETTLE_MS)
        reporter.onClosed("video", 20_000L)

        now += 5_000L
        reporter.onProgress("video", 45_000L, WatchKind.VIDEO)

        watchtimesReported(3)
        playsReported(1)
    }

    private companion object {
        /** The watch is followed only after its first pings were answered. */
        const val SETTLE_MS = 200L
    }
}
