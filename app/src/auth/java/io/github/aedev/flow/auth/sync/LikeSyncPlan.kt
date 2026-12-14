package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.data.account.VideoRating
import io.github.aedev.flow.data.model.Video
import kotlinx.serialization.Serializable

/** A rating Flow sent to the account that no read has shown yet; [atMs] is when it was made. */
@Serializable
internal data class PendingVote(
    val rating: VideoRating,
    val music: Boolean,
    val atMs: Long,
)

/** What the last read of the account's likes found, and the ratings Flow made that it has not shown yet. */
@Serializable
internal data class LikeSyncRecord(
    val seen: Set<String> = emptySet(),
    val absentOnce: Set<String> = emptySet(),
    /** When the account's likes were last read in full. */
    val scanAtMs: Long = 0L,
    val pending: Map<String, PendingVote> = emptyMap(),
)

/** One of the account's likes: a song when it is in Liked music. */
internal class AccountLike(
    val video: Video,
    val music: Boolean,
)

/** Flow's own rating of a video. */
internal enum class LocalRating {
    LIKED,
    DISLIKED,
}

internal class LikeSyncPlan(
    /** Liked on the account and not in Flow: liked in Flow too. */
    val like: List<AccountLike>,
    /** Liked in Flow, gone from the account two reads in a row: no longer liked in Flow. */
    val drop: Set<String>,
    /** Ratings Flow made that the account still does not show: sent again. */
    val resend: Map<String, PendingVote>,
    /** Pending ratings settled, by the time each was made, so a newer one made meanwhile stays. */
    val settled: Map<String, Long>,
    val seen: Set<String>,
    val absentOnce: Set<String>,
)

/**
 * Brings Flow's likes in step with a read of the account's: [account] as read, [complete] when every page arrived,
 * [local] Flow's own ratings, [record] the last read (null the first time).
 *
 * - A like the account has is added to Flow, unless Flow made a rating of that video the account does not show yet:
 *   then Flow's is the newer choice, and it is sent again.
 * - A like Flow holds that the account had at the last read and has no longer is dropped once two complete reads agree,
 *   so one short answer never takes a like away. Likes the account never had stay: they were made in Flow.
 * - A pending rating is settled once a read shows it (a like listed; a removal or dislike gone from a complete read),
 *   and given up after [PENDING_MAX_MS].
 */
internal fun planLikeSync(
    account: List<AccountLike>,
    complete: Boolean,
    local: Map<String, LocalRating>,
    record: LikeSyncRecord?,
    nowMs: Long,
): LikeSyncPlan {
    val onAccount = account.mapTo(HashSet()) { it.video.id }
    val (live, expired) =
        record
            ?.pending
            .orEmpty()
            .entries
            .partition { nowMs - it.value.atMs < PENDING_MAX_MS }
    val settled = expired.associateTo(HashMap()) { it.key to it.value.atMs }
    val resend = HashMap<String, PendingVote>()
    live.forEach { (id, vote) ->
        val shown = if (vote.rating == VideoRating.LIKE) id in onAccount else complete && id !in onAccount
        when {
            shown -> settled[id] = vote.atMs
            vote.rating == VideoRating.LIKE || id in onAccount -> resend[id] = vote
        }
    }
    val waiting = live.mapTo(HashSet()) { it.key } - settled.keys
    val like = account.filter { it.video.id !in waiting && local[it.video.id] != LocalRating.LIKED }.distinctBy { it.video.id }
    val seenBefore = record?.seen.orEmpty()
    val absent =
        if (!complete || record == null) {
            emptySet()
        } else {
            local.filter { (id, rating) -> rating == LocalRating.LIKED && id !in waiting && id in seenBefore && id !in onAccount }.keys
        }
    val drop = absent.filterTo(HashSet()) { it in record?.absentOnce.orEmpty() }
    return LikeSyncPlan(
        like = like,
        drop = drop,
        resend = resend,
        settled = settled,
        // A like missing once is still counted as seen, so the next read can confirm it is gone.
        seen = (if (complete) onAccount else seenBefore + onAccount) + (absent - drop),
        absentOnce = absent - drop,
    )
}

internal const val PENDING_MAX_MS = 7 * 24 * 60 * 60_000L

/** Likes are read in full at most this often; in between only their first pages, where new likes land. */
internal const val FULL_LIKES_READ_MS = 6 * 60 * 60_000L

/** Whether this run reads the account's likes in full: first run, [forced], or the last full read is [FULL_LIKES_READ_MS] old. */
internal fun likesReadInFull(
    record: LikeSyncRecord?,
    nowMs: Long,
    forced: Boolean = false,
): Boolean = forced || record == null || nowMs - record.scanAtMs >= FULL_LIKES_READ_MS
