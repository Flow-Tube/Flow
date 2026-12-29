package io.github.aedev.flow.auth.session

import io.github.aedev.flow.auth.cookies.CookieJar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The single owner of the signed-in state. Every transition goes through here, under one lock, and bumps the
 * generation, so a response that belongs to an older session can never expire, refresh or overwrite a newer one.
 */
class SessionManager(
    private val store: SessionStore,
    private val epochSeconds: () -> Long,
    private val cookieWriteIntervalSeconds: Long = 60,
) {
    private val lock = Mutex()
    private val mutableState = MutableStateFlow<SessionState>(SessionState.SignedOut)
    private var nextGeneration = 1L
    private var lastCookieWrite = 0L

    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    /** Loads the stored session once at start. A session that cannot be read counts as signed out. */
    suspend fun restore() =
        lock.withLock {
            val stored = runCatching { store.read() }.getOrNull() ?: return@withLock
            val session = stored.session.copy(generation = issueGeneration())
            mutableState.value =
                stored.expiredReason?.let { SessionState.Expired(session, it) } ?: SessionState.Active(session)
        }

    suspend fun signIn(
        cookies: CookieJar,
        authUser: Int,
        visitorData: String,
        identity: Identity,
        display: AccountDisplay,
    ): AccountSession =
        lock.withLock {
            val now = epochSeconds()
            val session =
                AccountSession(
                    generation = issueGeneration(),
                    cookies = cookies,
                    authUser = authUser,
                    visitorData = visitorData,
                    identity = identity,
                    display = display,
                    createdAtEpochSeconds = now,
                    lastValidatedAtEpochSeconds = now,
                )
            store.write(StoredSession(session))
            mutableState.value = SessionState.Active(session)
            session
        }

    /** Switches the acting channel without a new login. Ignored when [generation] is no longer current. */
    suspend fun switchIdentity(
        generation: Long,
        identity: Identity,
        display: AccountDisplay,
    ) = updateActive(generation, persist = true) { it.copy(identity = identity, display = display) }

    suspend fun markValidated(
        generation: Long,
        display: AccountDisplay,
    ) = updateActive(generation, persist = true) { it.copy(display = display, lastValidatedAtEpochSeconds = epochSeconds()) }

    /**
     * Merges rotated cookies from a signed response. The state updates at once; the store at most once per
     * [cookieWriteIntervalSeconds], since rotation cookies change on many responses.
     */
    suspend fun refreshCookies(
        generation: Long,
        setCookieHeaders: List<String>,
    ) {
        if (setCookieHeaders.isEmpty()) return
        lock.withLock {
            val current = current(generation) ?: return@withLock
            val merged = current.cookies.mergeRefreshed(setCookieHeaders)
            if (merged == current.cookies) return@withLock
            val updated = current.copy(cookies = merged)
            mutableState.value = SessionState.Active(updated)
            val now = epochSeconds()
            if (now - lastCookieWrite >= cookieWriteIntervalSeconds) {
                lastCookieWrite = now
                store.write(StoredSession(updated))
            }
        }
    }

    /** Ends the session as YouTube reported it. Only the session the failing request used can be expired. */
    suspend fun expire(
        generation: Long,
        reason: ExpiryReason,
    ) = lock.withLock {
        val current = current(generation) ?: return@withLock
        val expired = current.copy(generation = issueGeneration())
        runCatching { store.write(StoredSession(expired, reason)) }
        mutableState.value = SessionState.Expired(expired, reason)
    }

    /** Forgets the session everywhere this layer can reach. The platform clears its own login state. */
    suspend fun signOut() =
        lock.withLock {
            issueGeneration()
            mutableState.value = SessionState.SignedOut
            store.clear()
        }

    private suspend fun updateActive(
        generation: Long,
        persist: Boolean,
        change: (AccountSession) -> AccountSession,
    ) = lock.withLock {
        val current = current(generation) ?: return@withLock
        val updated = change(current).copy(generation = issueGeneration())
        if (persist) store.write(StoredSession(updated))
        mutableState.value = SessionState.Active(updated)
    }

    private fun current(generation: Long): AccountSession? = mutableState.value.activeSession?.takeIf { it.generation == generation }

    private fun issueGeneration(): Long = nextGeneration++
}
