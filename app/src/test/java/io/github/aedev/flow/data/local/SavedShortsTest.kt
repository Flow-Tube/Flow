package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.account.AccountSavedShorts
import io.github.aedev.flow.data.model.Video
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.Optional

class SavedShortsTest {
    private fun short(id: String) = mockk<Video>(relaxed = true) { every { this@mockk.id } returns id }

    private val playlists: PlaylistRepository =
        mockk(relaxed = true) {
            every { getSavedShortsFlow() } returns flowOf(listOf(short("mine"), short("both")))
            coEvery { takeVideosFromPlaylist(any(), any()) } returns emptyList()
        }
    private val library: AccountLibrary =
        mockk { every { read(AccountList.SAVED_SHORTS) } returns flowOf(AccountListRead(listOf(short("both"), short("theirs")))) }

    private fun account(signsIn: Boolean) = mockk<AccountSavedShorts>(relaxed = true) { every { mayHoldMore } returns signsIn }

    @Test
    fun `the account's saved Shorts follow Flow's own`() =
        runTest {
            val saved = SavedShorts(playlists, account(true), Optional.of(library))
            assertThat(saved.videos.first().map { it.id }).containsExactly("mine", "both", "theirs").inOrder()
        }

    @Test
    fun `a Short only the account saved is taken out there, and a new one is saved in both`() =
        runTest {
            val account = account(true)
            val saved = SavedShorts(playlists, account, Optional.of(library))

            assertThat(saved.toggle(short("theirs"))).isFalse()
            verify { account.set(listOf("theirs"), saved = false) }

            val new = short("new")
            assertThat(saved.toggle(new)).isTrue()
            coVerify { playlists.addToSavedShorts(new) }
            verify { account.set(listOf("new"), saved = true) }
        }

    @Test
    fun `without sign-in nothing taken out says nothing was saved`() =
        runTest {
            val saved = SavedShorts(playlists, account(false), Optional.empty())
            assertThat(saved.videos.first().map { it.id }).containsExactly("mine", "both").inOrder()
            assertThat(saved.remove("other")).isNull()
        }
}
