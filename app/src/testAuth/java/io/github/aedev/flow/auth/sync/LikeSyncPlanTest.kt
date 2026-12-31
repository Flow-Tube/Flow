package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.VideoRating
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.VideoPlaylistPage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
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
        top: List<String> = account.map { it.video.id },
    ) = planLikeSync(account, complete, top, local, record, now)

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
    fun `likes are read in full until one read set their order, and then only every six hours`() {
        val record = LikeSyncRecord(scanAtMs = 1_000L, ordered = true)

        assertThat(likesReadInFull(null, nowMs = 1_000L)).isTrue()
        assertThat(likesReadInFull(record, nowMs = 1_000L + FULL_LIKES_READ_MS - 1)).isFalse()
        assertThat(likesReadInFull(record, nowMs = 1_000L + FULL_LIKES_READ_MS)).isTrue()
        assertThat(likesReadInFull(record.copy(ordered = false), nowMs = 2_000L)).isTrue()
    }

    @Test
    fun `a like gone from the first page while one below it stays was taken away, a pushed-down one was not`() {
        assertThat(goneFromTop(listOf("a", "b", "c", "d"), now = setOf("new", "a", "c"), onAccount = setOf("new", "a", "c")))
            .containsExactly("b")
        assertThat(goneFromTop(listOf("a", "b", "c"), now = setOf("x", "y", "a"), onAccount = setOf("x", "y", "a"))).isEmpty()
    }

    @Test
    fun `an unlike seen on the first page twice leaves Flow without a full read`() {
        val local = mapOf("a" to LocalRating.LIKED, "b" to LocalRating.LIKED, "c" to LocalRating.LIKED)
        val lastRead = LikeSyncRecord(seen = setOf("a", "b", "c"), scanAtMs = 1L, top = listOf("a", "b", "c"))
        val firstPage = listOf(like("a"), like("c"))

        val once = plan(firstPage, local, lastRead, complete = false)
        assertThat(once.drop).isEmpty()
        assertThat(once.absentOnce).containsExactly("b")
        assertThat(once.top).containsExactly("a", "b", "c").inOrder()

        val twice = plan(firstPage, local, lastRead.copy(absentOnce = once.absentOnce, top = once.top), complete = false)
        assertThat(twice.drop).containsExactly("b")
    }

    @Test
    fun `a song gone from the first page of Liked music is asked about, however deep it was in Liked videos`() {
        val local = listOf("a", "gone", "b", "video").associateWith { LocalRating.LIKED }
        val record = LikeSyncRecord(seen = local.keys, scanAtMs = 1L, top = listOf("video"), topSongs = listOf("a", "gone", "b"))
        val page = listOf(like("a", music = true), like("b", music = true), like("video"))
        val short = plan(page, local, record, complete = false, top = listOf("video"))

        assertThat(short.absentOnce).isEmpty()
        assertThat(songsToAsk(page, listOf("a", "b"), local, record, short)).containsExactly("gone")
        val newer = record.copy(pending = mapOf("gone" to PendingVote(VideoRating.LIKE, music = true, atMs = now)))
        assertThat(songsToAsk(page, listOf("a", "b"), local, newer, short)).isEmpty()
        assertThat(songsToAsk(page, listOf("new", "a"), local, record, short)).isEmpty()
    }

    @Test
    fun `many likes gone at once are kept unless YouTube says so itself`() {
        val ids = (1..300).map { "v$it" }
        val local = ids.associateWith { LocalRating.LIKED }
        val record = LikeSyncRecord(seen = ids.toSet(), absentOnce = ids.toSet(), top = ids.take(100))
        val empty = plan(emptyList(), local, record)
        assertThat(empty.drop).hasSize(300)

        val kept = empty.keeping(empty.absentOnce + empty.drop)
        assertThat(kept.drop).isEmpty()
        assertThat(kept.absentOnce).isEmpty()
        assertThat(kept.seen).containsExactlyElementsIn(ids)

        assertThat(lossIsReal(listOf(false, null, false))).isTrue()
        assertThat(lossIsReal(listOf(false, true))).isFalse()
        assertThat(lossIsReal(listOf(null, null))).isFalse()
    }

    @Test
    fun `an empty list of likes is a list, a page without one or one Flow can't read is not`() {
        assertThat(VideoPlaylistPage(title = "Liked videos").isLikeList()).isTrue()
        assertThat(VideoPlaylistPage().isLikeList()).isFalse()
        assertThat(VideoPlaylistPage(title = "Liked videos", isUnreadable = true).isLikeList()).isFalse()
    }

    @Test
    fun `the last like removed in the official apps leaves Flow`() {
        val record = LikeSyncRecord(seen = setOf("only"), scanAtMs = 1L, top = listOf("only"), topSongs = listOf("only"))
        val read = plan(emptyList(), mapOf("only" to LocalRating.LIKED), record)

        assertThat(read.absentOnce).containsExactly("only")
        assertThat(read.dropping(setOf("only")).drop).containsExactly("only")
    }

    @Test
    fun `a song YouTube Music lists as liked but Flow keeps as a video like becomes a song like`() {
        val asVideo = LikedVideoInfo("s", "s", "", "", likedAt = 5L, isMusic = false)
        val video = LikedVideoInfo("v", "v", "", "", likedAt = 4L, isMusic = false)

        val corrected =
            likeCorrections(
                listOf(like("s", music = true), like("v")),
                listOf(asVideo, video),
                dates =
                    mapOf(
                        "s" to 5L,
                        "v" to 4L,
                    ),
            )

        assertThat(corrected).containsExactly(asVideo.copy(isMusic = true))
    }

    private fun order(dates: Map<String, Long>) = dates.entries.sortedByDescending { it.value }.map { it.key }

    @Test
    fun `new likes are dated in the account's order, each between the likes around it`() {
        val fresh = likeDates(listOf(like("a"), like("b"), like("c")), emptyMap(), now, fixOrder = false)
        assertThat(fresh).containsExactly("a", now, "b", now - 1, "c", now - 2)

        val known = mapOf("b" to 500L, "d" to 300L)
        val between = likeDates(listOf("a", "b", "c", "d", "e").map { like(it) }, known, now, fixOrder = false)
        assertThat(order(between)).containsExactly("a", "b", "c", "d", "e").inOrder()
        assertThat(between).containsAtLeastEntriesIn(known)
    }

    @Test
    fun `an old like made again in the official apps does not age the ones below it`() {
        val known = mapOf("liked in Flow long ago" to 10L, "c" to 800L)
        val dates = likeDates(listOf("liked in Flow long ago", "new", "c").map { like(it) }, known, now, fixOrder = false)

        assertThat(dates.getValue("new")).isEqualTo(801L)
    }

    @Test
    fun `likes imported in two goes are put in the account's order, keeping the dates of those made in Flow`() {
        val account = listOf("flow", "first go 1", "first go 2", "second go 1", "second go 2").map { like(it) } + like("song", music = true)
        val known =
            mapOf("flow" to 100L, "first go 1" to 500L, "first go 2" to 499L, "second go 1" to 900L, "second go 2" to 899L, "song" to 700L)

        val dates = likeDates(account, known, now, fixOrder = true)

        assertThat(order(dates - "song")).containsExactly("flow", "first go 1", "first go 2", "second go 1", "second go 2").inOrder()
        assertThat(dates).containsAtLeast("flow", 100L, "song", 700L)
        assertThat(likeDates(account, dates, now, fixOrder = true)).isEqualTo(dates)
    }

    @Test
    fun `a like YouTube took is dropped once it is gone there, though no read ever listed it`() {
        val sent = LikeSyncRecord(seen = setOf("a"), top = listOf("a")).afterSent("new", VideoRating.LIKE, now)
        val local = mapOf("a" to LocalRating.LIKED, "new" to LocalRating.LIKED)

        val first = plan(listOf(like("a")), local, sent, complete = false)
        assertThat(first.absentOnce).containsExactly("new")
        val after = LikeSyncRecord(seen = first.seen, absentOnce = first.absentOnce, top = first.top)
        assertThat(plan(listOf(like("a")), local, after, complete = false).drop).containsExactly("new")
    }

    @Test
    fun `a sent unlike is forgotten, and a newer vote made meanwhile stays`() {
        val newer = PendingVote(VideoRating.LIKE, music = false, atMs = now)
        val record = LikeSyncRecord(seen = setOf("a", "b"), pending = mapOf("a" to newer), top = listOf("a", "b"))

        val after = record.afterSent("a", VideoRating.NONE, now - 1)

        assertThat(after.pending).containsExactly("a", newer)
        assertThat(after.seen).containsExactly("b")
        assertThat(after.top).containsExactly("b")
    }

    @Test
    fun `an unlike taken back in Flow and sent again is kept`() {
        val record = LikeSyncRecord(seen = setOf("a", "b"), top = listOf("a", "b"))
        val undone = record.afterSent("a", VideoRating.NONE, 1).afterSent("a", VideoRating.LIKE, 2)

        val result = plan(listOf(like("a"), like("b")), mapOf("a" to LocalRating.LIKED, "b" to LocalRating.LIKED), undone)

        assertThat(result.drop).isEmpty()
        assertThat(result.absentOnce).isEmpty()
    }

    @Test
    fun `a like YouTube says is gone is dropped without waiting for another full read`() {
        val local = mapOf("a" to LocalRating.LIKED, "b" to LocalRating.LIKED)
        val result = plan(listOf(like("b")), local, LikeSyncRecord(seen = setOf("a", "b"))).dropping(setOf("a"))

        assertThat(result.drop).containsExactly("a")
        assertThat(result.absentOnce).isEmpty()
        assertThat(result.seen).containsExactly("b")
    }

    @Test
    fun `whether a video is liked is read from the player's like button`() {
        fun answer(status: String) =
            Json
                .parseToJsonElement(
                    """{"playerOverlays":{"playerOverlayRenderer":{"actions":[{"likeButtonRenderer":{"likeStatus":"$status"}}]}}}""",
                ).jsonObject

        assertThat(accountLikes(answer("LIKE"))).isTrue()
        assertThat(accountLikes(answer("INDIFFERENT"))).isFalse()
        assertThat(accountLikes(Json.parseToJsonElement("{}").jsonObject)).isNull()
    }
}
