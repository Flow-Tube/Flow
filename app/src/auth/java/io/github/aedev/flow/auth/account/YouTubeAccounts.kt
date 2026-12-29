package io.github.aedev.flow.auth.account

import android.webkit.CookieManager
import android.webkit.WebStorage
import io.github.aedev.flow.auth.cookies.CookieJar
import io.github.aedev.flow.auth.feed.AccountHomeSnapshots
import io.github.aedev.flow.auth.history.WatchProgressState
import io.github.aedev.flow.auth.playlists.AccountPlaylistKinds
import io.github.aedev.flow.auth.session.AccountDisplay
import io.github.aedev.flow.auth.session.AccountSession
import io.github.aedev.flow.auth.session.ExpiryReason
import io.github.aedev.flow.auth.session.Identity
import io.github.aedev.flow.auth.session.SessionManager
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.auth.session.activeSession
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.LikeSyncState
import io.github.aedev.flow.auth.sync.PendingWritesState
import io.github.aedev.flow.auth.sync.SubscriptionSyncState
import io.github.aedev.flow.auth.sync.WatchLaterSyncState
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import javax.inject.Inject
import javax.inject.Singleton

/** What a finished Google login in the WebView handed over, before YouTube has confirmed it. */
class CapturedLogin(
    val cookies: CookieJar,
    val authUser: Int,
    val visitorData: String,
    val dataSyncId: String,
) {
    override fun toString(): String = "CapturedLogin(cookies=$cookies, authUser=$authUser)"
}

enum class SignInOutcome { SIGNED_IN, REJECTED, FAILED }

/** The signed-in YouTube account of this Flow profile: restoring it, signing in, and signing out. */
@Singleton
class YouTubeAccounts
    @Inject
    constructor(
        private val sessions: SessionManager,
        private val requests: SignedWebRequests,
        private val settings: AccountSettings,
        private val playlistCache: YouTubePlaylistRepository,
        private val homeSnapshots: AccountHomeSnapshots,
        private val playlistKinds: AccountPlaylistKinds,
        private val subscriptionSync: SubscriptionSyncState,
        private val likeSync: LikeSyncState,
        private val pendingWrites: PendingWritesState,
        private val watchLaterSync: WatchLaterSyncState,
        private val watchProgress: WatchProgressState,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val restored = scope.async(start = CoroutineStart.LAZY) { sessions.restore() }

        val state: StateFlow<SessionState> get() = sessions.state

        /** Starts reading the stored session if nothing has yet. Never waits. */
        fun ensureRestoring() {
            restored.start()
        }

        suspend fun awaitRestored() = restored.await()

        suspend fun signIn(login: CapturedLogin): SignInOutcome {
            if (login.cookies.sapisid() == null) return SignInOutcome.REJECTED
            val provisional =
                AccountSession(
                    generation = 0,
                    cookies = login.cookies,
                    authUser = login.authUser,
                    visitorData = login.visitorData,
                    identity = Identity(login.dataSyncId),
                    createdAtEpochSeconds = 0,
                )
            val menu = requests.post(provisional, WEB_HOST, "account/account_menu")
            val display =
                when (menu) {
                    is SignedResult.Ok -> parseAccountMenu(menu.body) ?: return SignInOutcome.REJECTED
                    is SignedResult.Expired, SignedResult.NotSigned -> return SignInOutcome.REJECTED
                    is SignedResult.Failed -> return SignInOutcome.FAILED
                }
            sessions.signIn(login.cookies, login.authUser, login.visitorData, Identity(login.dataSyncId), display)
            playlistCache.trimMemory()
            return SignInOutcome.SIGNED_IN
        }

        /** A signed call with the account in use, noting expiry and rotated cookies on the way back. */
        suspend fun call(
            endpoint: String,
            fields: JsonObject,
            purpose: CallPurpose = CallPurpose.DEFAULT,
            client: YouTubeClient = YouTubeClient.WEB,
            host: String = WEB_HOST,
            asChannel: Boolean = true,
        ): SignedResult {
            ensureRestoring()
            awaitRestored()
            val session = current ?: return SignedResult.NotSigned
            val result = requests.post(session, host, endpoint, client, fields, purpose, asChannel)
            when (result) {
                is SignedResult.Ok -> refreshCookies(session.generation, result.setCookies)
                is SignedResult.Expired -> expire(session.generation, result.reason)
                else -> Unit
            }
            return result
        }

        /** A stats ping with the account's cookies, for a watch of [videoId], or a play of a song in YouTube Music; no retry. */
        suspend fun ping(
            url: HttpUrl,
            videoId: String,
            music: Boolean = false,
        ): Boolean? {
            val session = current ?: return false
            return requests.ping(session, url, videoId, music)
        }

        /** Notes that YouTube no longer accepts the session [generation] belonged to. */
        fun expire(
            generation: Long,
            reason: ExpiryReason,
        ) {
            scope.launch { sessions.expire(generation, reason) }
        }

        fun refreshCookies(
            generation: Long,
            setCookies: List<String>,
        ) {
            if (setCookies.isEmpty()) return
            scope.launch { sessions.refreshCookies(generation, setCookies) }
        }

        /** The channels of the signed-in Google account; the call itself acts as the account, not as a channel. */
        suspend fun channels(): List<ChannelChoice>? {
            val fields =
                buildJsonObject {
                    put("requestType", "ACCOUNTS_LIST_REQUEST_TYPE_CHANNEL_SWITCHER")
                    put("callCircumstance", "SWITCHING_USERS_FULL")
                }
            val result = call("account/accounts_list", fields, CallPurpose.PERSONAL, asChannel = false)
            return (result as? SignedResult.Ok)?.body?.let(::parseChannelSwitcher)
        }

        /** Acts as [channel] from now on, with the same sign-in. */
        suspend fun switchChannel(channel: ChannelChoice) {
            val session = current ?: return
            val display = AccountDisplay(channel.name, channel.handle, session.display.email, channel.avatarUrl)
            sessions.switchIdentity(session.generation, channel.identity, display)
            playlistCache.trimMemory()
            refreshDisplay()
        }

        /** Reads the account menu again as the channel in use, for the name, picture and channel id it shows now. */
        suspend fun refreshDisplay() {
            val session = current ?: return
            val menu = call("account/account_menu", JsonObject(emptyMap()), CallPurpose.PERSONAL) as? SignedResult.Ok ?: return
            val display = parseAccountMenu(menu.body) ?: return
            sessions.markValidated(session.generation, display.copy(email = display.email ?: session.display.email))
        }

        /** Forgets the account here and in the login WebView. Flow's own likes, history and feed stay. */
        suspend fun signOut() {
            sessions.signOut()
            settings.clear()
            homeSnapshots.clear()
            playlistKinds.clear()
            subscriptionSync.clear()
            likeSync.clear()
            pendingWrites.clear()
            watchLaterSync.clear()
            watchProgress.clear()
            playlistCache.trimMemory()
            clearLoginWebView()
        }

        val current: AccountSession? get() = sessions.state.value.activeSession

        /** The login WebView keeps nothing once a session is captured, so its page can never rotate the cookies away. */
        suspend fun clearLoginWebView() =
            withContext(Dispatchers.Main) {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }

        companion object {
            const val WEB_HOST = "www.youtube.com"
            const val MUSIC_HOST = "music.youtube.com"
        }
    }

/** Which account a session is: the signed-in slot and the identity behind it. */
internal val AccountSession.accountKey: String get() = "$authUser|${identity.dataSyncId}"
