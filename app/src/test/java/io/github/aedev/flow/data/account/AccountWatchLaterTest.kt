package io.github.aedev.flow.data.account

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.Optional

class AccountWatchLaterTest {
    @Test
    fun `an undo puts back on the account only what was taken out of it`() =
        runTest(UnconfinedTestDispatcher()) {
            val playlists = mockk<AccountPlaylists>()
            coEvery { playlists.setSaved("WL", any(), any()) } returns true
            coEvery { playlists.setSaved("WL", "flowOnly", false) } returns false
            val watchLater = AccountWatchLater(backgroundScope, Optional.of(playlists))

            watchLater.set(listOf("held", "flowOnly"), saved = false)
            watchLater.putBack(listOf("held", "flowOnly", "never"))
            watchLater.putBack(listOf("held"))

            coVerify(exactly = 1) { playlists.setSaved("WL", "held", true) }
            coVerify(exactly = 0) { playlists.setSaved("WL", "flowOnly", true) }
            coVerify(exactly = 0) { playlists.setSaved("WL", "never", any()) }
        }
}
