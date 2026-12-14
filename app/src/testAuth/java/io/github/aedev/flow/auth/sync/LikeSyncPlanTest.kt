package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.VideoRating
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class LikeSyncPlanTest {
    private val now = 1_000_000_000L

    private fun like(
        id: String,
        music: Boolean = false,
    ) = AccountLike(Video(id, id, "", "", "", duration = 0, viewCount = 0L, uploadDate = ""), music)

    private fun plan(
        account: List<AccountLike>,
        local: Map<String, LocalRating> = emptyMap(),
        record: LikeSyncRecord? = null,
        complete: Boolean = true,
    ) = planLikeSync(account, complete, local, record, now)

    @Test
    fun `likes made in the official apps are added, and the first read takes nothing away`() {
        val result = plan(listOf(like("a"), like("song", music = true)), local = mapOf("flow only" to LocalRating.LIKED))

        assertThat(result.like.map { it.video.id }).containsExactly("a", "song")
        assertThat(result.drop).isEmpty()
        assertThat(result.seen).containsExactly("a", "song")
    }

    @Test
    fun `a like removed in the official apps goes after two complete reads, never one`() {
        val local = mapOf("a" to LocalRating.LIKED, "b" to LocalRating.LIKED)
        val first = plan(listOf(like("b")), local, LikeSyncRecord(seen = setOf("a", "b")))
        assertThat(first.drop).isEmpty()
        assertThat(first.absentOnce).containsExactly("a")

        val second = plan(listOf(like("b")), local, LikeSyncRecord(seen = first.seen, absentOnce = first.absentOnce))
        assertThat(second.drop).containsExactly("a")
    }

    @Test
    fun `a like the account never had stays, and a short read drops nothing`() {
        val local = mapOf("made in Flow" to LocalRating.LIKED, "a" to LocalRating.LIKED)
        val record = LikeSyncRecord(seen = setOf("a"), absentOnce = setOf("a"))

        assertThat(plan(emptyList(), local, record).drop).containsExactly("a")
        assertThat(plan(emptyList(), local, record, complete = false).drop).isEmpty()
    }

    @Test
    fun `a like Flow made that the account does not show yet is sent again and kept`() {
        val vote = PendingVote(VideoRating.LIKE, music = true, atMs = now - 1_000)
        val record = LikeSyncRecord(seen = setOf("x"), absentOnce = setOf("x"), pending = mapOf("x" to vote))
        val result = plan(emptyList(), mapOf("x" to LocalRating.LIKED), record)

        assertThat(result.resend).containsExactly("x", vote)
        assertThat(result.drop).isEmpty()
        assertThat(result.settled).isEmpty()
    }

    @Test
    fun `an unlike made in Flow is not undone by a read that still lists the like`() {
        val vote = PendingVote(VideoRating.NONE, music = false, atMs = now - 1_000)
        val result = plan(listOf(like("x")), emptyMap(), LikeSyncRecord(pending = mapOf("x" to vote)))

        assertThat(result.like).isEmpty()
        assertThat(result.resend).containsExactly("x", vote)
    }

    @Test
    fun `a rating the account shows is settled, and one older than a week is given up`() {
        val shown = PendingVote(VideoRating.LIKE, music = false, atMs = now - 1_000)
        val removed = PendingVote(VideoRating.NONE, music = false, atMs = now - 2_000)
        val stale = PendingVote(VideoRating.LIKE, music = false, atMs = now - PENDING_MAX_MS - 1)
        val record = LikeSyncRecord(pending = mapOf("shown" to shown, "removed" to removed, "stale" to stale))
        val result = plan(listOf(like("shown")), mapOf("shown" to LocalRating.LIKED), record)

        assertThat(result.settled).containsExactly("shown", shown.atMs, "removed", removed.atMs, "stale", stale.atMs)
        assertThat(result.resend).isEmpty()
    }

    @Test
    fun `a video disliked in Flow before it was liked in the official apps becomes liked`() {
        val result = plan(listOf(like("x")), mapOf("x" to LocalRating.DISLIKED))

        assertThat(result.like.map { it.video.id }).containsExactly("x")
    }

    @Test
    fun `likes are read in full on the first run, when asked, and then only every six hours`() {
        val record = LikeSyncRecord(scanAtMs = 1_000L)

        assertThat(likesReadInFull(null, nowMs = 1_000L)).isTrue()
        assertThat(likesReadInFull(record, nowMs = 1_000L + FULL_LIKES_READ_MS - 1)).isFalse()
        assertThat(likesReadInFull(record, nowMs = 1_000L + FULL_LIKES_READ_MS)).isTrue()
        assertThat(likesReadInFull(record, nowMs = 2_000L, forced = true)).isTrue()
    }
}
