package io.github.aedev.flow.auth.session

/** Where a session survives the process. The platform encrypts it; this layer only sees the plain snapshot. */
interface SessionStore {
    suspend fun read(): StoredSession?

    suspend fun write(session: StoredSession)

    /** Deletes the stored session and anything that could decrypt it. */
    suspend fun clear()
}
