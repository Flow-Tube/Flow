package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.model.PlaylistInfo
import org.junit.Test

class CreatedPlaylistsTest {
    private fun listed(id: String) = AccountLibraryPlaylist(PlaylistInfo(id, id, "", 0, "", isPrivate = true, createdAt = 0L), isOwn = true)

    private fun made(
        id: String,
        atMs: Long,
    ) = CreatedPlaylist("account", music = false, atMs, listed(id))

    @Test
    fun `a playlist YouTube does not list yet leads, the newest first`() {
        val shown = listOf(listed("old")).withCreated(listOf(made("a", 1_000L), made("b", 2_000L)), nowMs = 3_000L)

        assertThat(shown.map { it.playlist.id }).containsExactly("b", "a", "old").inOrder()
    }

    @Test
    fun `it shows once when YouTube lists it, and not for ever when YouTube never does`() {
        val made = listOf(made("a", 0L))

        assertThat(listOf(listed("a")).withCreated(made, nowMs = 1_000L)).hasSize(1)
        assertThat(emptyList<AccountLibraryPlaylist>().withCreated(made, nowMs = CHANGED_KEEP_MS)).isEmpty()
    }
}
