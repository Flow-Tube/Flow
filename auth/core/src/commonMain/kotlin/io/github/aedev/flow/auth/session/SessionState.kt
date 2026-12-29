package io.github.aedev.flow.auth.session

sealed interface SessionState {
    data object SignedOut : SessionState

    data class Active(
        val session: AccountSession,
    ) : SessionState

    /** YouTube ended the session. The account is kept so the account page can name it and offer to sign in again. */
    data class Expired(
        val session: AccountSession,
        val reason: ExpiryReason,
    ) : SessionState
}

enum class ExpiryReason {
    /** HTTP 401 on a signed request. */
    UNAUTHORIZED,

    /** The response said the request ran signed out (`loggedOut`, or GFEEDBACK `logged_in=0`). */
    SIGNED_OUT_RESPONSE,
}

val SessionState.activeSession: AccountSession?
    get() = (this as? SessionState.Active)?.session
