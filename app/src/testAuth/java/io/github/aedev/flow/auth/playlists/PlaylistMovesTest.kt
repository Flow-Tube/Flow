package io.github.aedev.flow.auth.playlists

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlaylistMovesTest {
    private val entries = listOf("a", "b", "c", "d", "e").map { it to "set-$it" }

    /** Applies [moves] as YouTube does, to check they reach the order asked for. */
    private fun apply(moves: List<PlaylistMove>): List<String> {
        val list = entries.map { it.second }.toMutableList()
        moves.forEach { move ->
            list.remove(move.setVideoId)
            val at = move.successor?.let(list::indexOf) ?: list.size
            list.add(at, move.setVideoId)
        }
        return list.map { it.removePrefix("set-") }
    }

    @Test
    fun `dragging one song up or down is one move`() {
        val up = playlistMoves(entries, listOf("a", "d", "b", "c", "e"))
        val down = playlistMoves(entries, listOf("a", "c", "d", "b", "e"))

        assertThat(up).containsExactly(PlaylistMove("set-d", "set-b"))
        assertThat(down).hasSize(1)
        assertThat(apply(down)).containsExactly("a", "c", "d", "b", "e").inOrder()
    }

    @Test
    fun `moving a song to the end names no successor`() {
        val moves = playlistMoves(entries, listOf("b", "c", "d", "e", "a"))

        assertThat(moves).containsExactly(PlaylistMove("set-a", null))
    }

    @Test
    fun `any new order is reached, and an unchanged one needs no move`() {
        val reversed = listOf("e", "d", "c", "b", "a")

        assertThat(apply(playlistMoves(entries, reversed))).containsExactlyElementsIn(reversed).inOrder()
        assertThat(playlistMoves(entries, listOf("a", "b", "c", "d", "e"))).isEmpty()
    }
}
