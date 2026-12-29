package io.github.aedev.flow.auth.account

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.auth.library.PlaylistKeeper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AccountSignOutTest {
    private val accounts = mockk<YouTubeAccounts>(relaxed = true)
    private val settings = mockk<AccountSettings>()
    private val keeper = mockk<PlaylistKeeper>()

    private fun TestScope.signOut(
        keep: Boolean,
        saved: Boolean = true,
    ): AccountSignOut {
        every { settings.keepPlaylists } returns flowOf(keep)
        coEvery { keeper.keepAll(any(), any()) } returns saved
        return AccountSignOut(accounts, settings, keeper, backgroundScope)
    }

    @Test
    fun `the playlists are saved before the account is forgotten`() =
        runTest {
            signOut(keep = true).start()
            runCurrent()

            coVerifyOrder {
                keeper.keepAll(any(), any())
                accounts.signOut()
            }
        }

    @Test
    fun `with the switch off it signs out at once`() =
        runTest {
            signOut(keep = false).start()
            runCurrent()

            coVerify(exactly = 0) { keeper.keepAll(any(), any()) }
            coVerify { accounts.signOut() }
        }

    @Test
    fun `a failed save asks first, and either answer is followed`() =
        runTest {
            val signOut = signOut(keep = true, saved = false)
            signOut.start()
            runCurrent()

            assertThat(signOut.state.value).isEqualTo(SignOutState.Unsaved)
            coVerify(exactly = 0) { accounts.signOut() }

            signOut.staySignedIn()
            assertThat(signOut.state.value).isEqualTo(SignOutState.Idle)

            signOut.start()
            runCurrent()
            signOut.signOutAnyway()
            runCurrent()
            coVerify(exactly = 1) { accounts.signOut() }
            assertThat(signOut.state.value).isEqualTo(SignOutState.Idle)
        }

    @Test
    fun `an expired account cannot be saved, so it asks`() =
        runTest {
            every { accounts.current } returns null
            val signOut = signOut(keep = true)
            signOut.start()
            runCurrent()

            assertThat(signOut.state.value).isEqualTo(SignOutState.Unsaved)
        }
}
