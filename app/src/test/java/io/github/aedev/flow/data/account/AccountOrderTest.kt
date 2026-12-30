package io.github.aedev.flow.data.account

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class AccountOrderTest {
    private fun video(
        id: String,
        addedAt: Long? = null,
    ) = Video(id, id, "", "", "", duration = 0, viewCount = 0L, uploadDate = "", addedAtInPlaylist = addedAt)

    private fun List<Video>.mixed(
        vararg account: String,
        seenAt: Map<String, Long> = emptyMap(),
    ) = mixedWithAccount(AccountListRead(account.map(::video), seenAt = seenAt)).map { it.id }

    @Test
    fun `videos saved in turns in Flow and on YouTube show in the order they were added`() {
        val own = listOf(video("flow 2", 30), video("flow 1", 10))

        assertThat(own.mixed("youtube 2", "flow 2", "youtube 1", "flow 1"))
            .containsExactly("youtube 2", "flow 2", "youtube 1", "flow 1")
            .inOrder()
    }

    @Test
    fun `the newest YouTube save leads a long list of Flow's own`() {
        val own = (1..1_000).map { video("v$it", 10_000L - it) }

        val mixed = own.mixed("new", *own.take(99).map { it.id }.toTypedArray())

        assertThat(mixed.take(3)).containsExactly("new", "v1", "v2").inOrder()
        assertThat(mixed).hasSize(1_001)
    }

    @Test
    fun `what only Flow has is placed among new YouTube saves by date`() {
        val own = listOf(video("just now", 90), video("old", 20))

        assertThat(own.mixed("y3", "y2", "y1", seenAt = mapOf("y3" to 95L, "y2" to 50L)))
            .containsExactly("y3", "just now", "y2", "old", "y1")
            .inOrder()
    }

    @Test
    fun `an order the viewer arranged in Flow stays, and account videos keep their neighbours`() {
        val own = listOf(video("c", 1), video("a", 3), video("b", 2))

        assertThat(own.mixed("x", "a", "b", "y", "c", "z")).containsExactly("y", "c", "z", "x", "a", "b").inOrder()
    }

    @Test
    fun `nothing new on the account leaves the list as it is`() {
        val own = listOf(video("a", 2), video("b", 1))

        assertThat(own.mixedWithAccount(AccountListRead(listOf(video("b"))))).isSameInstanceAs(own)
        assertThat(emptyList<Video>().mixed("x", "y")).containsExactly("x", "y").inOrder()
    }

    @Test
    fun `an account video without a date sorts by its place`() {
        val list = listOf(video("top"), video("flow", 50), video("middle"), video("seen"), video("end", 10))

        val dates = list.datesByPlace(mapOf("seen" to 30L))

        assertThat(dates).containsExactly("top", 51L, "middle", 31L, "seen", 30L)
    }
}
