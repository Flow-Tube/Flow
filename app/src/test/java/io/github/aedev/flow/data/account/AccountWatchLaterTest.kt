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
            coEvery { playlists.holds("WL", any()) } returns true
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

    @Test
    fun `an undo leaves off the account a video its Watch later never held`() =
        runTest(UnconfinedTestDispatcher()) {
            val playlists = mockk<AccountPlaylists>()
            coEvery { playlists.setSaved("WL", any(), any()) } returns true
            coEvery { playlists.holds("WL", "held") } returns true
            coEvery { playlists.holds("WL", "flowOnly") } returns false
            coEvery { playlists.holds("WL", "unknown") } returns null
            coEvery { playlists.holds("WL", "justSaved") } returns false
            coEvery { playlists.withdrawRemoval("WL", any()) } returns Unit
            val watchLater = AccountWatchLater(backgroundScope, Optional.of(playlists))

            watchLater.set(listOf("justSaved"), saved = true)
            watchLater.set(listOf("held", "flowOnly", "unknown", "justSaved"), saved = false)
            watchLater.putBack(listOf("held", "flowOnly", "unknown", "justSaved"))

            coVerify(exactly = 1) { playlists.setSaved("WL", "flowOnly", false) }
            coVerify(exactly = 0) { playlists.setSaved("WL", "flowOnly", true) }
            coVerify(exactly = 1) { playlists.setSaved("WL", "held", true) }
            coVerify(exactly = 0) { playlists.setSaved("WL", "unknown", true) }
            coVerify(exactly = 1) { playlists.withdrawRemoval("WL", any()) }
            coVerify(exactly = 1) { playlists.withdrawRemoval("WL", "unknown") }
            coVerify(exactly = 2) { playlists.setSaved("WL", "justSaved", true) }
        }
}
