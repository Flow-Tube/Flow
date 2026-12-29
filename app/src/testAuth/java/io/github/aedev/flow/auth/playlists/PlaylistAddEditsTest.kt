package io.github.aedev.flow.auth.playlists

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.pages.stringOrNull
import org.junit.Test

class PlaylistAddEditsTest {
    private fun added(addsOnTop: Boolean) =
        addEdits(listOf("a", "b", "a", "c"), size = 2, addsOnTop).map { edit -> edit.map { it["addedVideoId"].stringOrNull() } }

    @Test
    fun `videos are added once each, in parts, in their order`() {
        assertThat(added(addsOnTop = false)).containsExactly(listOf("a", "b"), listOf("c")).inOrder()
    }

    @Test
    fun `a list that adds on top gets its last videos first`() {
        assertThat(added(addsOnTop = true)).containsExactly(listOf("c"), listOf("a", "b")).inOrder()
    }

    @Test
    fun `YouTube is told to leave out what the playlist already holds`() {
        val action = addEdits(listOf("a"), size = 100, addsOnTop = false).single().single()

        assertThat(action["dedupeOption"].stringOrNull()).isEqualTo("DEDUPE_OPTION_DROP_DUPLICATE")
    }
}
