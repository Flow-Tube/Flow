package io.github.aedev.flow.auth.history

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.WatchKind
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Puts what the viewer watches in Flow into the account's history: videos and songs once they have played for
 * [THRESHOLD_MS], Shorts after [SHORT_THRESHOLD_MS]. One account read of the player answer gives the tracking URLs, then
 * a playback and a watchtime ping go out; songs ask YouTube Music so they land in its history. Each item is reported
 * once per app run, and never while the viewer has history reporting off.
 */
@Singleton
class WatchHistoryReporter
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val reported =
            object : LinkedHashMap<String, Unit>() {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > REMEMBERED
            }

        fun onProgress(
            videoId: String,
            positionMs: Long,
            kind: WatchKind,
        ) {
            val threshold = if (kind == WatchKind.SHORT) SHORT_THRESHOLD_MS else THRESHOLD_MS
            if (positionMs < threshold || !claim(videoId)) return
            scope.launch(PerformanceDispatcher.networkIO) { report(videoId, positionMs, music = false) }
        }

        /** A song counts once it has played [THRESHOLD_MS]; it is checked then, not before. */
        fun onSongStarted(
            videoId: String,
            positionOf: () -> Long?,
        ) {
            scope.launch {
                delay(THRESHOLD_MS)
                val position = withContext(Dispatchers.Main) { positionOf() } ?: return@launch
                if (position < THRESHOLD_MS || !claim(videoId)) return@launch
                withContext(PerformanceDispatcher.networkIO) { report(videoId, position, music = true) }
            }
        }

        private suspend fun report(
            videoId: String,
            positionMs: Long,
            music: Boolean,
        ) {
            if (!settings.reportHistory.first()) return
            val fields =
                buildJsonObject {
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                }
            val result =
                if (music) {
                    accounts.call("player", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
                } else {
                    accounts.call("player", fields, CallPurpose.PERSONAL)
                }
            val tracking = (result as? SignedResult.Ok)?.body?.let(WatchPings::tracking) ?: return
            val cpn = WatchPings.cpn()
            val client = YouTubeClient.WEB_REMIX.takeIf { music }
            WatchPings.playback(tracking.playbackUrl, cpn, client)?.let { accounts.ping(it, videoId, music) }
            WatchPings.watchtime(tracking.watchtimeUrl, cpn, positionMs / 1000.0, client)?.let { accounts.ping(it, videoId, music) }
        }

        private fun claim(videoId: String): Boolean =
            synchronized(reported) {
                if (videoId in reported) false else true.also { reported[videoId] = Unit }
            }

        private companion object {
            const val THRESHOLD_MS = 10_000L
            const val SHORT_THRESHOLD_MS = 3_000L
            const val REMEMBERED = 500
        }
    }
