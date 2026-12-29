package io.github.aedev.flow.auth.signing

import io.github.aedev.flow.auth.session.AccountSession

/**
 * What a signed request adds: its headers and the two context fields that name the account. [generation] goes back
 * with the response, so only the session that made the request can be expired or refreshed by it.
 */
class SignedRequest(
    val generation: Long,
    val headers: Map<String, String>,
    val visitorData: String,
    val onBehalfOfUser: String?,
) {
    override fun toString(): String = "SignedRequest(generation=$generation, headers=${headers.keys.sorted()})"
}

/** Signs [call] with [session], or returns null when the policy keeps it anonymous or the jar cannot sign. */
fun signCall(
    session: AccountSession,
    call: InnerTubeCall,
    epochSeconds: Long,
): SignedRequest? {
    if (!CredentialPolicy.shouldSign(call)) return null
    val origin = CredentialPolicy.originFor(call.host)
    val authorization = sapisidHash(session.cookies, origin, epochSeconds) ?: return null
    val headers =
        buildMap {
            put("Cookie", session.cookies.header())
            put("Authorization", authorization)
            put("X-Goog-AuthUser", session.authUser.toString())
            put("X-Origin", origin)
            put("X-Goog-Visitor-Id", session.visitorData)
            session.identity.pageId?.let { put("X-Goog-PageId", it) }
        }
    return SignedRequest(session.generation, headers, session.visitorData, session.identity.onBehalfOfUser)
}
