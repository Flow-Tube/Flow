package io.github.aedev.flow.auth.account

import io.github.aedev.flow.auth.expiry.ExpiryDetector
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.signing.InnerTubeCall
import io.github.aedev.flow.auth.signing.signCall
import io.github.aedev.flow.innertube.RequestCredentials
import io.github.aedev.flow.innertube.RequestSigner
import io.github.aedev.flow.innertube.SignableCall
import javax.inject.Inject
import javax.inject.Singleton

/** Signs the requests the policy allows with the account in use, and reports expiry and rotated cookies back. */
@Singleton
class AuthRequestSigner
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
    ) : RequestSigner {
        private class OwnPlaylists(
            val account: String,
            val browseIds: Set<String>,
        )

        @Volatile
        private var ownPlaylists: OwnPlaylists? = null

        /**
         * The account's own playlists, which are read with it: a private one is empty or refused signed out. Only the
         * account that listed them has them signed.
         */
        fun rememberPlaylists(
            account: String,
            playlistIds: Collection<String>,
        ) {
            val known = ownPlaylists?.takeIf { it.account == account }?.browseIds.orEmpty()
            ownPlaylists = OwnPlaylists(account, known + playlistIds.map { "VL$it" })
        }

        override fun sign(call: SignableCall): RequestCredentials? {
            accounts.ensureRestoring()
            val session = accounts.current ?: return null
            val personal =
                call.personal || ownPlaylists?.takeIf { it.account == session.accountKey }?.browseIds?.contains(call.browseId) == true
            val signed =
                signCall(
                    session,
                    InnerTubeCall(
                        call.clientName,
                        call.host,
                        call.endpoint,
                        call.browseId,
                        when {
                            call.ageGate -> CallPurpose.AGE_GATE
                            personal -> CallPurpose.PERSONAL
                            else -> CallPurpose.DEFAULT
                        },
                    ),
                    System.currentTimeMillis() / 1000,
                ) ?: return null
            return RequestCredentials(signed.headers, signed.visitorData, token = signed.generation)
        }

        override fun hasAccount(): Boolean {
            accounts.ensureRestoring()
            return accounts.current != null
        }

        override fun onResponse(
            credentials: RequestCredentials,
            status: Int,
            setCookies: List<String>,
        ) {
            val generation = credentials.token as? Long ?: return
            ExpiryDetector.fromStatus(status)?.let { reason ->
                accounts.expire(generation, reason)
                return
            }
            accounts.refreshCookies(generation, setCookies)
        }
    }
