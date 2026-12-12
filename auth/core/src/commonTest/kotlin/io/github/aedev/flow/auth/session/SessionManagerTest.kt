package io.github.aedev.flow.auth.session

import io.github.aedev.flow.auth.cookies.CookieJar
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class SessionManagerTest {
    private class MemoryStore(
        var stored: StoredSession? = null,
    ) : SessionStore {
        var writes = 0

        override suspend fun read(): StoredSession? = stored

        override suspend fun write(session: StoredSession) {
            writes++
            stored = StoredSession.decode(session.encode())
        }

        override suspend fun clear() {
            stored = null
        }
    }

    private var now = 1_000L
    private val store = MemoryStore()
    private val manager = SessionManager(store, epochSeconds = { now })

    private suspend fun signIn() =
        manager.signIn(
            cookies = CookieJar.parse("SAPISID=a; SIDCC=c1"),
            authUser = 0,
            visitorData = "v",
            identity = Identity("117||"),
            display = AccountDisplay("Sam"),
        )

    @Test
    fun signInStoresAndActivates() =
        runTest {
            val session = signIn()

            assertEquals(SessionState.Active(session), manager.state.value)
            assertEquals(session, store.stored?.session)
        }

    @Test
    fun restoreBringsBackAnExpiredSessionAsExpired() =
        runTest {
            val session = signIn()
            manager.expire(session.generation, ExpiryReason.UNAUTHORIZED)

            val restored = SessionManager(store, epochSeconds = { now })
            restored.restore()

            val state = assertIs<SessionState.Expired>(restored.state.value)
            assertEquals(ExpiryReason.UNAUTHORIZED, state.reason)
            assertEquals("Sam", state.session.display.name)
        }

    @Test
    fun aStaleResponseCannotExpireANewerSession() =
        runTest {
            val first = signIn()
            val second = signIn()

            manager.expire(first.generation, ExpiryReason.UNAUTHORIZED)

            assertEquals(SessionState.Active(second), manager.state.value)
        }

    @Test
    fun refreshedCookiesApplyAtOnceButPersistAtMostOncePerInterval() =
        runTest {
            val session = signIn()
            val writesAfterSignIn = store.writes

            manager.refreshCookies(session.generation, listOf("SIDCC=c2"))
            manager.refreshCookies(session.generation, listOf("SIDCC=c3"))

            assertEquals(
                "c3",
                manager.state.value.activeSession
                    ?.cookies
                    ?.get("SIDCC"),
            )
            assertEquals(
                session.generation,
                manager.state.value.activeSession
                    ?.generation,
            )
            assertEquals(writesAfterSignIn + 1, store.writes)
            assertEquals(
                "c2",
                store.stored
                    ?.session
                    ?.cookies
                    ?.get("SIDCC"),
            )

            now += 60
            manager.refreshCookies(session.generation, listOf("SIDCC=c4"))
            assertEquals(
                "c4",
                store.stored
                    ?.session
                    ?.cookies
                    ?.get("SIDCC"),
            )
        }

    @Test
    fun switchingIdentityBumpsTheGeneration() =
        runTest {
            val session = signIn()

            manager.switchIdentity(session.generation, Identity("page||117", "page"), AccountDisplay("Brand"))

            val active = manager.state.value.activeSession
            assertNotEquals(session.generation, active?.generation)
            assertEquals("page", active?.identity?.pageId)
            assertEquals(
                "page",
                store.stored
                    ?.session
                    ?.identity
                    ?.pageId,
            )
        }

    @Test
    fun signOutClearsStateAndStore() =
        runTest {
            signIn()

            manager.signOut()

            assertEquals(SessionState.SignedOut, manager.state.value)
            assertNull(store.stored)
        }

    @Test
    fun anUnreadableStoreRestoresSignedOut() =
        runTest {
            val broken =
                object : SessionStore {
                    override suspend fun read(): StoredSession? = error("keystore gone")

                    override suspend fun write(session: StoredSession) = Unit

                    override suspend fun clear() = Unit
                }
            val restored = SessionManager(broken, epochSeconds = { now })

            restored.restore()

            assertEquals(SessionState.SignedOut, restored.state.value)
        }
}
