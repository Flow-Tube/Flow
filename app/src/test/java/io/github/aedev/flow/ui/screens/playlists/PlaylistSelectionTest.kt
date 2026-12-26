package io.github.aedev.flow.ui.screens.playlists

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.PlaylistInfo
import org.junit.Test

class PlaylistSelectionTest {
    private fun playlist(id: String) =
        PlaylistInfo(id = id, name = id, description = "", videoCount = 0, thumbnailUrl = "", isPrivate = true, createdAt = 0L)

    @Test
    fun `playlists keep the order they were tapped in`() {
        val selection =
            PlaylistSelection()
                .toggled("b")
                .toggled("a")
                .toggled("c")
                .toggled("a")

        assertThat(selection.ids).containsExactly("b", "c").inOrder()
        assertThat(selection.stateOf("a")).isFalse()
        assertThat(PlaylistSelection().stateOf("a")).isNull()
    }

    @Test
    fun `a playlist hidden by a filter is not merged`() {
        val selection = PlaylistSelection().toggled("b").toggled("a")

        assertThat(selection.among(listOf(playlist("a"), playlist("c"))).map { it.id }).containsExactly("a")
    }
}
