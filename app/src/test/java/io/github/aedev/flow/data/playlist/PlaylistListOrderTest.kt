package io.github.aedev.flow.data.playlist

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.PlaylistInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PlaylistListOrderTest {
    private fun playlist(
        id: String,
        name: String = id,
        createdAt: Long = 0,
        position: Int = 0,
    ) = PlaylistInfo(
        id = id,
        name = name,
        description = "",
        videoCount = 0,
        thumbnailUrl = "",
        isPrivate = true,
        createdAt = createdAt,
        position = position,
    )

    private val playlists =
        listOf(
            playlist("a", name = "rock", createdAt = 1, position = 2),
            playlist("b", name = "Ambient", createdAt = 3, position = 1),
            playlist("c", name = "jazz", createdAt = 2, position = 3),
        )

    @Test
    fun `newest and oldest follow when each playlist was made`() {
        assertThat(playlists.sortedFor(PlaylistListOrder.NEWEST).map { it.id }).containsExactly("b", "c", "a").inOrder()
        assertThat(playlists.sortedFor(PlaylistListOrder.OLDEST).map { it.id }).containsExactly("a", "c", "b").inOrder()
    }

    @Test
    fun `name order ignores letter case`() {
        assertThat(playlists.sortedFor(PlaylistListOrder.NAME).map { it.name }).containsExactly("Ambient", "jazz", "rock").inOrder()
    }

    @Test
    fun `custom order follows positions and puts unplaced playlists first, newest leading`() {
        val withNew = playlists + playlist("new", createdAt = 10) + playlist("older", createdAt = 5)
        assertThat(withNew.sortedFor(PlaylistListOrder.CUSTOM).map { it.id })
            .containsExactly("new", "older", "b", "a", "c")
            .inOrder()
    }

    @Test
    fun `an unknown stored value falls back to newest`() {
        assertThat(PlaylistListOrder.fromStorageValue("bogus")).isEqualTo(PlaylistListOrder.NEWEST)
        assertThat(PlaylistListOrder.fromStorageValue("custom")).isEqualTo(PlaylistListOrder.CUSTOM)
    }

    @Test
    fun `a list kept in the Library order follows a change of order`() =
        runTest {
            val order = MutableStateFlow(PlaylistListOrder.NEWEST)
            val seen = mutableListOf<List<String>>()
            val job =
                launch {
                    flowOf(playlists)
                        .inListOrder(order)
                        .take(2)
                        .toList()
                        .mapTo(seen) { list -> list.map { it.id } }
                }
            testScheduler.runCurrent()
            order.value = PlaylistListOrder.OLDEST
            job.join()

            assertThat(seen).containsExactly(listOf("b", "c", "a"), listOf("a", "c", "b")).inOrder()
        }

    @Test
    fun `the account's playlists lead by date, join by name and follow an arranged list`() {
        val account = listOf(playlist("x", name = "Blues"), playlist("a", name = "rock"))

        fun ids(order: PlaylistListOrder) = playlists.sortedWithAccount(order, account).map { it.id }

        assertThat(ids(PlaylistListOrder.NEWEST)).containsExactly("x", "a", "b", "c").inOrder()
        assertThat(ids(PlaylistListOrder.NAME)).containsExactly("b", "x", "c", "a").inOrder()
        assertThat(ids(PlaylistListOrder.CUSTOM)).containsExactly("b", "a", "c", "x").inOrder()
        assertThat(
            playlists.sortedWithAccount(PlaylistListOrder.NEWEST, emptyList()).map { it.id },
        ).containsExactly("b", "c", "a").inOrder()
    }
}
