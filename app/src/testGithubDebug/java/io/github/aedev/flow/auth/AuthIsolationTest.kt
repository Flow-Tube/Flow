package io.github.aedev.flow.auth

import io.github.aedev.flow.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AuthIsolationTest {
    @Test
    fun `the github build carries no sign-in code`() {
        for (name in listOf(
            "io.github.aedev.flow.auth.session.SessionManager",
            "io.github.aedev.flow.auth.store.KeystoreSessionStore",
            "io.github.aedev.flow.auth.account.YouTubeAccounts",
        )) {
            assertThrows(name, ClassNotFoundException::class.java) { Class.forName(name) }
        }
    }

    @Test
    fun `the github build is not the auth build`() {
        assertEquals("github", BuildConfig.FLAVOR)
    }
}
