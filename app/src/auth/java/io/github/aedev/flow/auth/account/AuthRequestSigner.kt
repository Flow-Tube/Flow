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
        override fun sign(call: SignableCall): RequestCredentials? {
            accounts.ensureRestoring()
            val session = accounts.current ?: return null
            val signed =
                signCall(
                    session,
                    InnerTubeCall(
                        call.clientName,
                        call.host,
                        call.endpoint,
                        call.browseId,
                        if (call.personal) CallPurpose.PERSONAL else CallPurpose.DEFAULT,
                    ),
                    System.currentTimeMillis() / 1000,
                ) ?: return null
            return RequestCredentials(signed.headers, signed.visitorData, token = signed.generation)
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
