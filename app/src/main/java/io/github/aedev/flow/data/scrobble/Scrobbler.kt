package io.github.aedev.flow.data.scrobble

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.data.local.PrivacyGate
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.network.ProxyAwareClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends what the music player plays to every signed-in service and webhook. Finished listens are queued on the
 * device first and sent by [ScrobbleWorker], so listening offline loses nothing. During Deep Flow
 * nothing is sent unless the user allowed it.
 */
@Singleton
class Scrobbler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val store: ScrobbleStore,
        private val privacyGate: PrivacyGate,
    ) {
        private val work = SupervisorJob()
        private val scope = CoroutineScope(work + Dispatchers.IO)
        private val http = ProxyAwareClient()

        /** Waits for listens and loves still being queued, before a profile switch restarts the process. */
        suspend fun awaitWrites() = work.children.toList().joinAll()

        private val lastFm = AudioscrobblerClient(AudioscrobblerClient.LASTFM_URL, http::get)
        private val libreFm = AudioscrobblerClient(AudioscrobblerClient.LIBREFM_URL, http::get, MobileSessionAuth.AUTH_TOKEN)
        private val listenBrainz = ListenBrainzClient(http::get)
        private val webhookClient = WebhookClient(http::get)

        /** The key Last.fm calls are signed with: the viewer's own when they turned it on, else the build's. */
        fun lastFmKeys(settings: ScrobbleSettings): AudioscrobblerKeys? =
            if (settings.ownKeyEnabled) {
                settings.ownKeys.takeIf { it.isUsable }
            } else {
                BundledLastFmKeys.takeIf { it.isUsable }
            }

        fun onNowPlaying(
            track: MusicTrack,
            durationMs: Long,
        ) {
            scope.launch {
                val settings = store.current()
                if (!settings.nowPlaying || !settings.accepts(track) || !privacyGate.allowsScrobbling()) return@launch
                val entry = ScrobbleRules.entryFor(track, durationMs, System.currentTimeMillis()) ?: return@launch
                settings.accounts.forEach { (service, account) ->
                    val outcome =
                        when (service) {
                            ScrobbleService.LASTFM -> lastFmKeys(settings)?.let { lastFm.nowPlaying(entry, account, it) }
                            ScrobbleService.LIBREFM -> libreFm.nowPlaying(entry, account, AudioscrobblerClient.LibreFmKeys)
                            ScrobbleService.LISTENBRAINZ -> listenBrainz.nowPlaying(entry, account)
                        }
                    if (outcome == SendOutcome.SignedOut) store.setAccount(service, null)
                }
                settings.webhooks.forEach { webhookClient.nowPlaying(it.url, entry, System.currentTimeMillis()) }
            }
        }

        fun onListened(
            track: MusicTrack,
            durationMs: Long,
            playedMs: Long,
            startedAtMs: Long,
        ) {
            if (!ScrobbleRules.counts(durationMs, playedMs)) return
            scope.launch {
                val settings = store.current()
                val targets = settings.targets
                if (targets.isEmpty() || !settings.accepts(track) || !privacyGate.allowsScrobbling()) return@launch
                val entry = ScrobbleRules.entryFor(track, durationMs, startedAtMs) ?: return@launch
                targets.forEach { store.enqueue(it, entry) }
                ScrobbleWorker.enqueue(context)
            }
        }

        /** Mirrors a like or unlike as a love on the services and webhooks; ListenBrainz needs MusicBrainz ids instead. */
        fun onLikeChanged(
            track: MusicTrack,
            liked: Boolean,
        ) {
            scope.launch {
                val settings = store.current()
                if (!settings.sendLikes || !settings.accepts(track)) return@launch
                val love = ScrobbleRules.loveFor(track, liked) ?: return@launch
                val targets = settings.targets.filter { it != ScrobbleTarget.Service(ScrobbleService.LISTENBRAINZ) }
                if (targets.isEmpty()) return@launch
                targets.forEach { store.enqueueLove(it, love) }
                ScrobbleWorker.enqueue(context)
            }
        }

        /** Sends every queued listen and love; false when something is left to retry. */
        suspend fun flush(): Boolean {
            val settings = store.current()
            var done = true
            settings.accounts.forEach { (service, account) ->
                if (!flushLoves(service, account, settings)) done = false
                val target = ScrobbleTarget.Service(service)
                while (true) {
                    val batch = store.pending(target).take(batchSize(service))
                    if (batch.isEmpty()) break
                    when (send(service, batch, account, settings)) {
                        SendOutcome.Sent -> {
                            store.drop(target, batch)
                        }

                        SendOutcome.Retry -> {
                            done = false
                            break
                        }

                        SendOutcome.SignedOut -> {
                            Log.w(TAG, "$service signed the account out")
                            store.setAccount(service, null)
                            break
                        }

                        SendOutcome.Unavailable -> {
                            if (service == ScrobbleService.LASTFM) markLastFmUnavailable()
                            store.drop(target, batch)
                        }
                    }
                }
            }
            settings.webhooks.forEach { if (!flushWebhook(it)) done = false }
            return done
        }

        /** One event per request, oldest first; stops at the first one to retry so the order holds. */
        private suspend fun flushWebhook(webhook: ScrobbleWebhook): Boolean {
            val target = ScrobbleTarget.Webhook(webhook.id)
            for (love in store.pendingLoves(target)) {
                if (webhookClient.setLoved(webhook.url, love, System.currentTimeMillis()) == SendOutcome.Retry) return false
                store.dropLove(target, love)
            }
            for (entry in store.pending(target)) {
                if (webhookClient.scrobble(webhook.url, entry, System.currentTimeMillis()) == SendOutcome.Retry) return false
                store.drop(target, listOf(entry))
            }
            return true
        }

        private suspend fun flushLoves(
            service: ScrobbleService,
            account: ScrobbleAccount,
            settings: ScrobbleSettings,
        ): Boolean {
            if (service == ScrobbleService.LISTENBRAINZ) return true
            val client = if (service == ScrobbleService.LIBREFM) libreFm else lastFm
            val keys = if (service == ScrobbleService.LIBREFM) AudioscrobblerClient.LibreFmKeys else lastFmKeys(settings)
            val target = ScrobbleTarget.Service(service)
            for (love in store.pendingLoves(target)) {
                when (keys?.let { client.setLoved(love, account, it) } ?: SendOutcome.SignedOut) {
                    SendOutcome.Sent -> {
                        store.dropLove(target, love)
                    }

                    SendOutcome.Retry -> {
                        return false
                    }

                    SendOutcome.SignedOut -> {
                        return true
                    }

                    SendOutcome.Unavailable -> {
                        if (service == ScrobbleService.LASTFM) markLastFmUnavailable()
                        store.dropLove(target, love)
                    }
                }
            }
            return true
        }

        suspend fun signIn(
            service: ScrobbleService,
            userName: String,
            passwordOrToken: String,
        ): Result<ScrobbleAccount> {
            val result =
                when (service) {
                    ScrobbleService.LASTFM -> {
                        val keys = lastFmKeys(store.current()) ?: return Result.failure(IllegalStateException("No API key"))
                        lastFm.signIn(userName.trim(), passwordOrToken, keys)
                    }

                    ScrobbleService.LIBREFM -> {
                        libreFm.signIn(userName.trim(), passwordOrToken, AudioscrobblerClient.LibreFmKeys)
                    }

                    ScrobbleService.LISTENBRAINZ -> {
                        listenBrainz.signIn(passwordOrToken.trim())
                    }
                }
            result.onSuccess { store.setAccount(service, it) }
            return result
        }

        suspend fun signOut(service: ScrobbleService) = store.setAccount(service, null)

        /** False while Last.fm refused the key with error 33 in the past day, or when there is no key. */
        suspend fun lastFmDataUsable(): Boolean = lastFmReadKeys() != null

        /** Reads need no sign-in, only a key; a key Last.fm refused in the past day is not tried again. */
        private suspend fun lastFmReadKeys(): AudioscrobblerKeys? {
            val settings = store.current()
            if (lastFmRecentlyUnavailable(settings.lastFmUnavailableAtMs, System.currentTimeMillis())) return null
            return lastFmKeys(settings)
        }

        private suspend fun markLastFmUnavailable() = store.setLastFmUnavailableAt(System.currentTimeMillis())

        private suspend fun <T> lastFmRead(read: suspend (AudioscrobblerKeys) -> Result<T>): Result<T> {
            val keys = lastFmReadKeys() ?: return Result.failure(IllegalStateException("Last.fm data unavailable"))
            return read(keys).onFailure { if (it is LastFmProRequiredException) markLastFmUnavailable() }
        }

        suspend fun similarTracks(
            artist: String,
            title: String,
            limit: Int,
        ): Result<List<Pair<String, String>>> = lastFmRead { lastFm.similarTracks(artist, title, it, limit) }

        suspend fun similarArtists(
            artist: String,
            limit: Int,
        ): Result<List<String>> = lastFmRead { lastFm.similarArtists(artist, it, limit) }

        suspend fun artistInfo(artist: String): Result<LastFmArtistInfo> = lastFmRead { lastFm.artistInfo(artist, it) }

        suspend fun topArtists(
            service: ScrobbleService,
            limit: Int,
        ): Result<List<String>> {
            val settings = store.current()
            val account = settings.accounts[service] ?: return Result.failure(IllegalStateException("Not signed in"))
            return when (service) {
                ScrobbleService.LASTFM -> {
                    val keys = lastFmKeys(settings) ?: return Result.failure(IllegalStateException("No API key"))
                    lastFm.topArtists(account.userName, keys, limit).onFailure {
                        if (it is LastFmProRequiredException) markLastFmUnavailable()
                    }
                }

                ScrobbleService.LIBREFM -> {
                    libreFm.topArtists(account.userName, AudioscrobblerClient.LibreFmKeys, limit)
                }

                ScrobbleService.LISTENBRAINZ -> {
                    listenBrainz.topArtists(account, limit)
                }
            }
        }

        private suspend fun send(
            service: ScrobbleService,
            batch: List<ScrobbleEntry>,
            account: ScrobbleAccount,
            settings: ScrobbleSettings,
        ): SendOutcome =
            when (service) {
                ScrobbleService.LASTFM -> lastFmKeys(settings)?.let { lastFm.scrobble(batch, account, it) } ?: SendOutcome.SignedOut
                ScrobbleService.LIBREFM -> libreFm.scrobble(batch, account, AudioscrobblerClient.LibreFmKeys)
                ScrobbleService.LISTENBRAINZ -> listenBrainz.scrobble(batch, account)
            }

        private fun batchSize(service: ScrobbleService) =
            if (service == ScrobbleService.LISTENBRAINZ) ListenBrainzClient.MAX_BATCH else AudioscrobblerClient.MAX_BATCH

        private fun ScrobbleSettings.accepts(track: MusicTrack) = scrobbleLocal || !LocalMediaIds.isLocal(track.videoId)

        private companion object {
            const val TAG = "Scrobbler"
            val BundledLastFmKeys = AudioscrobblerKeys(BuildConfig.LASTFM_API_KEY, BuildConfig.LASTFM_API_SECRET)
        }
    }

/** Error 33 is remembered for a day, so a key without Last.fm Pro is not asked again on every lookup. */
internal fun lastFmRecentlyUnavailable(
    unavailableAtMs: Long,
    nowMs: Long,
): Boolean = unavailableAtMs > 0L && nowMs - unavailableAtMs in 0 until LASTFM_UNAVAILABLE_FOR_MS

private const val LASTFM_UNAVAILABLE_FOR_MS = 24 * 60 * 60 * 1000L
