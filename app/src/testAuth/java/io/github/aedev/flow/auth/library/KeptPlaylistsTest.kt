package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import org.junit.Test

class KeptPlaylistsTest {
    private val stored =
        PlaylistEntity(id = "PL1", name = "Mix", description = "", thumbnailUrl = "a", isPrivate = true, createdAt = 1L)

    @Test
    fun `what Flow fills in by itself is not a change`() {
        val refreshed = stored.copy(thumbnailUrl = "b", position = 3, syncId = "s")

        assertThat(playlistContents(refreshed, emptyList())).isEqualTo(playlistContents(stored, emptyList()))
    }

    @Test
    fun `a new name, cover or library is a change`() {
        val before = playlistContents(stored, emptyList())

        assertThat(playlistContents(stored.copy(name = "Other"), emptyList())).isNotEqualTo(before)
        assertThat(playlistContents(stored.copy(customCover = "c"), emptyList())).isNotEqualTo(before)
        assertThat(playlistContents(stored.copy(isMusic = true), emptyList())).isNotEqualTo(before)
    }

    @Test
    fun `only an unchanged copy no other device has is removed outright`() {
        assertThat(fateOf(isSynced = false, isChanged = false)).isEqualTo(KeptFate.GO)
        assertThat(fateOf(isSynced = false, isChanged = true)).isEqualTo(KeptFate.DETACH)
        assertThat(fateOf(isSynced = true, isChanged = false)).isEqualTo(KeptFate.STAY)
        assertThat(fateOf(isSynced = true, isChanged = true)).isEqualTo(KeptFate.STAY)
    }
}
