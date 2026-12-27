package io.github.aedev.flow.auth.history

import android.os.SystemClock
import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.history.WatchPings.asWebPlayer
import io.github.aedev.flow.auth.library.AccountHistory
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.PendingWrite
import io.github.aedev.flow.auth.sync.PendingWrites
import io.github.aedev.flow.data.account.WatchKind
import io.github.aedev.flow.data.local.PrivacyGate
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.cipher.CipherDeobfuscator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Puts what the viewer watches in Flow into the account's history: videos and songs once they have played for
 * [THRESHOLD_MS], Shorts after [SHORT_THRESHOLD_MS]. One account read of the player answer gives the tracking URLs, then
 * a playback and a watchtime ping go out; songs ask YouTube Music so they land in its history. A video or song is
 * reported on every play, a Short or a live stream once per app run, and none while [mayReport] says no. While the
 * reported video plays on, a watchtime ping every [WATCHTIME_STEP_MS] of progress, and one where it is paused, keep the
 * account's resume point with it, so YouTube's apps go on from where Flow stopped. YouTube keeps that point only once a
 * watch has gone on a while: on the phone 77 s of a 4 min video kept none, 190 s of a 6 min one did.
 */
@Singleton
class WatchHistoryReporter
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        @ApplicationScope private val scope: CoroutineScope,
        private val pendingWrites: PendingWrites,
        private val privacy: PrivacyGate,
        private val accountHistory: AccountHistory,
    ) {
        /**
         * Not with reporting off, nor while the account's own history is paused, and nothing Flow itself was told not to
         * remember: Deep Flow, or its paused history.
         */
        private suspend fun mayReport(): Boolean =
            settings.reportHistory.first() && !accountHistory.isPaused() && privacy.allowsListeningHistory()

        private val reportedOnce =
            object : LinkedHashMap<String, Unit>() {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > REMEMBERED
            }

        fun onProgress(
            videoId: String,
            positionMs: Long,
            kind: WatchKind,
        ) {
            watching?.takeIf { it.videoId == videoId && it.goesOn(SystemClock.elapsedRealtime()) }?.let { watch ->
                watch.closedAt = null
                watch.seenMs = positionMs
                if (abs(positionMs - watch.pingedMs) >= WATCHTIME_STEP_MS) follow(watch, positionMs, paused = false)
                return
            }
            val playedMs = if (kind == WatchKind.LIVE) live.played(videoId, SystemClock.elapsedRealtime()) else positionMs
            if (playedMs < (if (kind == WatchKind.SHORT) SHORT_THRESHOLD_MS else THRESHOLD_MS)) return
            if (if (kind == WatchKind.VIDEO) !claimPlay(videoId) else !claimOnce(videoId)) return
            scope.launch(PerformanceDispatcher.networkIO) {
                report(videoId, playedMs, music = false, followOn = kind == WatchKind.VIDEO)
            }
        }

        /** The viewer paused [videoId] at [positionMs]: the account's resume point goes there. */
        fun onPaused(
            videoId: String,
            positionMs: Long,
        ) {
            val watch = watching?.takeIf { it.videoId == videoId } ?: return
            if (abs(positionMs - watch.pingedMs) >= MIN_PAUSE_MOVE_MS) follow(watch, positionMs, paused = true)
        }

        /** The player left [videoId], maybe between two pings: the account's resume point goes to where it was last. */
        fun onClosed(
            videoId: String,
            positionMs: Long?,
        ) {
            val watch = watching?.takeIf { it.videoId == videoId } ?: return
            onPaused(videoId, positionMs ?: watch.seenMs)
            watch.closedAt = SystemClock.elapsedRealtime()
        }

        private val live = LiveWatchClock()

        private class Watch(
            val videoId: String,
            val cpn: String,
            val watchtimeUrl: String,
            val startedAt: Long,
            @Volatile var pingedMs: Long,
        ) {
            @Volatile var seenMs: Long = pingedMs

            @Volatile var closedAt: Long? = null

            /** Closed and played again within [SAME_PLAY_MS], or rebuilt with the screen, it is still the same play. */
            fun goesOn(now: Long): Boolean = closedAt?.let { now - it < SAME_PLAY_MS } ?: true
        }

        @Volatile
        private var watching: Watch? = null

        private fun follow(
            watch: Watch,
            positionMs: Long,
            paused: Boolean,
        ) {
            val from = watch.pingedMs
            watch.pingedMs = positionMs
            scope.launch(PerformanceDispatcher.networkIO) {
                if (!mayReport()) return@launch
                val url =
                    WatchPings.watchtime(
                        watch.watchtimeUrl,
                        watch.cpn,
                        positionMs / 1000.0,
                        fromSeconds = from.coerceAtMost(positionMs) / 1000.0,
                        elapsedSeconds = (SystemClock.elapsedRealtime() - watch.startedAt) / 1000.0,
                        paused = paused,
                    )
                url?.asWebPlayer(YouTube.locale)?.let { ping(it, watch.videoId, music = false) }
            }
        }

        @Volatile
        private var song: Job? = null
        private val plays = HashMap<String, Long>()

        /**
         * A song counts once it has played [THRESHOLD_MS]: from then on its position is checked as often as it could
         * have got there, so a slow start or a pause only delays the report. It is dropped when another song starts,
         * when this one stops being the current song, or after [MAX_WAIT_MS]. Every play counts, so a song played
         * again goes back to the top of YouTube Music's history; only a second report of the same play is dropped.
         */
        fun onSongStarted(
            videoId: String,
            positionOf: () -> Long?,
        ) {
            song?.cancel()
            song =
                scope.launch {
                    var waited = 0L
                    var position = 0L
                    while (position < THRESHOLD_MS) {
                        if (waited >= MAX_WAIT_MS) return@launch
                        val step = (THRESHOLD_MS - position).coerceIn(MIN_CHECK_MS, THRESHOLD_MS)
                        delay(step)
                        waited += step
                        position = withContext(Dispatchers.Main) { positionOf() } ?: return@launch
                    }
                    if (!claimPlay(videoId)) return@launch
                    withContext(PerformanceDispatcher.networkIO) { report(videoId, position, music = true) }
                }
        }

        private fun claimPlay(videoId: String): Boolean =
            synchronized(plays) {
                val now = SystemClock.elapsedRealtime()
                val last = plays[videoId]
                if (last != null && now - last < SAME_PLAY_MS) return false
                plays[videoId] = now
                if (plays.size > REMEMBERED) plays.entries.removeAll { now - it.value >= SAME_PLAY_MS }
                true
            }

        private suspend fun report(
            videoId: String,
            positionMs: Long,
            music: Boolean,
            followOn: Boolean = false,
        ) {
            if (!mayReport()) return
            // YouTube Music's player answers "The page needs to be reloaded", with no tracking, unless the request
            // names the player script's signature timestamp.
            val timestamp = if (music) CipherDeobfuscator.ensureSignatureTimestamp() ?: return else null
            val fields =
                buildJsonObject {
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                    timestamp?.let { sts ->
                        putJsonObject("playbackContext") { putJsonObject("contentPlaybackContext") { put("signatureTimestamp", sts) } }
                    }
                }
            val musicClient = if (music) YouTube.liveWebClient(YouTubeClient.WEB_REMIX) else null
            val result =
                if (musicClient != null) {
                    accounts.call("player", fields, CallPurpose.PERSONAL, musicClient, YouTubeAccounts.MUSIC_HOST)
                } else {
                    accounts.call("player", fields, CallPurpose.PERSONAL)
                }
            val tracking = (result as? SignedResult.Ok)?.body?.let(WatchPings::tracking) ?: return
            val cpn = WatchPings.cpn()
            val client = musicClient
            val startedAt = SystemClock.elapsedRealtime() - positionMs

            fun HttpUrl.played() = if (music) this else asWebPlayer(YouTube.locale)
            WatchPings.playback(tracking.playbackUrl, cpn, client)?.played()?.let { ping(it, videoId, music) }
            WatchPings
                .watchtime(tracking.watchtimeUrl, cpn, positionMs / 1000.0, client, elapsedSeconds = positionMs / 1000.0)
                ?.played()
                ?.let { ping(it, videoId, music) }
            if (followOn) watching = Watch(videoId, cpn, tracking.watchtimeUrl, startedAt, positionMs)
        }

        /** Sends a stats ping, keeping it for later when the network did not take it. */
        private suspend fun ping(
            url: HttpUrl,
            videoId: String,
            music: Boolean,
        ) {
            if (accounts.ping(url, videoId, music) == null) {
                pendingWrites.add(PendingWrite(videoId, System.currentTimeMillis(), pingUrl = url.toString(), music = music))
            }
        }

        private fun claimOnce(videoId: String): Boolean =
            synchronized(reportedOnce) {
                if (videoId in reportedOnce) false else true.also { reportedOnce[videoId] = Unit }
            }

        private companion object {
            const val THRESHOLD_MS = 10_000L
            const val SHORT_THRESHOLD_MS = 3_000L
            const val REMEMBERED = 500
            const val MIN_CHECK_MS = 1_000L
            const val MAX_WAIT_MS = 30 * 60_000L
            const val SAME_PLAY_MS = 60_000L
            const val WATCHTIME_STEP_MS = 20_000L
            const val MIN_PAUSE_MOVE_MS = 1_000L
        }
    }
