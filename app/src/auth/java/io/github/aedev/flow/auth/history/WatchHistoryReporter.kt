package io.github.aedev.flow.auth.history

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Puts the videos the viewer watches in Flow into the account's YouTube history: once a video has played for
 * [THRESHOLD_MS], one account read of its player answer for the tracking URLs, then a playback and a watchtime ping.
 * Each video is reported once per app run, and never while the viewer has history reporting off.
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
        ) {
            if (positionMs < THRESHOLD_MS || !claim(videoId)) return
            scope.launch(PerformanceDispatcher.networkIO) {
                if (!settings.reportHistory.first()) return@launch
                val fields =
                    buildJsonObject {
                        put("videoId", videoId)
                        put("contentCheckOk", true)
                        put("racyCheckOk", true)
                    }
                val player = (accounts.call("player", fields, CallPurpose.PERSONAL) as? SignedResult.Ok)?.body ?: return@launch
                val tracking = WatchPings.tracking(player) ?: return@launch
                val cpn = WatchPings.cpn()
                WatchPings.playback(tracking.playbackUrl, cpn)?.let { accounts.ping(it, videoId) }
                WatchPings.watchtime(tracking.watchtimeUrl, cpn, positionMs / 1000.0)?.let { accounts.ping(it, videoId) }
            }
        }

        private fun claim(videoId: String): Boolean =
            synchronized(reported) {
                if (videoId in reported) false else true.also { reported[videoId] = Unit }
            }

        private companion object {
            const val THRESHOLD_MS = 10_000L
            const val REMEMBERED = 500
        }
    }
