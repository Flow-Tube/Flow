package io.github.aedev.flow.ui.screens.playlists

import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountWatchLater
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PlaylistAccountItemsTest {
    @Test
    fun `a removal from Watch later goes to the account the way every other Watch later change does`() =
        runTest(UnconfinedTestDispatcher()) {
            val library = mockk<AccountLibrary>(relaxed = true)
            val watchLater = mockk<AccountWatchLater>(relaxed = true)
            val items = PlaylistAccountItems(library, backgroundScope, watchLater)
            items.merged(AccountList.WATCH_LATER, flowOf(Unit)) { emptyList() }

            items.removeFromAccount(setOf("a", "b"))

            verify { watchLater.set(setOf("a", "b"), saved = false) }
            coVerify(exactly = 0) { library.remove(any(), any()) }
        }
}
