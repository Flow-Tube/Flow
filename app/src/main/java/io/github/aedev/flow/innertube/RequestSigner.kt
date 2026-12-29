package io.github.aedev.flow.innertube

/**
 * Adds an account to the InnerTube requests it chooses. Builds without sign-in install none, so every request
 * stays exactly as it was.
 */
interface RequestSigner {
    /** The account's additions for [call], or null to send it anonymously. */
    fun sign(call: SignableCall): RequestCredentials?

    /** Whether an account is signed in, so a caller can skip work that only a signed request could do. */
    fun hasAccount(): Boolean

    /** What came back for a request signed with [credentials], so the account layer can notice expiry or rotation. */
    fun onResponse(
        credentials: RequestCredentials,
        status: Int,
        setCookies: List<String>,
    )
}

/** An InnerTube request as the signer sees it: the client, the host and the endpoint path after `youtubei/v1/`. */
data class SignableCall(
    val clientName: String,
    val host: String,
    val endpoint: String,
    val browseId: String? = null,
    /** The caller asks for the account's own copy of something the endpoint and id also serve anonymously. */
    val personal: Boolean = false,
    /** A player request for a video every client refused for its age or for sign-in, asked once more as the account. */
    val ageGate: Boolean = false,
)

/**
 * The headers a signed request carries and the visitor id its context names, which must be the account's own rather
 * than the anonymous one. [token] goes back to the signer with the response.
 */
class RequestCredentials(
    val headers: Map<String, String>,
    val visitorData: String,
    val token: Any,
) {
    override fun toString(): String = "RequestCredentials(${headers.keys.sorted()})"
}
